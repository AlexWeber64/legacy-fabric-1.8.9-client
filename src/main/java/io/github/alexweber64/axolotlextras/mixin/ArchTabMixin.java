package io.github.alexweber64.axolotlextras.mixin;

import io.github.alexweber64.axolotlextras.bedwars.ArchStats;
import net.minecraft.client.gui.overlay.PlayerTabOverlay;
import net.minecraft.client.network.PlayerInfo;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Arch MC: each player's FKDR after their name in the tab list, in the lobby and in game (see {@link ArchStats}). The
 * tab list measures its columns with the same name, so the column grows to fit.
 */
@Mixin(PlayerTabOverlay.class)
public class ArchTabMixin {

	@Inject(method = "getDisplayName", at = @At("RETURN"), cancellable = true, require = 0)
	private void axolotlextras$archFkdr(PlayerInfo info, CallbackInfoReturnable<String> cir) {
		if (info == null || cir.getReturnValue() == null || !ArchStats.active()) {
			return;
		}
		cir.setReturnValue(cir.getReturnValue() + ArchStats.suffixFor(info));
	}
}
