package io.github.alexweber64.axolotlextras.mixin;

import io.github.alexweber64.axolotlextras.ExtrasModule;
import io.github.alexweber64.axolotlextras.bedwars.ArchMc;
import io.github.alexweber64.axolotlextras.bedwars.ArchStats;
import io.github.axolotlclient.bridge.AxoPlayerListEntry;
import io.github.axolotlclient.bridge.internal.PlatformImplInternal;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * On Arch MC, AxolotlClient's Bed Wars game reads each player's team from the letter in front of the tab name, which
 * Arch writes differently for Gray (see {@link ArchMc#hypixelTeamPrefix}). Only AxolotlClient's Bed Wars code reads
 * this name; the tab list itself is not changed. Applied after AxolotlClient's own version of the method.
 */
@Mixin(value = PlatformImplInternal.class, remap = false, priority = 1100)
public class ArchTeamPrefixMixin {

	@Inject(method = "getTabNameFor", at = @At("RETURN"), cancellable = true, require = 0)
	private static void axolotlextras$archGray(AxoPlayerListEntry player, CallbackInfoReturnable<String> cir) {
		if (cir.getReturnValue() != null && ExtrasModule.ARCH_BEDWARS.get() && ArchStats.onArch()) {
			cir.setReturnValue(ArchMc.hypixelTeamPrefix(cir.getReturnValue()));
		}
	}
}
