package io.github.alexweber64.axolotlextras.mixin;

import java.util.List;
import java.util.Map;

import io.github.alexweber64.axolotlextras.bedwars.ArchMc;
import io.github.alexweber64.axolotlextras.bedwars.ArchStats;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screen.game.inventory.InventoryMenuScreen;
import net.minecraft.client.gui.screen.game.inventory.PlayerInventoryScreen;
import net.minecraft.entity.living.player.PlayerEntity;
import net.minecraft.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Arch MC: in a menu such as the team picker, a tooltip line with the name of a player from the tab list gets that
 * player's FKDR after it. Only in container menus, not in your own inventory.
 */
@Mixin(ItemStack.class)
public class ArchTooltipMixin {

	@Inject(method = "getTooltip", at = @At("RETURN"), require = 0)
	private void axolotlextras$archFkdr(PlayerEntity player, boolean advanced, CallbackInfoReturnable<List<String>> cir) {
		List<String> lines = cir.getReturnValue();
		Minecraft mc = Minecraft.getInstance();
		if (lines == null || lines.isEmpty() || !(mc.screen instanceof InventoryMenuScreen)
			|| mc.screen instanceof PlayerInventoryScreen || !ArchStats.active()) {
			return;
		}
		Map<String, String> fkdr = ArchStats.suffixesByName();
		try {
			for (int i = 0; i < lines.size(); i++) {
				lines.set(i, ArchMc.withFkdr(lines.get(i), fkdr));
			}
		} catch (UnsupportedOperationException ignored) {
			// a list that cannot be changed: leave the tooltip as it is
		}
	}
}
