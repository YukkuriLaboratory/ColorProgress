package net.yukulab.colorprogress.mixin;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.DispenserBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.yukulab.colorprogress.bossdim.ModBossDimension;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(DispenserBlock.class)
public abstract class BossArenaDispenserMixin {
	@Inject(method = "dispenseFrom", at = @At("HEAD"), cancellable = true)
	private void colorprogress$denyDispense(ServerLevel level, BlockState state, BlockPos pos, CallbackInfo ci) {
		if (ModBossDimension.isArena(level)) {
			ci.cancel();
		}
	}
}
