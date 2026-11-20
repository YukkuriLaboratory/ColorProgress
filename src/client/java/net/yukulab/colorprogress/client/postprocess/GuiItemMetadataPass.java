package net.yukulab.colorprogress.client.postprocess;

import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.logging.LogUtils;
import com.mojang.renderpearl.api.pipeline.ColorTargetState;
import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.blaze3d.systems.RenderSystem;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalDouble;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.StagedVertexBuffer;
import net.minecraft.client.renderer.state.WindowRenderState;
import net.minecraft.client.renderer.state.gui.BlitRenderState;
import net.minecraft.client.renderer.state.gui.ColoredRectangleRenderState;
import net.minecraft.client.renderer.state.gui.GlyphRenderState;
import net.minecraft.client.renderer.state.gui.GuiElementRenderState;
import net.minecraft.client.renderer.state.gui.GuiRenderState.TraverseRange;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.DyeColor;
import net.yukulab.colorprogress.gui.GuiItemCategoryCodec;
import org.joml.Matrix4f;

public final class GuiItemMetadataPass {
	private static final boolean ENABLED = Boolean.parseBoolean(System.getProperty("colorprogress.guiItemMetadata", "true"));
	private static final RenderPipeline PIPELINE = RenderPipelines.register(
		RenderPipeline.builder(RenderPipelines.GUI_TEXTURED_SNIPPET)
			.withLocation(Identifier.fromNamespaceAndPath("colorprogress", "pipeline/gui_item_metadata"))
			.withFragmentShader(Identifier.fromNamespaceAndPath("colorprogress", "core/gui_item_metadata"))
			.withColorTargetState(new ColorTargetState(Optional.empty(), GpuFormat.RG8_UNORM, ColorTargetState.WRITE_ALL))
			.build()
	);
	/** Sentinel category: the twin copies the per-pixel equipment mask drawn for a GUI entity. */
	private static final int ENTITY_TAGGED = -2;
	private static final RenderPipeline ENTITY_PIPELINE = RenderPipelines.register(
		RenderPipeline.builder(RenderPipelines.GUI_TEXTURED_SNIPPET)
			.withLocation(Identifier.fromNamespaceAndPath("colorprogress", "pipeline/gui_entity_metadata"))
			.withFragmentShader(Identifier.fromNamespaceAndPath("colorprogress", "core/gui_entity_metadata"))
			.withColorTargetState(new ColorTargetState(Optional.empty(), GpuFormat.RG8_UNORM, ColorTargetState.WRITE_ALL))
			.build()
	);
	private static final RenderPipeline CLEAR_RECT = clearPipeline(RenderPipelines.GUI_SNIPPET, "gui", "gui_metadata_clear", "rect");
	private static final RenderPipeline CLEAR_TEXT = clearPipeline(RenderPipelines.GUI_TEXT_SNIPPET, "text", "gui_metadata_clear_text", "text");
	private static final StagedVertexBuffer VERTICES = new StagedVertexBuffer(() -> "ColorProgress GUI item metadata", 16384);
	private static final Map<GuiElementRenderState, Integer> REGISTERED = new IdentityHashMap<>();
	private static final Map<TraverseRange, List<ItemDraw>> DRAWS = new EnumMap<>(TraverseRange.class);
	private static final GuiBoundaryPlan BOUNDARIES = new GuiBoundaryPlan();
	private static boolean warnedUnsupportedDimmer;
	private static boolean warnedUnsupportedFreezeBlit;
	private static int currentDrawIndex;
	private static TraverseRange currentRange = TraverseRange.BEFORE_BLUR;

	private GuiItemMetadataPass() {
	}

	private static RenderPipeline clearPipeline(RenderPipeline.Snippet snippet, String vertex, String fragment, String name) {
		return RenderPipelines.register(RenderPipeline.builder(snippet)
			.withLocation(Identifier.fromNamespaceAndPath("colorprogress", "pipeline/gui_metadata_clear_" + name))
			.withVertexShader(Identifier.withDefaultNamespace("core/" + vertex))
			.withFragmentShader(Identifier.fromNamespaceAndPath("colorprogress", "core/" + fragment))
			.withColorTargetState(new ColorTargetState(Optional.empty(), GpuFormat.RG8_UNORM, ColorTargetState.WRITE_ALL))
			.build());
	}

	public static void resetFrame() {
		if (!ENABLED) return;
		REGISTERED.clear();
		DRAWS.clear();
		BOUNDARIES.reset();
		currentRange = TraverseRange.BEFORE_BLUR;
	}

	public static void register(BlitRenderState blit, int ordinal) {
		if (!ENABLED || ordinal < 0) return;
		REGISTERED.put(blit, ordinal);
	}

	public static void registerTaggedEntity(BlitRenderState blit) {
		if (!ENABLED) return;
		REGISTERED.put(blit, ENTITY_TAGGED);
	}

	public static void setRange(TraverseRange range) {
		if (!ENABLED) return;
		currentRange = range;
	}

	public static boolean enabled() {
		return ENABLED;
	}

	public static GuiBoundaryPlan boundaries() {
		return BOUNDARIES;
	}

	public static void onElementMeshed(GuiElementRenderState element, int drawIndex) {
		if (!ENABLED || GuiGrayscalePass.metaTarget() == null) return;
		currentDrawIndex = drawIndex;
		Integer ordinal = REGISTERED.remove(element);
		if (element.pipeline() == GuiFreezePipelines.FROST || element.pipeline() == GuiFreezePipelines.FROZEN_HEART) {
			// Resource packs may replace a stretch sprite with Tile/NineSlice. Never cast blindly.
			if (!(element instanceof BlitRenderState)) {
				if (!warnedUnsupportedFreezeBlit) {
					LogUtils.getLogger().warn("ColorProgress: unsupported freeze GUI state {}; skipping its metadata", element.getClass().getName());
					warnedUnsupportedFreezeBlit = true;
				}
				return;
			}
			ordinal = DyeColor.LIGHT_BLUE.ordinal();
			if (element.pipeline() == GuiFreezePipelines.FROST) BOUNDARIES.addFrost(currentRange, drawIndex);
		}
		if (element.pipeline() == GuiDimmerPipeline.DIMMER) {
			if (element instanceof ColoredRectangleRenderState) {
				BOUNDARIES.addDimmer(currentRange, drawIndex);
			} else if (!warnedUnsupportedDimmer) {
				LogUtils.getLogger().warn("ColorProgress: unsupported dimmer GUI state {}; using ordinary metadata rules", element.getClass().getName());
				warnedUnsupportedDimmer = true;
			}
		}
		if (ordinal == null) {
			RenderPipeline clear = element instanceof ColoredRectangleRenderState ? CLEAR_RECT
				: element instanceof GlyphRenderState && element.pipeline() == RenderPipelines.GUI_TEXT ? CLEAR_TEXT : null;
			if (clear != null) append(element, clear);
			return;
		}
		BlitRenderState blit = (BlitRenderState) element;
		boolean entity = ordinal == ENTITY_TAGGED;
		RenderPipeline twinPipeline = entity ? ENTITY_PIPELINE : PIPELINE;
		BlitRenderState twin = new BlitRenderState(
			twinPipeline, entity ? GuiEntityEquipmentMask.textureSetup() : blit.textureSetup(), blit.pose(), blit.x0(), blit.y0(), blit.x1(), blit.y1(),
			blit.u0(), blit.u1(), blit.v0(), blit.v1(),
			entity ? -1 : GuiItemCategoryCodec.INSTANCE.vertexColor(DyeColor.values()[ordinal]), blit.scissorArea(), blit.bounds()
		);
		append(twin, twinPipeline);
	}

	private static void append(GuiElementRenderState element, RenderPipeline pipeline) {
		StagedVertexBuffer.Draw draw = VERTICES.appendDraw(pipeline.getVertexFormatBinding(0), pipeline.getPrimitiveTopology());
		element.buildVertices(VERTICES.getVertexBuilder(draw));
		DRAWS.computeIfAbsent(currentRange, range -> new ArrayList<>()).add(new ItemDraw(element, pipeline, draw, currentDrawIndex));
	}

	public static void upload() {
		if (!ENABLED) return;
		VERTICES.upload();
	}

	public static void execute(TraverseRange range) {
		execute(range, Integer.MAX_VALUE);
	}

	/** Consume only metadata preceding this boundary; consumed twins cannot run again at TAIL. */
	public static void executeBefore(int exclusiveDrawIndex) {
		if (execute(TraverseRange.BEFORE_BLUR, exclusiveDrawIndex)) GuiGrayscalePass.recordBoundaryMetadataPass();
		if (execute(TraverseRange.AFTER_BLUR, exclusiveDrawIndex)) GuiGrayscalePass.recordBoundaryMetadataPass();
	}

	private static boolean execute(TraverseRange range, int exclusiveDrawIndex) {
		if (!ENABLED) return false;
		List<ItemDraw> draws = DRAWS.get(range);
		if (draws == null || draws.isEmpty() || draws.getFirst().drawIndex() >= exclusiveDrawIndex) return false;
		int count = 0;
		while (count < draws.size() && draws.get(count).drawIndex() < exclusiveDrawIndex) count++;
		var transforms = RenderSystem.getDynamicUniforms().writeTransform(new Matrix4f().setTranslation(0.0F, 0.0F, -11000.0F));
		try (RenderPass pass = RenderSystem.getDevice().createCommandEncoder().createRenderPass(
			() -> "ColorProgress GUI item metadata", GuiGrayscalePass.metaTarget().getColorTextureView(),
			Optional.empty(), null, OptionalDouble.empty()
		)) {
			RenderSystem.bindDefaultUniforms(pass);
			pass.setUniform("DynamicTransforms", transforms);
			for (ItemDraw item : draws.subList(0, count)) {
				pass.setPipeline(RenderSystem.getCompiledPipeline(item.pipeline()));
				StagedVertexBuffer.ExecuteInfo info = VERTICES.getExecuteInfo(item.draw());
				if (info == null) continue;
				pass.setVertexBuffer(0, info.vertexBuffer().slice());
				ScreenRectangle scissor = item.blit().scissorArea();
				if (scissor == null) {
					pass.disableScissor();
				} else {
					WindowRenderState window = Minecraft.getInstance().gameRenderer.gameRenderState().windowRenderState;
					int left = scissor.left() * window.guiScale;
					int top = scissor.top() * window.guiScale;
					int right = Math.min(scissor.right() * window.guiScale, window.width);
					int bottom = Math.min(scissor.bottom() * window.guiScale, window.height);
					pass.enableScissor(left, window.height - bottom, Math.max(0, right - left), Math.max(0, bottom - top));
				}
				if (item.blit().textureSetup().texure0() != null) {
					pass.setUniform("Sampler0", item.blit().textureSetup().texure0(), item.blit().textureSetup().sampler0());
				}
				if (item.blit().textureSetup().texure2() != null) {
					pass.setUniform("Sampler2", item.blit().textureSetup().texure2(), item.blit().textureSetup().sampler2());
				}
				pass.setIndexBuffer(info.indexBuffer(), info.indexType());
				pass.drawIndexed(info.indexCount(), 1, info.firstIndex(), info.baseVertex(), 0);
			}
		}
		draws.subList(0, count).clear();
		return true;
	}

	public static void endFrame() {
		if (!ENABLED) return;
		// The altar consumes BEFORE_BLUR early; all remaining metadata precedes final composition.
		execute(TraverseRange.BEFORE_BLUR);
		execute(TraverseRange.AFTER_BLUR);
		VERTICES.endFrame();
	}

	private record ItemDraw(GuiElementRenderState blit, RenderPipeline pipeline, StagedVertexBuffer.Draw draw, int drawIndex) {
	}
}
