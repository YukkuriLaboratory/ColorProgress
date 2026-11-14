package net.yukulab.colorprogress.mixin.client;

import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.render.TextureSetup;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(GuiGraphicsExtractor.class)
public interface GuiGraphicsExtractorFillInvoker {
	@Invoker("innerFill")
	void colorprogress$innerFill(RenderPipeline pipeline, TextureSetup texture, int x0, int y0, int x1, int y1, int color1, Integer color2);
}
