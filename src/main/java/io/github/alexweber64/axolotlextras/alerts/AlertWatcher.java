package io.github.alexweber64.axolotlextras.alerts;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

import io.github.alexweber64.axolotlextras.ExtrasLog;
import io.github.alexweber64.axolotlextras.ExtrasModule;
import io.github.alexweber64.axolotlextras.hacks.HackRenderer;
import io.github.axolotlclient.AxolotlClient;
import io.github.axolotlclient.AxolotlClientConfig.impl.options.StringArrayOption;
import io.github.axolotlclient.AxolotlClientConfig.impl.options.StringOption;
import io.github.axolotlclient.modules.hypixel.bedwars.BedwarsMod;
import net.minecraft.client.Minecraft;
import net.minecraft.client.network.PlayerInfo;
import net.minecraft.text.LiteralText;

/**
 * Tells you when a player on one of your alert lists is in your game, when you join or when they do: a chat line, a
 * note on screen and a sound, once per player per game. There are two lists, hackers and other people, and each one
 * can also leave the game or queue another one by sending a command you choose. Everything is local: the lists are
 * never sent anywhere, and the only thing sent to the server is that leave or requeue command.
 *
 * <p>The lists are edited in AxolotlClient's options (Extras) or with the client-side chat command
 * {@code /alertlist}, which never reaches the server.
 */
public final class AlertWatcher {

	public static final String COMMAND = "/alertlist";
	private static final int CHECK_EVERY_TICKS = 10;
	/** Acts a moment after the alert, so the chat line is seen and a burst of joins sends one command. */
	private static final int ACTION_DELAY_TICKS = 20;

	/** One alert list, with its own memory of who was reported in this game. */
	private enum Kind {
		HACKERS("hackers", "hacker", "§c§l[Hacker alert] §r§c", ExtrasModule.ALERT_HACKERS, ExtrasModule.ALERT_HACKERS_ACTION),
		OTHERS("others", "other", "§e§l[Alert] §r§e", ExtrasModule.ALERT_OTHERS, ExtrasModule.ALERT_OTHERS_ACTION);

		final String plural;
		final String singular;
		final String prefix;
		final StringOption names;
		final StringArrayOption action;
		final AlertList.Watch watch = new AlertList.Watch();

		Kind(String plural, String singular, String prefix, StringOption names, StringArrayOption action) {
			this.plural = plural;
			this.singular = singular;
			this.prefix = prefix;
			this.names = names;
			this.action = action;
		}

		List<String> listed() {
			return AlertList.parse(names.get());
		}

		static Kind byWord(String word) {
			for (Kind k : values()) {
				if (k.plural.equals(word) || k.singular.equals(word)) {
					return k;
				}
			}
			return null;
		}
	}

	private static int ticks;
	private static int actIn = -1;
	private static String pendingCommand;
	private static boolean actedThisGame;

	private AlertWatcher() {
	}

	/** A new world: a new game, lobby or server. */
	public static void onWorldLoad() {
		for (Kind k : Kind.values()) {
			k.watch.reset();
		}
		actIn = -1;
		pendingCommand = null;
		actedThisGame = false;
	}

	public static void onChatLine(String plainLine) {
		if (!ExtrasModule.ALERT_LIST.get()) {
			return;
		}
		for (Kind k : Kind.values()) {
			String name = k.watch.onChatLine(plainLine, k.listed(), self());
			if (name != null) {
				alert(k, Collections.singletonList(name), gameRunning());
			}
		}
	}

	public static void tick(Minecraft client) {
		if (actIn > 0 && --actIn == 0) {
			send(client);
		}
		if (!ExtrasModule.ALERT_LIST.get() || client.player == null || client.getNetworkHandler() == null
			|| client.isSingleplayer() || ++ticks % CHECK_EVERY_TICKS != 0) {
			return;
		}
		List<String> present = null;
		boolean running = gameRunning();
		for (Kind k : Kind.values()) {
			List<String> listed = k.listed();
			if (listed.isEmpty()) {
				continue;
			}
			if (present == null) {
				present = new ArrayList<>();
				for (PlayerInfo info : client.getNetworkHandler().getOnlinePlayers()) {
					if (info.getProfile() != null && info.getProfile().getName() != null) {
						present.add(info.getProfile().getName());
					}
				}
			}
			List<String> found = k.watch.check(present, running, listed, self());
			if (!found.isEmpty()) {
				alert(k, found, running);
			}
		}
	}

	private static void alert(Kind kind, List<String> names, boolean running) {
		Minecraft client = Minecraft.getInstance();
		String who = String.join(", ", names);
		ExtrasLog.LOGGER.info("[Extras] Alert list: " + names.size() + " listed player(s) (" + kind.plural + ") in this game");
		if (client.gui != null) {
			client.gui.getChat().addMessage(new LiteralText(kind.prefix + who + (names.size() == 1 ? " is" : " are") + " in this game"));
			client.gui.setOverlayMessage((kind == Kind.HACKERS ? "§c" : "§e") + who + (names.size() == 1 ? " is" : " are") + " here", false);
		}
		if (ExtrasModule.ALERT_SOUND.get() && client.player != null) {
			client.player.playSound("note.pling", 1f, kind == Kind.HACKERS ? 0.6f : 1.2f);
		}
		String action = kind.action.get();
		String command = action.endsWith(".leave") ? ExtrasModule.ALERT_LEAVE_COMMAND.get()
			: action.endsWith(".requeue") ? ExtrasModule.ALERT_REQUEUE_COMMAND.get() : null;
		if (command == null || actedThisGame || actIn >= 0) {
			return;
		}
		if (running && !ExtrasModule.ALERT_LEAVE_IN_GAME.get()) {
			say("§7Not leaving: the game has started (\"Leave During A Game\" is off).");
			return;
		}
		pendingCommand = command;
		actIn = ACTION_DELAY_TICKS;
	}

	private static void send(Minecraft client) {
		actIn = -1;
		String command = pendingCommand == null ? "" : pendingCommand.trim();
		pendingCommand = null;
		if (client.player == null || command.isEmpty()) {
			return;
		}
		if (!command.startsWith("/")) {
			command = "/" + command;
		}
		actedThisGame = true;
		say("§7Sending " + command);
		client.player.sendChat(command);
	}

	/**
	 * The client-side command. Called for every chat line you send.
	 *
	 * @return true when it was an alert list command (and so must not be sent to the server)
	 */
	public static boolean handleCommand(String message) {
		if (message == null) {
			return false;
		}
		String[] parts = message.trim().split("\\s+");
		if (!parts[0].equalsIgnoreCase(COMMAND)) {
			return false;
		}
		String first = parts.length > 1 ? parts[1].toLowerCase(Locale.ROOT) : "help";
		if (first.equals("list")) {
			for (Kind k : Kind.values()) {
				List<String> names = k.listed();
				say(k.prefix + "§r§7" + k.plural + " (" + names.size() + ", " + actionName(k) + "): §f"
					+ (names.isEmpty() ? "none" : String.join(", ", names)));
			}
			return true;
		}
		Kind kind = Kind.byWord(first);
		if (kind == null) {
			say("§7" + COMMAND + " hackers add|remove <name> [more]  |  " + COMMAND + " others add|remove <name>  |  "
				+ COMMAND + " hackers|others clear  |  " + COMMAND + " list   (only on your PC, nothing is sent)");
			return true;
		}
		String action = parts.length > 2 ? parts[2].toLowerCase(Locale.ROOT) : "";
		String line = kind.names.get();
		if (action.equals("clear")) {
			kind.names.set("");
			saveConfig();
			say("§eThe " + kind.plural + " list is now empty.");
			return true;
		}
		if (!(action.equals("add") || action.equals("remove")) || parts.length < 4) {
			say("§7Usage: " + COMMAND + " " + kind.plural + " add|remove <name> [more names], or " + COMMAND + " "
				+ kind.plural + " clear");
			return true;
		}
		List<String> changed = new ArrayList<>();
		for (int i = 3; i < parts.length; i++) {
			String next = action.equals("add") ? AlertList.add(line, parts[i]) : AlertList.remove(line, parts[i]);
			if (!next.equals(line)) {
				changed.add(parts[i]);
				line = next;
			}
		}
		kind.names.set(line);
		saveConfig();
		if (changed.isEmpty()) {
			say("§7Nothing changed (" + (action.equals("add") ? "already listed, or not a name" : "not listed") + ").");
		} else {
			say((action.equals("add") ? "§aAdded to " : "§eRemoved from ") + kind.plural + ": " + String.join(", ", changed));
		}
		if (action.equals("add")) {
			// a player added while already in your game is reported right away
			kind.watch.forget();
		}
		return true;
	}

	private static String actionName(Kind k) {
		String a = k.action.get();
		return a.endsWith(".leave") ? "auto leave" : a.endsWith(".requeue") ? "auto requeue" : "alert only";
	}

	private static void say(String text) {
		Minecraft client = Minecraft.getInstance();
		if (client.gui != null) {
			client.gui.getChat().addMessage(new LiteralText("§7[Alert list] §r" + text));
		}
	}

	private static String self() {
		Minecraft client = Minecraft.getInstance();
		return client.player == null ? null : client.player.getGameProfile().getName();
	}

	private static boolean gameRunning() {
		try {
			return HackRenderer.gameRunning() || BedwarsMod.getInstance().inGame();
		} catch (RuntimeException e) {
			return HackRenderer.gameRunning();
		}
	}

	private static void saveConfig() {
		try {
			AxolotlClient.getInstance().getConfigManager().save();
		} catch (RuntimeException e) {
			ExtrasLog.LOGGER.error("[Extras] Could not save the config: " + e);
		}
	}
}
