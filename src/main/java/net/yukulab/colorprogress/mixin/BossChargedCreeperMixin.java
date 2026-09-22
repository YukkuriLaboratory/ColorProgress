package net.yukulab.colorprogress.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.yukulab.colorprogress.boss.BossSummonSpawner;
import net.yukulab.colorprogress.bossdim.ModBossDimension;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Creeper.class)
public abstract class BossChargedCreeperMixin {
    @Shadow @Final private static EntityDataAccessor<Boolean> DATA_IS_IGNITED;
    @Shadow private int oldSwell;
    @Shadow private int swell;
    @Shadow private int explosionRadius;
    @Unique private static final int COLORPROGRESS_EXPLOSION_COOLDOWN = 100;
    @Unique private int colorprogress$explosionCooldown;
    @Unique private static final EntityDataAccessor<Boolean> COLORPROGRESS_WAITING =
            SynchedEntityData.defineId(Creeper.class, EntityDataSerializers.BOOLEAN);

    @Inject(method = "defineSynchedData", at = @At("TAIL"))
    private void colorprogress$defineWaitingState(SynchedEntityData.Builder builder, CallbackInfo ci) {
        builder.define(COLORPROGRESS_WAITING, false);
    }

    @Unique
    private boolean colorprogress$isProtectedSummon(Creeper creeper) {
        return creeper.isPowered() && ModBossDimension.isArena(creeper.level())
                && creeper.entityTags().contains(BossSummonSpawner.SUMMON_TAG);
    }

    @Unique
    private void colorprogress$resetFuse(Creeper creeper) {
        this.swell = 0;
        this.oldSwell = 0;
        creeper.setSwellDir(-1);
        creeper.getEntityData().set(DATA_IS_IGNITED, false);
    }

    @Inject(method = "explodeCreeper", at = @At("HEAD"), cancellable = true)
    private void colorprogress$surviveOwnExplosion(CallbackInfo ci) {
        Creeper creeper = (Creeper) (Object) this;
        if (!(creeper.level() instanceof ServerLevel level) || !colorprogress$isProtectedSummon(creeper)) return;
        ci.cancel();
        colorprogress$resetFuse(creeper);
        this.colorprogress$explosionCooldown = COLORPROGRESS_EXPLOSION_COOLDOWN;
        creeper.getEntityData().set(COLORPROGRESS_WAITING, true);
        // Explode without vanilla's death flag, lingering potion cloud, death effects or discard.
        level.explode(creeper, creeper.getX(), creeper.getY(), creeper.getZ(), this.explosionRadius * 2.0F,
                Level.ExplosionInteraction.MOB);
    }

    @Inject(method = "tick", at = @At("HEAD"))
    private void colorprogress$waitBeforeRearming(CallbackInfo ci) {
        Creeper creeper = (Creeper) (Object) this;
        if (creeper.level().isClientSide()) {
            // Swell direction alone only deflates the old 30-tick client fuse gradually.
            // Reset the local animation immediately when the server announces its cooldown.
            if (creeper.getEntityData().get(COLORPROGRESS_WAITING)) {
                this.swell = 0;
                this.oldSwell = 0;
            }
            return;
        }
        boolean waiting = this.colorprogress$explosionCooldown > 0 && colorprogress$isProtectedSummon(creeper);
        creeper.getEntityData().set(COLORPROGRESS_WAITING, waiting);
        if (waiting) {
            this.colorprogress$explosionCooldown--;
            colorprogress$resetFuse(creeper);
        }
    }

    @ModifyExpressionValue(method = "tick", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/entity/monster/Creeper;getSwellDir()I"))
    private int colorprogress$pauseWaitingFuse(int direction) {
        // Do not overwrite client entity data: the next priming direction can arrive
        // before the waiting flag clears, and must still be present when it does.
        return ((Creeper) (Object) this).getEntityData().get(COLORPROGRESS_WAITING) ? -1 : direction;
    }

    @Inject(method = "tick", at = @At("TAIL"))
    private void colorprogress$suppressAiPrimingDuringCooldown(CallbackInfo ci) {
        Creeper creeper = (Creeper) (Object) this;
        if (this.colorprogress$explosionCooldown > 0 && colorprogress$isProtectedSummon(creeper)) {
            // Keep SwellGoal's result from rearming the synchronized fuse during the wait.
            creeper.setSwellDir(-1);
        }
    }

    @Inject(method = "addAdditionalSaveData", at = @At("TAIL"))
    private void colorprogress$saveCooldown(ValueOutput output, CallbackInfo ci) {
        if (this.colorprogress$explosionCooldown > 0) {
            output.putInt("ColorProgressExplosionCooldown", this.colorprogress$explosionCooldown);
        }
    }

    @Inject(method = "readAdditionalSaveData", at = @At("TAIL"))
    private void colorprogress$loadCooldown(ValueInput input, CallbackInfo ci) {
        this.colorprogress$explosionCooldown = Math.clamp(
                input.getIntOr("ColorProgressExplosionCooldown", 0), 0, COLORPROGRESS_EXPLOSION_COOLDOWN);
        Creeper creeper = (Creeper) (Object) this;
        creeper.getEntityData().set(COLORPROGRESS_WAITING,
                this.colorprogress$explosionCooldown > 0 && colorprogress$isProtectedSummon(creeper));
    }
}
