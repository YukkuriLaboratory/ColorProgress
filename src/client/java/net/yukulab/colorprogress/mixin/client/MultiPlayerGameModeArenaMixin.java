package net.yukulab.colorprogress.mixin.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.MultiPlayerGameMode;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.yukulab.colorprogress.bossdim.ModBossDimension;
import net.yukulab.colorprogress.restriction.ArenaThrowables;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Boss arena right click handling for a crosshair that points at a block.
 *
 * <p>Blocks can be neither placed nor interacted with in the arena, but throwables must still fly. The
 * server rejects every use-on-block packet in the arena, and vanilla {@code Minecraft.startUseItem} ends
 * the whole hand loop on a FAIL result, which also starves the off hand. Instead the block use is skipped
 * (no packet, no prediction) and control falls through to the regular item use: throwables then go
 * through {@code ServerboundUseItemPacket}, which carries the current yaw/pitch, and everything else is
 * rejected here so the loop moves on to the next hand.
 */
@Mixin(MultiPlayerGameMode.class)
public abstract class MultiPlayerGameModeArenaMixin {
	@Inject(method = "useItemOn", at = @At("HEAD"), cancellable = true)
	private void colorprogress$skipBlockUseInArena(LocalPlayer player, InteractionHand hand, BlockHitResult blockHit, CallbackInfoReturnable<InteractionResult> cir) {
		if (!player.isSpectator() && ModBossDimension.isArena(player.level())) {
			cir.setReturnValue(InteractionResult.PASS);
		}
	}

	@Inject(method = "useItem", at = @At("HEAD"), cancellable = true)
	private void colorprogress$onlyThrowablesAtBlocksInArena(Player player, InteractionHand hand, CallbackInfoReturnable<InteractionResult> cir) {
		HitResult hit = Minecraft.getInstance().hitResult;
		if (hit != null && hit.getType() == HitResult.Type.BLOCK
			&& ModBossDimension.isArena(player.level())
			&& !ArenaThrowables.INSTANCE.isThrowable(player.getItemInHand(hand))) {
			cir.setReturnValue(InteractionResult.FAIL);
		}
	}
}
