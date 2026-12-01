package io.github.alexweber64.axolotlextras.lyrics;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Reads the text gdbus prints for an MPRIS player's properties (GVariant text, like
 * {@code {'PlaybackStatus': <'Playing'>, 'Metadata': <{'xesam:title': <'Song'>, ...}>, 'Position': <int64 1234>}}).
 * No Minecraft classes, so it can be unit tested.
 */
public final class MprisText {

	private MprisText() {
	}

	/** The player names (org.mpris.MediaPlayer2.*) in the output of the bus's ListNames call. */
	public static List<String> playerNames(String listNames) {
		List<String> names = new ArrayList<>();
		Matcher m = Pattern.compile("'(org\\.mpris\\.MediaPlayer2\\.[^']+)'").matcher(listNames);
		while (m.find()) {
			names.add(m.group(1));
		}
		return names;
	}

	/** The track in the output of a Properties.GetAll call for org.mpris.MediaPlayer2.Player, or null without a title. */
	public static Track parse(String getAll, long readAt) {
		String title = string(getAll, "xesam:title");
		if (title == null || title.isEmpty()) {
			return null;
		}
		List<String> artists = strings(getAll, "xesam:artist");
		String album = string(getAll, "xesam:album");
		long length = number(getAll, "mpris:length") / 1000;
		long position = number(getAll, "Position") / 1000;
		String status = string(getAll, "PlaybackStatus");
		return new Track(title, String.join(", ", artists), album, length, Math.max(0, position),
			"Playing".equals(status), readAt);
	}

	/** The string after {@code 'key': <}, quoted with ' or " (gdbus uses " when the text has a '). */
	static String string(String text, String key) {
		int at = valueStart(text, key);
		if (at < 0 || at >= text.length()) {
			return null;
		}
		return readString(text, at, new int[1]);
	}

	static List<String> strings(String text, String key) {
		List<String> out = new ArrayList<>();
		int at = valueStart(text, key);
		if (at < 0 || at >= text.length()) {
			return out;
		}
		if (text.startsWith("@as ", at)) {
			at += 4;
		}
		if (text.charAt(at) != '[') {
			String one = readString(text, at, new int[1]);
			if (one != null) {
				out.add(one);
			}
			return out;
		}
		at++;
		int[] end = new int[1];
		while (at < text.length()) {
			char c = text.charAt(at);
			if (c == ']') {
				break;
			}
			if (c == '\'' || c == '"') {
				String s = readString(text, at, end);
				if (s == null) {
					break;
				}
				out.add(s);
				at = end[0];
			} else {
				at++;
			}
		}
		return out;
	}

	static long number(String text, String key) {
		int at = valueStart(text, key);
		if (at < 0) {
			return 0;
		}
		Matcher m = Pattern.compile("\\G(?:u?int(?:64|32) |@[a-z] )?(-?\\d+)").matcher(text);
		return m.find(at) && m.start() == at ? Long.parseLong(m.group(1)) : 0;
	}

	private static int valueStart(String text, String key) {
		for (String quoted : new String[] {"'" + key + "': <", "\"" + key + "\": <"}) {
			int i = text.indexOf(quoted);
			if (i >= 0) {
				return i + quoted.length();
			}
		}
		return -1;
	}

	private static String readString(String text, int at, int[] end) {
		char quote = text.charAt(at);
		if (quote != '\'' && quote != '"') {
			return null;
		}
		StringBuilder sb = new StringBuilder();
		for (int i = at + 1; i < text.length(); i++) {
			char c = text.charAt(i);
			if (c == '\\' && i + 1 < text.length()) {
				char n = text.charAt(++i);
				if (n == 'u' && i + 4 < text.length()) {
					sb.append((char) Integer.parseInt(text.substring(i + 1, i + 5), 16));
					i += 4;
				} else {
					sb.append(n == 'n' ? '\n' : n == 't' ? '\t' : n);
				}
			} else if (c == quote) {
				end[0] = i + 1;
				return sb.toString();
			} else {
				sb.append(c);
			}
		}
		return null;
	}
}
