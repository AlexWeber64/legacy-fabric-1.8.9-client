package io.github.alexweber64.axolotlextras.mixin;

import io.github.alexweber64.axolotlextras.hacks.HackRenderer;
import io.github.alexweber64.axolotlextras.lyrics.Lyrics;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GameGui;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Draws the hack labels at the start of the HUD, so the hotbar, chat and HUD modules stay on top of them. At the very
 * start of the method the 3D camera is still set, so the handler sets up the flat 2D view first; otherwise labels drawn
 * there land somewhere off screen.
 */
@Mixin(GameGui.class)
public class HackHudMixin {

	@Inject(method = "render(F)V", at = @At("HEAD"))
	private void axolotlextras$hacksLabels(float tickDelta, CallbackInfo ci) {
		// OneClient's mods wrap this method, so a hook on its own setupGuiState() call is never reached. Setting up the
		// flat 2D view here does the same job (the method sets it up again right after, which is harmless).
		Minecraft.getInstance().gameRenderer.setupGuiState();
		HackRenderer.renderOverlay();
		Lyrics.renderHud();
	}
}
