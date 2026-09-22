package net.yukulab.colorprogress.mixin;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.AbstractFurnaceBlockEntity;
import net.yukulab.colorprogress.restriction.RestrictionHooks;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(AbstractFurnaceBlockEntity.class)
public abstract class AbstractFurnaceFuelMixin {
	@Inject(method = "getBurnDuration(Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/world/item/ItemStack;)I", at = @At("HEAD"), cancellable = true)
	private void colorprogress$guardFuel(ServerLevel level, ItemStack stack, CallbackInfoReturnable<Integer> cir) {
		AbstractFurnaceBlockEntity furnace = (AbstractFurnaceBlockEntity)(Object)this;
		if (furnace.getLevel() != null && !RestrictionHooks.isUsable(furnace.getLevel(), stack, "FUEL")) {
			cir.setReturnValue(0);
		}
	}
}
