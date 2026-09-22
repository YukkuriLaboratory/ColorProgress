package net.yukulab.colorprogress.mixin;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.PrimedTnt;
import net.minecraft.world.phys.Vec3;
import net.yukulab.colorprogress.boss.BossSummonSpawner;
import net.yukulab.colorprogress.bossdim.ModBossDimension;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Entity.class)
public abstract class BossTntTrajectoryMixin {
    @Inject(method = "pushFromExplosion", at = @At("HEAD"), cancellable = true)
    private void colorprogress$keepTntRefuges(Vec3 impulse, CallbackInfo ci) {
        Entity entity = (Entity) (Object) this;
        // A neighboring detonation must not kick scheduled TNT into the visible refuge.
        if (entity instanceof PrimedTnt && ModBossDimension.isArena(entity.level())
                && entity.entityTags().contains(BossSummonSpawner.SUMMON_TAG)) ci.cancel();
    }
}
