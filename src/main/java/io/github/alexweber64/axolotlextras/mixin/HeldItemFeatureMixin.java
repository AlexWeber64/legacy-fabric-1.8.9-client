package io.github.alexweber64.axolotlextras.mixin;

import io.github.alexweber64.axolotlextras.ExtrasModule;
import net.minecraft.client.render.entity.layer.ItemInHandLayer;
import net.minecraft.client.render.platform.GlStateManager;
import net.minecraft.entity.living.LivingEntity;
import net.minecraft.entity.living.player.PlayerEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.item.UseAction;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 1.7 sword block pose, item part: while a player blocks, the sword is moved and turned the way 1.7 drew it. Ported from the
 * OldAnimations mod (AxolotlClient, LGPL-3.0).
 */
@Mixin(ItemInHandLayer.class)
public abstract class HeldItemFeatureMixin {

	@Inject(method = "render",
		at = @At(value = "INVOKE", target = "Lnet/minecraft/client/render/ItemInHandRenderer;render(Lnet/minecraft/entity/living/LivingEntity;Lnet/minecraft/item/ItemStack;Lnet/minecraft/client/resource/model/ModelTransformations$Type;)V"))
	private void axtras$oldBlockPose(LivingEntity entity, float limbAngle, float limbDistance, float tickDelta,
		float animationProgress, float headYaw, float headPitch, float scale, CallbackInfo ci) {
		if (!ExtrasModule.OLD_THIRD_PERSON.get() || !(entity instanceof PlayerEntity)) {
			return;
		}
		PlayerEntity player = (PlayerEntity) entity;
		ItemStack stack = player.getDisplayItemInHand();
		if (stack != null && player.hasItemInUse() && stack.getUseAction() == UseAction.BLOCK) {
			GlStateManager.translatef(0.05F, 0.0F, -0.1F);
			GlStateManager.rotatef(-50.0F, 0.0F, 1.0F, 0.0F);
			GlStateManager.rotatef(-10.0F, 1.0F, 0.0F, 0.0F);
			GlStateManager.rotatef(-60.0F, 0.0F, 0.0F, 1.0F);
		}
	}
}
