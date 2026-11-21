package io.github.alexweber64.axolotlextras.mixin;

import io.github.alexweber64.axolotlextras.ExtrasModule;
import io.github.alexweber64.axolotlextras.ui.MenuSkin;
import net.minecraft.client.gui.widget.ListWidget;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Scrolling lists (AxolotlClient's option pages, the server list, resource packs and so on) draw a black bar with a grey
 * handle. The restyled bar is drawn over it once the list is done, with the same geometry.
 */
@Mixin(ListWidget.class)
public abstract class ListWidgetMixin {

	@Shadow
	protected int minY;
	@Shadow
	protected int maxY;
	@Shadow
	protected float scrollAmount;
	@Shadow
	protected boolean visible;

	@Shadow
	public abstract int getMaxScroll();

	@Shadow
	protected abstract int getHeight();

	@Shadow
	protected abstract int getScrollbarPosition();

	@Inject(method = "render", at = @At("TAIL"))
	private void axolotlextras$modernScrollbar(int mouseX, int mouseY, float delta, CallbackInfo ci) {
		if (!ExtrasModule.MODERN_MENUS.get() || !visible) {
			return;
		}
		int maxScroll = getMaxScroll();
		if (maxScroll <= 0) {
			return;
		}
		int height = maxY - minY;
		int handle = height * height / getHeight();
		handle = Math.max(32, Math.min(handle, height - 8));
		int handleTop = (int) scrollAmount * (height - handle) / maxScroll + minY;
		if (handleTop < minY) {
			handleTop = minY;
		}
		int x = getScrollbarPosition();
		boolean hovered = mouseX >= x && mouseX < x + 6 && mouseY >= minY && mouseY < maxY;
		MenuSkin.scrollbar(x, minY, maxY, handleTop, handle, hovered);
	}
}
