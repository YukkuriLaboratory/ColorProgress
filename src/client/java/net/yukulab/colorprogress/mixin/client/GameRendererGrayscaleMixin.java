package net.yukulab.colorprogress.mixin.client;

import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.render.GuiRenderer;
import net.minecraft.client.renderer.GameRenderer;
import net.yukulab.colorprogress.client.postprocess.GuiGrayscalePass;
import net.yukulab.colorprogress.client.screen.AltarScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(GameRenderer.class)
public abstract class GameRendererGrayscaleMixin {
	@Inject(
		method = "render",
		at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/render/GuiRenderer;render()V")
	)
	private void colorprogress$captureWorldBeforeGui(DeltaTracker deltaTracker, boolean advanceGameTime, CallbackInfo ci) {
		if (Minecraft.getInstance().isGameLoadFinished()) {
			GuiGrayscalePass.beginFrame();
		}
	}

	@Inject(method = "render", at = @At("TAIL"))
	private void colorprogress$desaturateCompletedFrame(DeltaTracker deltaTracker, boolean advanceGameTime, CallbackInfo ci) {
		Minecraft minecraft = Minecraft.getInstance();
		if (minecraft.isGameLoadFinished()) {
			if (minecraft.gui.screen() instanceof AltarScreen) {
				GuiGrayscalePass.processColored();
			} else {
				GuiGrayscalePass.process();
			}
		}
	}
}
