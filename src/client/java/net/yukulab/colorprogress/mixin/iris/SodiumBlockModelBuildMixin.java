package net.yukulab.colorprogress.mixin.iris;

import com.llamalad7.mixinextras.sugar.Local;
import net.fabricmc.fabric.api.client.renderer.v1.render.submit.ExtendedBlockModelSubmit;
import net.yukulab.colorprogress.client.compat.IrisEntityColorCompat;
import net.yukulab.colorprogress.client.render.DyeEntityIdHolder;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Sodium's renderer plugin replaces Indigo's block model feature renderer, and neither calls the entity id
 * restore Iris expects: this sets the remembered dye-owned id while each submit's vertices are built.
 */
@Mixin(targets = "net.caffeinemc.mods.sodium.client.render.frapi.render.ExtendedBlockModelFeatureRenderer")
public abstract class SodiumBlockModelBuildMixin {
	@Inject(
		method = "buildGroup",
		at = @At(
			value = "INVOKE",
			target = "Lnet/caffeinemc/mods/sodium/client/render/frapi/render/ExtendedBlockModelFeatureRenderer$BufferCache;"
				+ "prepare(Ljava/util/function/Function;Lcom/mojang/blaze3d/vertex/PoseStack$Pose;)V"
		),
		require = 0
	)
	private void colorprogress$applyDyeEntityId(CallbackInfo ci, @Local ExtendedBlockModelSubmit submit) {
		IrisEntityColorCompat.applyForBuild(((DyeEntityIdHolder) (Object) submit).colorprogress$dyeEntityId());
	}

	@Inject(method = "buildGroup", at = @At("RETURN"), require = 0)
	private void colorprogress$clearDyeEntityId(CallbackInfo ci) {
		IrisEntityColorCompat.applyForBuild(0);
	}
}
