package net.yukulab.colorprogress.mixin.gametest;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.render.GuiRenderer;
import net.yukulab.colorprogress.GuiMetadataProbeScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(GuiRenderer.class)
public abstract class GuiProbeDrawIndexMixin {
	@Shadow private int firstDrawIndexAfterBlur;

	@Inject(method = "draw", at = @At("HEAD"))
	private void colorprogress$probeRangeStart(CallbackInfo ci) {
		if (Minecraft.getInstance().gui.screen() instanceof GuiMetadataProbeScreen) {
			GuiMetadataProbeScreen.firstAfterBlur = firstDrawIndexAfterBlur;
		}
	}
}
