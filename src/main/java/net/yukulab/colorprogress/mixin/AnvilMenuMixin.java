package net.yukulab.colorprogress.mixin;

import net.minecraft.world.inventory.AnvilMenu;
import net.minecraft.world.item.ItemStack;
import net.yukulab.colorprogress.restriction.RestrictionHooks;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(AnvilMenu.class)
public abstract class AnvilMenuMixin {
	@Inject(method = "createResult", at = @At("TAIL"))
	private void colorprogress$guardAnvilResult(CallbackInfo ci) {
		AnvilMenu menu = (AnvilMenu)(Object)this;
		if (!RestrictionHooks.isUsable(menu.getSlot(0).getItem(), "ENCHANT")
			|| !RestrictionHooks.isUsable(menu.getSlot(1).getItem(), "ENCHANT")) {
			menu.getSlot(2).set(ItemStack.EMPTY);
		}
	}
}
