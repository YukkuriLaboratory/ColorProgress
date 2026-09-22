package net.yukulab.colorprogress.mixin;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.animal.fish.Pufferfish;
import net.yukulab.colorprogress.boss.BossSummonSpawner;
import net.yukulab.colorprogress.bossdim.ModBossDimension;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(LivingEntity.class)
public abstract class BossPufferfishResistanceMixin {
    @Inject(method = "hurtServer", at = @At("HEAD"), cancellable = true)
    private void colorprogress$keepSummonedFishAlive(ServerLevel level, DamageSource source, float damage,
            CallbackInfoReturnable<Boolean> cir) {
        LivingEntity entity = (LivingEntity) (Object) this;
        if (entity instanceof Pufferfish && ModBossDimension.isArena(level)
                && entity.entityTags().contains(BossSummonSpawner.SUMMON_TAG)
                && source.is(DamageTypeTags.IS_DROWNING)) cir.setReturnValue(false);
    }
}
