package net.yukulab.colorprogress.mixin.client;

import com.mojang.renderpearl.api.textures.GpuTexture;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import net.minecraft.client.gui.render.pip.GuiEntityRenderer;
import net.minecraft.client.gui.render.pip.PictureInPictureRenderer;
import net.minecraft.client.renderer.feature.FeatureRenderDispatcher;
import net.minecraft.client.renderer.state.gui.BlitRenderState;
import net.minecraft.client.renderer.state.gui.GuiRenderState;
import net.minecraft.client.renderer.state.gui.pip.GuiEntityRenderState;
import net.minecraft.client.renderer.state.gui.pip.OversizedItemRenderState;
import net.minecraft.client.renderer.state.gui.pip.PictureInPictureRenderState;
import net.yukulab.colorprogress.client.gui.GuiEntityEquipmentTag;
import net.yukulab.colorprogress.client.gui.GuiItemCategoryHolder;
import net.yukulab.colorprogress.client.postprocess.GuiEntityEquipmentMask;
import net.yukulab.colorprogress.client.postprocess.GuiItemMetadataPass;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(PictureInPictureRenderer.class)
public abstract class PictureInPictureRendererMixin {
	@Shadow private @Nullable GpuTexture texture;
	@Shadow private @Nullable GpuTextureView depthTextureView;

	@Inject(
		method = "prepare",
		at = @At(value = "INVOKE", target = "Lorg/joml/Matrix4fStack;popMatrix()Lorg/joml/Matrix4fStack;")
	)
	private void colorprogress$drawEquipmentMask(PictureInPictureRenderState renderState, GuiRenderState guiRenderState,
		FeatureRenderDispatcher dispatcher, int guiScale, CallbackInfo ci) {
		if ((Object) this instanceof GuiEntityRenderer && texture != null && depthTextureView != null) {
			GuiEntityEquipmentMask.render(dispatcher, depthTextureView, texture.getWidth(0), texture.getHeight(0));
		}
	}

	@Inject(method = "close", at = @At("HEAD"))
	private void colorprogress$closeEquipmentMask(CallbackInfo ci) {
		if ((Object) this instanceof GuiEntityRenderer) GuiEntityEquipmentMask.close();
	}

	@Redirect(
		method = "blitTexture(Lnet/minecraft/client/renderer/state/gui/pip/PictureInPictureRenderState;Lnet/minecraft/client/renderer/state/gui/GuiRenderState;)V",
		at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/state/gui/GuiRenderState;addBlitToCurrentLayer(Lnet/minecraft/client/renderer/state/gui/BlitRenderState;)V")
	)
	private void colorprogress$recordOversizedItemBlit(GuiRenderState state, BlitRenderState blit,
		PictureInPictureRenderState renderState, GuiRenderState guiRenderState) {
		if (renderState instanceof OversizedItemRenderState oversizedItem) {
			GuiItemMetadataPass.register(blit, ((GuiItemCategoryHolder) (Object) oversizedItem.guiItemRenderState()).colorprogress$category());
		} else if (renderState instanceof GuiEntityRenderState && GuiEntityEquipmentTag.consumeSubmitted()) {
			GuiItemMetadataPass.registerTaggedEntity(blit);
		}
		state.addBlitToCurrentLayer(blit);
	}
}
