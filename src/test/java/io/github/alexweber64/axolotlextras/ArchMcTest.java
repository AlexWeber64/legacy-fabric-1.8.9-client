package io.github.alexweber64.axolotlextras;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

import io.github.alexweber64.axolotlextras.bedwars.ArchMc;
import org.junit.jupiter.api.Test;

class ArchMcTest {

	@Test
	void recognisesArchAddresses() {
		assertTrue(ArchMc.isArchAddress("gateway.arch.mc"));
		assertTrue(ArchMc.isArchAddress("gateway.arch.mc."));
		assertTrue(ArchMc.isArchAddress("Play.Arch.MC:25565"));
		assertTrue(ArchMc.isArchAddress("arch.mc"));
		assertFalse(ArchMc.isArchAddress("mc.hypixel.net"));
		assertFalse(ArchMc.isArchAddress("notarch.mc"));
		assertFalse(ArchMc.isArchAddress(null));
	}

	@Test
	void countdownEnd() {
		assertTrue(ArchMc.isCountdownEnd("The game starts in 1 second!"));
		assertFalse(ArchMc.isCountdownEnd("The game starts in 2 seconds!"));
	}

	@Test
	void translatesBannersAndDeathsFromRealLogs() {
		ArchMc.ChatTranslator t = new ArchMc.ChatTranslator();
		assertEquals("BED DESTRUCTION > Blue Bed was destroyed by ENEMY_ONE_1",
			t.toHypixel("BED DESTRUCTION » Blue Bed was destroyed by ENEMY_ONE_1"));
		assertEquals("TEAM ELIMINATED > Red Team has been eliminated!",
			t.toHypixel("TEAM ELIMINATED » Red Team has been eliminated!"));
		assertEquals("victim00ff was slain by KILLER_ONE.", t.toHypixel("victim00ff was slain by KILLER_ONE!"));
		assertEquals("victim_X_X was slain by KILLER_ONE. FINAL KILL!",
			t.toHypixel("victim_X_X was slain by KILLER_ONE! FINAL KILL!"));
		assertEquals("VICTIM_2 fell into the void.", t.toHypixel("VICTIM_2 fell into the void!"));
		assertEquals("victim9 was tragically backstabbed by KillerTwo. FINAL KILL!",
			t.toHypixel("victim9 was was tragically backstabbed by by KillerTwo! FINAL KILL!"));
		assertEquals("TestPlayer disconnected while fighting ENEMY_ONE_1. FINAL KILL!",
			t.toHypixel("TestPlayer disconnected while fighting ENEMY_ONE_1! FINAL KILL!"));
	}

	@Test
	void readsLinesWithColourCodesInTheText() {
		ArchMc.ChatTranslator t = new ArchMc.ChatTranslator();
		assertEquals("TEAM ELIMINATED > Yellow Team has been eliminated!",
			t.toHypixel("§r§f§lTEAM ELIMINATED §r§7»§r§f §r§eYellow Team§r§c has been eliminated!§r"));
		assertEquals("BED DESTRUCTION > White Bed was destroyed by TestPlayer 156",
			t.toHypixel("§r§f§lBED DESTRUCTION §r§7»§r§f §r§fWhite Bed§r§7 was destroyed by §r§dTestPlayer §6156§d§r"));
	}

	@Test
	void writesArchsGrayTeamTheWayAxolotlClientReadsIt() {
		// from latest.log, 2026-11-21: Gray players, then spectators
		assertEquals("§7§lS §7GrayPlayer77", ArchMc.hypixelTeamPrefix("§7§lG §7GrayPlayer77"));
		assertEquals("§7SpecPlayer_YT", ArchMc.hypixelTeamPrefix("§7§lS§7 §7SpecPlayer_YT"));
		// other teams and names without a letter stay as they are
		assertEquals("§a§lG §aTestPlayer", ArchMc.hypixelTeamPrefix("§a§lG §aTestPlayer"));
		assertEquals("§cR §cRedPlayer_98", ArchMc.hypixelTeamPrefix("§cR §cRedPlayer_98"));
		assertEquals("§7Guest_123", ArchMc.hypixelTeamPrefix("§7Guest_123"));
		assertEquals("§7Gary", ArchMc.hypixelTeamPrefix("§7Gary"));
	}

	@Test
	void leavesOtherLinesAlone() {
		ArchMc.ChatTranslator t = new ArchMc.ChatTranslator();
		for (String line : new String[] {"You have respawned!", "The game starts in 1 second!", "You purchased Wool x16.",
			"TestPlayer has joined (9/16)!", "[SHOUT] G ChatPlayer102: glhf", ""}) {
			assertEquals(line, t.toHypixel(line));
		}
	}

	@Test
	void turnsTheFirstTopKillerIntoHypixelsEndLine() {
		ArchMc.ChatTranslator t = new ArchMc.ChatTranslator();
		assertEquals("                                Top Killers:", t.toHypixel("                                Top Killers:"));
		assertEquals(" 1st Killer - TestPlayer - 12", t.toHypixel("                             1. TestPlayer - 12"));
		assertEquals("                               2. no_me - 2", t.toHypixel("                               2. no_me - 2"));
	}

	@Test
	void onlyMojangUuidsAreLookedUp() {
		assertTrue(ArchMc.isMojangUuid(UUID.fromString("069a79f4-44e9-4726-a5be-fca90e38aaf5")));
		assertFalse(ArchMc.isMojangUuid(UUID.nameUUIDFromBytes("OfflinePlayer:Guest_1".getBytes())));
		assertFalse(ArchMc.isMojangUuid(null));
	}

	@Test
	void addsFkdrAfterAListedName() {
		Map<String, String> fkdr = new LinkedHashMap<>();
		fkdr.put("TestPlayer", ArchMc.fkdrSuffix(new int[] {30, 12}));
		fkdr.put("no_me", ArchMc.fkdrSuffix(null));
		assertEquals("§7- §aTestPlayer §7FKDR: §72.50", ArchMc.withFkdr("§7- §aTestPlayer", fkdr));
		assertEquals("§7no_me §7FKDR: §7?", ArchMc.withFkdr("§7no_me", fkdr));
		// not a whole name, and lines that already have it
		assertEquals("TestPlayer123", ArchMc.withFkdr("TestPlayer123", fkdr));
		assertEquals("TestPlayer FKDR: 1.00", ArchMc.withFkdr("TestPlayer FKDR: 1.00", fkdr));
		assertEquals("Red Team", ArchMc.withFkdr("Red Team", Collections.emptyMap()));
	}
}
