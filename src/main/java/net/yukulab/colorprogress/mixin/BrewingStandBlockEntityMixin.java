package net.yukulab.colorprogress.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.component.DataComponents;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BrewingStandBlockEntity;
import net.yukulab.colorprogress.restriction.RestrictionHooks;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(BrewingStandBlockEntity.class)
public abstract class BrewingStandBlockEntityMixin {
	@WrapOperation(method = "serverTick", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/item/ItemStack;get(Lnet/minecraft/core/component/DataComponentType;)Ljava/lang/Object;"))
	private static Object colorprogress$guardBrewingFuel(ItemStack stack, DataComponentType<?> component,
		Operation<Object> original, @Local(argsOnly = true) ServerLevel level) {
		return RestrictionHooks.isUsable(level, stack, "FUEL") ? original.call(stack, component) : null;
	}

	@Inject(method = "isBrewable", at = @At("HEAD"), cancellable = true)
	private static void colorprogress$guardBrewingInputs(ServerLevel level, BrewingStandBlockEntity entity,
		CallbackInfoReturnable<Boolean> cir) {
		for (int slot = 0; slot < 4; slot++) {
			if (!RestrictionHooks.isUsable(level, entity.getItem(slot), "CRAFTING")) {
				cir.setReturnValue(false);
				return;
			}
		}
		if (entity.getItem(4).has(DataComponents.BREWING_FUEL)
			&& !RestrictionHooks.isUsable(level, entity.getItem(4), "FUEL")) {
			cir.setReturnValue(false);
		}
	}
}
