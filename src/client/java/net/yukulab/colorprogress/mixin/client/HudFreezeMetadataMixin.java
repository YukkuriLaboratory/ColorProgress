package net.yukulab.colorprogress.mixin.client;

import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.Hud;
import net.minecraft.resources.Identifier;
import net.yukulab.colorprogress.client.postprocess.GuiFreezePipelines;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(Hud.class)
public abstract class HudFreezeMetadataMixin {
	@Redirect(method = "extractTextureOverlay", at = @At(value = "INVOKE",
		target = "Lnet/minecraft/client/gui/GuiGraphicsExtractor;blit(Lcom/mojang/renderpearl/api/pipeline/RenderPipeline;Lnet/minecraft/resources/Identifier;IIFFIIIII)V"))
	private void colorprogress$tagFrost(GuiGraphicsExtractor graphics, RenderPipeline pipeline, Identifier texture,
		int x, int y, float u, float v, int width, int height, int textureWidth, int textureHeight, int color) {
		graphics.blit(GuiFreezePipelines.POWDER_SNOW.equals(texture) ? GuiFreezePipelines.FROST : pipeline,
			texture, x, y, u, v, width, height, textureWidth, textureHeight, color);
	}

	@Redirect(method = "extractHeart", at = @At(value = "INVOKE",
		target = "Lnet/minecraft/client/gui/GuiGraphicsExtractor;blitSprite(Lcom/mojang/renderpearl/api/pipeline/RenderPipeline;Lnet/minecraft/resources/Identifier;IIII)V"))
	private void colorprogress$tagFrozenHeart(GuiGraphicsExtractor graphics, RenderPipeline pipeline, Identifier sprite,
		int x, int y, int width, int height) {
		graphics.blitSprite(GuiFreezePipelines.isFrozenHeart(sprite) ? GuiFreezePipelines.FROZEN_HEART : pipeline,
			sprite, x, y, width, height);
	}
}
