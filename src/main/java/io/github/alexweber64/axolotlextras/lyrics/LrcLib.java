package io.github.alexweber64.axolotlextras.lyrics;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

/**
 * Looks up lyrics on LRCLIB (lrclib.net), a free lyrics database with no key or account. Only the song's title, artist,
 * album and length are sent. The order of tries is the one the Auto Lyrics app uses: the exact song first, then a
 * search (only results within 10 seconds of the song's length), then the exact song without the album. For videos
 * (YouTube in a browser: the title is "Artist - Song (Official Video)" and the artist is the channel), the searches
 * also try the title split at the dash and a free text search.
 */
final class LrcLib {

	private static final String BASE = "https://lrclib.net/api";
	/** LRCLIB asks apps to name themselves. Only the add-on's name, nothing about you. */
	private static final String USER_AGENT = "AxolotlExtras lyrics (Minecraft 1.8.9 add-on)";

	/** What was found: synced lyrics (LRC), or only plain text, or that the song has no words. */
	static final class Result {
		final String synced, plain;
		final boolean instrumental;

		Result(String synced, String plain, boolean instrumental) {
			this.synced = synced;
			this.plain = plain;
			this.instrumental = instrumental;
		}
	}

	private LrcLib() {
	}

	/** The lyrics of the song, or null when LRCLIB has none (or cannot be reached). Blocks; call it off the game thread. */
	static Result find(Track track) {
		int seconds = (int) Math.round(track.lengthMs / 1000.0);
		String title = track.title, artist = firstArtist(track.artist);
		Result exact = null;
		if (seconds > 0 && !track.album.isEmpty()) {
			exact = get(title, artist, track.album, seconds);
			if (exact != null && (exact.synced != null || exact.instrumental)) {
				return exact;
			}
		}
		List<JsonObject> found = new ArrayList<>();
		for (String[] guess : LyricsText.guesses(title, artist)) {
			List<JsonObject> results = search(guess[0], guess[1]);
			for (JsonObject o : results) {
				if (text(o, "syncedLyrics") != null && closeLength(o, seconds)) {
					return result(o);
				}
			}
			found.addAll(results);
		}
		// last try: the whole (cleaned) title as free text, the way a video names the song
		String words = LyricsText.cleanTitle(title);
		List<JsonObject> free = fetchList(BASE + "/search?q=" + enc(words));
		for (JsonObject o : free) {
			// music videos often have a longer intro or ending, so a little more room here
			if (text(o, "syncedLyrics") != null && closeLength(o, seconds, 20)) {
				return result(o);
			}
		}
		if (seconds > 0) {
			Result noAlbum = get(title, artist, "", seconds);
			if (noAlbum != null && noAlbum.synced != null) {
				return noAlbum;
			}
		}
		if (exact != null && exact.plain != null) {
			return exact;
		}
		for (JsonObject o : found) {
			if ((text(o, "plainLyrics") != null || bool(o, "instrumental")) && closeLength(o, seconds)) {
				return result(o);
			}
		}
		return null;
	}

	/** Players often list several artists ("A, B"); LRCLIB matches better on the first. */
	private static String firstArtist(String artist) {
		int comma = artist.indexOf(", ");
		return comma > 0 ? artist.substring(0, comma) : artist;
	}

	private static boolean closeLength(JsonObject o, int seconds) {
		return closeLength(o, seconds, 10);
	}

	private static boolean closeLength(JsonObject o, int seconds, int room) {
		JsonElement d = o.get("duration");
		return seconds <= 0 || d == null || d.isJsonNull() || Math.abs(d.getAsDouble() - seconds) <= room;
	}

	private static Result get(String title, String artist, String album, int seconds) {
		String body = fetch(BASE + "/get?track_name=" + enc(title) + "&artist_name=" + enc(artist) + "&album_name=" + enc(album)
			+ "&duration=" + seconds);
		if (body == null) {
			return null;
		}
		try {
			return result(new JsonParser().parse(body).getAsJsonObject());
		} catch (RuntimeException e) {
			return null;
		}
	}

	private static List<JsonObject> search(String title, String artist) {
		return fetchList(BASE + "/search?track_name=" + enc(title) + (artist.isEmpty() ? "" : "&artist_name=" + enc(artist)));
	}

	private static List<JsonObject> fetchList(String url) {
		List<JsonObject> out = new ArrayList<>();
		String body = fetch(url);
		if (body == null) {
			return out;
		}
		try {
			JsonArray array = new JsonParser().parse(body).getAsJsonArray();
			for (JsonElement e : array) {
				if (e.isJsonObject()) {
					out.add(e.getAsJsonObject());
				}
			}
		} catch (RuntimeException e) {
			// not a list: nothing found
		}
		return out;
	}

	private static Result result(JsonObject o) {
		return new Result(text(o, "syncedLyrics"), text(o, "plainLyrics"), bool(o, "instrumental"));
	}

	private static String text(JsonObject o, String key) {
		JsonElement e = o.get(key);
		if (e == null || e.isJsonNull()) {
			return null;
		}
		String s = e.getAsString();
		return s.trim().isEmpty() ? null : s;
	}

	private static boolean bool(JsonObject o, String key) {
		JsonElement e = o.get(key);
		return e != null && !e.isJsonNull() && e.getAsBoolean();
	}

	private static String enc(String s) {
		try {
			return URLEncoder.encode(s, "UTF-8");
		} catch (java.io.UnsupportedEncodingException e) {
			throw new IllegalStateException(e);
		}
	}

	/** The body of a 200 answer, or null (404 means not found; anything else is treated the same). */
	private static String fetch(String url) {
		HttpURLConnection c = null;
		try {
			c = (HttpURLConnection) new URL(url).openConnection();
			c.setRequestProperty("User-Agent", USER_AGENT);
			c.setConnectTimeout(8000);
			c.setReadTimeout(12000);
			if (c.getResponseCode() != 200) {
				return null;
			}
			try (InputStream in = c.getInputStream()) {
				ByteArrayOutputStream buf = new ByteArrayOutputStream();
				byte[] chunk = new byte[8192];
				int n;
				while ((n = in.read(chunk)) > 0) {
					buf.write(chunk, 0, n);
				}
				return new String(buf.toByteArray(), StandardCharsets.UTF_8);
			}
		} catch (Exception e) {
			return null;
		} finally {
			if (c != null) {
				c.disconnect();
			}
		}
	}
}
