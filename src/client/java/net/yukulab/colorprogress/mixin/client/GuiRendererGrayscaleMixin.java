package net.yukulab.colorprogress.mixin.client;

import com.mojang.blaze3d.pipeline.RenderTarget;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.render.GuiRenderer;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.state.gui.GuiRenderState.TraverseRange;
import net.yukulab.colorprogress.client.postprocess.GuiGrayscalePass;
import net.yukulab.colorprogress.client.postprocess.GuiItemMetadataPass;
import net.yukulab.colorprogress.client.screen.AltarScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(GuiRenderer.class)
public abstract class GuiRendererGrayscaleMixin {
	@Redirect(
		method = "draw",
		at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/GameRenderer;mainRenderTarget()Lcom/mojang/blaze3d/pipeline/RenderTarget;")
	)
	private RenderTarget colorprogress$drawGuiIntoSeparateTarget(GameRenderer gameRenderer) {
		RenderTarget target = GuiGrayscalePass.guiTarget();
		return target != null ? target : gameRenderer.mainRenderTarget();
	}

	@Redirect(
		method = "draw",
		at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/GameRenderer;processBlurEffect()V")
	)
	private void colorprogress$desaturateBeforeAltarScreen(GameRenderer gameRenderer) {
		Minecraft minecraft = Minecraft.getInstance();
		if (minecraft.isGameLoadFinished() && minecraft.gui.screen() instanceof AltarScreen) {
			GuiItemMetadataPass.execute(TraverseRange.BEFORE_BLUR);
			GuiGrayscalePass.process();
		} else {
			gameRenderer.processBlurEffect();
		}
	}
}
