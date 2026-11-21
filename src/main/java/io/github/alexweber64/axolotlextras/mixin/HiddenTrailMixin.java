package io.github.alexweber64.axolotlextras.mixin;

import io.github.alexweber64.axolotlextras.hacks.HackRenderer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.network.handler.ClientPlayNetworkHandler;
import net.minecraft.network.packet.s2c.play.BlockMiningProgressS2CPacket;
import net.minecraft.network.packet.s2c.play.ParticleS2CPacket;
import net.minecraft.network.packet.s2c.play.SoundEventS2CPacket;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Reads the sounds, particles and block breaking the server sends, for the Hidden Player Trail. Only reads them, they are
 * still handled as usual. Each handler first runs on the network thread and hands itself to the main thread, so only the
 * main thread run counts.
 */
@Mixin(ClientPlayNetworkHandler.class)
public class HiddenTrailMixin {

	@Inject(method = "handleSoundEvent", at = @At("HEAD"))
	private void axolotlextras$trailSound(SoundEventS2CPacket packet, CallbackInfo ci) {
		if (Minecraft.getInstance().isOnSameThread()) {
			HackRenderer.onServerSound(packet.getSound(), packet.getX(), packet.getY(), packet.getZ());
		}
	}

	@Inject(method = "handleParticle", at = @At("HEAD"))
	private void axolotlextras$trailParticle(ParticleS2CPacket packet, CallbackInfo ci) {
		if (Minecraft.getInstance().isOnSameThread()) {
			HackRenderer.onServerParticle(packet.getType(), packet.getX(), packet.getY(), packet.getZ());
		}
	}

	@Inject(method = "handleBlockMiningProgress", at = @At("HEAD"))
	private void axolotlextras$trailBreaking(BlockMiningProgressS2CPacket packet, CallbackInfo ci) {
		if (Minecraft.getInstance().isOnSameThread()) {
			HackRenderer.onBlockBreaking(packet.getPlayerId(), packet.getPos(), packet.getProgress());
		}
	}
}
