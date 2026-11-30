package io.github.alexweber64.axolotlextras.hacks;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import io.github.alexweber64.axolotlextras.ExtrasModule;
import net.minecraft.client.Minecraft;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.entity.living.player.PlayerEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.text.LiteralText;

/**
 * The bow warning, for modes where bows are everywhere (OneBlock Bed Wars, for example). Three parts, each with its own
 * switch:
 *
 * <ul>
 * <li>a bow mark over every enemy holding a bow, red while they draw it;</li>
 * <li>a chat line when a drawn bow is aimed within Aim Range blocks of you, and another when that stops;</li>
 * <li>a chat line (and a sound) when the drawn bow would hit you if they let go now, and another when that stops.</li>
 * </ul>
 *
 * The aim is worked out like the game flies an arrow: from their eyes, in the way they look, with the speed their draw
 * has reached, with gravity, stopping at blocks. "Near" uses a fully drawn bow (where they are aiming), "at you" the
 * real draw (whether it would reach you now). Only what your game already shows is used; nothing is sent.
 */
final class BowWarning {

	/** How many ticks of flight are followed (arrows fly about 3 blocks a tick, so far enough for any island). */
	private static final int MAX_STEPS = 80;
	/** Your hitbox, grown by half an arrow's width (arrows are 0.5 wide). */
	private static final double BODY_HALF_WIDTH = 0.3 + 0.25;
	private static final double BODY_HEIGHT = 1.8;

	private final BowMath.Watch watch = new BowMath.Watch();
	private List<HudLabel> labels = Collections.emptyList();

	void reset() {
		watch.reset();
		labels = Collections.emptyList();
	}

	List<HudLabel> labels() {
		return labels;
	}

	/**
	 * @param enemies the players to watch (teammates already left out, unless the option keeps them)
	 * @param raise   how high the mark sits over the head, in GUI pixels (above the name tag and armor label)
	 */
	void tick(Minecraft client, ClientWorld world, List<PlayerEntity> enemies, float raise) {
		PlayerEntity me = client.player;
		List<HudLabel> marks = new ArrayList<>();
		Map<String, BowMath.Aim> aims = new HashMap<>();
		Map<String, PlayerEntity> byName = new HashMap<>();
		double range = ExtrasModule.BOW_AIM_RANGE.get();
		boolean wantAim = ExtrasModule.BOW_AIM_CHAT.get() || ExtrasModule.BOW_DIRECT_CHAT.get();
		Trajectory.Collider blocks = wantAim ? Projectiles.blockCollider(world) : null;
		for (PlayerEntity player : enemies) {
			ItemStack held = player.getDisplayItemInHand();
			if (held == null || held.getItem() != Items.BOW) {
				continue;
			}
			boolean drawing = player.hasItemInUse();
			if (ExtrasModule.BOW_HOLD_MARK.get()) {
				HudLabel label = new HudLabel(player.x, player.y + player.height + 0.5, player.z);
				label.raise = raise;
				label.text = drawing ? "§c§lDRAWING " : "§6";
				label.icon(new ItemStack(Items.BOW), "");
				marks.add(label);
			}
			if (!drawing || !wantAim) {
				continue;
			}
			String name = player.getGameProfile().getName();
			byName.put(name, player);
			aims.put(name, aim(player, me, blocks, range));
		}
		labels = marks;
		for (BowMath.Change change : watch.update(aims)) {
			announce(client, change, byName.get(change.player));
		}
	}

	private static BowMath.Aim aim(PlayerEntity shooter, PlayerEntity me, Trajectory.Collider blocks, double range) {
		double yaw = shooter.yaw, pitch = shooter.pitch;
		// where the game spawns the arrow: at the eyes, 0.1 lower and 0.16 to the side
		double x = shooter.x - Math.cos(Math.toRadians(yaw)) * 0.16;
		double y = shooter.y + shooter.getEyeHeight() - 0.1;
		double z = shooter.z - Math.sin(Math.toRadians(yaw)) * 0.16;
		double[] dir = Trajectory.direction(yaw, pitch);
		double[] box = {me.x - BODY_HALF_WIDTH, me.y - 0.25, me.z - BODY_HALF_WIDTH,
			me.x + BODY_HALF_WIDTH, me.y + BODY_HEIGHT + 0.25, me.z + BODY_HALF_WIDTH};

		double now = Trajectory.bowSpeed(shooter.getRemainingItemUseDuration());
		if (now > 0 && ExtrasModule.BOW_DIRECT_CHAT.get()) {
			Trajectory.Path real = Trajectory.simulate(x, y, z, dir[0] * now, dir[1] * now, dir[2] * now,
				Trajectory.ARROW_GRAVITY, Trajectory.ARROW_DRAG, null, MAX_STEPS, blocks);
			if (BowMath.pathHitsBox(real.points, box)) {
				return BowMath.Aim.DIRECT;
			}
		}
		if (ExtrasModule.BOW_AIM_CHAT.get()) {
			double full = Trajectory.bowSpeed(20);
			Trajectory.Path aimed = Trajectory.simulate(x, y, z, dir[0] * full, dir[1] * full, dir[2] * full,
				Trajectory.ARROW_GRAVITY, Trajectory.ARROW_DRAG, null, MAX_STEPS, blocks);
			if (BowMath.pathDistance(aimed.points, me.x, me.y + 0.9, me.z) <= range) {
				return BowMath.Aim.NEAR;
			}
		}
		return BowMath.Aim.NONE;
	}

	private static void announce(Minecraft client, BowMath.Change change, PlayerEntity player) {
		if (client.gui == null) {
			return;
		}
		String who = player != null ? player.getDisplayName().getFormattedString() + "§r" : "§f" + change.player;
		String away = player != null ? " §7(" + Math.round(player.distanceTo(client.player)) + "m)" : "";
		String line;
		if (change.to == BowMath.Aim.DIRECT) {
			if (!ExtrasModule.BOW_DIRECT_CHAT.get()) {
				return;
			}
			line = "§c§lBow §r" + who + " §cis aiming at you!" + away;
			if (ExtrasModule.BOW_SOUND.get() && client.player != null) {
				client.player.playSound("note.pling", 1f, 2f);
			}
		} else if (change.to == BowMath.Aim.NEAR) {
			line = change.from == BowMath.Aim.DIRECT
				? "§6Bow §r" + who + " §7is no longer aiming at you, still near you" + away
				: "§6Bow §r" + who + " §7is aiming near you" + away;
			if (!ExtrasModule.BOW_AIM_CHAT.get() && change.from != BowMath.Aim.DIRECT) {
				return;
			}
		} else {
			line = "§6Bow §r" + who + " §7stopped aiming" + (change.from == BowMath.Aim.DIRECT ? " at you" : " near you");
		}
		client.gui.getChat().addMessage(new LiteralText(line));
	}
}
