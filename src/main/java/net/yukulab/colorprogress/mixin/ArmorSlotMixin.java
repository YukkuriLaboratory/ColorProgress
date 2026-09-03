package net.yukulab.colorprogress.mixin;

import net.minecraft.world.inventory.ArmorSlot;
import net.minecraft.world.item.ItemStack;
import net.yukulab.colorprogress.restriction.RestrictionHooks;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(ArmorSlot.class)
public abstract class ArmorSlotMixin {
	@Inject(method = "mayPlace", at = @At("HEAD"), cancellable = true)
	private void colorprogress$guardArmorPlacement(ItemStack itemStack, CallbackInfoReturnable<Boolean> cir) {
		if (!RestrictionHooks.isUsable(itemStack, "EQUIP")) {
			cir.setReturnValue(false);
		}
	}
}
