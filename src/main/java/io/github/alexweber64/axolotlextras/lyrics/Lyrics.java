package io.github.alexweber64.axolotlextras.lyrics;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import io.github.alexweber64.axolotlextras.ExtrasLog;
import io.github.alexweber64.axolotlextras.ExtrasModule;
import net.minecraft.client.Minecraft;
import net.minecraft.client.render.TextRenderer;
import net.minecraft.client.render.Window;
import net.minecraft.client.render.entity.EntityRenderDispatcher;
import net.minecraft.client.render.platform.GlStateManager;
import net.minecraft.entity.Entity;
import net.minecraft.text.LiteralText;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.HitResult;

/**
 * Lyrics for the song your computer is playing: read from the system's media controls ({@link NowPlaying}), looked up
 * on LRCLIB ({@link LrcLib}) and shown line by line as it is sung, either in the world (each line appears in front of
 * where you look and stays where it appeared while it fades) or on the HUD.
 */
public final class Lyrics {

	/** Text pixels to blocks, at 100 percent size (a line of 8 pixel text is about a third of a block tall). */
	private static final float WORLD_SCALE = 0.035f;
	private static final long FADE_IN_MS = 250, FADE_OUT_MS = 1200;
	/** A line still showing this long after it started fades out even if the next one has not come (long breaks). */
	private static final long LONGEST_LINE_MS = 12_000;
	/** Lines are shown this much early, for the fade in and the player's own delay. */
	private static final long LEAD_MS = 150;
	private static final int WRAP_PIXELS = 240;

	private static final NowPlaying SOURCE = new NowPlaying();
	private static final ExecutorService LOOKUPS = Executors.newSingleThreadExecutor(r -> {
		Thread t = new Thread(r, "AxolotlExtras lyrics lookup");
		t.setDaemon(true);
		return t;
	});
	/** Lyrics already looked up, by song (a few dozen songs). */
	private static final Map<String, LrcLib.Result> CACHE = Collections.synchronizedMap(
		new LinkedHashMap<String, LrcLib.Result>(64, 0.75f, true) {
			@Override
			protected boolean removeEldestEntry(Map.Entry<String, LrcLib.Result> eldest) {
				return size() > 40;
			}
		});

	private static String songKey;
	private static volatile List<LrcParser.Line> lines = Collections.emptyList();
	private static int shownIndex = -1;
	private static final List<WorldLine> worldLines = new ArrayList<>();
	private static final Random JITTER = new Random();
	private static boolean problemShown;
	private static int sideStep;

	private static final class WorldLine {
		final double x, y, z;
		final List<String> rows;
		final long born;
		long dying;
		final float hueStart;

		WorldLine(double x, double y, double z, List<String> rows, long born, float hueStart) {
			this.x = x;
			this.y = y;
			this.z = z;
			this.rows = rows;
			this.born = born;
			this.hueStart = hueStart;
		}
	}

	private Lyrics() {
	}

	/** Every game tick: starts or stops reading the player, notices new songs and new lines. */
	public static void tick(Minecraft client) {
		if (!ExtrasModule.LYRICS.get()) {
			if (songKey != null || !worldLines.isEmpty()) {
				SOURCE.stop();
				clear();
				songKey = null;
			}
			return;
		}
		SOURCE.start();
		String problem = SOURCE.problem();
		if (problem != null && !problemShown && client.gui != null && client.world != null) {
			problemShown = true;
			client.gui.getChat().addMessage(new LiteralText("§d[Lyrics] §7" + problem));
		}
		Track track = SOURCE.track();
		String key = track == null ? null : track.key();
		if (key == null ? songKey != null : !key.equals(songKey)) {
			songKey = key;
			clear();
			if (track != null) {
				newSong(client, track);
			}
		}
		if (track == null || client.world == null) {
			return;
		}
		long now = System.nanoTime();
		List<LrcParser.Line> current = lines;
		int index = track.playing ? LrcParser.indexAt(current, position(track, now)) : -1;
		if (index != shownIndex) {
			shownIndex = index;
			long ms = now / 1_000_000;
			for (WorldLine line : worldLines) {
				if (line.dying == 0) {
					line.dying = ms;
				}
			}
			if (index >= 0 && !current.get(index).text.isEmpty()) {
				spawn(client, LyricsText.plain(current.get(index).text), ms);
			}
		}
	}

	private static long position(Track track, long now) {
		return track.positionNow(now) + LEAD_MS + ExtrasModule.LYRICS_TIMING.get() * 100L;
	}

	private static void clear() {
		lines = Collections.emptyList();
		shownIndex = -1;
		worldLines.clear();
	}

	private static void newSong(Minecraft client, Track track) {
		if (ExtrasModule.LYRICS_NOW_PLAYING.get() && client.gui != null && client.world != null) {
			client.gui.setOverlayMessage("§d♪ §f" + LyricsText.plain(track.title)
				+ (track.artist.isEmpty() ? "" : " §7- " + LyricsText.plain(track.artist)), false);
		}
		String key = track.key();
		LrcLib.Result cached = CACHE.get(key);
		if (cached != null || CACHE.containsKey(key)) {
			use(client, track, cached);
			return;
		}
		LOOKUPS.execute(() -> {
			LrcLib.Result found = null;
			try {
				found = LrcLib.find(track);
			} catch (RuntimeException e) {
				ExtrasLog.LOGGER.warn("[Extras] Lyrics: lookup failed: " + e);
			}
			CACHE.put(key, found);
			LrcLib.Result result = found;
			client.executeTask(() -> {
				if (key.equals(songKey)) {
					use(client, track, result);
				}
			});
		});
	}

	private static void use(Minecraft client, Track track, LrcLib.Result result) {
		List<LrcParser.Line> parsed = result == null ? Collections.<LrcParser.Line>emptyList() : LrcParser.parse(result.synced);
		lines = parsed;
		shownIndex = -1;
		if (parsed.isEmpty() && client.gui != null && client.world != null && ExtrasModule.LYRICS_NOW_PLAYING.get()) {
			String why = result == null ? "no lyrics found" : result.instrumental ? "instrumental" : "no synced lyrics on LRCLIB";
			client.gui.getChat().addMessage(new LiteralText("§d[Lyrics] §7" + why + ": §f" + LyricsText.plain(track.title)));
		}
	}

	// ------------------------------------------------------------------------------------------------------- world

	/** A new line, in front of where you look (a little to one side each time), closer if a block is in the way. */
	private static void spawn(Minecraft client, String text, long ms) {
		List<String> rows = client.textRenderer.split(text, WRAP_PIXELS);
		if (!ExtrasModule.LYRICS_MODE.get().endsWith(".world")) {
			worldLines.add(new WorldLine(0, 0, 0, rows, ms, JITTER.nextFloat()));
			return;
		}
		Entity camera = client.getCamera() != null ? client.getCamera() : client.player;
		if (camera == null) {
			return;
		}
		double distance = ExtrasModule.LYRICS_DISTANCE.get();
		// alternate sides so a new line does not sit on top of the one fading out
		sideStep++;
		double side = (sideStep % 2 == 0 ? 1 : -1) * (6 + JITTER.nextDouble() * 10);
		float yaw = camera.yaw + (float) side;
		float pitch = Math.max(-25f, Math.min(20f, camera.pitch)) + (float) (JITTER.nextDouble() * 8 - 6);
		double ry = Math.toRadians(yaw), rp = Math.toRadians(pitch);
		double dx = -Math.sin(ry) * Math.cos(rp), dy = -Math.sin(rp), dz = Math.cos(ry) * Math.cos(rp);
		Vec3d eye = new Vec3d(camera.x, camera.y + camera.getEyeHeight(), camera.z);
		Vec3d far = eye.add(dx * distance, dy * distance, dz * distance);
		HitResult hit = client.world.rayTrace(eye, far, false, true, false);
		if (hit != null && hit.type == HitResult.Type.BLOCK && hit.facePos != null) {
			distance = Math.max(1.5, eye.distanceTo(hit.facePos) - 0.6);
		}
		worldLines.add(new WorldLine(eye.x + dx * distance, eye.y + dy * distance + 0.3, eye.z + dz * distance, rows, ms,
			JITTER.nextFloat()));
	}

	/** In the world pass (after the world, before the hand): the world lines, facing the camera. */
	public static void onWorldRender(float tickDelta) {
		Minecraft client = Minecraft.getInstance();
		if (!ExtrasModule.LYRICS.get() || !ExtrasModule.LYRICS_MODE.get().endsWith(".world") || worldLines.isEmpty()
			|| client.options.hideGui) {
			return;
		}
		Entity camera = client.getCamera();
		if (camera == null || client.world == null) {
			return;
		}
		double camX = camera.prevX + (camera.x - camera.prevX) * tickDelta;
		double camY = camera.prevY + (camera.y - camera.prevY) * tickDelta;
		double camZ = camera.prevZ + (camera.z - camera.prevZ) * tickDelta;
		EntityRenderDispatcher dispatcher = client.getEntityRenderDispatcher();
		TextRenderer font = client.textRenderer;
		long ms = System.nanoTime() / 1_000_000;
		float size = WORLD_SCALE * ExtrasModule.LYRICS_SIZE.get() / 100f;
		boolean front = client.options.perspective == 2;

		GlStateManager.disableLighting();
		GlStateManager.disableFog();
		GlStateManager.depthMask(false);
		GlStateManager.disableDepthTest();
		GlStateManager.enableBlend();
		GlStateManager.blendFuncSeparate(770, 771, 1, 0);
		GlStateManager.enableTexture();
		for (Iterator<WorldLine> it = worldLines.iterator(); it.hasNext(); ) {
			WorldLine line = it.next();
			float alpha = alpha(line, ms);
			if (alpha < 0) {
				it.remove();
				continue;
			}
			if (alpha < 0.03f) {
				continue;
			}
			float grow = 0.85f + 0.15f * Math.min(1f, (ms - line.born) / (float) FADE_IN_MS);
			GlStateManager.pushMatrix();
			GlStateManager.translated(line.x - camX, line.y - camY, line.z - camZ);
			GlStateManager.rotatef(-dispatcher.cameraYaw, 0f, 1f, 0f);
			GlStateManager.rotatef((front ? -1 : 1) * dispatcher.cameraPitch, 1f, 0f, 0f);
			GlStateManager.scalef(-size * grow, -size * grow, size * grow);
			drawRows(font, line, alpha, ms, 0);
			GlStateManager.popMatrix();
		}
		GlStateManager.enableDepthTest();
		GlStateManager.depthMask(true);
		GlStateManager.disableBlend();
		GlStateManager.color4f(1f, 1f, 1f, 1f);
	}

	/** 0 to 1 while it shows, below 0 once it is gone. */
	private static float alpha(WorldLine line, long ms) {
		long age = ms - line.born;
		long dying = line.dying != 0 ? line.dying : age > LONGEST_LINE_MS ? line.born + LONGEST_LINE_MS : 0;
		float in = Math.min(1f, age / (float) FADE_IN_MS);
		if (dying == 0) {
			return in;
		}
		float out = 1f - (ms - dying) / (float) FADE_OUT_MS;
		return out <= 0 ? -1 : Math.min(in, out);
	}

	private static void drawRows(TextRenderer font, WorldLine line, float alpha, long ms, int top) {
		int a = Math.max(4, Math.round(alpha * 255)) << 24;
		int rowHeight = font.fontHeight + 1;
		int y = top - line.rows.size() * rowHeight / 2;
		for (String row : line.rows) {
			font.draw(row, -font.getWidth(row) / 2f, y, a | color(line, ms), true);
			y += rowHeight;
		}
	}

	private static int color(WorldLine line, long ms) {
		String c = ExtrasModule.LYRICS_COLOR.get();
		if (c.endsWith(".rainbow")) {
			return java.awt.Color.HSBtoRGB(line.hueStart + (ms % 6000) / 6000f, 0.55f, 1f) & 0xFFFFFF;
		}
		if (c.endsWith(".pink")) {
			return 0xFF8AD8;
		}
		if (c.endsWith(".aqua")) {
			return 0x7FE8FF;
		}
		if (c.endsWith(".gold")) {
			return 0xFFD46B;
		}
		if (c.endsWith(".green")) {
			return 0x8CFF9E;
		}
		return 0xFFFFFF;
	}

	// --------------------------------------------------------------------------------------------------------- HUD

	/** When the HUD is drawn: the HUD mode's lines, above the hotbar. */
	public static void renderHud() {
		Minecraft client = Minecraft.getInstance();
		if (!ExtrasModule.LYRICS.get() || ExtrasModule.LYRICS_MODE.get().endsWith(".world") || worldLines.isEmpty()
			|| client.options.hideGui || client.world == null) {
			return;
		}
		Window window = new Window(client);
		long ms = System.nanoTime() / 1_000_000;
		float size = ExtrasModule.LYRICS_SIZE.get() / 100f;
		GlStateManager.enableBlend();
		GlStateManager.blendFuncSeparate(770, 771, 1, 0);
		for (Iterator<WorldLine> it = worldLines.iterator(); it.hasNext(); ) {
			WorldLine line = it.next();
			float alpha = alpha(line, ms);
			if (alpha < 0) {
				it.remove();
				continue;
			}
			if (alpha < 0.03f) {
				continue;
			}
			// the line fading out drifts up, the new one sits in the middle
			float rise = line.dying == 0 ? 0 : (ms - line.dying) / (float) FADE_OUT_MS * 14f;
			GlStateManager.pushMatrix();
			GlStateManager.translatef(window.getWidth() / 2f, window.getHeight() * 0.68f - rise * size, 0f);
			GlStateManager.scalef(size, size, 1f);
			drawRows(client.textRenderer, line, alpha, ms, 0);
			GlStateManager.popMatrix();
		}
		GlStateManager.disableBlend();
		GlStateManager.color4f(1f, 1f, 1f, 1f);
	}
}
