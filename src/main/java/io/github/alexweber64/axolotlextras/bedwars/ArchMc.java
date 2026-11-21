package io.github.alexweber64.axolotlextras.bedwars;

import java.util.Map;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Arch MC (gateway.arch.mc) runs a Bed Wars that looks almost like Hypixel's, but AxolotlClient only understands Hypixel's
 * wording, so it never started a game there. Pure logic, no Minecraft classes. Every line below is from real Arch logs
 * (2026-11-19):
 *
 * <pre>
 * The game starts in 1 second!                         (no "Protect your bed..." banner follows)
 * BED DESTRUCTION » Blue Bed was destroyed by ENEMY_ONE_1
 * TEAM ELIMINATED » Red Team has been eliminated!
 * victim00ff was slain by KILLER_ONE!                 (Hypixel ends with "." instead of "!")
 * victim_X_X was slain by KILLER_ONE! FINAL KILL!
 *                                 Top Killers:
 *                              1. TestPlayer - 12          (Hypixel: " 1st Killer - TestPlayer - 12")
 * </pre>
 */
public final class ArchMc {

	private static final Pattern BANNER_ARROW = Pattern.compile("^(\\s*)(BED DESTRUCTION|TEAM ELIMINATED) » ");
	/** A death line: a player name, the rest, then "!" and maybe " FINAL KILL!". */
	private static final Pattern DEATH = Pattern.compile("^([A-Za-z0-9_]{1,16}) (.*?\\S)!( FINAL KILL!)?$");
	private static final Pattern FIRST_KILLER = Pattern.compile("^\\s*1\\. (\\S+) - (\\d+)$");
	/** A player name on its own, with no letter, digit or underscore around it. */
	private static final String NAME_EDGE = "(?<![A-Za-z0-9_])";

	private ArchMc() {
	}

	/** @param address the server address from the server list, maybe with a port */
	public static boolean isArchAddress(String address) {
		if (address == null) {
			return false;
		}
		String host = address.trim().toLowerCase(java.util.Locale.ROOT);
		int colon = host.lastIndexOf(':');
		if (colon >= 0) {
			host = host.substring(0, colon);
		}
		while (host.endsWith(".")) {
			host = host.substring(0, host.length() - 1);
		}
		return host.equals("arch.mc") || host.endsWith(".arch.mc");
	}

	/** The last line of Arch's countdown. The game starts right after it. */
	public static boolean isCountdownEnd(String plainLine) {
		return plainLine != null && plainLine.trim().equals("The game starts in 1 second!");
	}

	/**
	 * A UUID from Mojang (version 4). Offline-mode and guest accounts get other versions, and Hypixel has no stats for
	 * those UUIDs.
	 */
	public static boolean isMojangUuid(UUID uuid) {
		return uuid != null && uuid.version() == 4;
	}

	/** The FKDR text added after a name: "§7 1.23" style, or "§7 ?" when unknown. */
	public static String fkdrSuffix(int[] values) {
		if (values == null || values.length < 2) {
			return " §7?";
		}
		return " §7" + KdrMath.ratio(values[0], values[1]);
	}

	/**
	 * Adds the FKDR after the first player name in a tooltip line, such as a member list under a team in the team menu.
	 *
	 * @param line a tooltip line, with colour codes
	 * @param suffixByName the FKDR text by player name (as {@link #fkdrSuffix} gives it)
	 * @return the line with " FKDR: x" added, or the same line when no listed name is in it
	 */
	public static String withFkdr(String line, Map<String, String> suffixByName) {
		if (line == null || line.isEmpty() || suffixByName.isEmpty() || line.contains("FKDR")) {
			return line;
		}
		String plain = ResourceMath.stripFormatting(line);
		for (Map.Entry<String, String> e : suffixByName.entrySet()) {
			String name = e.getKey();
			if (name.length() < 3 || !plain.contains(name)) {
				continue;
			}
			if (Pattern.compile(NAME_EDGE + Pattern.quote(name) + "(?![A-Za-z0-9_])").matcher(plain).find()) {
				return line + " §7FKDR:" + e.getValue();
			}
		}
		return line;
	}

	/**
	 * A tab name in the form AxolotlClient reads teams from. Arch writes its Gray team "§7§lG Steve", which AxolotlClient
	 * takes for Green (Hypixel's Gray is "§8§lS Steve"), and its spectators "§7§lS§7 Steve", which it would take for Gray.
	 *
	 * @param formatted a tab name with colour codes
	 * @return Gray as "S", a spectator without the letter, anything else unchanged
	 */
	public static String hypixelTeamPrefix(String formatted) {
		if (formatted == null) {
			return null;
		}
		char colour = 0;
		int i = 0;
		while (i + 1 < formatted.length() && formatted.charAt(i) == '§') {
			char code = Character.toLowerCase(formatted.charAt(i + 1));
			if ("0123456789abcdef".indexOf(code) >= 0) {
				colour = code;
			}
			i += 2;
		}
		if (colour != '7' || i >= formatted.length()) {
			return formatted;
		}
		char letter = formatted.charAt(i);
		String rest = formatted.substring(i + 1);
		boolean letterAlone = ResourceMath.stripFormatting(rest).startsWith(" ");
		if (letter == 'G' && letterAlone) {
			return formatted.substring(0, i) + "S" + rest;
		}
		if (letter == 'S' && letterAlone) {
			// "§7§lS§7 Steve": keep the name only, so the spectator gets no team
			String name = ResourceMath.stripFormatting(rest).trim();
			return "§7" + name;
		}
		return formatted;
	}

	/**
	 * Turns Arch's chat lines into Hypixel's wording, for AxolotlClient's Bed Wars module only (the chat shown is not
	 * changed). One per reader; feed it every line in order.
	 */
	public static final class ChatTranslator {
		private boolean afterTopKillers;

		/** @param raw a chat line without colour codes, as AxolotlClient reads it */
		public String toHypixel(String raw) {
			if (raw == null) {
				return null;
			}
			// some of Arch's lines carry colour codes in the text itself: "§r§f§lTEAM ELIMINATED §r§7»§r§f ..."
			if (raw.indexOf('§') >= 0) {
				raw = ResourceMath.stripFormatting(raw);
			}
			String trimmed = raw.trim();
			if (afterTopKillers && !trimmed.isEmpty()) {
				afterTopKillers = false;
				Matcher first = FIRST_KILLER.matcher(raw);
				if (first.matches()) {
					return " 1st Killer - " + first.group(1) + " - " + first.group(2);
				}
			}
			if (trimmed.equals("Top Killers:")) {
				afterTopKillers = true;
				return raw;
			}
			Matcher banner = BANNER_ARROW.matcher(raw);
			if (banner.find()) {
				return banner.group(1) + banner.group(2) + " > " + raw.substring(banner.end());
			}
			// Arch doubles some words in its fancier death lines: "victim9 was was tragically backstabbed by by KillerTwo!"
			trimmed = trimmed.replace(" was was ", " was ").replace(" by by ", " by ");
			Matcher death = DEATH.matcher(trimmed);
			if (death.matches() && isDeathWording(death.group(2))) {
				return death.group(1) + " " + death.group(2) + "." + (death.group(3) == null ? "" : death.group(3));
			}
			return raw;
		}

		/** Death lines say who did it ("by"), or how ("void", "died", "fell"); "You have respawned!" does not. */
		private static boolean isDeathWording(String rest) {
			return rest.contains(" by ") || rest.contains("void") || rest.startsWith("died") || rest.startsWith("fell ")
				|| rest.startsWith("disconnected while ");
		}
	}
}
