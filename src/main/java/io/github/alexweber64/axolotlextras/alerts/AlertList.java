package io.github.alexweber64.axolotlextras.alerts;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The alert list: players you want to know about (cheaters, for example). The list is kept as one line of names
 * ("Steve, Alex") in the config. Names are compared without case. Pure logic, no Minecraft classes.
 */
public final class AlertList {

	private static final Pattern NAME = Pattern.compile("[A-Za-z0-9_]{1,16}");
	/** "Steve has joined (3/8)!" on Hypixel and Arch MC, in a game's waiting lobby. */
	private static final Pattern JOINED = Pattern.compile("^([A-Za-z0-9_]{1,16}) has joined \\(\\d+/\\d+\\)!$");

	private AlertList() {
	}

	/** @return the names in the config line, in order, each once, invalid ones left out */
	public static List<String> parse(String line) {
		Map<String, String> byKey = new LinkedHashMap<>();
		if (line != null) {
			for (String part : line.split("[,;\\s]+")) {
				if (NAME.matcher(part).matches()) {
					byKey.putIfAbsent(part.toLowerCase(Locale.ROOT), part);
				}
			}
		}
		return new ArrayList<>(byKey.values());
	}

	/** The config line for these names. */
	public static String format(Collection<String> names) {
		return String.join(", ", names);
	}

	public static boolean isName(String name) {
		return name != null && NAME.matcher(name).matches();
	}

	/** @return the config line with the name added (unchanged when it is already listed or not a name) */
	public static String add(String line, String name) {
		List<String> names = parse(line);
		if (isName(name) && !contains(names, name)) {
			names.add(name);
		}
		return format(names);
	}

	/** @return the config line without the name */
	public static String remove(String line, String name) {
		List<String> names = parse(line);
		names.removeIf(n -> n.equalsIgnoreCase(name));
		return format(names);
	}

	public static boolean contains(Collection<String> names, String name) {
		for (String n : names) {
			if (n.equalsIgnoreCase(name)) {
				return true;
			}
		}
		return false;
	}

	/** @param plainLine a chat line without colour codes @return who joined, or null */
	public static String joinedName(String plainLine) {
		if (plainLine == null) {
			return null;
		}
		Matcher m = JOINED.matcher(plainLine.trim());
		return m.matches() ? m.group(1) : null;
	}

	/**
	 * Remembers who was already reported in the current game, so each listed player is reported once per game. A game
	 * counts as joined after a "has joined (n/m)!" line or once the game runs: the main lobbies show hundreds of
	 * players, and reporting those would be noise.
	 */
	public static final class Watch {
		private final Set<String> reported = new HashSet<>();
		private boolean inGame;

		/** A new world: a new game or lobby. */
		public void reset() {
			reported.clear();
			inGame = false;
		}

		/** Reports everyone again (after the list changed), staying in the same game. */
		public void forget() {
			reported.clear();
		}

		public boolean inGame() {
			return inGame;
		}

		/** @return the listed player who just joined, or null */
		public String onChatLine(String plainLine, List<String> listed, String self) {
			String name = joinedName(plainLine);
			if (name == null) {
				return null;
			}
			inGame = true;
			return report(name, listed, self) ? name : null;
		}

		/**
		 * @param present     the names in the tab list
		 * @param gameRunning whether a Bed Wars game runs (then the tab list is the game's players)
		 * @return the listed players present that were not reported yet in this game
		 */
		public List<String> check(Collection<String> present, boolean gameRunning, List<String> listed, String self) {
			List<String> found = new ArrayList<>();
			if (gameRunning) {
				inGame = true;
			}
			if (!inGame) {
				return found;
			}
			for (String name : present) {
				if (report(name, listed, self)) {
					found.add(name);
				}
			}
			return found;
		}

		private boolean report(String name, List<String> listed, String self) {
			if (name == null || name.equalsIgnoreCase(self) || !contains(listed, name)) {
				return false;
			}
			return reported.add(name.toLowerCase(Locale.ROOT));
		}
	}
}
