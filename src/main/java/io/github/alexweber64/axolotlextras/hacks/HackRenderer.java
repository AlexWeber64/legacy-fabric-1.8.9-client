package io.github.alexweber64.axolotlextras.hacks;

import io.github.alexweber64.axolotlextras.ExtrasLog;
import java.nio.FloatBuffer;
import java.nio.IntBuffer;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import io.github.alexweber64.axolotlextras.ExtrasModule;
import io.github.alexweber64.axolotlextras.bedwars.ArchStats;
import io.github.alexweber64.axolotlextras.bedwars.ResourceMath;
import io.github.alexweber64.axolotlextras.ui.RoundedRect;
import io.github.axolotlclient.AxolotlClient;
import io.github.axolotlclient.AxolotlClientConfig.impl.options.IntegerOption;
import io.github.axolotlclient.modules.hud.util.ItemUtil;
import net.minecraft.block.Blocks;
import net.minecraft.client.Minecraft;
import net.minecraft.client.render.Window;
import net.minecraft.client.render.platform.GlStateManager;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.enchantment.Enchantment;
import net.minecraft.enchantment.EnchantmentHelper;
import net.minecraft.entity.Entity;
import net.minecraft.entity.ItemEntity;
import net.minecraft.entity.living.ArmorStandEntity;
import net.minecraft.entity.living.LivingEntity;
import net.minecraft.entity.living.effect.StatusEffect;
import net.minecraft.entity.living.effect.StatusEffectInstance;
import net.minecraft.entity.living.player.PlayerEntity;
import net.minecraft.entity.particle.ParticleType;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.item.PotionItem;
import net.minecraft.scoreboard.Scoreboard;
import net.minecraft.scoreboard.ScoreboardObjective;
import net.minecraft.scoreboard.ScoreboardScore;
import net.minecraft.scoreboard.team.AbstractTeam;
import net.minecraft.scoreboard.team.Team;
import net.minecraft.text.LiteralText;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.GL11;

/**
 * Draws the hacks: player boxes, tracers and waypoint beams in the world (through walls), and the labels (generators,
 * beds, waypoints, enemy armor) on the HUD. Labels are placed by projecting their world position with the camera matrices
 * saved during the world pass, so they keep the same size at any distance and show through walls. Drawing only, nothing
 * is sent.
 */
public final class HackRenderer {

	private static final int LABEL_BACKGROUND = 0xA0101318;
	private static final int ICON = 18;
	private static final int UNKNOWN_TEAM_RGB = 0xAA00AA;

	private static final FloatBuffer MATRIX = BufferUtils.createFloatBuffer(16);
	private static final IntBuffer VIEWPORT = BufferUtils.createIntBuffer(16);
	private static final float[] modelView = new float[16];
	private static final float[] projection = new float[16];
	private static final int[] viewport = new int[4];
	private static boolean captured;
	private static double camX, camY, camZ;
	private static float lastTickDelta;

	private static final ResourceClusters CLUSTERS = new ResourceClusters();
	private static final BedScanner SCANNER = new BedScanner();
	private static final BedTracker BEDS = new BedTracker();
	private static final Projectiles PROJECTILES = new Projectiles();
	private static final RushAlert RUSH = new RushAlert();
	private static final Draw3D DRAW = new Draw3D();
	private static final FreezeWatch WATCH = new FreezeWatch();
	private static final InvisTracker INVIS = new InvisTracker();
	private static final HiddenTrail TRAIL = new HiddenTrail();
	private static final Logger LOG = LogManager.getLogger("axolotl-extras");
	/** How many hidden-trail crumbs are still written to the log in this world (to learn what a server sends). */
	private static int trailLogLeft;
	private static final int TRAIL_LOG_LIMIT = 40;
	/** The colour of crumbs nobody is known for, and of hurt crumbs. */
	private static final int TRAIL_RGB = 0xD8C8FF, TRAIL_HURT_RGB = 0xFF5050;
	/** How far the look line of an invisibility mark reaches, in blocks. */
	private static final double LOOK_LINE = 3;
	/** {x, z} where you stood shortly after the game started (for finding your own bed), or null. */
	private static double[] spawn;
	private static int spawnCountdown = -1;
	/** The tick the start spot was taken, or -1. */
	private static int spawnTick = -1;
	/** Your team (from the sidebar, or your name colour once the game runs), or {@link TeamGuess#UNKNOWN}. */
	private static int ownTeam = TeamGuess.UNKNOWN;
	/** True once names carry team colours: the sidebar shows your team, or the game start was seen. */
	private static boolean gameRunning;
	/**
	 * Whether a version 2 UUID marks an NPC (Hypixel). Off on Arch MC, which hands real players UUIDs of its own; NPCs
	 * there are still left out by the tab list check.
	 */
	private static boolean npcByUuid = true;
	/**
	 * True once your own name had a Bed Wars team prefix ("§9§lB You") in this world. Then every player in the game has
	 * one, and a player without it is a spectator, an eliminated player or a player waiting to respawn (Hypixel turns
	 * their name gray for that, and they reappear next to your bed still gray for a moment). It stays true while you are
	 * dead yourself; a new world clears it.
	 */
	private static boolean prefixesInUse;
	/** For debugging: players already logged as left out in this world (name and reason), so each is logged once. */
	private static final Set<String> LEFT_OUT_LOGGED = new HashSet<>();
	private static final int LEFT_OUT_LOG_LIMIT = 60;
	/** Your team from your own prefix, kept while your name is gray (dead or respawning), or {@link TeamGuess#UNKNOWN}. */
	private static int prefixTeam = TeamGuess.UNKNOWN;
	/** No rush alerts this long after the start spot is taken: everyone still stands on their own island. */
	private static final int RUSH_QUIET_TICKS = 200;
	private static final ItemStack[] RESOURCE_ICONS = new ItemStack[ResourceMath.COUNT];
	private static List<HudLabel> generatorLabels = Collections.emptyList();
	private static List<HudLabel> waypointLabels = Collections.emptyList();
	private static final BowWarning BOW = new BowWarning();
	private static int ticks;
	/** Where your own bed was last seen in this game ({headX, y, headZ}), or null. */
	private static int[] ownBedSpot;
	/** Your own bed was broken in this game: the radar can go back to you (Back to You When Bed Breaks). */
	private static boolean ownBedBroken;

	private HackRenderer() {
	}

	/** Forgets everything (a new world was loaded). */
	public static void reset() {
		SCANNER.reset();
		BEDS.reset();
		PROJECTILES.reset();
		RUSH.reset();
		WATCH.reset();
		INVIS.reset();
		TRAIL.reset();
		trailLogLeft = TRAIL_LOG_LIMIT;
		spawn = null;
		spawnCountdown = -1;
		spawnTick = -1;
		ownBedSpot = null;
		ownBedBroken = false;
		ownTeam = TeamGuess.UNKNOWN;
		gameRunning = false;
		prefixesInUse = false;
		prefixTeam = TeamGuess.UNKNOWN;
		LEFT_OUT_LOGGED.clear();
		generatorLabels = Collections.emptyList();
		waypointLabels = Collections.emptyList();
		BOW.reset();
		captured = false;
	}

	/** A Bed Wars game started: two seconds from now you stand on your own island, which tells which bed is yours. */
	public static void onGameStart() {
		onGameStart(40);
	}

	/** @param ticksToIsland how long after the start line you stand on your own island */
	public static void onGameStart(int ticksToIsland) {
		ownBedSpot = null;
		ownBedBroken = false;
		spawn = null;
		spawnTick = -1;
		spawnCountdown = ticksToIsland;
	}

	// ------------------------------------------------------------------------------------------------------------ tick

	public static void tick(Minecraft client) {
		WATCH.tick();
		ClientWorld world = client.world;
		if (world == null || client.player == null) {
			reset();
			return;
		}
		ticks++;
		npcByUuid = !ArchStats.onArch();
		if (spawnCountdown >= 0 && spawnCountdown-- == 0) {
			spawn = new double[] {client.player.x, client.player.z};
			spawnTick = ticks;
		}
		long t = WATCH.start();
		if (ticks % 10 == 0) {
			findOwnTeam(client, world);
			WATCH.end("own team (sidebar)", t);
		}
		t = WATCH.start();
		PROJECTILES.tick(client, world);
		WATCH.end("fireball and pearl paths", t);
		if (ExtrasModule.BOW_WARNING.get()) {
			t = WATCH.start();
			List<PlayerEntity> watched = new ArrayList<>();
			for (PlayerEntity player : realPlayers(client)) {
				if (ExtrasModule.BOW_TEAMMATES.get() || !isTeammate(client, player)) {
					watched.add(player);
				}
			}
			BOW.tick(client, world, watched, bowMarkRaise());
			WATCH.end("bow warning", t);
		} else if (!BOW.labels().isEmpty()) {
			BOW.reset();
		}
		t = WATCH.start();
		generatorLabels = ExtrasModule.GENERATOR_COUNTS.get() ? findGenerators(world) : Collections.<HudLabel>emptyList();
		WATCH.end("generator counts", t);
		if (ExtrasModule.INVIS_ALERT.get() && gameRunning) {
			t = WATCH.start();
			trackInvisible(client);
			WATCH.end("invisibility alert", t);
		} else if (!INVIS.marks().isEmpty()) {
			INVIS.reset();
		}
		if (ExtrasModule.HIDDEN_TRAIL.get()) {
			TRAIL.expire(ticks, trailTicks());
			if (ExtrasModule.TRAIL_STYLE.get().endsWith(".particles") && ticks % 4 == 0) {
				trailParticles(world);
			}
		} else if (!TRAIL.crumbs().isEmpty()) {
			TRAIL.reset();
		}
		boolean beds = ExtrasModule.BED_DEFENSE.get() || ExtrasModule.OBSIDIAN_ALERT.get() || ExtrasModule.RUSH_ALERT.get()
			|| radarOnBed();
		if (beds) {
			t = WATCH.start();
			SCANNER.tick(world, client.player.x, client.player.z);
			WATCH.end("bed scan", t);
			if (ticks % 10 == 0) {
				t = WATCH.start();
				BEDS.ownBed(ownTeam, spawn, client.player.x, client.player.z);
				BEDS.update(client, world, SCANNER.beds(), ticks, ownTeam, gameRunning);
				watchOwnBed(client, world);
				waypointLabels = ExtrasModule.OBSIDIAN_ALERT.get() && ExtrasModule.OBSIDIAN_WAYPOINTS.get()
					? waypointLabels(client) : Collections.<HudLabel>emptyList();
				WATCH.end("bed defense, teams and obsidian", t);
			}
			if (ExtrasModule.RUSH_ALERT.get() && gameRunning) {
				// Every enemy counts here, also invisible and far ones (the ESP filters do not apply), and teammates too
				// with Rush: Include Teammates.
				boolean includeTeammates = ExtrasModule.RUSH_TEAMMATES.get();
				List<PlayerEntity> watched = new ArrayList<>();
				Set<UUID> teammates = new HashSet<>();
				for (PlayerEntity player : realPlayers(client)) {
					boolean teammate = isTeammate(client, player);
					if (teammate && includeTeammates) {
						teammates.add(player.getUuid());
					}
					if (includeTeammates || !teammate) {
						watched.add(player);
					}
				}
				boolean quiet = spawnTick >= 0 && ticks - spawnTick < RUSH_QUIET_TICKS;
				t = WATCH.start();
				RUSH.tick(client, BEDS.ownBed(ownTeam, spawn, client.player.x, client.player.z), watched, teammates,
					rushDistance(), ticks, quiet);
				WATCH.end("rush alert", t);
			}
		} else if (!BEDS.labels().isEmpty() || !waypointLabels.isEmpty()) {
			SCANNER.reset();
			BEDS.reset();
			waypointLabels = Collections.emptyList();
		}
	}

	/**
	 * Your team. First the team prefix on your own name ("§9§lB You"), which only exists in a running game, and kept while
	 * you are dead (your name is gray then); then the Bed Wars sidebar ("R Red: YOU"); then your name colour, but only
	 * after the game start: in the waiting lobby names are in rank colours (VIP is green), which used to make you "Green".
	 */
	private static void findOwnTeam(Minecraft client, ClientWorld world) {
		String ownName = client.player.getDisplayName().getFormattedString();
		int team = TeamGuess.fromTeamPrefix(ownName);
		if (team != TeamGuess.UNKNOWN) {
			prefixesInUse = true;
			prefixTeam = team;
		} else if (prefixesInUse) {
			team = prefixTeam;
		}
		if (team == TeamGuess.UNKNOWN) {
			team = sidebarTeam(world);
		}
		if (team == TeamGuess.UNKNOWN && spawn != null) {
			team = TeamGuess.fromFormattedName(ownName);
		}
		ownTeam = team;
		gameRunning = team != TeamGuess.UNKNOWN || spawn != null;
	}

	/** The team on the sidebar line that has "YOU" on it, or {@link TeamGuess#UNKNOWN}. */
	private static int sidebarTeam(ClientWorld world) {
		Scoreboard scoreboard = world.getScoreboard();
		ScoreboardObjective sidebar = scoreboard.getDisplayObjective(1);
		if (sidebar == null) {
			return TeamGuess.UNKNOWN;
		}
		for (ScoreboardScore score : scoreboard.getScores(sidebar)) {
			String name = score.getOwner();
			int team = TeamGuess.fromSidebarLine(Team.getMemberDisplayName(scoreboard.getTeamOfMember(name), name));
			if (team != TeamGuess.UNKNOWN) {
				return team;
			}
		}
		return TeamGuess.UNKNOWN;
	}

	/**
	 * Watches every enemy for going invisible (flagged on your side, or gone from your side right after holding the potion);
	 * a new mark gets a chat line (only shown here, nothing is sent).
	 */
	private static void trackInvisible(Minecraft client) {
		Set<String> seen = new HashSet<>();
		boolean needPotion = ExtrasModule.INVIS_NEED_POTION.get();
		InvisTracker.Sighting s = new InvisTracker.Sighting();
		// Dying players are included (as not alive), so a death is not taken for vanishing.
		for (PlayerEntity player : realPlayers(client, true)) {
			// Spectators (dead players waiting to respawn) are invisible without a potion.
			if (isTeammate(client, player) || player.isSpectator()) {
				continue;
			}
			s.id = player.getUuid().toString();
			s.entityId = player.getNetworkId();
			s.name = player.getDisplayName().getFormattedString();
			s.team = TeamGuess.ofPlayer(s.name, prefixesInUse);
			s.invisible = player.isInvisible();
			s.holdingPotion = holdsInvisPotion(player);
			s.alive = player.isAlive() && player.getHealth() > 0;
			s.x = player.x;
			s.y = player.y;
			s.z = player.z;
			s.yaw = player.headYaw;
			s.pitch = player.pitch;
			s.distance = Math.sqrt(player.squaredDistanceTo(client.player));
			seen.add(s.id);
			announce(client, INVIS.see(s, needPotion, ticks));
		}
		for (InvisTracker.Mark mark : INVIS.endTick(seen, ticks)) {
			announce(client, mark);
		}
	}

	private static void announce(Minecraft client, InvisTracker.Mark mark) {
		if (mark == null) {
			return;
		}
		LOG.info("[axolotl-extras] Invisibility Alert: {} ({})", mark.name.replaceAll("\u00a7.", ""),
			mark.vanished ? "gone from your side after holding the potion" : "still sent, flagged invisible");
		client.gui.getChat().addMessage(new LiteralText("\u00a7bInvis \u00a7f" + mark.name
			+ " \u00a77went invisible " + markDistance(client, mark.x, mark.z)));
		if (ExtrasModule.INVIS_SOUND.get()) {
			client.player.playSound("note.pling", 1f, 0.8f);
		}
	}

	// ----------------------------------------------------------------------------------------------- hidden trail

	/** The Trail Time option in ticks. */
	private static int trailTicks() {
		return (int) (HackMath.optionNumber(ExtrasModule.TRAIL_TIME.get(), 10) * 20);
	}

	/** True when the hidden trail should take server events now. */
	private static boolean trailActive(Minecraft client) {
		return ExtrasModule.HIDDEN_TRAIL.get() && gameRunning && client.world != null && client.player != null;
	}

	/** A sound the server played: a crumb when it tells where a player stands and nobody loaded is there. */
	public static void onServerSound(String sound, double x, double y, double z) {
		Minecraft client = Minecraft.getInstance();
		HiddenTrail.Kind kind = HiddenTrail.soundKind(sound);
		if (kind == null || !trailActive(client) || explained(client, x, y, z)) {
			return;
		}
		addCrumb(client, x, y, z, kind, null, sound);
	}

	/** A particle the server sent: footstep particles count like footstep sounds. */
	public static void onServerParticle(ParticleType type, double x, double y, double z) {
		Minecraft client = Minecraft.getInstance();
		if (type != ParticleType.FOOTSTEP || !trailActive(client) || explained(client, x, y, z)) {
			return;
		}
		addCrumb(client, x, y, z, HiddenTrail.Kind.STEP, null, "footstep particle");
	}

	/** A block being broken: a crumb when the one breaking it is not loaded on your side. */
	public static void onBlockBreaking(int entityId, BlockPos pos, int progress) {
		Minecraft client = Minecraft.getInstance();
		if (progress < 0 || progress > 9 || !trailActive(client) || entityId == client.player.getNetworkId()
			|| client.world.getEntity(entityId) != null) {
			return;
		}
		addCrumb(client, pos.getX(), pos.getY(), pos.getZ(), HiddenTrail.Kind.BREAK, INVIS.byEntityId(entityId),
			"block breaking by entity " + entityId);
	}

	/**
	 * True when a loaded player or mob (not an armor stand: generators carry those) stands at the spot, so the sound is
	 * theirs. You count, too. Invisible ones do not: their steps go on the trail as well.
	 */
	private static boolean explained(Minecraft client, double x, double y, double z) {
		for (Entity entity : client.world.getEntities()) {
			if (!(entity instanceof LivingEntity) || entity instanceof ArmorStandEntity
				|| (entity != Minecraft.getInstance().player && entity.isInvisible())) {
				continue;
			}
			double dx = entity.x - x, dz = entity.z - z, dy = y - entity.y;
			if (dx * dx + dz * dz <= 4 && dy >= -1.5 && dy <= 2.5) {
				return true;
			}
		}
		return false;
	}

	/**
	 * Adds a crumb. Who it is: the given mark, or else the only invisibility mark there is (with two or more there is no
	 * telling), or nobody.
	 */
	private static void addCrumb(Minecraft client, double x, double y, double z, HiddenTrail.Kind kind,
		InvisTracker.Mark who, String what) {
		if (who == null && INVIS.marks().size() == 1) {
			who = INVIS.marks().get(0);
		}
		boolean fresh = TRAIL.quietBefore(ticks);
		HiddenTrail.Crumb crumb = TRAIL.add(x, y, z, kind, ticks, who == null ? TeamGuess.UNKNOWN : who.team,
			who == null ? null : who.name);
		if (crumb == null) {
			return;
		}
		if (trailLogLeft > 0) {
			trailLogLeft--;
			LOG.info("[axolotl-extras] Hidden trail: {} at {} {} {} ({} more logged in this world)", what,
				Math.round(x * 10) / 10.0, Math.round(y * 10) / 10.0, Math.round(z * 10) / 10.0, trailLogLeft);
		}
		if (fresh && ExtrasModule.TRAIL_CHAT.get()) {
			client.gui.getChat().addMessage(new LiteralText("\u00a7dHidden \u00a7f"
				+ (crumb.name == null ? "player" : crumb.name) + " \u00a77" + verb(kind) + " "
				+ markDistance(client, crumb.x, crumb.z)));
		}
	}

	private static String verb(HiddenTrail.Kind kind) {
		switch (kind) {
			case HURT:
				return "got hit";
			case BREAK:
				return "breaking a block";
			default:
				return "heard";
		}
	}

	private static int crumbColor(HiddenTrail.Crumb crumb) {
		if (crumb.kind == HiddenTrail.Kind.HURT) {
			return TRAIL_HURT_RGB;
		}
		return crumb.team == TeamGuess.UNKNOWN ? TRAIL_RGB : HackMath.teamColor("\u00a7" + TeamGuess.CODES[crumb.team]);
	}

	/** Markers: a small cube per crumb, lines along each walk, an outline round blocks being broken. */
	private static void drawTrail(Draw3D draw) {
		List<HiddenTrail.Crumb> crumbs = TRAIL.crumbs();
		int lifetime = trailTicks();
		for (int i = 0; i < crumbs.size(); i++) {
			HiddenTrail.Crumb c = crumbs.get(i);
			double fade = c.fade(ticks, lifetime);
			int rgb = crumbColor(c);
			double x = c.x - camX, y = c.y - camY, z = c.z - camZ;
			if (c.kind == HiddenTrail.Kind.BREAK) {
				draw.boxOutline(x - 0.51, y - 0.51, z - 0.51, x + 0.51, y + 0.51, z + 0.51, alpha(0xC0, fade) | rgb);
				continue;
			}
			double h = c.kind == HiddenTrail.Kind.STEP ? 0.12 : 0.18;
			draw.filledBox(x - h, y - h, z - h, x + h, y + h, z + h, alpha(0x90, fade) | rgb);
			draw.boxOutline(x - h, y - h, z - h, x + h, y + h, z + h, alpha(0xD0, fade) | rgb);
			for (int j = i + 1; j < crumbs.size(); j++) {
				HiddenTrail.Crumb next = crumbs.get(j);
				if (HiddenTrail.linked(c, next)) {
					draw.line(x, y, z, alpha(0xB0, fade) | rgb, next.x - camX, next.y - camY, next.z - camZ,
						alpha(0xB0, next.fade(ticks, lifetime)) | crumbColor(next));
					break;
				}
			}
		}
	}

	/** Particles: coloured dust at every crumb (in the world, so walls hide it). Drawing only. */
	private static void trailParticles(ClientWorld world) {
		for (HiddenTrail.Crumb c : TRAIL.crumbs()) {
			int rgb = crumbColor(c);
			// Redstone dust takes its colour from the speed arguments; a red of exactly 0 would turn it red.
			double r = Math.max(0.01, ((rgb >> 16) & 0xFF) / 255.0), g = ((rgb >> 8) & 0xFF) / 255.0, b = (rgb & 0xFF) / 255.0;
			double y = c.kind == HiddenTrail.Kind.BREAK ? c.y + 0.6 : c.y;
			world.addParticle(ParticleType.REDSTONE, c.x, y, c.z, r, g, b);
		}
	}

	/** "Hidden 3s 14m NE" (or the name, when known) over the newest crumb of each walk. */
	private static List<HudLabel> trailLabels(Minecraft client) {
		List<HudLabel> labels = new ArrayList<>();
		for (HiddenTrail.Crumb c : TRAIL.heads()) {
			HudLabel label = new HudLabel(c.x, c.y + 1.0, c.z);
			label.text = (c.name == null ? "\u00a7dHidden" : c.name) + " \u00a7f" + Math.max(0, (ticks - c.tick) / 20)
				+ "s \u00a77" + markDistance(client, c.x, c.z);
			labels.add(label);
		}
		return labels;
	}

	/** The player holds a potion with the invisibility effect (the held item is sent to everyone who can see them). */
	private static boolean holdsInvisPotion(PlayerEntity player) {
		ItemStack held = player.getDisplayItemInHand();
		if (held == null || !(held.getItem() instanceof PotionItem)) {
			return false;
		}
		List<StatusEffectInstance> effects = ((PotionItem) held.getItem()).getPotionEffects(held);
		if (effects != null) {
			for (StatusEffectInstance effect : effects) {
				if (effect.getId() == StatusEffect.INVISIBILITY.id) {
					return true;
				}
			}
		}
		return false;
	}

	/** "23m NE" from you to a spot. */
	private static String markDistance(Minecraft client, double x, double z) {
		double dx = x - client.player.x, dz = z - client.player.z;
		return Math.round(Math.sqrt(dx * dx + dz * dz)) + "m " + HackMath.compass(dx, dz);
	}

	/** The RGB of a mark: its team colour, or the unknown-team purple. */
	private static int markColor(InvisTracker.Mark mark) {
		return mark.team == TeamGuess.UNKNOWN ? UNKNOWN_TEAM_RGB : HackMath.teamColor("\u00a7" + TeamGuess.CODES[mark.team]);
	}

	/** A box where each mark's player went invisible, a line the way they looked, and the waypoint beam. */
	private static void drawInvisMarks(Draw3D draw) {
		for (InvisTracker.Mark mark : INVIS.marks()) {
			double fade = mark.fade(ticks);
			if (fade <= 0) {
				continue;
			}
			int rgb = markColor(mark);
			double x = mark.x - camX, y = mark.y - camY, z = mark.z - camZ;
			draw.filledBox(x - 0.3, y, z - 0.3, x + 0.3, y + 1.8, z + 0.3, alpha(0x50, fade) | rgb);
			draw.boxOutline(x - 0.3, y, z - 0.3, x + 0.3, y + 1.8, z + 0.3, alpha(0x90, fade) | rgb);
			double[] look = InvisTracker.look(mark.yaw, mark.pitch);
			double eye = y + 1.62;
			draw.line(x, eye, z, alpha(0xE0, fade) | rgb, x + look[0] * LOOK_LINE, eye + look[1] * LOOK_LINE,
				z + look[2] * LOOK_LINE, alpha(0x40, fade) | rgb);
			if (ExtrasModule.INVIS_WAYPOINTS.get()) {
				draw.line(x, y + 1.8, z, alpha(0xE6, fade) | rgb, x, y + 60, z, alpha(0x3C, fade) | rgb);
			}
		}
	}

	/** An alpha value scaled by {@code fade}, shifted into place for an ARGB colour. */
	private static int alpha(int alpha, double fade) {
		return ((int) Math.round(alpha * fade) & 0xFF) << 24;
	}

	/** "Name invis 12s 23m NE" over each invisibility mark. */
	private static List<HudLabel> invisLabels(Minecraft client) {
		List<HudLabel> labels = new ArrayList<>();
		for (InvisTracker.Mark mark : INVIS.marks()) {
			HudLabel label = new HudLabel(mark.x, mark.y + 2.3, mark.z);
			label.text = mark.name + " \u00a7binvis \u00a7f" + mark.secondsAgo(ticks) + "s \u00a77" + markDistance(client, mark.x, mark.z);
			labels.add(label);
		}
		return labels;
	}

	private static List<HudLabel> findGenerators(ClientWorld world) {
		if (RESOURCE_ICONS[0] == null) {
			RESOURCE_ICONS[ResourceMath.IRON] = new ItemStack(Items.IRON_INGOT);
			RESOURCE_ICONS[ResourceMath.GOLD] = new ItemStack(Items.GOLD_INGOT);
			RESOURCE_ICONS[ResourceMath.DIAMOND] = new ItemStack(Items.DIAMOND);
			RESOURCE_ICONS[ResourceMath.EMERALD] = new ItemStack(Items.EMERALD);
		}
		CLUSTERS.clear();
		for (Entity entity : world.getEntities()) {
			if (!(entity instanceof ItemEntity) || entity.removed) {
				continue;
			}
			// Not getItemStack(): it writes "Item entity has no item?!" to the log while the item has not arrived yet.
			ItemStack stack = entity.getSyncedData().getItem(10);
			if (stack != null) {
				CLUSTERS.add(entity.x, entity.y, entity.z, resourceIndex(stack.getItem()), stack.size);
			}
		}
		List<HudLabel> labels = new ArrayList<>();
		for (ResourceClusters.Cluster cluster : CLUSTERS.clusters()) {
			HudLabel label = new HudLabel(cluster.centerX(), cluster.topY() + 0.9, cluster.centerZ());
			for (int r = 0; r < ResourceMath.COUNT; r++) {
				if (cluster.counts[r] > 0) {
					label.icon(RESOURCE_ICONS[r], String.valueOf(cluster.counts[r]));
				}
			}
			labels.add(label);
		}
		return labels;
	}

	/** The resource, or -1 when it is not one or its switch is off. */
	private static int resourceIndex(Item item) {
		if (item == Items.IRON_INGOT && ExtrasModule.GEN_IRON.get()) {
			return ResourceMath.IRON;
		} else if (item == Items.GOLD_INGOT && ExtrasModule.GEN_GOLD.get()) {
			return ResourceMath.GOLD;
		} else if (item == Items.DIAMOND && ExtrasModule.GEN_DIAMOND.get()) {
			return ResourceMath.DIAMOND;
		} else if (item == Items.EMERALD && ExtrasModule.GEN_EMERALD.get()) {
			return ResourceMath.EMERALD;
		}
		return -1;
	}

	/**
	 * True when the radar is on and centred on your bed (then the bed scan runs for it, too): Radar Centre is Your Bed,
	 * unless the bed was broken in this game and Back to You When Bed Breaks is on.
	 */
	private static boolean radarOnBed() {
		return ExtrasModule.RADAR.get() && RadarMath.centreOnBed(ExtrasModule.RADAR_CENTER.get().endsWith(".bed"),
			ExtrasModule.RADAR_BED_FALLBACK.get(), ownBedBroken);
	}

	/**
	 * Remembers where your bed is, and notices when it is broken: its chunk is loaded and the bed block is gone. A bed in
	 * a chunk that is not loaded counts as still there.
	 */
	private static void watchOwnBed(Minecraft client, ClientWorld world) {
		BedTracker.Info own = BEDS.ownBed(ownTeam, spawn, client.player.x, client.player.z);
		if (own != null) {
			ownBedSpot = new int[] {own.bed.headX, own.bed.y, own.bed.headZ};
		} else if (ownBedSpot != null && !ownBedBroken && gameRunning
			&& !world.getChunkAt(ownBedSpot[0] >> 4, ownBedSpot[2] >> 4).isEmpty()
			&& world.getBlockState(new BlockPos(ownBedSpot[0], ownBedSpot[1], ownBedSpot[2])).getBlock() != Blocks.BED) {
			ownBedBroken = true;
		}
	}

	/** Your bed for the radar: where it is and whether it is within your render distance. */
	private static Radar.Bed radarBed(Minecraft client) {
		BedTracker.Info info = BEDS.ownBed(ownTeam, spawn, client.player.x, client.player.z);
		if (info == null) {
			return new Radar.Bed(0, 0, 0, RadarMath.BedState.NO_BED);
		}
		double x = info.centerX(), z = info.centerZ();
		boolean loaded = !client.world.getChunkAt(info.bed.headX >> 4, info.bed.headZ >> 4).isEmpty();
		double distance = Math.hypot(x - client.player.x, z - client.player.z);
		return new Radar.Bed(x, info.bed.y + 0.5, z,
			RadarMath.bedState(true, loaded, distance, client.options.viewDistance));
	}

	/** The Rush Distance option ("axolotlextras.rush.25" and so on) in blocks. */
	private static double rushDistance() {
		return HackMath.optionNumber(ExtrasModule.RUSH_DISTANCE.get(), 25);
	}

	/** "Red obby 8/8 64m NE" over every bed with obsidian, above its Bed Defense label. */
	private static List<HudLabel> waypointLabels(Minecraft client) {
		List<HudLabel> labels = new ArrayList<>();
		for (BedTracker.Info info : BEDS.waypoints()) {
			HudLabel label = new HudLabel(info.centerX(), info.bed.y + 1.3, info.centerZ());
			BedDefense.Cover cover = info.obsidian;
			label.text = TeamGuess.colored(info.team) + " §5obby " + (cover.complete() ? "§a" : "§e")
				+ cover.covered + "/" + cover.spots + " §7" + BedTracker.distance(client, info);
			label.raise = ExtrasModule.BED_DEFENSE.get() ? 10 * size(ExtrasModule.SIZE_BEDS) + 6 * size(ExtrasModule.SIZE_WAYPOINTS) + 8 : 0;
			labels.add(label);
		}
		return labels;
	}

	// ----------------------------------------------------------------------------------------------------- world pass

	/** Called at the end of the world pass, just before the hand is drawn. */
	public static void onWorldRender(float tickDelta) {
		Minecraft client = Minecraft.getInstance();
		Entity camera = client.getCamera();
		if (camera == null || client.world == null) {
			return;
		}
		lastTickDelta = tickDelta;
		camX = camera.prevX + (camera.x - camera.prevX) * tickDelta;
		camY = camera.prevY + (camera.y - camera.prevY) * tickDelta;
		camZ = camera.prevZ + (camera.z - camera.prevZ) * tickDelta;
		readMatrix(GL11.GL_MODELVIEW_MATRIX, modelView);
		readMatrix(GL11.GL_PROJECTION_MATRIX, projection);
		VIEWPORT.clear();
		GL11.glGetInteger(GL11.GL_VIEWPORT, VIEWPORT);
		for (int i = 0; i < 4; i++) {
			viewport[i] = VIEWPORT.get(i);
		}
		captured = true;

		long t = WATCH.start();
		if (ExtrasModule.PLAYER_ESP.get() || ExtrasModule.ESP_TRACERS.get()) {
			addPlayers(client, camera, tickDelta, DRAW);
		}
		if (ExtrasModule.OBSIDIAN_ALERT.get() && ExtrasModule.OBSIDIAN_WAYPOINTS.get()) {
			for (BedTracker.Info info : BEDS.waypoints()) {
				// A tall beam over the bed, in the team colour, so its island can be found from afar.
				int rgb = info.team == TeamGuess.UNKNOWN ? UNKNOWN_TEAM_RGB : HackMath.teamColor("\u00a7" + TeamGuess.CODES[info.team]);
				double x = info.centerX() - camX, z = info.centerZ() - camZ, y = info.bed.y - camY;
				DRAW.line(x, y, z, 0xE6000000 | rgb, x, y + 60, z, 0x3C000000 | rgb);
			}
		}
		if (ExtrasModule.INVIS_ALERT.get()) {
			drawInvisMarks(DRAW);
		}
		if (ExtrasModule.HIDDEN_TRAIL.get() && ExtrasModule.TRAIL_STYLE.get().endsWith(".markers")) {
			drawTrail(DRAW);
		}
		PROJECTILES.render(client, tickDelta, DRAW, camX, camY, camZ);
		DRAW.flush();
		WATCH.end("ESP, beams and trajectories (drawing)", t);
	}

	private static void readMatrix(int which, float[] into) {
		MATRIX.clear();
		GL11.glGetFloat(which, MATRIX);
		for (int i = 0; i < 16; i++) {
			into[i] = MATRIX.get(i);
		}
	}

	/**
	 * Other real players. Left out: NPCs (Hypixel's shopkeepers and upgrade villagers are fake players with version 2
	 * UUIDs, a hidden name tag or "[NPC]" in the name), and players not in the tab list (hidden check bots).
	 */
	private static List<PlayerEntity> realPlayers(Minecraft client) {
		return realPlayers(client, false);
	}

	/** @param dying also players that are dying (their body stays a moment) */
	private static List<PlayerEntity> realPlayers(Minecraft client, boolean dying) {
		List<PlayerEntity> out = new ArrayList<>();
		Entity camera = client.getCamera();
		for (PlayerEntity player : client.world.players) {
			if (player == client.player || player == camera || player.removed || (!dying && !player.isAlive())) {
				continue;
			}
			if (isNpc(player)) {
				continue;
			}
			if (client.getNetworkHandler() != null && client.getNetworkHandler().getOnlinePlayer(player.getUuid()) == null) {
				logLeftOut(player, "not in the tab list");
				continue;
			}
			// A hidden name tag marks an NPC, but not on an invisible player: servers hide invisible players' name tags with
			// a team, too, and they are the ones that matter most. Real NPCs are still caught by the UUID, tab list and
			// "[NPC]" checks.
			AbstractTeam team = player.getScoreboardTeam();
			if (team != null && team.getNameTagVisibility() == AbstractTeam.Visibility.NEVER && !player.isInvisible()) {
				logLeftOut(player, "hidden name tag");
				continue;
			}
			String name = player.getDisplayName().getFormattedString();
			if (name.contains("[NPC]")) {
				continue;
			}
			// A spectator (or an eliminated player) flies around invisible with a plain gray name and no team prefix; it
			// is not in the game, so no hack counts it (it used to set off the Rush Alert as a "Gray" enemy).
			if (prefixesInUse && TeamGuess.fromTeamPrefix(name) == TeamGuess.UNKNOWN) {
				logLeftOut(player, "no team prefix");
				continue;
			}
			out.add(player);
		}
		return out;
	}

	/**
	 * For debugging (white team players were never shown, 2026-11-16): logs a real player the hacks leave out, once per
	 * name and reason in each world, with the name's colour codes written as {@code &} so they can be read in latest.log.
	 */
	private static void logLeftOut(PlayerEntity player, String reason) {
		if (!gameRunning || LEFT_OUT_LOGGED.size() >= LEFT_OUT_LOG_LIMIT) {
			return;
		}
		String name = player.getDisplayName().getFormattedString();
		if (LEFT_OUT_LOGGED.add(name + "|" + reason)) {
			ExtrasLog.LOGGER.info("[Extras] Hacks: left out " + name.replace('§', '&') + " (" + reason + ")");
		}
	}

	/** A teammate: only once the game runs (in the lobby nobody is), by scoreboard team or by team prefix (or colour). */
	private static boolean isTeammate(Minecraft client, PlayerEntity player) {
		if (!gameRunning) {
			return false;
		}
		if (client.player.isInSameTeam(player)) {
			return true;
		}
		int team = TeamGuess.ofPlayer(player.getDisplayName().getFormattedString(), prefixesInUse);
		return ownTeam != TeamGuess.UNKNOWN && team == ownTeam;
	}

	/** An NPC by its UUID, where the server's UUIDs tell (see {@link #npcByUuid}). */
	static boolean isNpc(PlayerEntity player) {
		return npcByUuid && HackMath.isNpc(player.getUuid());
	}

	/** Whether a Bed Wars game is running: your team is known, or you have been placed on your island. */
	public static boolean gameRunning() {
		return gameRunning;
	}

	/** See {@link #prefixesInUse}. */
	static boolean prefixesInUse() {
		return prefixesInUse;
	}

	/** The players ESP, tracers, nametags and enemy armor show, after the range, invisible and teammate switches. */
	private static List<PlayerEntity> targets(Minecraft client) {
		double range = HackMath.optionNumber(ExtrasModule.ESP_RANGE.get(), Double.MAX_VALUE);
		boolean invisible = ExtrasModule.ESP_INVISIBLE.get(), teammates = ExtrasModule.ESP_TEAMMATES.get();
		List<PlayerEntity> out = new ArrayList<>();
		for (PlayerEntity player : realPlayers(client)) {
			if (!invisible && player.isInvisible()) {
				continue;
			}
			if (range < Double.MAX_VALUE && player.squaredDistanceTo(client.player) > range * range) {
				continue;
			}
			if (!teammates && isTeammate(client, player)) {
				continue;
			}
			out.add(player);
		}
		return out;
	}

	/** The ESP colour of a player, after the ESP Color switch. */
	private static int espColor(Minecraft client, PlayerEntity player) {
		String mode = ExtrasModule.ESP_COLOR.get();
		if (mode.endsWith(".distance")) {
			return HackMath.redToGreen(Math.sqrt(player.squaredDistanceTo(client.player)) / 64);
		}
		if (mode.endsWith(".health")) {
			Float health = healthValue(client, player);
			return health == null ? 0xFFFFFF : HackMath.redToGreen(health / Math.max(1f, player.getMaxHealth()));
		}
		int rgb = HackMath.teamColor(player.getDisplayName().getFormattedString());
		return rgb < 0 ? 0xFFFFFF : rgb;
	}

	private static void addPlayers(Minecraft client, Entity camera, float tickDelta, Draw3D draw) {
		double[] eye = null;
		if (ExtrasModule.ESP_TRACERS.get()) {
			// The tracers start just in front of the eyes, so they come out of the middle of the screen.
			double yaw = Math.toRadians(camera.lastYaw + (camera.yaw - camera.lastYaw) * tickDelta);
			double pitch = Math.toRadians(camera.lastPitch + (camera.pitch - camera.lastPitch) * tickDelta);
			eye = new double[] {-Math.sin(yaw) * Math.cos(pitch), camera.getEyeHeight() - Math.sin(pitch),
				Math.cos(yaw) * Math.cos(pitch)};
		}
		for (PlayerEntity player : targets(client)) {
			int rgb = espColor(client, player);
			double ox = player.prevX + (player.x - player.prevX) * tickDelta - camX;
			double oy = player.prevY + (player.y - player.prevY) * tickDelta - camY;
			double oz = player.prevZ + (player.z - player.prevZ) * tickDelta - camZ;
			if (ExtrasModule.PLAYER_ESP.get()) {
				Box box = player.getShape();
				double x1 = box.minX - player.x + ox - 0.05, y1 = box.minY - player.y + oy, z1 = box.minZ - player.z + oz - 0.05;
				double x2 = box.maxX - player.x + ox + 0.05, y2 = box.maxY - player.y + oy + 0.1, z2 = box.maxZ - player.z + oz + 0.05;
				String style = ExtrasModule.ESP_STYLE.get();
				if (!style.endsWith(".outline")) {
					draw.filledBox(x1, y1, z1, x2, y2, z2, 0x40000000 | rgb);
				}
				if (!style.endsWith(".filled")) {
					draw.boxOutline(x1, y1, z1, x2, y2, z2, 0xFF000000 | rgb);
				}
			}
			if (eye != null) {
				draw.line(eye[0], eye[1], eye[2], ox, oy + player.height / 2, oz, 0xC8000000 | rgb);
			}
		}
	}

	// ------------------------------------------------------------------------------------------------------- HUD pass

	/** How high the bow mark sits over a head: above the name tag, and above the armor label when that is on. */
	private static float bowMarkRaise() {
		float tags = ExtrasModule.NAMETAGS.get() ? 6 * size(ExtrasModule.SIZE_NAMETAGS) + 2 : 4;
		float armor = size(ExtrasModule.SIZE_ARMOR);
		return ExtrasModule.ENEMY_ARMOR.get() ? tags + 10 * armor + 2 + 20 * armor : tags + 10 * armor;
	}

	/** Enemy armor over each enemy's head: their best armor piece with its Protection level, and what they hold. */
	private static List<HudLabel> armorLabels(Minecraft client) {
		List<HudLabel> labels = new ArrayList<>();
		float t = lastTickDelta;
		for (PlayerEntity player : targets(client)) {
			if (isTeammate(client, player)) {
				continue;
			}
			HudLabel label = new HudLabel(player.prevX + (player.x - player.prevX) * t,
				player.prevY + (player.y - player.prevY) * t + player.height + 0.5,
				player.prevZ + (player.z - player.prevZ) * t);
			float armorSize = size(ExtrasModule.SIZE_ARMOR);
			// Above the name tag: half of each label's height plus a gap (the game's own name tag when ours is off).
			label.raise = ExtrasModule.NAMETAGS.get() ? 6 * size(ExtrasModule.SIZE_NAMETAGS) + 10 * armorSize + 2 : 4 + 10 * armorSize;
			ItemStack armor = bestArmor(player);
			if (armor != null) {
				int protection = protection(player);
				label.icon(armor, protection > 0 ? "P" + protection : "");
			}
			ItemStack held = ExtrasModule.ARMOR_HELD.get() ? player.getDisplayItemInHand() : null;
			if (held != null) {
				int sharpness = EnchantmentHelper.getLevel(Enchantment.SHARPNESS.id, held);
				int knockback = EnchantmentHelper.getLevel(Enchantment.KNOCKBACK.id, held);
				label.icon(held, sharpness > 0 ? "S" + sharpness : knockback > 0 ? "K" + knockback : "");
			}
			if (!label.icons.isEmpty()) {
				labels.add(label);
			}
		}
		return labels;
	}

	/** Nametags through walls: team-coloured name, health and distance, over every other player. */
	private static List<HudLabel> nametags(Minecraft client) {
		List<HudLabel> labels = new ArrayList<>();
		float t = lastTickDelta;
		for (PlayerEntity player : targets(client)) {
			HudLabel label = new HudLabel(player.prevX + (player.x - player.prevX) * t,
				player.prevY + (player.y - player.prevY) * t + player.height + 0.5,
				player.prevZ + (player.z - player.prevZ) * t);
			Float health = ExtrasModule.NAMETAG_HEALTH.get() ? healthValue(client, player) : null;
			label.text = player.getDisplayName().getFormattedString()
				+ (health == null ? "" : " \u00a7c" + Math.round(health) + "\u2764")
				+ (ExtrasModule.NAMETAG_DISTANCE.get()
					? " \u00a77" + Math.round(Math.sqrt(player.squaredDistanceTo(client.player))) + "m" : "");
			labels.add(label);
		}
		return labels;
	}

	/**
	 * A player's health: from the server's health score (under the name or in the tab list, as Bed Wars shows it) when there
	 * is one, else the health the server sent for the player. Null when neither is known, so no number is made up.
	 */
	private static Float healthValue(Minecraft client, PlayerEntity player) {
		Scoreboard scoreboard = client.world.getScoreboard();
		String name = player.getGameProfile().getName();
		Map<ScoreboardObjective, ScoreboardScore> scores = scoreboard.getScores(name);
		for (int slot : new int[] {2, 0}) {
			ScoreboardObjective objective = scoreboard.getDisplayObjective(slot);
			if (objective != null && scores.containsKey(objective)) {
				return (float) scores.get(objective).get();
			}
		}
		float health = player.getHealth();
		return health > 0 && !Float.isNaN(health) ? health : null;
	}

	/** Leggings first (Bed Wars armor upgrades replace the leggings and boots), then boots, chestplate, helmet. */
	private static ItemStack bestArmor(PlayerEntity player) {
		int[] order = {1, 0, 2, 3};
		for (int slot : order) {
			ItemStack stack = player.getArmor(slot);
			if (stack != null) {
				return stack;
			}
		}
		return null;
	}

	/** The highest Protection level on any armor piece (the Bed Wars team upgrade puts it on every piece). */
	private static int protection(PlayerEntity player) {
		int best = 0;
		for (int slot = 0; slot < 4; slot++) {
			ItemStack stack = player.getArmor(slot);
			if (stack != null) {
				best = Math.max(best, EnchantmentHelper.getLevel(Enchantment.PROTECTION.id, stack));
			}
		}
		return best;
	}

	/**
	 * Draws the radar with its top left corner at the given screen spot. Called by {@link RadarHud}, the radar's entry in
	 * AxolotlClient's HUD editor, which is drawn with the other HUD modules while the Radar hack is on.
	 */
	public static void renderRadar(int left, int top, float tickDelta) {
		Minecraft client = Minecraft.getInstance();
		if (client.world == null || client.player == null) {
			return;
		}
		long t = WATCH.start();
		// Every real player, the radar's own switches filter them (not the ESP range, invisible and teammate ones).
		List<Radar.Target> targets = new ArrayList<>();
		for (PlayerEntity player : realPlayers(client)) {
			targets.add(new Radar.Target(player, isTeammate(client, player)));
		}
		Radar.render(client, left, top, targets, tickDelta, radarOnBed() ? radarBed(client) : null);
		WATCH.end("radar (drawing)", t);
	}

	/** Called when the HUD is drawn: every label at its place on screen. */
	public static void renderOverlay() {
		if (!captured) {
			return;
		}
		Minecraft client = Minecraft.getInstance();
		if (client.world == null || client.player == null) {
			return;
		}
		long t = WATCH.start();
		List<HudLabel> labels = new ArrayList<>();
		add(labels, generatorLabels, ExtrasModule.SIZE_GENERATORS);
		add(labels, BEDS.labels(), ExtrasModule.SIZE_BEDS);
		add(labels, waypointLabels, ExtrasModule.SIZE_WAYPOINTS);
		if (ExtrasModule.INVIS_ALERT.get() && ExtrasModule.INVIS_WAYPOINTS.get()) {
			add(labels, invisLabels(client), ExtrasModule.SIZE_WAYPOINTS);
		}
		if (ExtrasModule.HIDDEN_TRAIL.get() && ExtrasModule.TRAIL_LABELS.get()) {
			add(labels, trailLabels(client), ExtrasModule.SIZE_WAYPOINTS);
		}
		add(labels, PROJECTILES.labels(), ExtrasModule.SIZE_PROJECTILES);
		if (ExtrasModule.NAMETAGS.get()) {
			add(labels, nametags(client), ExtrasModule.SIZE_NAMETAGS);
		}
		if (ExtrasModule.ENEMY_ARMOR.get()) {
			add(labels, armorLabels(client), ExtrasModule.SIZE_ARMOR);
		}
		if (ExtrasModule.BOW_WARNING.get()) {
			add(labels, BOW.labels(), ExtrasModule.SIZE_ARMOR);
		}
		if (labels.isEmpty()) {
			WATCH.end("labels (drawing)", t);
			return;
		}
		int scale = new Window(client).getScale();
		// The farthest first, so nearer labels end up on top.
		Collections.sort(labels, (a, b) -> Double.compare(distanceSq(b), distanceSq(a)));
		for (HudLabel label : labels) {
			double[] screen = HackMath.project(label.x - camX, label.y - camY, label.z - camZ, modelView, projection, viewport);
			if (screen != null) {
				GlStateManager.pushMatrix();
				GlStateManager.translatef((float) (screen[0] / scale),
					(float) ((client.height - screen[1]) / scale) - label.raise, 0f);
				GlStateManager.scalef(label.scale, label.scale, 1f);
				drawLabel(client, label, 0, 0);
				GlStateManager.popMatrix();
			}
		}
		GlStateManager.disableLighting();
		GlStateManager.color4f(1f, 1f, 1f, 1f);
		WATCH.end("labels (drawing)", t);
	}

	private static void add(List<HudLabel> into, List<HudLabel> labels, IntegerOption size) {
		float scale = size(size);
		for (HudLabel label : labels) {
			label.scale = scale;
			into.add(label);
		}
	}

	/** A Label Sizes slider as a factor (150 percent is 1.5). */
	private static float size(IntegerOption option) {
		Integer percent = option.get();
		return percent == null ? 1f : percent / 100f;
	}

	private static double distanceSq(HudLabel label) {
		double dx = label.x - camX, dy = label.y - camY, dz = label.z - camZ;
		return dx * dx + dy * dy + dz * dz;
	}

	private static void drawLabel(Minecraft client, HudLabel label, int centerX, int centerY) {
		int textWidth = label.text == null ? 0 : client.textRenderer.getWidth(label.text) + (label.icons.isEmpty() ? 4 : 6);
		int width = label.icons.size() * ICON + textWidth + 4;
		int height = label.icons.isEmpty() ? 12 : ICON + 2;
		int left = centerX - width / 2;
		int top = centerY - height / 2;
		RoundedRect.fillShape(left, top, width, height, RoundedRect.SMALL, LABEL_BACKGROUND);
		int x = left + 2;
		if (label.text != null) {
			client.textRenderer.drawWithShadow(label.text, x + 2, top + (height - 8) / 2, 0xFFFFFFFF);
			x += textWidth;
		}
		for (int i = 0; i < label.icons.size(); i++) {
			ItemStack icon = label.icons.get(i);
			ItemUtil.renderGuiItemModel(icon, x + 1, top + 2);
			String number = label.numbers.get(i);
			if (!number.isEmpty()) {
				ItemUtil.renderGuiItemOverlay(client.textRenderer, icon, x + 1, top + 2, number, 0xFFFFFF, true);
			}
			x += ICON;
		}
	}
}
