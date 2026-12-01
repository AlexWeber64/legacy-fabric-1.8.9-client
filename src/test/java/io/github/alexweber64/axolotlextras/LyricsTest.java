package io.github.alexweber64.axolotlextras;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;

import io.github.alexweber64.axolotlextras.lyrics.LrcParser;
import io.github.alexweber64.axolotlextras.lyrics.LyricsText;
import io.github.alexweber64.axolotlextras.lyrics.MprisText;
import io.github.alexweber64.axolotlextras.lyrics.Track;
import org.junit.jupiter.api.Test;

class LyricsTest {

	@Test
	void parsesLrcWithRepeatedTagsAndOffset() {
		String lrc = "[ar:Someone]\n[offset:+500]\n[00:12.34]First line\n[00:20.00][01:00.5]Chorus <00:21.00>words\n[00:30.00]\n";
		List<LrcParser.Line> lines = LrcParser.parse(lrc);
		assertEquals(4, lines.size());
		assertEquals(11840, lines.get(0).ms);
		assertEquals("First line", lines.get(0).text);
		assertEquals(19500, lines.get(1).ms);
		assertEquals("Chorus words", lines.get(1).text);
		assertEquals("", lines.get(2).text);
		assertEquals(60000, lines.get(3).ms);
	}

	@Test
	void findsTheLineAtATime() {
		List<LrcParser.Line> lines = LrcParser.parse("[00:01.00]a\n[00:05.00]b\n[00:09.00]c");
		assertEquals(-1, LrcParser.indexAt(lines, 500));
		assertEquals(0, LrcParser.indexAt(lines, 1000));
		assertEquals(1, LrcParser.indexAt(lines, 8999));
		assertEquals(2, LrcParser.indexAt(lines, 100000));
	}

	@Test
	void readsGdbusOutput() {
		String out = "({'CanPlay': <true>, 'Metadata': <{'mpris:trackid': <objectpath '/com/spotify/track/1'>, "
			+ "'mpris:length': <uint64 215000000>, 'xesam:album': <\"Don't Look\">, 'xesam:artist': <['A\\'s Band', 'B']>, "
			+ "'xesam:title': <'Song \\u00e9'>}>, 'PlaybackStatus': <'Playing'>, 'Position': <int64 12345678>, 'Volume': <1.0>},)";
		Track t = MprisText.parse(out, 0);
		assertEquals("Song é", t.title);
		assertEquals("A's Band, B", t.artist);
		assertEquals("Don't Look", t.album);
		assertEquals(215000, t.lengthMs);
		assertEquals(12345, t.positionMs);
		assertTrue(t.playing);
		assertEquals(12345 + 2000, t.positionNow(2_000_000_000L));
	}

	@Test
	void readsPausedPlayerAndNames() {
		String out = "({'Metadata': <{'xesam:title': <'X'>, 'xesam:artist': <@as []>}>, 'PlaybackStatus': <'Paused'>, 'Position': <@x 0>},)";
		Track t = MprisText.parse(out, 0);
		assertFalse(t.playing);
		assertEquals("", t.artist);
		assertNull(MprisText.parse("({'Metadata': <@a{sv} {}>},)", 0));
		assertEquals(List.of("org.mpris.MediaPlayer2.spotify", "org.mpris.MediaPlayer2.chromium.instance5"), MprisText.playerNames(
			"(['org.freedesktop.DBus', 'org.mpris.MediaPlayer2.spotify', ':1.4', 'org.mpris.MediaPlayer2.chromium.instance5'],)"));
	}

	@Test
	void cleansTitles() {
		assertEquals("Hey Jude", LyricsText.cleanTitle("Hey Jude - Remastered 2015"));
		assertEquals("Song", LyricsText.cleanTitle("Song (feat. Someone)"));
		assertEquals("Song", LyricsText.cleanTitle("Song [Official Video]"));
		assertEquals("Love - Me", LyricsText.cleanTitle("Love - Me"));
	}

	@Test
	void guessesYouTubeTitles() {
		List<String[]> g = LyricsText.guesses("The Weeknd - Blinding Lights (Official Video)", "TheWeekndVEVO");
		assertEquals("The Weeknd - Blinding Lights (Official Video)", g.get(0)[0]);
		assertEquals("The Weeknd - Blinding Lights", g.get(1)[0]);
		assertEquals("TheWeeknd", g.get(1)[1]);
		assertEquals("Blinding Lights", g.get(2)[0]);
		assertEquals("The Weeknd", g.get(2)[1]);
		assertEquals("Mitski", LyricsText.cleanArtist("Mitski - Topic"));
		assertEquals(1, LyricsText.guesses("Song", "Artist").size());
	}
}
