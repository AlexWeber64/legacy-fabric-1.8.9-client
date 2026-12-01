package io.github.alexweber64.axolotlextras.lyrics;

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

	/** Removes the "§" colour codes a song's text could contain, so it cannot recolour or hide the line. */
	public static String plain(String text) {
		return text.replace('§', '?');
	}
}
