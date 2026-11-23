package net.yukulab.colorprogress.mixin.iris;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.sugar.Local;
import java.util.List;
import net.fabricmc.fabric.api.client.renderer.v1.render.submit.ExtendedBlockModelSubmit;
import net.minecraft.client.renderer.feature.FeatureFrameContext;
import net.yukulab.colorprogress.client.compat.IrisEntityColorCompat;
import net.yukulab.colorprogress.client.render.DyeEntityIdHolder;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Sodium's renderer plugin replaces Indigo's block model feature renderer, and neither calls the entity id
 * restore Iris expects: the ids remembered by each submit are set while its vertices are built, and the Iris ids
 * from before the build group are handed back afterwards.
 */
@Mixin(targets = "net.caffeinemc.mods.sodium.client.render.frapi.render.ExtendedBlockModelFeatureRenderer")
public abstract class SodiumBlockModelBuildMixin {
	@WrapMethod(method = "buildGroup", require = 0)
	private void colorprogress$scopeIrisIds(FeatureFrameContext context, List<ExtendedBlockModelSubmit> submits, Operation<Void> original) {
		IrisEntityColorCompat.Saved scope = IrisEntityColorCompat.beginBuild();
		try {
			original.call(context, submits);
		} finally {
			IrisEntityColorCompat.endBuild(scope);
		}
	}

	@Inject(
		method = "buildGroup",
		at = @At(
			value = "INVOKE",
			target = "Lnet/caffeinemc/mods/sodium/client/render/frapi/render/ExtendedBlockModelFeatureRenderer$BufferCache;"
				+ "prepare(Ljava/util/function/Function;Lcom/mojang/blaze3d/vertex/PoseStack$Pose;)V"
		),
		require = 0
	)
	private void colorprogress$applyCapturedIds(CallbackInfo ci, @Local ExtendedBlockModelSubmit submit) {
		IrisEntityColorCompat.applyForBuild(
			(Object) submit instanceof DyeEntityIdHolder holder ? holder.colorprogress$idSnapshot() : null
		);
	}
}
