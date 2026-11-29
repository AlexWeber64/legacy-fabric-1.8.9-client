package io.github.alexweber64.axolotlextras.mixin;

import io.github.alexweber64.axolotlextras.alerts.AlertWatcher;
import net.minecraft.client.gui.overlay.PlayerTabOverlay;
import net.minecraft.client.network.PlayerInfo;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Marks players on the alert lists in the tab list (see {@link AlertWatcher#tabMark}). Only what the tab list shows
 * changes: AxolotlClient reads teams from its own copy of the name, so the Bed Wars features are not affected.
 */
@Mixin(PlayerTabOverlay.class)
public class AlertTabMixin {

	@Inject(method = "getDisplayName", at = @At("RETURN"), cancellable = true, require = 0)
	private void axolotlextras$alertMark(PlayerInfo info, CallbackInfoReturnable<String> cir) {
		if (info == null || info.getProfile() == null || cir.getReturnValue() == null) {
			return;
		}
		String mark = AlertWatcher.tabMark(info.getProfile().getName());
		if (!mark.isEmpty()) {
			cir.setReturnValue(mark + cir.getReturnValue());
		}
	}
}
