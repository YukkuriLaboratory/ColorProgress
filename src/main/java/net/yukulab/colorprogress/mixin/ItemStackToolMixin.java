package net.yukulab.colorprogress.mixin;

import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import net.yukulab.colorprogress.restriction.RestrictionHooks;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(ItemStack.class)
public abstract class ItemStackToolMixin {
	@Inject(method = "getDestroySpeed", at = @At("HEAD"), cancellable = true)
	private void colorprogress$guardDestroySpeed(BlockState state, CallbackInfoReturnable<Float> cir) {
		ItemStack stack = (ItemStack)(Object)this;
		if (!RestrictionHooks.isUsable(stack, "TOOL")) {
			cir.setReturnValue(1.0F);
		}
	}

	@Inject(method = "isCorrectToolForDrops", at = @At("HEAD"), cancellable = true)
	private void colorprogress$guardCorrectTool(BlockState state, CallbackInfoReturnable<Boolean> cir) {
		ItemStack stack = (ItemStack)(Object)this;
		if (!RestrictionHooks.isUsable(stack, "TOOL")) {
			cir.setReturnValue(false);
		}
	}
}
