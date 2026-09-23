package net.yukulab.colorprogress.mixin;

import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.yukulab.colorprogress.boss.BossSummonTargeting;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(Mob.class)
public abstract class BossSummonTargetMixin {
    @Inject(method = "canAttack", at = @At("HEAD"), cancellable = true)
    private void colorprogress$onlyTargetPlayers(LivingEntity target, CallbackInfoReturnable<Boolean> cir) {
        Mob mob = (Mob) (Object) this;
        if (BossSummonTargeting.appliesTo(mob) && !BossSummonTargeting.isValidTarget(mob, target)) {
            cir.setReturnValue(false);
        }
    }

    @Inject(method = "serverAiStep", at = @At("HEAD"))
    private void colorprogress$repairSummonTargetsBeforeAttacking(CallbackInfo ci) {
        Mob mob = (Mob) (Object) this;
        if (BossSummonTargeting.appliesTo(mob)) BossSummonTargeting.maintainTarget(mob);
    }
}
