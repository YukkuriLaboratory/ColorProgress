package net.yukulab.colorprogress.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.core.NonNullList;
import net.minecraft.core.component.DataComponents;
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
	@WrapOperation(method = "serverTick", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/block/entity/AbstractFurnaceBlockEntity;canBurn(Lnet/minecraft/core/NonNullList;ILnet/minecraft/world/item/ItemStack;)Z"))
	private static boolean colorprogress$guardCookingInputs(NonNullList<ItemStack> items, int maxStackSize, ItemStack result,
		Operation<Boolean> original, @Local(argsOnly = true) ServerLevel level) {
		return RestrictionHooks.isUsable(level, items.get(0), "CRAFTING")
			&& (!items.get(1).has(DataComponents.COOKING_FUEL) || RestrictionHooks.isUsable(level, items.get(1), "FUEL"))
			&& original.call(items, maxStackSize, result);
	}

	@Inject(method = "getBurnDuration(Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/world/item/ItemStack;)I", at = @At("HEAD"), cancellable = true)
	private void colorprogress$guardFuel(ServerLevel level, ItemStack stack, CallbackInfoReturnable<Integer> cir) {
		AbstractFurnaceBlockEntity furnace = (AbstractFurnaceBlockEntity)(Object)this;
		if (furnace.getLevel() != null && !RestrictionHooks.isUsable(furnace.getLevel(), stack, "FUEL")) {
			cir.setReturnValue(0);
		}
	}
}
