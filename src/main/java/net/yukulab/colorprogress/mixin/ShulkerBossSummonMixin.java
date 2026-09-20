package net.yukulab.colorprogress.mixin;

import net.minecraft.world.entity.monster.Shulker;
import net.yukulab.colorprogress.boss.BossSummonSpawner;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(Shulker.class)
public abstract class ShulkerBossSummonMixin {
    @Inject(method = "teleportSomewhere", at = @At("HEAD"), cancellable = true)
    private void colorprogress$noSummonTeleport(CallbackInfoReturnable<Boolean> cir) {
        if (((Shulker) (Object) this).entityTags().contains(BossSummonSpawner.SUMMON_TAG)) cir.setReturnValue(false);
    }
}
