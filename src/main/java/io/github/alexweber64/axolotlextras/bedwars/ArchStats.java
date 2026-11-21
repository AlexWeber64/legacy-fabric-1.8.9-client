package io.github.alexweber64.axolotlextras.bedwars;

import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

import com.mojang.authlib.GameProfile;
import io.github.alexweber64.axolotlextras.ExtrasLog;
import io.github.alexweber64.axolotlextras.ExtrasModule;
import net.minecraft.client.Minecraft;
import net.minecraft.client.network.PlayerInfo;
import net.minecraft.client.options.ServerListEntry;
import net.minecraft.text.LiteralText;

/**
 * FKDR on Arch MC, from your Hypixel API key: after each name in the tab list, and after member names in the team menu.
 * Arch shows real names in its lobby (Hypixel scrambles them), so the numbers help choosing a team. Players with a Mojang
 * UUID are looked up with it; for others the name is looked up at Mojang first when "Look Up Names" is on. A player
 * Hypixel has no stats for shows "?".
 */
public final class ArchStats {

	private static String loggedServer;
	private static boolean keyWarned;

	private ArchStats() {
	}

	/** Whether the current server is Arch MC. */
	public static boolean onArch() {
		ServerListEntry entry = Minecraft.getInstance().getCurrentServerEntry();
		return entry != null && ArchMc.isArchAddress(entry.ip);
	}

	/** On Arch with "FKDR On Arch MC" on. */
	public static boolean active() {
		return ExtrasModule.ARCH_FKDR.get() && onArch();
	}

	/** The FKDR text to add after this player's name: " 1.23", " ..." while loading, " ?" when unknown. */
	public static String suffixFor(PlayerInfo info) {
		GameProfile profile = info.getProfile();
		if (profile == null) {
			return " §7?";
		}
		if (StatsLoader.keyUnusable()) {
			// nothing to look up with: no name lookups either
			warnAboutKeyOnce();
			return " §7?";
		}
		String uuid = uuidToAsk(profile.getId(), profile.getName());
		if (uuid == null) {
			return " §8...";
		}
		if (uuid.isEmpty()) {
			return " §7?";
		}
		StatsLoader.Entry entry = StatsLoader.lookup(uuid);
		if (entry.state == StatsLoader.State.READY) {
			return ArchMc.fkdrSuffix(entry.values);
		}
		return entry.state == StatsLoader.State.LOADING || entry.state == StatsLoader.State.FAILED ? " §8..." : " §7?";
	}

	/** @return the UUID to ask Hypixel about, "" for none, null while a name lookup runs */
	private static String uuidToAsk(UUID uuid, String name) {
		if (ArchMc.isMojangUuid(uuid)) {
			return uuid.toString().replace("-", "");
		}
		return ExtrasModule.ARCH_NAME_LOOKUP.get() ? MojangNames.uuidFor(name) : "";
	}

	/** Every tab player's FKDR text by name, for the team menu. */
	public static Map<String, String> suffixesByName() {
		Map<String, String> byName = new LinkedHashMap<>();
		Minecraft mc = Minecraft.getInstance();
		if (mc.getNetworkHandler() == null) {
			return byName;
		}
		Collection<PlayerInfo> players = mc.getNetworkHandler().getOnlinePlayers();
		logUuidKindsOnce(players);
		for (PlayerInfo info : players) {
			if (info.getProfile() != null && info.getProfile().getName() != null) {
				byName.put(info.getProfile().getName(), suffixFor(info));
			}
		}
		return byName;
	}

	/** One chat line (shown only to you) when the key is missing or refused, since every FKDR then shows "?". */
	private static void warnAboutKeyOnce() {
		if (keyWarned) {
			return;
		}
		keyWarned = true;
		String why = ExtrasModule.HYPIXEL_API_KEY.get() == null || ExtrasModule.HYPIXEL_API_KEY.get().trim().isEmpty()
			? "No Hypixel API key is set" : "Hypixel refused your API key (it may have expired)";
		Minecraft.getInstance().gui.getChat().addMessage(new LiteralText("§c[Extras] " + why
			+ ", so FKDR shows ?. Get a new key at developer.hypixel.net and paste it under AxolotlClient > Extras > Hypixel API Key."));
	}

	/** Once per server: how many players came with Mojang UUIDs, so the log shows whether name lookups are needed. */
	public static void logUuidKindsOnce(Collection<PlayerInfo> players) {
		ServerListEntry entry = Minecraft.getInstance().getCurrentServerEntry();
		String server = entry == null ? null : entry.ip;
		if (server == null || server.equals(loggedServer) || players.size() < 2) {
			return;
		}
		loggedServer = server;
		int mojang = 0;
		int[] byVersion = new int[16];
		for (PlayerInfo info : players) {
			UUID id = info.getProfile() == null ? null : info.getProfile().getId();
			if (id != null) {
				byVersion[id.version() & 15]++;
			}
			if (ArchMc.isMojangUuid(id)) {
				mojang++;
			}
		}
		StringBuilder versions = new StringBuilder();
		for (int v = 0; v < 16; v++) {
			if (byVersion[v] > 0) {
				versions.append(versions.length() == 0 ? "" : ", ").append("v").append(v).append(": ").append(byVersion[v]);
			}
		}
		ExtrasLog.LOGGER.info("[Extras] Arch MC: " + mojang + " of " + players.size()
			+ " players in the tab list have a Mojang UUID (UUID versions " + versions + ")");
	}
}
