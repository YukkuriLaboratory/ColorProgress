package net.yukulab.colorprogress.mixin.gametest;

import net.minecraft.client.renderer.LightmapRenderStateExtractor;
import net.minecraft.client.renderer.state.LightmapRenderState;
import net.yukulab.colorprogress.GrayscaleFreezeClientGameTest;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Eliminate random block-light flicker only while comparing the freeze fixture's world pixels. */
@Mixin(LightmapRenderStateExtractor.class)
public abstract class FreezeTestLightmapMixin {
	@Inject(method = "extract", at = @At("RETURN"))
	private void colorprogress$stableFreezeFixtureLight(LightmapRenderState state, float partialTicks, CallbackInfo ci) {
		if (GrayscaleFreezeClientGameTest.getStableLighting()) {
			state.blockFactor = 1.4F;
		}
	}
}
