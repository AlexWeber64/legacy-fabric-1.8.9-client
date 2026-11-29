package io.github.alexweber64.axolotlextras.mixin;

import io.github.alexweber64.axolotlextras.alerts.AlertWatcher;
import net.minecraft.client.entity.living.player.LocalClientPlayerEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Keeps the client-side {@code /alertlist} command on your PC: it is handled here and never sent to the server. */
@Mixin(LocalClientPlayerEntity.class)
public class AlertCommandMixin {

	@Inject(method = "sendChat", at = @At("HEAD"), cancellable = true)
	private void axolotlextras$alertList(String message, CallbackInfo ci) {
		if (AlertWatcher.handleCommand(message)) {
			ci.cancel();
		}
	}
}
