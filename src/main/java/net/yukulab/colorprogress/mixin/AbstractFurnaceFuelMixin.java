package net.yukulab.colorprogress.mixin;

import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.AbstractFurnaceBlockEntity;
import net.minecraft.world.level.block.entity.FuelValues;
import net.yukulab.colorprogress.restriction.RestrictionHooks;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(AbstractFurnaceBlockEntity.class)
public abstract class AbstractFurnaceFuelMixin {
	@Inject(method = "getBurnDuration", at = @At("HEAD"), cancellable = true)
	private void colorprogress$guardFuel(FuelValues fuelValues, ItemStack stack, CallbackInfoReturnable<Integer> cir) {
		AbstractFurnaceBlockEntity furnace = (AbstractFurnaceBlockEntity)(Object)this;
		if (furnace.getLevel() != null && !RestrictionHooks.isUsable(furnace.getLevel(), stack, "FUEL")) {
			cir.setReturnValue(0);
		}
	}
}
