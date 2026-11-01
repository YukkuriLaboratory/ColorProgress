package net.yukulab.colorprogress.mixin;

import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.ComposterBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.yukulab.colorprogress.restriction.RestrictionHooks;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(ComposterBlock.class)
public abstract class ComposterBlockMixin {
	@Inject(method = "useItemOn", at = @At("HEAD"), cancellable = true)
	private void colorprogress$guardComposting(ItemStack stack, BlockState state, Level level, BlockPos pos,
		Player player, InteractionHand hand, BlockHitResult hit, CallbackInfoReturnable<InteractionResult> cir) {
		if (state.getValue(ComposterBlock.LEVEL) < 7 && stack.has(DataComponents.COMPOSTABLE)
			&& !RestrictionHooks.isUsable(level, stack, "CRAFTING")) {
			cir.setReturnValue(InteractionResult.FAIL);
		}
	}

	@Inject(method = "insertItem", at = @At("HEAD"), cancellable = true)
	private static void colorprogress$guardAutomaticComposting(Entity source, BlockState state, ServerLevel level,
		ItemStack stack, BlockPos pos, CallbackInfoReturnable<BlockState> cir) {
		if (!RestrictionHooks.isUsable(level, stack, "CRAFTING")) {
			cir.setReturnValue(state);
		}
	}
}
