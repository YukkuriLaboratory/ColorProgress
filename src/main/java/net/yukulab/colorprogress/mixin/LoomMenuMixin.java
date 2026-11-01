package net.yukulab.colorprogress.mixin;

import net.minecraft.core.Holder;
import net.minecraft.world.inventory.LoomMenu;
import net.minecraft.world.level.block.entity.BannerPattern;
import net.yukulab.colorprogress.restriction.FunctionalBlockRestrictions;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(LoomMenu.class)
public abstract class LoomMenuMixin {
	@Inject(method = "setupResultSlot", at = @At("TAIL"))
	private void colorprogress$guardLoomResult(Holder<BannerPattern> pattern, CallbackInfo ci) {
		FunctionalBlockRestrictions.clearLockedResult((LoomMenu)(Object)this);
	}
}
