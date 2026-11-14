package net.yukulab.colorprogress.mixin.gametest;

import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import net.minecraft.client.renderer.state.gui.BlitRenderState;
import net.minecraft.client.renderer.state.gui.GuiElementRenderState;
import net.yukulab.colorprogress.GuiMetadataProbeScreen;
import net.yukulab.colorprogress.client.postprocess.GuiGrayscalePass;
import net.yukulab.colorprogress.client.postprocess.GuiItemMetadataPass;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Synthetic RG8 values are tests only: never extend production category/registration APIs. */
@Mixin(GuiItemMetadataPass.class)
public abstract class GuiMetadataProbeMixin {
	@Shadow(remap = false)
	private static void append(GuiElementRenderState element, RenderPipeline pipeline) { throw new AssertionError(); }

	@Inject(method = "onElementMeshed", at = @At("RETURN"), remap = false)
	private static void colorprogress$probeMetadata(GuiElementRenderState element, int index, CallbackInfo ci) {
		if (!GuiItemMetadataPass.enabled() || GuiGrayscalePass.metaTarget() == null || !(element instanceof BlitRenderState blit)) return;
		for (int i = 0; i < GuiMetadataProbeScreen.TAGS.length - 1; i++) {
			if (element.pipeline() != GuiMetadataProbeScreen.TAGS[i]) continue;
			int category = i == 1 ? 0 : i == 2 ? 17 : 4;
			int coverage = i == 3 ? 0 : i == 4 ? 128 : 255;
			BlitRenderState twin = new BlitRenderState(
				GuiMetadataProbeScreen.METADATA, blit.textureSetup(), blit.pose(), blit.x0(), blit.y0(), blit.x1(), blit.y1(),
				blit.u0(), blit.u1(), blit.v0(), blit.v1(), 0xFF000000 | category << 16 | coverage << 8, blit.scissorArea(), blit.bounds());
			append(twin, GuiMetadataProbeScreen.METADATA);
		}
	}
}
