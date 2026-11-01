package net.yukulab.colorprogress.mixin;

import net.minecraft.world.inventory.SmithingMenu;
import net.yukulab.colorprogress.restriction.FunctionalBlockRestrictions;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(SmithingMenu.class)
public abstract class SmithingMenuMixin {
	@Inject(method = "createResult", at = @At("TAIL"))
	private void colorprogress$guardSmithingResult(CallbackInfo ci) {
		FunctionalBlockRestrictions.clearLockedResult((SmithingMenu)(Object)this);
	}
}
