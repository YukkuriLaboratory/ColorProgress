package net.yukulab.colorprogress.mixin.iris;

import com.llamalad7.mixinextras.sugar.Local;
import net.fabricmc.fabric.api.client.renderer.v1.render.submit.ExtendedBlockModelSubmit;
import net.yukulab.colorprogress.client.compat.IrisEntityColorCompat;
import net.yukulab.colorprogress.client.render.DyeEntityIdHolder;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Indigo variant of {@link SodiumBlockModelBuildMixin}: sets the remembered dye-owned entity id while each submit is built. */
@Mixin(targets = "net.fabricmc.fabric.impl.client.indigo.renderer.render.ExtendedBlockModelFeatureRenderer")
public abstract class IndigoBlockModelBuildMixin {
	@Inject(
		method = "buildGroup",
		at = @At(
			value = "INVOKE",
			target = "Lnet/fabricmc/fabric/impl/client/indigo/renderer/render/ExtendedBlockModelFeatureRenderer$BufferCache;"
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
