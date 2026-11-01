package net.yukulab.colorprogress.mixin;

import net.minecraft.world.inventory.StonecutterMenu;
import net.yukulab.colorprogress.restriction.FunctionalBlockRestrictions;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(StonecutterMenu.class)
public abstract class StonecutterMenuMixin {
	@Inject(method = "setupResultSlot", at = @At("TAIL"))
	private void colorprogress$guardStonecutterResult(int index, CallbackInfo ci) {
		FunctionalBlockRestrictions.clearLockedResult((StonecutterMenu)(Object)this);
	}
}
