package net.yukulab.colorprogress.mixin.client;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import java.util.function.Supplier;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.render.GuiRenderer;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.state.gui.GuiRenderState.TraverseRange;
import net.yukulab.colorprogress.ClientUnlockState;
import net.yukulab.colorprogress.client.postprocess.GuiGrayscalePass;
import net.yukulab.colorprogress.client.postprocess.GuiItemMetadataPass;
import net.yukulab.colorprogress.client.screen.AltarScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(GuiRenderer.class)
public abstract class GuiRendererGrayscaleMixin {
	@Shadow private int firstDrawIndexAfterBlur;
	@Shadow
	private void executeDrawRange(Supplier<String> label, RenderTarget target, GpuBufferSlice transforms, int start, int end) {
		throw new AssertionError();
	}

	@Redirect(method = "draw", at = @At(value = "INVOKE",
		target = "Lnet/minecraft/client/gui/render/GuiRenderer;executeDrawRange(Ljava/util/function/Supplier;Lcom/mojang/blaze3d/pipeline/RenderTarget;Lcom/mojang/renderpearl/api/buffers/GpuBufferSlice;II)V"))
	private void colorprogress$separateFrost(GuiRenderer renderer, Supplier<String> label, RenderTarget target,
		GpuBufferSlice transforms, int start, int end) {
		Minecraft minecraft = Minecraft.getInstance();
		boolean coloredAfterBlur = minecraft.gui.screen() instanceof AltarScreen && start == firstDrawIndexAfterBlur;
		int mask = coloredAfterBlur ? 0xFFFF : ClientUnlockState.INSTANCE.getEffectiveMask() & 0xFFFF;
		if (!GuiGrayscalePass.canSeparateFrost(mask)) {
			executeDrawRange(label, target, transforms, start, end);
			return;
		}
		TraverseRange range = start == firstDrawIndexAfterBlur ? TraverseRange.AFTER_BLUR : TraverseRange.BEFORE_BLUR;
		int cursor = start;
		int calls = 0;
		for (var cut : GuiItemMetadataPass.boundaries().cuts(range, start, end)) {
			if (cursor < cut.drawIndex()) {
				executeDrawRange(label, target, transforms, cursor, cut.drawIndex());
				calls++;
			}
			// Each executeDrawRange has closed its RenderPass before metadata/target operations.
			GuiItemMetadataPass.executeBefore(cut.drawIndex());
			if (cut.operation() == net.yukulab.colorprogress.client.postprocess.GuiBoundaryPlan.Operation.FULL_SEGMENT) {
				GuiGrayscalePass.accumulateFrostBoundary(mask);
			} else {
				GuiGrayscalePass.extractMetadataBoundary(mask);
			}
			cursor = cut.drawIndex();
		}
		if (cursor < end) {
			executeDrawRange(label, target, transforms, cursor, end);
			calls++;
		}
		GuiGrayscalePass.recordExtraGuiDrawPasses(Math.max(0, calls - 1));
	}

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
