package io.github.alexweber64.axolotlextras.bedwars;

import java.util.ArrayList;
import java.util.List;

import io.github.axolotlclient.AxolotlClientConfig.impl.options.BooleanOption;
import io.github.axolotlclient.AxolotlClientConfig.impl.options.StringArrayOption;
import io.github.axolotlclient.AxolotlClientConfig.api.options.Option;
import io.github.axolotlclient.modules.hud.gui.entry.TextHudEntry;
import io.github.axolotlclient.modules.hud.util.DrawPosition;
import io.github.axolotlclient.bridge.util.AxoIdentifier;
import io.github.axolotlclient.bridge.render.AxoRenderContext;
import net.minecraft.client.Minecraft;
import net.minecraft.scoreboard.Scoreboard;
import net.minecraft.scoreboard.ScoreboardObjective;
import net.minecraft.scoreboard.ScoreboardScore;
import net.minecraft.scoreboard.team.Team;

/**
 * Bed Wars upgrade list as text: a bold "Upgrades" heading, one line per bought upgrade with the price of the next tier
 * on the right, then a "Traps" heading with the traps. Follows the Lunar Client layout.
 */
public class UpgradeDisplayHud extends TextHudEntry {

	private final Minecraft mc = Minecraft.getInstance();

	public static final AxoIdentifier ID = AxoIdentifier.of("axolotlextras", "upgradedisplay");

	private static final String[] MODES = {"auto", "small_teams", "big_teams"};
	private static final int LINE = 11;
	private static final int SECTION_GAP = 5;
	private static final int PAD = 4;

	private final BooleanOption onlyInBedWars = new BooleanOption("axolotlextras.ud.onlyBedWars", true);
	private final BooleanOption showCost = new BooleanOption("axolotlextras.ud.showCost", true);
	private final StringArrayOption mode = new StringArrayOption("axolotlextras.ud.mode", MODES, MODES[0]);

	private final UpgradeTracker tracker = new UpgradeTracker();
	private boolean inBedWars;
	private boolean wasInBedWars;
	/** Team size read from the sidebar, kept until the world changes. Null until it could be read. */
	private UpgradeTracker.Mode detectedMode;
	/** True once the in-game team count has settled the team size, so the lobby's mode line no longer matters. */
	private boolean modeConfirmed;
	/** Waits for the team lines to settle before they decide the team size. */
	private final ModeDetector.Settler settler = new ModeDetector.Settler();
	private int ticks;

	public UpgradeDisplayHud() {
		super(120, 40, true);
	}

	/** Forgets everything: the upgrades, the traps and the team size belong to the world that just ended. */
	public void resetAll() {
		tracker.reset();
		detectedMode = null;
		modeConfirmed = false;
		settler.reset();
		wasInBedWars = false;
	}

	/** A game just started: upgrades start over, the team size read in the lobby still holds. */
	public void onGameStart() {
		tracker.reset();
	}

	/** Called from the chat event with the unformatted line. */
	public void onChatLine(String line) {
		tracker.onMessage(line);
	}

	@Override
	public boolean tickable() {
		return true;
	}

	@Override
	public void tick() {
		if (mc.world == null || mc.player == null) {
			inBedWars = false;
			resetAll();
			return;
		}
		ScoreboardObjective sidebar = mc.world.getScoreboard().getDisplayObjective(1);
		inBedWars = sidebar != null && ResourceMath.isBedWarsTitle(sidebar.getDisplayName());
		if (!inBedWars && wasInBedWars) {
			resetAll();
		}
		wasInBedWars = inBedWars;
		ticks++;
		if (inBedWars && !modeConfirmed) {
			List<String> lines = sidebarLines(sidebar);
			// The in-game team count is the second check and wins: it settles solo/doubles against 3s/4s/4v4, once the
			// sidebar has filled in (see ModeDetector.Settler).
			UpgradeTracker.Mode byTeams = settler.offer(ModeDetector.countTeamLines(lines), ticks);
			if (byTeams != null) {
				detectedMode = byTeams;
				modeConfirmed = true;
			} else if (detectedMode == null) {
				detectedMode = ModeDetector.fromModeLine(lines);
			}
		}
	}

	@Override
	public void render(AxoRenderContext ctx, float delta) {
		if (onlyInBedWars.get() && !inBedWars) {
			return;
		}
		if (tracker.upgradeRows(currentMode()).isEmpty() && tracker.trapNames().isEmpty()) {
			// Nothing bought yet: no empty box.
			return;
		}
		super.render(ctx, delta);
	}

	@Override
	public void renderComponent(AxoRenderContext ctx, float delta) {
		draw(tracker.upgradeRows(currentMode()), tracker.trapNames());
	}

	@Override
	public void renderPlaceholderComponent(AxoRenderContext ctx, float delta) {
		UpgradeTracker sample = new UpgradeTracker();
		sample.onMessage("Steve purchased Cushioned Boots I");
		sample.onMessage("Steve purchased Reinforced Armor I");
		sample.onMessage("Steve purchased It's a Trap!");
		UpgradeTracker.Mode sampleMode = currentMode() == null ? UpgradeTracker.Mode.BIG_TEAMS : currentMode();
		draw(sample.upgradeRows(sampleMode), sample.trapNames());
	}

	/** The chosen team size group, or the detected one on "auto" (null while unknown, then no prices show). */
	private UpgradeTracker.Mode currentMode() {
		String chosen = mode.get();
		if (chosen.equals(MODES[1])) {
			return UpgradeTracker.Mode.SMALL_TEAMS;
		}
		if (chosen.equals(MODES[2])) {
			return UpgradeTracker.Mode.BIG_TEAMS;
		}
		return detectedMode;
	}

	/** The sidebar as the player sees it: each score's name with its team prefix and suffix. */
	private List<String> sidebarLines(ScoreboardObjective sidebar) {
		Scoreboard scoreboard = mc.world.getScoreboard();
		List<String> lines = new ArrayList<>();
		for (ScoreboardScore score : scoreboard.getScores(sidebar)) {
			String name = score.getOwner();
			if (name != null && !name.startsWith("#")) {
				lines.add(Team.getMemberDisplayName(scoreboard.getTeamOfMember(name), name));
			}
		}
		return lines;
	}

	private void draw(List<UpgradeTracker.Row> upgrades, List<String> traps) {
		DrawPosition pos = getPos();
		int color = textColor.get().toInt();
		boolean shade = shadow.get();
		int x = pos.x() + PAD;
		int y = pos.y() + PAD;

		// First pass: the widest left text and the widest cost, so the costs line up on the right.
		int leftWidest = mc.textRenderer.getWidth("Upgrades");
		int rightWidest = 0;
		String[] costs = new String[upgrades.size()];
		for (int i = 0; i < upgrades.size(); i++) {
			UpgradeTracker.Row row = upgrades.get(i);
			leftWidest = Math.max(leftWidest, mc.textRenderer.getWidth(row.name));
			if (showCost.get() && row.cost >= 0) {
				costs[i] = row.cost + " ↑";
				rightWidest = Math.max(rightWidest, mc.textRenderer.getWidth(costs[i]));
			}
		}
		for (String trap : traps) {
			leftWidest = Math.max(leftWidest, mc.textRenderer.getWidth(trap));
		}
		int width = PAD + leftWidest + (rightWidest > 0 ? 8 + rightWidest : 0) + PAD;

		if (!upgrades.isEmpty()) {
			mc.textRenderer.draw("§e§lUpgrades", x, y, color, shade);
			y += LINE;
			for (int i = 0; i < upgrades.size(); i++) {
				mc.textRenderer.draw(upgrades.get(i).name, x, y, color, shade);
				if (costs[i] != null) {
					int w = mc.textRenderer.getWidth(costs[i]);
					mc.textRenderer.draw("§b" + costs[i], pos.x() + width - PAD - w, y, color, shade);
				}
				y += LINE;
			}
		}
		if (!traps.isEmpty()) {
			if (!upgrades.isEmpty()) {
				y += SECTION_GAP;
			}
			mc.textRenderer.draw("§e§lTraps", x, y, color, shade);
			y += LINE;
			for (String trap : traps) {
				mc.textRenderer.draw(trap, x, y, color, shade);
				y += LINE;
			}
		}
		int height = Math.max(y - pos.y() + PAD - 2, 12);
		if (upgrades.isEmpty() && traps.isEmpty()) {
			width = 0;
		}
		if (width > 0 && (width != getWidth() || height != getHeight())) {
			setWidth(width);
			setHeight(height);
			onBoundsUpdate();
		}
	}

	@Override
	public boolean movable() {
		return true;
	}

	@Override
	public List<Option<?>> getConfigurationOptions() {
		List<Option<?>> options = super.getConfigurationOptions();
		options.add(showCost);
		options.add(mode);
		options.add(onlyInBedWars);
		return options;
	}

	/** Left edge, upper middle: clear of the FPS and toggle sprint boxes that sit in the corner. */
	@Override
	public double getDefaultX() {
		return 0.01;
	}

	@Override
	public double getDefaultY() {
		return 0.32;
	}

	@Override
	public AxoIdentifier getId() {
		return ID;
	}
}
