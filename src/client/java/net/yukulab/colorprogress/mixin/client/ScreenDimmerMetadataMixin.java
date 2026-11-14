package net.yukulab.colorprogress.mixin.client;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.render.TextureSetup;
import net.yukulab.colorprogress.client.postprocess.GuiDimmerPipeline;
import net.yukulab.colorprogress.client.postprocess.GuiItemMetadataPass;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(Screen.class)
public abstract class ScreenDimmerMetadataMixin {
	@Redirect(method = "extractTransparentBackground", at = @At(value = "INVOKE",
		target = "Lnet/minecraft/client/gui/GuiGraphicsExtractor;fillGradient(IIIIII)V"))
	private void colorprogress$tagDimmer(GuiGraphicsExtractor graphics, int x0, int y0, int x1, int y1, int color1, int color2) {
		if (!GuiItemMetadataPass.enabled()) {
			graphics.fillGradient(x0, y0, x1, y1, color1, color2);
			return;
		}
		((GuiGraphicsExtractorFillInvoker) graphics).colorprogress$innerFill(
			GuiDimmerPipeline.DIMMER, TextureSetup.noTexture(), x0, y0, x1, y1, color1, color2);
	}
}
