package net.yukulab.colorprogress.mixin;

import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.yukulab.colorprogress.restriction.RestrictionHooks;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(BlockBehaviour.BlockStateBase.class)
public abstract class BlockStateBaseMixin {
	@Inject(method = "useItemOn", at = @At("HEAD"), cancellable = true)
	private void colorprogress$guardItemInteraction(
		ItemStack stack,
		Level level,
		Player player,
		InteractionHand hand,
		BlockHitResult hitResult,
		CallbackInfoReturnable<InteractionResult> cir
	) {
		BlockState state = (BlockState)(Object)this;
		if (!RestrictionHooks.isBlockInteractable(level, state)) {
			cir.setReturnValue(InteractionResult.PASS);
		}
	}

	@Inject(method = "useWithoutItem", at = @At("HEAD"), cancellable = true)
	private void colorprogress$guardEmptyHandInteraction(
		Level level,
		Player player,
		BlockHitResult hitResult,
		CallbackInfoReturnable<InteractionResult> cir
	) {
		BlockState state = (BlockState)(Object)this;
		if (!RestrictionHooks.isBlockInteractable(level, state)) {
			cir.setReturnValue(InteractionResult.PASS);
		}
	}
}
