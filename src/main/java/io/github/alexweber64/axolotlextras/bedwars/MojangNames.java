package io.github.alexweber64.axolotlextras.bedwars;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import io.github.alexweber64.axolotlextras.ExtrasLog;

/**
 * Finds the Mojang UUID of a player name, for servers that do not pass real UUIDs on (see {@link ArchMc}). Sends only the
 * player name, to api.mojang.com, one request at a time, and remembers the answer for the session. A name with no Mojang
 * account (a guest or cracked account) is remembered as having none.
 */
public final class MojangNames {

	private static final String URL_BASE = "https://api.mojang.com/users/profiles/minecraft/";
	/** No account under this name. */
	private static final String NONE = "";

	private static final ConcurrentHashMap<String, String> UUIDS = new ConcurrentHashMap<>();
	private static final ConcurrentHashMap<String, Boolean> ASKED = new ConcurrentHashMap<>();
	/** Answers so far (found, no account, asked too often, failed), for the log. Only the lookup thread writes them. */
	private static int found, none, limited, failed;
	private static final ExecutorService POOL = Executors.newSingleThreadExecutor(r -> {
		Thread t = new Thread(r, "axolotl-extras-names");
		t.setDaemon(true);
		return t;
	});

	private MojangNames() {
	}

	/**
	 * @return the UUID without dashes, "" when the name has no Mojang account, or null while it is being looked up (the
	 *         first call starts the lookup)
	 */
	public static String uuidFor(String name) {
		if (name == null || !name.matches("[A-Za-z0-9_]{3,16}")) {
			return NONE;
		}
		String key = name.toLowerCase(java.util.Locale.ROOT);
		String known = UUIDS.get(key);
		if (known != null) {
			return known;
		}
		if (ASKED.putIfAbsent(key, Boolean.TRUE) == null) {
			POOL.execute(() -> {
				String uuid = request(name);
				if (uuid != null) {
					UUIDS.put(key, uuid);
				}
				logProgress();
			});
		}
		return null;
	}

	private static String request(String name) {
		HttpURLConnection connection = null;
		try {
			connection = (HttpURLConnection) new URL(URL_BASE + name).openConnection();
			connection.setConnectTimeout(5000);
			connection.setReadTimeout(8000);
			connection.setRequestProperty("User-Agent", "axolotl-extras");
			int code = connection.getResponseCode();
			if (code == 204 || code == 404) {
				none++;
				return NONE;
			}
			if (code == 429) {
				limited++;
				// asked too much: forget this name so a later call asks again, and slow down
				ASKED.remove(name.toLowerCase(java.util.Locale.ROOT));
				Thread.sleep(10_000L);
				return null;
			}
			if (code != 200) {
				failed++;
				return NONE;
			}
			JsonObject root = new JsonParser().parse(read(connection.getInputStream())).getAsJsonObject();
			found++;
			return root.has("id") ? root.get("id").getAsString() : NONE;
		} catch (IOException | RuntimeException e) {
			failed++;
			ExtrasLog.LOGGER.info("[Extras] Name lookup failed: " + e.getClass().getSimpleName());
			return NONE;
		} catch (InterruptedException e) {
			Thread.currentThread().interrupt();
			return null;
		} finally {
			if (connection != null) {
				connection.disconnect();
			}
		}
	}

	/** After the first 10 answers, then every 50, one log line (no names) so a stuck lookup shows in latest.log. */
	private static void logProgress() {
		int total = found + none + limited + failed;
		if (total == 10 || (total > 0 && total % 50 == 0)) {
			ExtrasLog.LOGGER.info("[Extras] Name lookups: " + found + " found, " + none + " with no account, " + limited
				+ " refused for asking too often, " + failed + " failed");
		}
	}

	private static String read(InputStream in) throws IOException {
		try (InputStream input = in) {
			ByteArrayOutputStream out = new ByteArrayOutputStream();
			byte[] buffer = new byte[4096];
			int n;
			while ((n = input.read(buffer)) > 0) {
				out.write(buffer, 0, n);
			}
			return new String(out.toByteArray(), StandardCharsets.UTF_8);
		}
	}
}
