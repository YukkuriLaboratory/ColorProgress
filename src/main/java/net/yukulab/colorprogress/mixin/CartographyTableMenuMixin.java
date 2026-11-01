package net.yukulab.colorprogress.mixin;

import net.minecraft.world.inventory.CartographyTableMenu;
import net.minecraft.world.item.ItemStack;
import net.yukulab.colorprogress.restriction.FunctionalBlockRestrictions;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(CartographyTableMenu.class)
public abstract class CartographyTableMenuMixin {
	@Inject(method = "setupResultSlot", at = @At("TAIL"))
	private void colorprogress$guardCartographyResult(ItemStack map, ItemStack addition, ItemStack result, CallbackInfo ci) {
		FunctionalBlockRestrictions.clearLockedResult((CartographyTableMenu)(Object)this);
	}
}
