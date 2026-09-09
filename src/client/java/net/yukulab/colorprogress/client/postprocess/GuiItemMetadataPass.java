package net.yukulab.colorprogress.client.postprocess;

import com.mojang.blaze3d.GpuFormat;
import com.mojang.blaze3d.pipeline.ColorTargetState;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.systems.RenderPass;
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
	private static final StagedVertexBuffer VERTICES = new StagedVertexBuffer(() -> "ColorProgress GUI item metadata", 16384);
	private static final Map<GuiElementRenderState, Integer> REGISTERED = new IdentityHashMap<>();
	private static final Map<TraverseRange, List<ItemDraw>> DRAWS = new EnumMap<>(TraverseRange.class);
	private static TraverseRange currentRange = TraverseRange.BEFORE_BLUR;

	private GuiItemMetadataPass() {
	}

	public static void resetFrame() {
		if (!ENABLED) return;
		REGISTERED.clear();
		DRAWS.clear();
		currentRange = TraverseRange.BEFORE_BLUR;
	}

	public static void register(BlitRenderState blit, int ordinal) {
		if (!ENABLED || ordinal < 0) return;
		REGISTERED.put(blit, ordinal);
	}

	public static void setRange(TraverseRange range) {
		if (!ENABLED) return;
		currentRange = range;
	}

	public static void onElementMeshed(GuiElementRenderState element) {
		if (!ENABLED) return;
		Integer ordinal = REGISTERED.remove(element);
		if (ordinal == null) return;
		BlitRenderState blit = (BlitRenderState) element;
		BlitRenderState twin = new BlitRenderState(
			PIPELINE, blit.textureSetup(), blit.pose(), blit.x0(), blit.y0(), blit.x1(), blit.y1(),
			blit.u0(), blit.u1(), blit.v0(), blit.v1(),
			GuiItemCategoryCodec.INSTANCE.vertexColor(DyeColor.values()[ordinal]), blit.scissorArea(), blit.bounds()
		);
		StagedVertexBuffer.Draw draw = VERTICES.appendDraw(PIPELINE.getVertexFormatBinding(0), PIPELINE.getPrimitiveTopology());
		twin.buildVertices(VERTICES.getVertexBuilder(draw));
		DRAWS.computeIfAbsent(currentRange, range -> new ArrayList<>()).add(new ItemDraw(twin, draw));
	}

	public static void upload() {
		if (!ENABLED) return;
		VERTICES.upload();
	}

	public static void execute(TraverseRange range) {
		if (!ENABLED) return;
		List<ItemDraw> draws = DRAWS.get(range);
		if (draws == null || draws.isEmpty()) return;
		var transforms = RenderSystem.getDynamicUniforms().writeTransform(new Matrix4f().setTranslation(0.0F, 0.0F, -11000.0F));
		try (RenderPass pass = RenderSystem.getDevice().createCommandEncoder().createRenderPass(
			() -> "ColorProgress GUI item metadata", GuiGrayscalePass.metaTarget().getColorTextureView(),
			Optional.empty(), null, OptionalDouble.empty()
		)) {
			pass.setPipeline(PIPELINE);
			RenderSystem.bindDefaultUniforms(pass);
			pass.setUniform("DynamicTransforms", transforms);
			for (ItemDraw item : draws) {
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
				pass.bindTexture("Sampler0", item.blit().textureSetup().texure0(), item.blit().textureSetup().sampler0());
				pass.setIndexBuffer(info.indexBuffer(), info.indexType());
				pass.drawIndexed(info.indexCount(), 1, info.firstIndex(), info.baseVertex(), 0);
			}
		}
		draws.clear();
	}

	public static void endFrame() {
		if (!ENABLED) return;
		// The altar consumes BEFORE_BLUR early; all remaining metadata precedes final composition.
		execute(TraverseRange.BEFORE_BLUR);
		execute(TraverseRange.AFTER_BLUR);
		VERTICES.endFrame();
	}

	private record ItemDraw(BlitRenderState blit, StagedVertexBuffer.Draw draw) {
	}
}
