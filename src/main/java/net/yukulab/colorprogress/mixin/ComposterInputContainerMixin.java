package net.yukulab.colorprogress.mixin;

import net.minecraft.core.Direction;
import net.minecraft.world.Container;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.yukulab.colorprogress.restriction.RestrictionHooks;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(targets = "net.minecraft.world.level.block.ComposterBlock$InputContainer")
public abstract class ComposterInputContainerMixin {
	@Shadow @Final private LevelAccessor level;

	@Inject(method = "canPlaceItemThroughFace", at = @At("HEAD"), cancellable = true)
	private void colorprogress$guardHopperInput(int slot, ItemStack stack, Direction direction, CallbackInfoReturnable<Boolean> cir) {
		if (this.level instanceof Level world && !RestrictionHooks.isUsable(world, stack, "CRAFTING")) {
			cir.setReturnValue(false);
		}
	}

	@Inject(method = "setChanged", at = @At("HEAD"), cancellable = true)
	private void colorprogress$guardStoredInput(CallbackInfo ci) {
		ItemStack stack = ((Container)(Object)this).getItem(0);
		if (this.level instanceof Level world && !RestrictionHooks.isUsable(world, stack, "CRAFTING")) {
			ci.cancel();
		}
	}
}
