package net.yukulab.colorprogress.mixin.iris;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.client.renderer.SubmitNodeCollection;
import net.minecraft.client.renderer.feature.phase.FeatureRenderPhase;
import net.minecraft.client.renderer.feature.submit.SubmitNode;
import net.yukulab.colorprogress.client.compat.IrisItemColorCompat;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Iris captures its entity, block entity and item ids for an item submit only where it is added to a plain phase.
 * The translucent items of {@code submitItem} go through the interface type of their phase instead, which Iris
 * does not hook, so their vertices carry item id 0 and the shader falls back to the HSV guess.
 */
@Mixin(SubmitNodeCollection.class)
public abstract class TranslucentItemSubmitCaptureMixin {
	@WrapOperation(
		method = "submitItem",
		at = @At(
			value = "INVOKE",
			target = "Lnet/minecraft/client/renderer/feature/phase/FeatureRenderPhase;"
				+ "submit(Lnet/minecraft/client/renderer/feature/submit/SubmitNode;)V"
		),
		require = 0
	)
	private void colorprogress$captureIrisIds(FeatureRenderPhase<?> phase, SubmitNode submit, Operation<Void> original) {
		IrisItemColorCompat.captureTranslucentItemSubmit(submit);
		original.call(phase, submit);
	}
}
