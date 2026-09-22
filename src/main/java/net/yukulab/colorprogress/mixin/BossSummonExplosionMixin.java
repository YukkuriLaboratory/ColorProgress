package net.yukulab.colorprogress.mixin;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.entity.monster.cubemob.Slime;
import net.minecraft.world.level.Explosion;
import net.yukulab.colorprogress.boss.BossSummonSpawner;
import net.yukulab.colorprogress.bossdim.ModBossDimension;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(Entity.class)
public abstract class BossSummonExplosionMixin {
    @Inject(method = "ignoreExplosion", at = @At("HEAD"), cancellable = true)
    private void colorprogress$protectExplosiveSummons(Explosion explosion, CallbackInfoReturnable<Boolean> cir) {
        Entity entity = (Entity) (Object) this;
        if (ModBossDimension.isArena(entity.level()) && entity.entityTags().contains(BossSummonSpawner.SUMMON_TAG)
                && (entity instanceof Slime || entity instanceof Creeper creeper && creeper.isPowered())) {
            cir.setReturnValue(true);
        }
    }
}
