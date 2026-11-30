package io.github.alexweber64.axolotlextras.hacks;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * The geometry and the state behind the bow warning: how close an arrow path passes you, whether it would hit you, and
 * which aiming changes are worth a chat line. No Minecraft classes, so it can be unit tested.
 */
public final class BowMath {

	/** How a player's bow points at you. */
	public enum Aim { NONE, NEAR, DIRECT }

	private BowMath() {
	}

	/** The smallest distance between a point and the segment from a to b. */
	public static double segmentDistance(double[] a, double[] b, double px, double py, double pz) {
		double dx = b[0] - a[0], dy = b[1] - a[1], dz = b[2] - a[2];
		double len2 = dx * dx + dy * dy + dz * dz;
		double t = len2 == 0 ? 0 : ((px - a[0]) * dx + (py - a[1]) * dy + (pz - a[2]) * dz) / len2;
		t = Math.max(0, Math.min(1, t));
		double cx = a[0] + dx * t - px, cy = a[1] + dy * t - py, cz = a[2] + dz * t - pz;
		return Math.sqrt(cx * cx + cy * cy + cz * cz);
	}

	/** The smallest distance between a point and a path of points joined by straight lines. */
	public static double pathDistance(List<double[]> points, double px, double py, double pz) {
		if (points.size() == 1) {
			return segmentDistance(points.get(0), points.get(0), px, py, pz);
		}
		double best = Double.MAX_VALUE;
		for (int i = 1; i < points.size(); i++) {
			best = Math.min(best, segmentDistance(points.get(i - 1), points.get(i), px, py, pz));
		}
		return best;
	}

	/** Whether any segment of the path passes through the box {minX, minY, minZ, maxX, maxY, maxZ}. */
	public static boolean pathHitsBox(List<double[]> points, double[] box) {
		for (int i = 1; i < points.size(); i++) {
			if (segmentHitsBox(points.get(i - 1), points.get(i), box)) {
				return true;
			}
		}
		return false;
	}

	/** The slab test: whether the segment from a to b passes through the box. */
	public static boolean segmentHitsBox(double[] a, double[] b, double[] box) {
		double t0 = 0, t1 = 1;
		for (int axis = 0; axis < 3; axis++) {
			double d = b[axis] - a[axis];
			double min = box[axis], max = box[axis + 3];
			if (Math.abs(d) < 1e-9) {
				if (a[axis] < min || a[axis] > max) {
					return false;
				}
				continue;
			}
			double ta = (min - a[axis]) / d, tb = (max - a[axis]) / d;
			if (ta > tb) {
				double s = ta;
				ta = tb;
				tb = s;
			}
			t0 = Math.max(t0, ta);
			t1 = Math.min(t1, tb);
			if (t0 > t1) {
				return false;
			}
		}
		return true;
	}

	/** One change worth a chat line: a player started aiming near you or at you, or stopped. */
	public static final class Change {
		public final String player;
		public final Aim from, to;

		Change(String player, Aim from, Aim to) {
			this.player = player;
			this.from = from;
			this.to = to;
		}
	}

	/**
	 * Turns each tick's aim into chat-worthy changes, without flicker: a stronger aim is reported once it held for
	 * {@link #RISE_TICKS} ticks, a weaker one (or none) after {@link #FALL_TICKS}. Aiming jumps around while someone
	 * moves their mouse, and a line every tick would bury the chat. Feed it every tick.
	 */
	public static final class Watch {
		static final int RISE_TICKS = 2;
		static final int FALL_TICKS = 8;

		private static final class State {
			Aim shown = Aim.NONE;
			Aim candidate = Aim.NONE;
			int held;
		}

		private final Map<String, State> states = new HashMap<>();

		/**
		 * @param aims this tick's aim of every player drawing a bow (players not in it count as not aiming)
		 * @return the changes to report, in no particular order
		 */
		public List<Change> update(Map<String, Aim> aims) {
			List<Change> changes = new ArrayList<>();
			for (Map.Entry<String, Aim> e : aims.entrySet()) {
				states.computeIfAbsent(e.getKey(), k -> new State());
			}
			for (java.util.Iterator<Map.Entry<String, State>> it = states.entrySet().iterator(); it.hasNext(); ) {
				Map.Entry<String, State> e = it.next();
				State s = e.getValue();
				Aim now = aims.getOrDefault(e.getKey(), Aim.NONE);
				if (now == s.candidate) {
					s.held++;
				} else {
					s.candidate = now;
					s.held = 1;
				}
				int needed = now.ordinal() > s.shown.ordinal() ? RISE_TICKS : FALL_TICKS;
				if (now != s.shown && s.held >= needed) {
					changes.add(new Change(e.getKey(), s.shown, now));
					s.shown = now;
				}
				if (s.shown == Aim.NONE && now == Aim.NONE) {
					it.remove();
				}
			}
			return changes;
		}

		/** Forgets everyone (a new world). */
		public void reset() {
			states.clear();
		}
	}
}
