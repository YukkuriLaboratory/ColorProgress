package net.yukulab.colorprogress.mixin;

import net.minecraft.world.entity.animal.bee.Bee;
import net.yukulab.colorprogress.boss.BossSummonSpawner;
import net.yukulab.colorprogress.bossdim.ModBossDimension;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Bee.class)
public abstract class BossBeeStingMixin {
	private static boolean colorprogress$isArenaSummon(Bee bee) {
		return ModBossDimension.isArena(bee.level()) && bee.entityTags().contains(BossSummonSpawner.SUMMON_TAG);
	}

	@Inject(method = "setHasStung(Z)V", at = @At("HEAD"), cancellable = true)
	private void colorprogress$summonedBeesKeepStinger(boolean hasStung, CallbackInfo ci) {
		Bee bee = (Bee) (Object) this;
		if (hasStung && colorprogress$isArenaSummon(bee)) ci.cancel();
	}

	@Redirect(
		method = "doHurtTarget",
		at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/animal/bee/Bee;stopBeingAngry()V")
	)
	private void colorprogress$summonedBeesStayAngry(Bee bee) {
		if (!colorprogress$isArenaSummon(bee)) bee.stopBeingAngry();
	}
}
