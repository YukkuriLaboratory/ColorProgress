package net.yukulab.colorprogress.mixin;

import net.minecraft.world.inventory.AnvilMenu;
import net.yukulab.colorprogress.restriction.FunctionalBlockRestrictions;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(AnvilMenu.class)
public abstract class AnvilMenuMixin {
	@Inject(method = "createResult", at = @At("TAIL"))
	private void colorprogress$guardAnvilResult(CallbackInfo ci) {
		FunctionalBlockRestrictions.clearLockedResult((AnvilMenu)(Object)this);
	}
}
