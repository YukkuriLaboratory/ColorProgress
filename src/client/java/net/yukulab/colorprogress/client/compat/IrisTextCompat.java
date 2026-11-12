package net.yukulab.colorprogress.client.compat;

import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import com.mojang.renderpearl.api.textures.GpuTexture;
import com.mojang.renderpearl.backend.opengl.GlStateManager;
import com.mojang.renderpearl.backend.opengl.GlTexture;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.renderer.RenderPipelines;
import org.lwjgl.opengl.GL33C;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class IrisTextCompat {
	private static final Logger LOGGER = LoggerFactory.getLogger(IrisTextCompat.class);
	private static final boolean IRIS_LOADED = FabricLoader.getInstance().isModLoaded("iris");

	private IrisTextCompat() { }

	public static void initialize() {
		if (!IRIS_LOADED) {
			return;
		}
		try {
			Class<?> pipelines = Class.forName("net.irisshaders.iris.pipeline.IrisPipelines");
			Class<?> worldPipeline = Class.forName(
				"net.irisshaders.iris.pipeline.IrisRenderingPipeline", false, pipelines.getClassLoader());
			Object existing = pipelines.getMethod("getPipeline", worldPipeline, RenderPipeline.class)
				.invoke(null, null, RenderPipelines.TEXT_GRAYSCALE_POLYGON_OFFSET);
			if (existing == null) {
				// Copy both main/shadow mappings, including Iris's block-entity text selection.
				pipelines.getMethod("copyPipeline", RenderPipeline.class, RenderPipeline.class)
					.invoke(null, RenderPipelines.TEXT_GRAYSCALE, RenderPipelines.TEXT_GRAYSCALE_POLYGON_OFFSET);
				LOGGER.info("Registered Iris grayscale sign text pipelines");
			}
		} catch (ReflectiveOperationException | LinkageError exception) {
			LOGGER.warn("Unable to register Iris grayscale sign text pipelines", exception);
		}
	}

	public static void configureFontTexture(GpuTexture texture) {
		if (!IRIS_LOADED || texture.getFormat() != GpuFormat.R8_UNORM || !(texture instanceof GlTexture glTexture)) {
			return;
		}
		// R8 font pixels store coverage in red. Iris's shader-pack programs sample RGBA;
		// vanilla's text shader still reads .rrrr, so this also preserves shaders-off rendering.
		int previousTexture = GlStateManager._getInteger(GL33C.GL_TEXTURE_BINDING_2D);
		GlStateManager._bindTexture(glTexture.glId());
		try {
			GlStateManager._texParameter(GL33C.GL_TEXTURE_2D, GL33C.GL_TEXTURE_SWIZZLE_R, GL33C.GL_RED);
			GlStateManager._texParameter(GL33C.GL_TEXTURE_2D, GL33C.GL_TEXTURE_SWIZZLE_G, GL33C.GL_RED);
			GlStateManager._texParameter(GL33C.GL_TEXTURE_2D, GL33C.GL_TEXTURE_SWIZZLE_B, GL33C.GL_RED);
			GlStateManager._texParameter(GL33C.GL_TEXTURE_2D, GL33C.GL_TEXTURE_SWIZZLE_A, GL33C.GL_RED);
		} finally {
			GlStateManager._bindTexture(previousTexture);
		}
	}
}
