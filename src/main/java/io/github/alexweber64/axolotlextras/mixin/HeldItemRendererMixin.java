package io.github.alexweber64.axolotlextras.mixin;

import io.github.alexweber64.axolotlextras.ExtrasModule;
import net.minecraft.block.Block;
import net.minecraft.block.ChestBlock;
import net.minecraft.block.DispenserBlock;
import net.minecraft.block.FurnaceBlock;
import net.minecraft.block.PumpkinBlock;
import net.minecraft.client.Minecraft;
import net.minecraft.client.render.ItemInHandRenderer;
import net.minecraft.client.render.entity.ItemRenderer;
import net.minecraft.client.render.model.block.BakedModel;
import net.minecraft.client.render.platform.GlStateManager;
import net.minecraft.client.resource.model.ModelTransformations;
import net.minecraft.entity.living.LivingEntity;
import net.minecraft.item.BlockItem;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.Slice;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 1.7 visuals for the item in your hand: swinging while blocking, eating or drawing a bow, the 1.7 positions of items and
 * blocks, the bow pose and the fishing rod flip. Ported from the OldAnimations mod (AxolotlClient, LGPL-3.0), whose code
 * is written for other class names.
 */
@Mixin(ItemInHandRenderer.class)
public abstract class HeldItemRendererMixin {

	@Shadow
	@Final
	private Minecraft minecraft;

	@Shadow
	@Final
	private ItemRenderer renderer;

	@Shadow
	private ItemStack itemInHand;

	@Unique
	private float axtras$tickDelta;

	@Inject(method = "renderInFirstPerson", at = @At("HEAD"))
	private void axtras$rememberTickDelta(float tickDelta, CallbackInfo ci) {
		axtras$tickDelta = tickDelta;
	}

	/** Vanilla passes 0 as the swing progress while eating, blocking and drawing a bow, so the swing is not shown. */
	@ModifyArg(method = "renderInFirstPerson",
		at = @At(value = "INVOKE", target = "Lnet/minecraft/client/render/ItemInHandRenderer;applyFirstPersonTransform(FF)V"),
		slice = @Slice(
			from = @At(value = "INVOKE", target = "Lnet/minecraft/client/render/ItemInHandRenderer;applyConsuming(Lnet/minecraft/client/entity/living/player/ClientPlayerEntity;F)V"),
			to = @At(value = "INVOKE", target = "Lnet/minecraft/client/render/ItemInHandRenderer;applyBowNocking(FLnet/minecraft/client/entity/living/player/ClientPlayerEntity;)V")),
		index = 1)
	private float axtras$swingWhileUsing(float swingProgress) {
		if (ExtrasModule.OLD_BLOCK_HITTING.get() && minecraft.player != null) {
			return minecraft.player.getAttackAnimationProgress(axtras$tickDelta);
		}
		return swingProgress;
	}

	/** The 1.7 bow pose: the whole bow transformation is wrapped in two extra rotations. */
	@Redirect(method = "applyBowNocking",
		at = @At(value = "INVOKE", target = "Lnet/minecraft/client/render/platform/GlStateManager;scalef(FFF)V"))
	private void axtras$oldBowRotation(float x, float y, float z) {
		boolean on = ExtrasModule.OLD_FIRST_PERSON.get();
		if (on) {
			GlStateManager.rotatef(-335.0F, 0.0F, 0.0F, 1.0F);
			GlStateManager.rotatef(-50.0F, 0.0F, 1.0F, 0.0F);
		}
		GlStateManager.scalef(x, y, z);
		if (on) {
			GlStateManager.rotatef(50.0F, 0.0F, 1.0F, 0.0F);
			GlStateManager.rotatef(335.0F, 0.0F, 0.0F, 1.0F);
		}
	}

	/** Items that are flipped (the fishing rod) are turned around before the item is drawn. */
	@Inject(method = "renderInFirstPerson",
		at = @At(value = "INVOKE", target = "Lnet/minecraft/client/render/ItemInHandRenderer;render(Lnet/minecraft/entity/living/LivingEntity;Lnet/minecraft/item/ItemStack;Lnet/minecraft/client/resource/model/ModelTransformations$Type;)V"))
	private void axtras$rodFlip(float tickDelta, CallbackInfo ci) {
		if (ExtrasModule.OLD_FIRST_PERSON.get() && itemInHand != null && itemInHand.getItem().isFlippedWhenWielded()) {
			GlStateManager.rotatef(180.0F, 0.0F, 1.0F, 0.0F);
		}
	}

	/** The 1.7 position and size of the item in your hand. These are the 1.7 values, moved to fit the 1.8 item models. */
	@Inject(method = "render",
		at = @At(value = "INVOKE", target = "Lnet/minecraft/client/render/entity/ItemRenderer;renderItemInHand(Lnet/minecraft/item/ItemStack;Lnet/minecraft/entity/living/LivingEntity;Lnet/minecraft/client/resource/model/ModelTransformations$Type;)V"))
	private void axtras$oldPositions(LivingEntity entity, ItemStack stack, ModelTransformations.Type mode, CallbackInfo ci) {
		if (!ExtrasModule.OLD_FIRST_PERSON.get() || mode != ModelTransformations.Type.FIRST_PERSON) {
			return;
		}
		BakedModel model = renderer.getModelShaper().getModel(stack);
		Item item = stack.getItem();
		if (model != null && model.isCustomRenderer()) {
			// skulls and banners draw themselves; only the chest is turned
			if (item instanceof BlockItem && Block.byItem(item) instanceof ChestBlock) {
				GlStateManager.rotatef(-90.0F, 0.0F, 1.0F, 0.0F);
			}
			return;
		}
		if (renderer.isGui3d(stack)) {
			if (item instanceof BlockItem) {
				GlStateManager.rotatef(90.0F, 0.0F, 1.0F, 0.0F);
				Block block = Block.byItem(item);
				if (block instanceof FurnaceBlock || block instanceof DispenserBlock || block instanceof PumpkinBlock) {
					GlStateManager.rotatef(180.0F, 0.0F, 1.0F, 0.0F);
				}
			}
		} else {
			GlStateManager.translatef(0.0F, -0.3F, 0.0F);
			GlStateManager.scalef(1.5F, 1.5F, 1.5F);
			GlStateManager.rotatef(50.0F, 0.0F, 1.0F, 0.0F);
			GlStateManager.rotatef(335.0F, 0.0F, 0.0F, 1.0F);
			GlStateManager.translatef(-0.9375F, -0.0625F, 0.0F);
			GlStateManager.translatef(0.5F, 0.5F, 0.25F);
			GlStateManager.rotatef(180.0F, 0.0F, 1.0F, 0.0F);
			GlStateManager.translatef(0.0F, 0.0F, 0.28125F);
		}
	}
}
