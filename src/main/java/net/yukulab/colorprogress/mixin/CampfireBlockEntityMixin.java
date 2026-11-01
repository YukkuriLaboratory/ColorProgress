package net.yukulab.colorprogress.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.CampfireBlockEntity;
import net.yukulab.colorprogress.restriction.RestrictionHooks;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(CampfireBlockEntity.class)
public abstract class CampfireBlockEntityMixin {
	@WrapOperation(method = "cookTick", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/item/ItemStack;isEmpty()Z"))
	private static boolean colorprogress$skipLockedCookingInput(ItemStack stack, Operation<Boolean> original,
		@Local(argsOnly = true) ServerLevel level) {
		return original.call(stack) || !RestrictionHooks.isUsable(level, stack, "CRAFTING");
	}
}
