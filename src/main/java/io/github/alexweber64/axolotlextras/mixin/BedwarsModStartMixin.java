package io.github.alexweber64.axolotlextras.mixin;

import io.github.alexweber64.axolotlextras.ChatText;
import io.github.alexweber64.axolotlextras.ExtrasLog;
import io.github.alexweber64.axolotlextras.ExtrasModule;
import io.github.alexweber64.axolotlextras.bedwars.ArchMc;
import io.github.alexweber64.axolotlextras.bedwars.ArchStats;
import io.github.alexweber64.axolotlextras.bedwars.GameStartWatcher;
import io.github.axolotlclient.AxolotlClient;
import io.github.axolotlclient.modules.hypixel.bedwars.BedwarsGame;
import io.github.axolotlclient.modules.hypixel.bedwars.BedwarsMod;
import io.github.axolotlclient.bridge.events.types.ReceiveChatMessageEvent;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * AxolotlClient starts its Bed Wars game only on "Protect your bed and destroy the enemy beds.", which the Dreams modes
 * (Lucky Blocks and others) do not print, so its whole Bed Wars module stayed off there. This starts it on the banner
 * title as well (see {@link GameStartWatcher}), the same way AxolotlClient does: a countdown of 10 ticks, after which it
 * reads the teams from the tab list. AxolotlClient's own check then sees the countdown running and does nothing.
 */
@Mixin(value = BedwarsMod.class, remap = false)
public abstract class BedwarsModStartMixin {

	@Shadow
	protected BedwarsGame currentGame;

	@Shadow
	private int targetTick;

	@Shadow
	public abstract boolean isEnabled();

	@Unique
	private final GameStartWatcher axolotlextras$startWatcher = new GameStartWatcher();

	@Unique
	private final ArchMc.ChatTranslator axolotlextras$archChat = new ArchMc.ChatTranslator();

	@Inject(method = "onMessage", at = @At("HEAD"), require = 0)
	private void axolotlextras$startOnBanner(ReceiveChatMessageEvent event, CallbackInfo ci) {
		String line = ChatText.plain(event.getFormattedMessage());
		if (axolotlextras$startWatcher.onLine(line) && currentGame == null && isEnabled() && targetTick < 0) {
			targetTick = Minecraft.getInstance().gui.getTicks() + 10;
			ExtrasLog.LOGGER.info("[Extras] Bed Wars game start seen (" + axolotlextras$startWatcher.lastTitle() + ")");
		} else if (ExtrasModule.ARCH_BEDWARS.get() && ArchMc.isCountdownEnd(line) && currentGame == null && isEnabled()
			&& targetTick < 0 && ArchStats.onArch()) {
			// Arch prints no start banner: the game begins about a second after the countdown ends
			targetTick = Minecraft.getInstance().gui.getTicks() + 30;
			ExtrasLog.LOGGER.info("[Extras] Bed Wars game start seen (Arch MC countdown)");
		}
	}

	/**
	 * On Arch MC, AxolotlClient reads each chat line in Hypixel's wording (beds, eliminations, deaths, the end of the game),
	 * so it can follow the game. Only what AxolotlClient reads changes, not the chat that is shown.
	 */
	@ModifyVariable(method = "onMessage", at = @At(value = "STORE"), ordinal = 0, require = 0)
	private String axolotlextras$archWording(String rawMessage) {
		if (rawMessage == null || !ExtrasModule.ARCH_BEDWARS.get() || !ArchStats.onArch()) {
			return rawMessage;
		}
		return axolotlextras$archChat.toHypixel(rawMessage);
	}
}
