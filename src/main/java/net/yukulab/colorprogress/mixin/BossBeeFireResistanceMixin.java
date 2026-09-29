package net.yukulab.colorprogress.mixin;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.animal.bee.Bee;
import net.yukulab.colorprogress.boss.BossSummonSpawner;
import net.yukulab.colorprogress.bossdim.ModBossDimension;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(Entity.class)
public abstract class BossBeeFireResistanceMixin {
    @Inject(method = "fireImmune", at = @At("HEAD"), cancellable = true)
    private void colorprogress$protectSummonedBees(CallbackInfoReturnable<Boolean> cir) {
        Entity entity = (Entity) (Object) this;
        if (entity instanceof Bee && ModBossDimension.isArena(entity.level())
                && entity.entityTags().contains(BossSummonSpawner.SUMMON_TAG)) cir.setReturnValue(true);
    }
}
