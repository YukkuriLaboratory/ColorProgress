package net.yukulab.colorprogress.mixin;

import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.yukulab.colorprogress.bossdim.ModBossDimension;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(BlockItem.class)
public abstract class BossArenaBlockItemMixin {
	@Inject(method = "place", at = @At("HEAD"), cancellable = true)
	private void colorprogress$denyPlacement(BlockPlaceContext context, CallbackInfoReturnable<InteractionResult> cir) {
		if (ModBossDimension.isArena(context.getLevel())) {
			cir.setReturnValue(InteractionResult.FAIL);
		}
	}
}
