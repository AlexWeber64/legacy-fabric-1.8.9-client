package io.github.alexweber64.axolotlextras.lyrics;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

/** Small text helpers for the lyrics. No Minecraft classes, so they can be unit tested. */
public final class LyricsText {

	/** " - Remastered 2011", " - Live", " - Radio Edit" and the like at the end of a title. */
	private static final Pattern DASH_SUFFIX = Pattern.compile(
		"\\s+-\\s+.*\\b(remaster(ed)?|live|edit|version|mono|stereo|mix|acoustic|deluxe|bonus|single)\\b.*$", Pattern.CASE_INSENSITIVE);
	/** "(feat. X)", "[Official Video]", "(Remastered)" and the like. */
	private static final Pattern BRACKETS = Pattern.compile(
		"\\s*[(\\[][^)\\]]*\\b(feat\\.?|ft\\.?|with|remaster(ed)?|live|edit|version|official|video|audio|lyrics?|visualizer|hd|4k)\\b[^)\\]]*[)\\]]",
		Pattern.CASE_INSENSITIVE);

	private LyricsText() {
	}

	/** The title without the extras players and videos add, for a second lookup. */
	public static String cleanTitle(String title) {
		String t = BRACKETS.matcher(title).replaceAll("");
		t = DASH_SUFFIX.matcher(t).replaceAll("");
		return t.trim().isEmpty() ? title.trim() : t.trim();
	}

	/** YouTube channel names around the artist's name: "ArtistVEVO", "Artist - Topic", "Artist Official". */
	private static final Pattern CHANNEL = Pattern.compile("(\\s*-\\s*topic|vevo|\\s+official(\\s+(music|channel))?|\\s+music)$",
		Pattern.CASE_INSENSITIVE);
	/** "Artist - Song" in a video title (also with an en dash or a bar). */
	private static final Pattern SPLIT = Pattern.compile("\\s+[-\u2013\u2014|]\\s+");

	/** A channel name without "VEVO", " - Topic" and the like. */
	public static String cleanArtist(String artist) {
		String a = artist.trim();
		String cleaned = CHANNEL.matcher(a).replaceAll("").trim();
		return cleaned.isEmpty() ? a : cleaned;
	}

	/**
	 * The {title, artist} pairs worth looking up, best first: the song as the player names it, then cleaned, then, for
	 * a video title like "Artist - Song (Official Video)" (YouTube), both halves of it. No pair is given twice.
	 */
	public static List<String[]> guesses(String title, String artist) {
		List<String[]> out = new ArrayList<>();
		add(out, title.trim(), artist.trim());
		String clean = cleanTitle(title), channel = cleanArtist(artist);
		add(out, clean, channel);
		String[] halves = SPLIT.split(clean, 2);
		if (halves.length == 2 && !halves[0].isEmpty() && !halves[1].isEmpty()) {
			add(out, cleanTitle(halves[1]), halves[0]);
			add(out, cleanTitle(halves[0]), halves[1]);
		}
		return out;
	}

	private static void add(List<String[]> out, String title, String artist) {
		for (String[] g : out) {
			if (g[0].equalsIgnoreCase(title) && g[1].equalsIgnoreCase(artist)) {
				return;
			}
		}
		out.add(new String[] {title, artist});
	}

	/** Removes the "§" colour codes a song's text could contain, so it cannot recolour or hide the line. */
	public static String plain(String text) {
		return text.replace('§', '?');
	}
}
