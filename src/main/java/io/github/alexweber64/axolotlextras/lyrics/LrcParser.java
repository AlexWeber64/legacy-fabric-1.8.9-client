package io.github.alexweber64.axolotlextras.lyrics;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Reads synced lyrics in the LRC format LRCLIB returns: lines like "[01:23.45] some words", where a line may carry
 * several time tags and an "[offset:+250]" tag moves every line. No Minecraft classes, so it can be unit tested.
 */
public final class LrcParser {

	/** One lyric line and when it starts, in milliseconds from the start of the song. */
	public static final class Line {
		public final long ms;
		public final String text;

		Line(long ms, String text) {
			this.ms = ms;
			this.text = text;
		}
	}

	private static final Pattern TIME = Pattern.compile("\\[(\\d{1,3}):(\\d{1,2})(?:[.:](\\d{1,3}))?]");
	private static final Pattern OFFSET = Pattern.compile("\\[offset:\\s*([+-]?\\d+)\\s*]", Pattern.CASE_INSENSITIVE);
	/** Word timing tags ("<01:23.45>") some files have inside the line. */
	private static final Pattern WORD_TIME = Pattern.compile("<\\d{1,3}:\\d{1,2}(?:[.:]\\d{1,3})?>");

	private LrcParser() {
	}

	/** The lines in time order. Lines without a time tag are left out; empty lines are kept (they end the line before). */
	public static List<Line> parse(String lrc) {
		List<Line> lines = new ArrayList<>();
		if (lrc == null) {
			return lines;
		}
		long offset = 0;
		Matcher o = OFFSET.matcher(lrc);
		if (o.find()) {
			// a positive offset makes the lyrics come sooner
			offset = -Long.parseLong(o.group(1).replace("+", ""));
		}
		for (String raw : lrc.split("\\r?\\n")) {
			Matcher m = TIME.matcher(raw);
			List<Long> times = new ArrayList<>();
			int end = 0;
			while (m.find() && m.start() == end) {
				long ms = Long.parseLong(m.group(1)) * 60_000 + Long.parseLong(m.group(2)) * 1000;
				if (m.group(3) != null) {
					String frac = m.group(3);
					// ".5" is 500 ms, ".45" is 450 ms, ".450" is 450 ms
					ms += Long.parseLong(frac) * (frac.length() == 1 ? 100 : frac.length() == 2 ? 10 : 1);
				}
				times.add(Math.max(0, ms + offset));
				end = m.end();
			}
			if (times.isEmpty()) {
				continue;
			}
			String text = WORD_TIME.matcher(raw.substring(end)).replaceAll("").trim();
			for (long ms : times) {
				lines.add(new Line(ms, text));
			}
		}
		Collections.sort(lines, (a, b) -> Long.compare(a.ms, b.ms));
		return lines;
	}

	/** The index of the line being sung at this time, or -1 before the first one. */
	public static int indexAt(List<Line> lines, long ms) {
		int lo = 0, hi = lines.size() - 1, found = -1;
		while (lo <= hi) {
			int mid = (lo + hi) >>> 1;
			if (lines.get(mid).ms <= ms) {
				found = mid;
				lo = mid + 1;
			} else {
				hi = mid - 1;
			}
		}
		return found;
	}
}
