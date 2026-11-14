package net.yukulab.colorprogress.mixin.client;

import java.util.List;
import net.minecraft.client.gui.render.GuiItemAtlas;
import net.minecraft.client.gui.render.GuiRenderer;
import net.minecraft.client.renderer.state.gui.BlitRenderState;
import net.minecraft.client.renderer.state.gui.GuiElementRenderState;
import net.minecraft.client.renderer.state.gui.GuiItemRenderState;
import net.minecraft.client.renderer.state.gui.GuiRenderState;
import net.yukulab.colorprogress.client.gui.GuiItemCategoryHolder;
import net.yukulab.colorprogress.client.postprocess.GuiItemMetadataPass;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(GuiRenderer.class)
public abstract class GuiRendererItemMetadataMixin {
	@Shadow @Final private List<?> draws;
	@Inject(method = "render", at = @At("HEAD"))
	private void colorprogress$resetMetadata(CallbackInfo ci) {
		GuiItemMetadataPass.resetFrame();
	}

	@Redirect(
		method = "submitBlitFromItemAtlas",
		at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/state/gui/GuiRenderState;addBlitToCurrentLayer(Lnet/minecraft/client/renderer/state/gui/BlitRenderState;)V")
	)
	private void colorprogress$recordItemBlit(GuiRenderState state, BlitRenderState blit,
		GuiItemRenderState itemState, GuiItemAtlas.SlotView slotView) {
		GuiItemMetadataPass.register(blit, ((GuiItemCategoryHolder) (Object) itemState).colorprogress$category());
		state.addBlitToCurrentLayer(blit);
	}

	@Inject(method = "addElementsToMeshes", at = @At("HEAD"))
	private void colorprogress$setMetadataRange(GuiRenderState.TraverseRange range, CallbackInfo ci) {
		GuiItemMetadataPass.setRange(range);
	}

	@Inject(method = "addElementToMesh", at = @At("RETURN"))
	private void colorprogress$meshMetadata(GuiElementRenderState element, CallbackInfo ci) {
		GuiItemMetadataPass.onElementMeshed(element, draws.size() - 1);
	}

	@Inject(method = "draw", at = @At("HEAD"))
	private void colorprogress$uploadMetadata(CallbackInfo ci) {
		GuiItemMetadataPass.upload();
	}

	@Inject(method = "draw", at = @At("RETURN"))
	private void colorprogress$finishMetadata(CallbackInfo ci) {
		GuiItemMetadataPass.endFrame();
	}
}
