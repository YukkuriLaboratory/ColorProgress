package net.yukulab.colorprogress.mixin.client;

import net.minecraft.client.gui.render.pip.PictureInPictureRenderer;
import net.minecraft.client.renderer.state.gui.BlitRenderState;
import net.minecraft.client.renderer.state.gui.GuiRenderState;
import net.minecraft.client.renderer.state.gui.pip.OversizedItemRenderState;
import net.minecraft.client.renderer.state.gui.pip.PictureInPictureRenderState;
import net.yukulab.colorprogress.client.gui.GuiItemCategoryHolder;
import net.yukulab.colorprogress.client.postprocess.GuiItemMetadataPass;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(PictureInPictureRenderer.class)
public abstract class PictureInPictureRendererMixin {
	@Redirect(
		method = "blitTexture(Lnet/minecraft/client/renderer/state/gui/pip/PictureInPictureRenderState;Lnet/minecraft/client/renderer/state/gui/GuiRenderState;)V",
		at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/state/gui/GuiRenderState;addBlitToCurrentLayer(Lnet/minecraft/client/renderer/state/gui/BlitRenderState;)V")
	)
	private void colorprogress$recordOversizedItemBlit(GuiRenderState state, BlitRenderState blit,
		PictureInPictureRenderState renderState, GuiRenderState guiRenderState) {
		if (renderState instanceof OversizedItemRenderState oversizedItem) {
			GuiItemMetadataPass.register(blit, ((GuiItemCategoryHolder) (Object) oversizedItem.guiItemRenderState()).colorprogress$category());
		}
		state.addBlitToCurrentLayer(blit);
	}
}
