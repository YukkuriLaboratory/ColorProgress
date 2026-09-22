package net.yukulab.colorprogress.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import net.minecraft.world.entity.monster.illager.Illusioner;
import net.yukulab.colorprogress.boss.BossSummonSpawner;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;

/** Keep vanilla spell timing and target checks, but allow the boss summon at every difficulty. */
@Mixin(targets = "net.minecraft.world.entity.monster.illager.Illusioner$IllusionerBlindnessSpellGoal")
public abstract class BossIllusionerBlindnessMixin {
    @Shadow @Final private Illusioner this$0;

    @ModifyExpressionValue(method = "canUse", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/DifficultyInstance;isHarderThan(F)Z"))
    private boolean colorprogress$allowSummonedBlindness(boolean allowed) {
        return allowed || this.this$0.entityTags().contains(BossSummonSpawner.SUMMON_TAG);
    }
}
