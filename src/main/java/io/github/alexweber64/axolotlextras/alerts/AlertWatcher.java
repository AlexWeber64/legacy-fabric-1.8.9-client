package io.github.alexweber64.axolotlextras.alerts;

import java.util.ArrayList;
import java.util.List;

import io.github.alexweber64.axolotlextras.ExtrasLog;
import io.github.alexweber64.axolotlextras.ExtrasModule;
import io.github.alexweber64.axolotlextras.hacks.HackRenderer;
import io.github.axolotlclient.AxolotlClient;
import io.github.axolotlclient.modules.hypixel.bedwars.BedwarsMod;
import net.minecraft.client.Minecraft;
import net.minecraft.client.network.PlayerInfo;
import net.minecraft.text.LiteralText;

/**
 * Tells you when a player on your alert list is in your game, when you join or when they do: a chat line, a note on
 * screen and a sound, once per player per game. Optionally it leaves by sending a command you choose (for example
 * "/lobby", or a "/play" command to queue the next game). Everything is local: the list is never sent anywhere, and
 * the only thing sent to the server is that leave command.
 *
 * <p>The list is edited in AxolotlClient's options (Extras, "Alert List Players") or with the client-side chat
 * command {@code /alertlist}, which never reaches the server.
 */
public final class AlertWatcher {

	public static final String COMMAND = "/alertlist";
	private static final int CHECK_EVERY_TICKS = 10;
	/** Leaves a moment after the alert, so the chat line is seen and a burst of joins sends one command. */
	private static final int LEAVE_DELAY_TICKS = 20;

	private static final AlertList.Watch WATCH = new AlertList.Watch();
	private static int ticks;
	private static int leaveIn = -1;
	private static boolean leftThisGame;

	private AlertWatcher() {
	}

	/** A new world: a new game, lobby or server. */
	public static void onWorldLoad() {
		WATCH.reset();
		leaveIn = -1;
		leftThisGame = false;
	}

	public static void onChatLine(String plainLine) {
		if (!ExtrasModule.ALERT_LIST.get()) {
			return;
		}
		String name = WATCH.onChatLine(plainLine, listed(), self());
		if (name != null) {
			alert(java.util.Collections.singletonList(name), false);
		}
	}

	public static void tick(Minecraft client) {
		if (leaveIn > 0 && --leaveIn == 0) {
			leave(client);
		}
		if (!ExtrasModule.ALERT_LIST.get() || client.player == null || client.getNetworkHandler() == null
			|| client.isSingleplayer() || ++ticks % CHECK_EVERY_TICKS != 0) {
			return;
		}
		List<String> listed = listed();
		if (listed.isEmpty()) {
			return;
		}
		List<String> present = new ArrayList<>();
		for (PlayerInfo info : client.getNetworkHandler().getOnlinePlayers()) {
			if (info.getProfile() != null && info.getProfile().getName() != null) {
				present.add(info.getProfile().getName());
			}
		}
		boolean running = gameRunning();
		List<String> found = WATCH.check(present, running, listed, self());
		if (!found.isEmpty()) {
			alert(found, running);
		}
	}

	private static void alert(List<String> names, boolean running) {
		Minecraft client = Minecraft.getInstance();
		String who = String.join(", ", names);
		String text = "§c§l[Alert list] §r§c" + who + (names.size() == 1 ? " is" : " are") + " in this game";
		ExtrasLog.LOGGER.info("[Extras] Alert list: " + names.size() + " listed player(s) in this game");
		if (client.gui != null) {
			client.gui.getChat().addMessage(new LiteralText(text));
			client.gui.setOverlayMessage("§c" + who + " is here", false);
		}
		if (ExtrasModule.ALERT_SOUND.get() && client.player != null) {
			client.player.playSound("note.pling", 1f, 0.6f);
		}
		boolean allowed = !running || ExtrasModule.ALERT_LEAVE_IN_GAME.get();
		if (ExtrasModule.ALERT_AUTO_LEAVE.get() && !leftThisGame && leaveIn < 0) {
			if (allowed) {
				leaveIn = LEAVE_DELAY_TICKS;
			} else if (client.gui != null) {
				client.gui.getChat().addMessage(new LiteralText(
					"§7[Alert list] Not leaving: the game has started (\"Auto Leave During A Game\" is off)."));
			}
		}
	}

	private static void leave(Minecraft client) {
		leaveIn = -1;
		String command = ExtrasModule.ALERT_LEAVE_COMMAND.get();
		if (client.player == null || command == null || command.trim().isEmpty()) {
			return;
		}
		command = command.trim();
		if (!command.startsWith("/")) {
			command = "/" + command;
		}
		leftThisGame = true;
		client.gui.getChat().addMessage(new LiteralText("§7[Alert list] Leaving: " + command));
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
		String line = ExtrasModule.ALERT_PLAYERS.get();
		String action = parts.length > 1 ? parts[1].toLowerCase(java.util.Locale.ROOT) : "help";
		List<String> changed = new ArrayList<>();
		switch (action) {
			case "add":
			case "remove":
				for (int i = 2; i < parts.length; i++) {
					String next = action.equals("add") ? AlertList.add(line, parts[i]) : AlertList.remove(line, parts[i]);
					if (!next.equals(line)) {
						changed.add(parts[i]);
						line = next;
					}
				}
				if (parts.length < 3) {
					say("§7Usage: " + COMMAND + " " + action + " <name> [more names]");
					return true;
				}
				ExtrasModule.ALERT_PLAYERS.set(line);
				saveConfig();
				say(changed.isEmpty() ? "§7Nothing changed (" + (action.equals("add") ? "already listed, or not a name" : "not listed") + ")."
					: (action.equals("add") ? "§aAdded: " : "§eRemoved: ") + String.join(", ", changed));
				if (action.equals("add")) {
					// a player added while already in your game is reported right away
					WATCH.forget();
				}
				return true;
			case "list":
				List<String> names = AlertList.parse(line);
				say(names.isEmpty() ? "§7The alert list is empty." : "§7Alert list (" + names.size() + "): §f" + String.join(", ", names));
				return true;
			case "clear":
				ExtrasModule.ALERT_PLAYERS.set("");
				saveConfig();
				say("§eThe alert list is now empty.");
				return true;
			default:
				say("§7" + COMMAND + " add <name> | remove <name> | list | clear  (only on your PC, nothing is sent)");
				return true;
		}
	}

	private static void say(String text) {
		Minecraft client = Minecraft.getInstance();
		if (client.gui != null) {
			client.gui.getChat().addMessage(new LiteralText("§c[Alert list] §r" + text));
		}
	}

	private static List<String> listed() {
		return AlertList.parse(ExtrasModule.ALERT_PLAYERS.get());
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
