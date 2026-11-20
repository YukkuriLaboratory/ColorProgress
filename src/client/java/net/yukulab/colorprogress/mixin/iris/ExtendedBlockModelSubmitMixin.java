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
 * Fabric's block model submit is built later than it is submitted, but Iris never re-applies the entity id it
 * captured for it while Indigo builds the vertices. The dye-owned id is remembered here so the build can set it.
 */
@Mixin(ExtendedBlockModelSubmit.class)
public abstract class ExtendedBlockModelSubmitMixin implements DyeEntityIdHolder {
	@Unique
	private int colorprogress$dyeEntityId;

	@Override
	public int colorprogress$dyeEntityId() {
		return colorprogress$dyeEntityId;
	}

	@Override
	public void colorprogress$setDyeEntityId(int id) {
		colorprogress$dyeEntityId = id;
	}

	@Inject(method = "<init>", at = @At("RETURN"), require = 0)
	private void colorprogress$captureDyeEntityId(CallbackInfo ci) {
		colorprogress$dyeEntityId = IrisEntityColorCompat.currentDyeEntityId();
	}
}
