package io.github.alexweber64.axolotlextras;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import io.github.alexweber64.axolotlextras.hacks.BowMath;
import io.github.alexweber64.axolotlextras.hacks.BowMath.Aim;
import org.junit.jupiter.api.Test;

class BowMathTest {

	private static final double[] BOX = {-0.55, 0, -0.55, 0.55, 2, 0.55};

	@Test
	void distanceToASegment() {
		double[] a = {0, 0, 0}, b = {10, 0, 0};
		assertEquals(3, BowMath.segmentDistance(a, b, 5, 3, 0), 1e-9, "beside the middle");
		assertEquals(5, BowMath.segmentDistance(a, b, -3, 4, 0), 1e-9, "past the start");
		List<double[]> path = Arrays.asList(new double[] {0, 0, 0}, new double[] {3, 0, 0}, new double[] {6, -1, 0});
		assertEquals(1, BowMath.pathDistance(path, 3, 1, 0), 1e-9);
	}

	@Test
	void pathThroughTheBodyHits() {
		// an arrow crossing the body between two ticks, 3 blocks apart, still hits
		assertTrue(BowMath.pathHitsBox(Arrays.asList(new double[] {-2, 1, 0}, new double[] {1, 1, 0}), BOX));
		assertFalse(BowMath.pathHitsBox(Arrays.asList(new double[] {-2, 3, 0}, new double[] {1, 3, 0}), BOX), "over the head");
		assertFalse(BowMath.pathHitsBox(Arrays.asList(new double[] {-2, 1, 2}, new double[] {1, 1, 2}), BOX), "beside");
		assertTrue(BowMath.segmentHitsBox(new double[] {0, 5, 0}, new double[] {0, -5, 0}, BOX), "straight down");
	}

	@Test
	void reportsChangesWithoutFlicker() {
		BowMath.Watch watch = new BowMath.Watch();
		Map<String, Aim> near = Collections.singletonMap("Steve", Aim.NEAR);
		assertTrue(watch.update(near).isEmpty(), "one tick is not enough");
		List<BowMath.Change> c = watch.update(near);
		assertEquals(1, c.size());
		assertEquals(Aim.NONE, c.get(0).from);
		assertEquals(Aim.NEAR, c.get(0).to);
		// a short drop does not end it
		for (int i = 0; i < 5; i++) {
			assertTrue(watch.update(new HashMap<>()).isEmpty());
		}
		assertTrue(watch.update(near).isEmpty());
		// a real stop is reported once
		int stops = 0;
		for (int i = 0; i < 12; i++) {
			for (BowMath.Change ch : watch.update(new HashMap<>())) {
				assertEquals(Aim.NONE, ch.to);
				stops++;
			}
		}
		assertEquals(1, stops);
	}

	@Test
	void directAfterNearAndBack() {
		BowMath.Watch watch = new BowMath.Watch();
		Map<String, Aim> direct = Collections.singletonMap("Alex", Aim.DIRECT);
		watch.update(direct);
		List<BowMath.Change> c = watch.update(direct);
		assertEquals(Aim.DIRECT, c.get(0).to);
		Map<String, Aim> near = Collections.singletonMap("Alex", Aim.NEAR);
		BowMath.Change back = null;
		for (int i = 0; i < 10 && back == null; i++) {
			List<BowMath.Change> d = watch.update(near);
			back = d.isEmpty() ? null : d.get(0);
		}
		assertEquals(Aim.DIRECT, back.from);
		assertEquals(Aim.NEAR, back.to);
	}
}
