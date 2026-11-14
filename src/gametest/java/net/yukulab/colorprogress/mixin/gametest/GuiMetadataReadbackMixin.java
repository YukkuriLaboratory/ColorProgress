package net.yukulab.colorprogress.mixin.gametest;

import com.mojang.blaze3d.pipeline.TextureTarget;
import net.yukulab.colorprogress.GuiMetadataReadback;
import net.yukulab.colorprogress.client.postprocess.GuiGrayscalePass;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(GuiGrayscalePass.class)
public abstract class GuiMetadataReadbackMixin {
	@Shadow(remap = false) private static TextureTarget accumulationTarget;
	private static boolean colorprogress$capturing;

	@Inject(method = "extractMetadataBoundary", at = @At("HEAD"), remap = false)
	private static void colorprogress$captureBefore(int mask, CallbackInfo ci) {
		if (!GuiMetadataReadback.requested) return;
		GuiMetadataReadback.requested = false;
		colorprogress$capturing = true;
		GuiMetadataReadback.capture(GuiGrayscalePass.guiTarget(), "working-before");
		GuiMetadataReadback.capture(GuiGrayscalePass.metaTarget(), "meta-before");
	}

	@Inject(method = "extractMetadataBoundary", at = @At("RETURN"), remap = false)
	private static void colorprogress$captureAfter(int mask, CallbackInfo ci) {
		if (!colorprogress$capturing) return;
		colorprogress$capturing = false;
		GuiMetadataReadback.capture(GuiGrayscalePass.guiTarget(), "working-after");
		GuiMetadataReadback.capture(accumulationTarget, "accumulation");
		GuiMetadataReadback.capture(GuiGrayscalePass.metaTarget(), "meta-after");
	}
}
