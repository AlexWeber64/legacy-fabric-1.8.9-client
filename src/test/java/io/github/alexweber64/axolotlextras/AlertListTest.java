package io.github.alexweber64.axolotlextras;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import io.github.alexweber64.axolotlextras.alerts.AlertList;
import org.junit.jupiter.api.Test;

class AlertListTest {

	@Test
	void readsTheConfigLine() {
		assertEquals(Arrays.asList("Steve", "Alex_2"), AlertList.parse("Steve, Alex_2"));
		assertEquals(Arrays.asList("Steve", "alex"), AlertList.parse(" Steve,,alex ; STEVE  Alex"), "each once, first spelling");
		assertEquals(Collections.singletonList("Ok"), AlertList.parse("Ok, not-a-name, waytoolongname_123456"));
		assertTrue(AlertList.parse("").isEmpty());
		assertTrue(AlertList.parse(null).isEmpty());
	}

	@Test
	void addsAndRemoves() {
		assertEquals("Steve", AlertList.add("", "Steve"));
		assertEquals("Steve, Alex", AlertList.add("Steve", "Alex"));
		assertEquals("Steve", AlertList.add("Steve", "steve"), "already listed");
		assertEquals("Steve", AlertList.add("Steve", "bad name!"), "not a name");
		assertEquals("Alex", AlertList.remove("Steve, Alex", "STEVE"));
		assertEquals("Alex", AlertList.remove("Alex", "Nobody"));
	}

	@Test
	void readsJoinLines() {
		assertEquals("Steve", AlertList.joinedName("Steve has joined (3/8)!"));
		assertEquals("Alex_2", AlertList.joinedName("Alex_2 has joined (12/16)!"));
		assertNull(AlertList.joinedName("[MVP+] Steve joined the lobby!"));
		assertNull(AlertList.joinedName("Steve: Steve has joined (3/8)!"));
	}

	@Test
	void reportsEachListedPlayerOncePerGame() {
		List<String> listed = Arrays.asList("Cheater1", "Cheater2");
		AlertList.Watch watch = new AlertList.Watch();
		// main lobby: many players, no game yet, nothing reported
		assertTrue(watch.check(Arrays.asList("Cheater1", "Someone"), false, listed, "Me").isEmpty());
		// a join line means a game's waiting lobby
		assertEquals("Cheater1", watch.onChatLine("cheater1 has joined (2/8)!", listed, "Me") == null ? null : "Cheater1");
		assertNull(watch.onChatLine("Someone has joined (3/8)!", listed, "Me"));
		assertEquals(Collections.singletonList("Cheater2"),
			watch.check(Arrays.asList("cheater1", "Cheater2", "Me"), false, listed, "Me"), "Cheater1 was already reported");
		assertTrue(watch.check(Arrays.asList("Cheater1", "Cheater2"), true, listed, "Me").isEmpty());
		// the next game reports them again
		watch.reset();
		assertFalse(watch.inGame());
		assertEquals(Arrays.asList("Cheater1", "Cheater2"), watch.check(Arrays.asList("Cheater1", "Cheater2"), true, listed, "Me"));
	}

	@Test
	void neverReportsYourself() {
		AlertList.Watch watch = new AlertList.Watch();
		assertNull(watch.onChatLine("Me has joined (1/8)!", Collections.singletonList("me"), "Me"));
	}

	@Test
	void forgetReportsAgainInTheSameGame() {
		List<String> listed = Collections.singletonList("Cheater1");
		AlertList.Watch watch = new AlertList.Watch();
		assertEquals(listed, watch.check(listed, true, listed, "Me"));
		watch.forget();
		assertTrue(watch.inGame());
		assertEquals(listed, watch.check(listed, false, listed, "Me"));
	}

	@Test
	void keepsNotesAboutPlayers() {
		String notes = AlertList.setNote("", "Steve", "fly, speed");
		assertEquals("Steve: fly, speed", notes);
		notes = AlertList.setNote(notes, "Alex", "teams | griefs");
		assertEquals("Steve: fly, speed | Alex: teams / griefs", notes, "the separator cannot be in a note");
		assertEquals("fly, speed", AlertList.noteFor(notes, "STEVE"));
		assertNull(AlertList.noteFor(notes, "Nobody"));
		notes = AlertList.setNote(notes, "steve", "reach");
		assertEquals("reach", AlertList.noteFor(notes, "Steve"), "one note per player, any case");
		notes = AlertList.setNote(notes, "Alex", "");
		assertNull(AlertList.noteFor(notes, "Alex"), "an empty note removes it");
		assertTrue(AlertList.parseNotes("bad entry | not a name!: x | Ok: fine").containsKey("ok"));
	}
}
