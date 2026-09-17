package net.yukulab.colorprogress.mixin;

import com.llamalad7.mixinextras.injector.WrapWithCondition;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.gamerules.GameRules;
import net.yukulab.colorprogress.bossdim.ModBossDimension;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ServerPlayer.class)
public abstract class BossKeepInventoryMixin {
    @Shadow
    protected abstract void transferInventoryXpAndScore(Player oldPlayer);

    @WrapWithCondition(
        method = "die",
        at = @At(value = "INVOKE", target = "Lnet/minecraft/server/level/ServerPlayer;dropAllDeathLoot(Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/world/damagesource/DamageSource;)V")
    )
    private boolean colorprogress$dropOutsideArena(ServerPlayer player, ServerLevel level, DamageSource source) {
        return !ModBossDimension.isArena(level);
    }

    @Inject(method = "restoreFrom", at = @At("TAIL"))
    private void colorprogress$keepArenaInventoryAndXp(ServerPlayer oldPlayer, boolean restoreAll, CallbackInfo ci) {
        ServerPlayer player = (ServerPlayer) (Object) this;
        if (!restoreAll && ModBossDimension.isArena(oldPlayer.level())
            && !player.level().getGameRules().get(GameRules.KEEP_INVENTORY) && !oldPlayer.isSpectator()) {
            this.transferInventoryXpAndScore(oldPlayer);
        }
    }
}
