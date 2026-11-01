package net.yukulab.colorprogress.mixin;

import net.minecraft.world.inventory.GrindstoneMenu;
import net.yukulab.colorprogress.restriction.FunctionalBlockRestrictions;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(GrindstoneMenu.class)
public abstract class GrindstoneMenuMixin {
	@Inject(method = "createResult", at = @At("TAIL"))
	private void colorprogress$guardGrindstoneResult(CallbackInfo ci) {
		FunctionalBlockRestrictions.clearLockedResult((GrindstoneMenu)(Object)this);
	}
}
