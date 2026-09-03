package net.yukulab.colorprogress.mixin;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.monster.piglin.Piglin;
import net.minecraft.world.entity.monster.piglin.PiglinAi;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.yukulab.colorprogress.restriction.RestrictionHooks;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(PiglinAi.class)
public abstract class PiglinAiMixin {
	@Inject(method = "wantsToPickup", at = @At("HEAD"), cancellable = true)
	private static void colorprogress$guardPickup(Piglin piglin, ItemStack stack, CallbackInfoReturnable<Boolean> cir) {
		if (piglin != null && stack != null && !RestrictionHooks.isUsable(piglin.level(), stack, "PIGLIN")) {
			cir.setReturnValue(false);
		}
	}

	@Inject(method = "mobInteract", at = @At("HEAD"), cancellable = true)
	private static void colorprogress$guardBarter(
		ServerLevel level,
		Piglin piglin,
		Player player,
		InteractionHand hand,
		CallbackInfoReturnable<InteractionResult> cir
	) {
		if (level != null && player != null && hand != null && !RestrictionHooks.isUsable(level, player.getItemInHand(hand), "PIGLIN")) {
			cir.setReturnValue(InteractionResult.PASS);
		}
	}
}
