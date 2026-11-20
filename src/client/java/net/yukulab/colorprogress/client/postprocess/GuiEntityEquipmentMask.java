package net.yukulab.colorprogress.client.postprocess;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.renderpearl.api.pipeline.ColorTargetState;
import com.mojang.renderpearl.api.pipeline.CompareOp;
import com.mojang.renderpearl.api.pipeline.DepthStencilState;
import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import com.mojang.renderpearl.api.textures.FilterMode;
import com.mojang.renderpearl.api.textures.GpuTexture;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalDouble;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.client.gui.render.TextureSetup;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.feature.FeatureRenderDispatcher;
import net.minecraft.client.renderer.rendertype.LayeringTransform;
import net.minecraft.client.renderer.rendertype.RenderSetup;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.DyeColor;
import net.yukulab.colorprogress.client.gui.GuiEntityEquipmentTag;
import org.joml.Vector4f;
import org.jspecify.annotations.Nullable;

/** Draws the equipment of a GUI entity as an RG8 mask (R = dye ordinal + 1, G = coverage) after its main pass. */
public final class GuiEntityEquipmentMask {
	private static final RenderPipeline[] PIPELINES = new RenderPipeline[DyeColor.values().length];
	@SuppressWarnings("unchecked")
	private static final Map<Identifier, RenderType>[] RENDER_TYPES = new Map[PIPELINES.length];
	private static @Nullable GpuTexture texture;
	private static @Nullable GpuTextureView textureView;

	static {
		for (int category = 0; category < PIPELINES.length; category++) {
			// Same vertex shader variant, culling and layering as ARMOR_CUTOUT_NO_CULL so depth matches the main pass exactly.
			PIPELINES[category] = RenderPipelines.register(RenderPipeline.builder(RenderPipelines.ENTITY_SNIPPET)
				.withLocation(Identifier.fromNamespaceAndPath("colorprogress", "pipeline/gui_entity_mask_" + category))
				.withFragmentShader(Identifier.fromNamespaceAndPath("colorprogress", "core/gui_entity_mask"))
				.withShaderDefine("ALPHA_CUTOUT", 0.1F)
				.withShaderDefine("NO_OVERLAY")
				.withShaderDefine("PER_FACE_LIGHTING")
				.withShaderDefine("COLORPROGRESS_CATEGORY", category + 1)
				.withCull(false)
				.withColorTargetState(new ColorTargetState(Optional.empty(), GpuFormat.RG8_UNORM, ColorTargetState.WRITE_ALL))
				.withDepthStencilState(new DepthStencilState(CompareOp.EQUAL, false))
				.build());
			RENDER_TYPES[category] = new ConcurrentHashMap<>();
		}
	}

	private GuiEntityEquipmentMask() {
	}

	public static RenderType renderType(int category, Identifier texture) {
		return RENDER_TYPES[category].computeIfAbsent(texture, key -> RenderType.create(
			"colorprogress_gui_entity_mask",
			RenderSetup.builder(PIPELINES[category])
				.withTexture("Sampler0", key)
				.useLightmap()
				.useOverlay()
				.setLayeringTransform(LayeringTransform.VIEW_OFFSET_Z_LAYERING)
				.createRenderSetup()
		));
	}

	/** Must run inside the entity pass setup: projection, model view and lighting still configured, depth populated. */
	public static void render(FeatureRenderDispatcher dispatcher, GpuTextureView depthView, int width, int height) {
		if (!GuiEntityEquipmentTag.hasSubmits()) return;
		prepareTexture(width, height);
		var device = RenderSystem.getDevice();
		device.createCommandEncoder().clearColorTexture(texture, new Vector4f(0.0F, 0.0F, 0.0F, 0.0F));
		try (
			FeatureRenderDispatcher.PreparedFrame frame = dispatcher.prepareFrame(GuiEntityEquipmentTag.submits());
			RenderPass pass = device.createCommandEncoder()
				.createRenderPass(() -> "ColorProgress GUI entity equipment mask", textureView, Optional.empty(), depthView, OptionalDouble.empty())
		) {
			RenderSystem.bindDefaultUniforms(pass);
			FeatureRenderDispatcher.renderAllFeatures(pass, frame);
		}
	}

	public static TextureSetup textureSetup() {
		return TextureSetup.singleTexture(textureView, RenderSystem.getSamplerCache().getRepeat(FilterMode.NEAREST));
	}

	private static void prepareTexture(int width, int height) {
		if (texture != null && (texture.getWidth(0) != width || texture.getHeight(0) != height)) close();
		if (texture == null) {
			var device = RenderSystem.getDevice();
			texture = device.createTexture(() -> "ColorProgress GUI entity equipment mask", 13, GpuFormat.RG8_UNORM, width, height, 1, 1);
			textureView = device.createTextureView(texture);
		}
	}

	public static void close() {
		if (textureView != null) textureView.close();
		if (texture != null) texture.close();
		textureView = null;
		texture = null;
	}
}
