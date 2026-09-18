package net.yukulab.colorprogress.mixin;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.yukulab.colorprogress.boss.BossSummonSpawner;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(LivingEntity.class)
public abstract class BossSummonLootMixin {
    @Inject(method = "dropAllDeathLoot", at = @At("HEAD"), cancellable = true)
    private void colorprogress$noSummonLoot(ServerLevel level, DamageSource source, CallbackInfo ci) {
        if (((LivingEntity) (Object) this).entityTags().contains(BossSummonSpawner.SUMMON_TAG)) ci.cancel();
    }
}
