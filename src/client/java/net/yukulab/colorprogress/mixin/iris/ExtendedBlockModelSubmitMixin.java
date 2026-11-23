package net.yukulab.colorprogress.mixin.iris;

import net.fabricmc.fabric.api.client.renderer.v1.render.submit.ExtendedBlockModelSubmit;
import net.yukulab.colorprogress.client.compat.IrisEntityColorCompat;
import net.yukulab.colorprogress.client.render.DyeEntityIdHolder;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Fabric's block model submit is built later than it is submitted, but Iris never re-applies the entity, block
 * entity and item ids it captured for it while Indigo or Sodium builds the vertices. They are remembered here so
 * the build can set them again.
 */
@Mixin(ExtendedBlockModelSubmit.class)
public abstract class ExtendedBlockModelSubmitMixin implements DyeEntityIdHolder {
	@Unique
	private IrisEntityColorCompat.IdSnapshot colorprogress$idSnapshot;

	@Override
	public IrisEntityColorCompat.IdSnapshot colorprogress$idSnapshot() {
		return colorprogress$idSnapshot;
	}

	@Inject(method = "<init>", at = @At("RETURN"), require = 0)
	private void colorprogress$captureIds(CallbackInfo ci) {
		colorprogress$idSnapshot = IrisEntityColorCompat.captureIds();
	}
}
