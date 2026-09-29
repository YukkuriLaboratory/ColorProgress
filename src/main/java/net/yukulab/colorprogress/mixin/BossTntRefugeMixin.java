package net.yukulab.colorprogress.mixin;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Explosion;
import net.yukulab.colorprogress.boss.BossTntWaves;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(Entity.class)
public abstract class BossTntRefugeMixin {
    @Inject(method = "ignoreExplosion", at = @At("HEAD"), cancellable = true)
    private void colorprogress$protectNarrowRefuge(Explosion explosion, CallbackInfoReturnable<Boolean> cir) {
        if ((Object) this instanceof Player player && BossTntWaves.protects(player, explosion)) {
            cir.setReturnValue(true);
        }
    }
}
