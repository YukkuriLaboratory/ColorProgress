package net.yukulab.colorprogress.client.postprocess;

import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.pipeline.PrimitiveTopology;
import com.mojang.renderpearl.api.buffers.GpuBuffer;
import com.mojang.blaze3d.buffers.Std140Builder;
import com.mojang.blaze3d.buffers.Std140SizeCalculator;
import com.mojang.renderpearl.api.pipeline.BindGroupLayout;
import com.mojang.renderpearl.api.pipeline.BlendFunction;
import com.mojang.renderpearl.api.pipeline.ColorTargetState;
import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.renderpearl.api.pipeline.UniformType;
import com.mojang.renderpearl.api.commands.CommandEncoder;
import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.textures.FilterMode;
import java.nio.ByteBuffer;
import java.util.Optional;
import java.util.OptionalDouble;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.resources.Identifier;
import net.yukulab.colorprogress.ClientUnlockState;
import net.yukulab.colorprogress.boss.ClientBossState;
import org.joml.Vector4f;
import org.lwjgl.system.MemoryStack;

public final class GuiGrayscalePass {
	private static final int MASK_UNIFORM_SIZE = new Std140SizeCalculator().putInt().putInt().putInt().putInt().get();
	private static final RenderPipeline PIPELINE = grayscalePipeline("gui_grayscale", BlendFunction.TRANSLUCENT);
	private static final RenderPipeline ACCUMULATE_PIPELINE = grayscalePipeline("gui_grayscale_accumulate", BlendFunction.TRANSLUCENT_PREMULTIPLIED_ALPHA);

	private static RenderPipeline grayscalePipeline(String name, BlendFunction blend) {
		return RenderPipelines.register(
		RenderPipeline.builder(RenderPipelines.POST_PROCESSING_SNIPPET)
			.withLocation(Identifier.fromNamespaceAndPath("colorprogress", "pipeline/" + name))
			.withVertexShader(Identifier.withDefaultNamespace("core/screenquad"))
			.withFragmentShader(Identifier.fromNamespaceAndPath("colorprogress", "post/gui_grayscale"))
			.withBindGroupLayout(BindGroupLayout.builder()
				.withUniform("InSampler", UniformType.COMBINED_IMAGE_SAMPLER)
				.withUniform("MetaSampler", UniformType.COMBINED_IMAGE_SAMPLER)
				.withUniform("ColorProgressConfig", UniformType.UNIFORM_BUFFER)
				.build())
			.withColorTargetState(new ColorTargetState(blend))
			.withPrimitiveTopology(PrimitiveTopology.TRIANGLES)
			.build()
		);
	}

	private static final RenderPipeline EXTRACT_PIPELINE = RenderPipelines.register(
		RenderPipeline.builder(RenderPipelines.POST_PROCESSING_SNIPPET)
			.withLocation(Identifier.fromNamespaceAndPath("colorprogress", "pipeline/gui_metadata_extract"))
			.withVertexShader(Identifier.withDefaultNamespace("core/screenquad"))
			.withFragmentShader(Identifier.fromNamespaceAndPath("colorprogress", "post/gui_metadata_extract"))
			.withBindGroupLayout(BindGroupLayout.builder()
				.withUniform("InSampler", UniformType.COMBINED_IMAGE_SAMPLER)
				.withUniform("MetaSampler", UniformType.COMBINED_IMAGE_SAMPLER)
				.withUniform("ColorProgressConfig", UniformType.UNIFORM_BUFFER).build())
			.withColorTargetState(new ColorTargetState(BlendFunction.TRANSLUCENT_PREMULTIPLIED_ALPHA))
			.withPrimitiveTopology(PrimitiveTopology.TRIANGLES).build());
	private static final RenderPipeline PUNCH_PIPELINE = RenderPipelines.register(
		RenderPipeline.builder(RenderPipelines.POST_PROCESSING_SNIPPET)
			.withLocation(Identifier.fromNamespaceAndPath("colorprogress", "pipeline/gui_metadata_punch"))
			.withVertexShader(Identifier.withDefaultNamespace("core/screenquad"))
			.withFragmentShader(Identifier.fromNamespaceAndPath("colorprogress", "post/gui_metadata_punch"))
			.withBindGroupLayout(BindGroupLayout.builder().withUniform("MetaSampler", UniformType.COMBINED_IMAGE_SAMPLER).build())
			.withColorTargetState(new ColorTargetState(Optional.empty(), GpuFormat.RGBA8_UNORM, ColorTargetState.WRITE_ALL))
			.withPrimitiveTopology(PrimitiveTopology.TRIANGLES).build());

	private static TextureTarget guiTarget;
	private static TextureTarget metaTarget;
	// The only additional image: shared by frost flushes and metadata-only dimmer transfers.
	private static TextureTarget accumulationTarget;
	private static boolean accumulating;
	private static int boundaryFlushes;
	private static int segmentClassifications;
	private static int metadataExtractions;
	private static int metadataHolePasses;
	private static int accumulationComposites;
	private static int extraGuiDrawPasses;
	private static int boundaryMetadataPasses;
	private static int extraColorClears;
	private static int accumulationAllocations;
	private static int accumulationResizes;
	private static GpuBuffer maskUniform;

	private GuiGrayscalePass() {
	}

	public static void beginFrame() {
		RenderSystem.assertOnRenderThread();
		RenderTarget mainTarget = Minecraft.getInstance().gameRenderer.mainRenderTarget();
		accumulating = false;
		boundaryFlushes = segmentClassifications = accumulationComposites = extraGuiDrawPasses = boundaryMetadataPasses = extraColorClears = 0;
		accumulationAllocations = accumulationResizes = metadataExtractions = metadataHolePasses = 0;
		ensureResources(mainTarget.width, mainTarget.height);
		clearGuiTarget();
		clearMetaTarget();
	}

	public static void process() {
		process(ClientUnlockState.INSTANCE.getEffectiveMask() & 0xFFFF);
	}

	public static void processColored() {
		process(0xFFFF);
	}

	public static RenderTarget guiTarget() {
		return guiTarget;
	}

	public static RenderTarget metaTarget() {
		return metaTarget;
	}

	private static void process(int unlockedMask) {
		RenderSystem.assertOnRenderThread();
		RenderTarget mainTarget = Minecraft.getInstance().gameRenderer.mainRenderTarget();
		ensureResources(mainTarget.width, mainTarget.height);
		if (accumulating) {
			classify(accumulationTarget, ACCUMULATE_PIPELINE, unlockedMask);
			segmentClassifications++;
			// Preserve the historical SRC_ALPHA final blend (including its second alpha multiplication).
			accumulationTarget.blitAndBlendToTexture(mainTarget.getColorTextureView(), mainTarget.getDepthTextureView());
			accumulationComposites++;
			accumulating = false;
		} else if (unlockedMask == 0xFFFF) {
			guiTarget.blitAndBlendToTexture(mainTarget.getColorTextureView(), mainTarget.getDepthTextureView());
		} else {
			classify(mainTarget, PIPELINE, unlockedMask);
		}
		clearGuiTarget();
		clearMetaTarget();
	}

	public static boolean canSeparateFrost(int mask) {
		return GuiItemMetadataPass.enabled() && guiTarget != null && (mask & 0xFFFF) != 0xFFFF
			&& !ClientBossState.INSTANCE.getInBossDim();
	}

	/** Called outside any GUI render pass, only immediately before/after the frost draw. */
	public static void accumulateFrostBoundary(int mask) {
		RenderSystem.assertOnRenderThread();
		beginAccumulation();
		classify(accumulationTarget, ACCUMULATE_PIPELINE, mask);
		segmentClassifications++;
		boundaryFlushes++;
		// Keep vanilla's depth lifetime; its blur boundary is still responsible for clearing depth.
		clearColor(guiTarget);
		clearMetaTarget();
		extraColorClears += 2;
	}

	private static void beginAccumulation() {
		if (!accumulating) {
			if (accumulationTarget == null) {
				accumulationTarget = new TextureTarget("ColorProgress GUI accumulation", guiTarget.width, guiTarget.height, GpuFormat.RGBA8_UNORM, null);
				accumulationAllocations++;
			} else if (accumulationTarget.width != guiTarget.width || accumulationTarget.height != guiTarget.height) {
				accumulationTarget.resize(guiTarget.width, guiTarget.height);
				accumulationResizes++;
			}
			clearColor(accumulationTarget);
			extraColorClears++;
			accumulating = true;
		}
	}

	/** Transfer only valid metadata pixels; leave fallback-classified HUD in the working image. */
	public static void extractMetadataBoundary(int mask) {
		RenderSystem.assertOnRenderThread();
		beginAccumulation();
		classify(accumulationTarget, EXTRACT_PIPELINE, mask);
		metadataExtractions++;
		try (RenderPass pass = RenderSystem.getDevice().createCommandEncoder().createRenderPass(
			() -> "ColorProgress GUI metadata punch", guiTarget.getColorTextureView(), Optional.empty(), null, OptionalDouble.empty()
		)) {
			pass.setPipeline(RenderSystem.getCompiledPipeline(PUNCH_PIPELINE));
			RenderSystem.bindDefaultUniforms(pass);
			pass.setUniform("MetaSampler", metaTarget.getColorTextureView(), RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST));
			pass.draw(3, 1, 0, 0);
		}
		metadataHolePasses++;
		clearMetaTarget();
		extraColorClears++;
		boundaryFlushes++;
	}

	public static void recordBoundaryMetadataPass() {
		boundaryMetadataPasses++;
	}

	public static void recordExtraGuiDrawPasses(int count) {
		extraGuiDrawPasses += count;
	}

	/** Render-thread snapshot for client pixel regressions; all added-work counters reset at beginFrame. */
	public static FrameStats frameStats() {
		return new FrameStats(boundaryFlushes, segmentClassifications, metadataExtractions, metadataHolePasses, accumulationComposites, extraGuiDrawPasses, boundaryMetadataPasses,
			extraColorClears, accumulationAllocations, accumulationResizes,
			accumulationTarget == null ? 0L : 4L * accumulationTarget.width * accumulationTarget.height);
	}

	public record FrameStats(int boundaryFlushes, int segmentClassifications, int metadataExtractions, int metadataHolePasses, int accumulationComposites,
		int extraGuiDrawPasses, int boundaryMetadataPasses, int extraColorClears, int accumulationAllocations, int accumulationResizes, long accumulationBytes) {
	}

	private static void classify(RenderTarget destination, RenderPipeline pipeline, int unlockedMask) {
		CommandEncoder commandEncoder = RenderSystem.getDevice().createCommandEncoder();
		try (MemoryStack stack = MemoryStack.stackPush()) {
			ByteBuffer data = Std140Builder.onStack(stack, MASK_UNIFORM_SIZE)
				.putInt(unlockedMask).putInt(ClientBossState.INSTANCE.getInBossDim() ? 1 : 0).putInt(0).putInt(0).get();
			commandEncoder.writeToBuffer(maskUniform.slice(), data);
		}
		try (RenderPass renderPass = commandEncoder.createRenderPass(
			() -> "ColorProgress GUI grayscale", destination.getColorTextureView(), Optional.empty(),
			destination.hasDepth() ? destination.getDepthTextureView() : null, OptionalDouble.empty()
		)) {
			renderPass.setPipeline(RenderSystem.getCompiledPipeline(pipeline));
			RenderSystem.bindDefaultUniforms(renderPass);
			renderPass.setUniform("ColorProgressConfig", maskUniform);
			renderPass.setUniform("InSampler", guiTarget.getColorTextureView(), RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST));
			renderPass.setUniform("MetaSampler", metaTarget.getColorTextureView(), RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST));
			renderPass.draw(3, 1, 0, 0);
		}
	}

	private static void clearColor(RenderTarget target) {
		RenderSystem.getDevice().createCommandEncoder().clearColorTexture(target.getColorTexture(), new Vector4f(0.0F));
	}

	private static void clearMetaTarget() {
		RenderSystem.getDevice().createCommandEncoder().clearColorTexture(metaTarget.getColorTexture(), new Vector4f(0.0F));
	}

	private static void clearGuiTarget() {
		RenderSystem.getDevice().createCommandEncoder().clearColorAndDepthTextures(
			guiTarget.getColorTexture(),
			new Vector4f(0.0F),
			guiTarget.getDepthTexture(),
			0.0
		);
	}

	private static void ensureResources(int width, int height) {
		if (guiTarget == null) {
			guiTarget = new TextureTarget("ColorProgress GUI grayscale", width, height, GpuFormat.RGBA8_UNORM, GpuFormat.D32_FLOAT);
		} else if (guiTarget.width != width || guiTarget.height != height) {
			guiTarget.resize(width, height);
		}

		if (metaTarget == null) {
			metaTarget = new TextureTarget("ColorProgress GUI item metadata", width, height, GpuFormat.RG8_UNORM, null);
		} else if (metaTarget.width != width || metaTarget.height != height) {
			metaTarget.resize(width, height);
		}

		if (maskUniform == null) {
			maskUniform = RenderSystem.getDevice().createBuffer(
				() -> "ColorProgress GUI grayscale mask",
				GpuBuffer.USAGE_UNIFORM | GpuBuffer.USAGE_COPY_DST,
				MASK_UNIFORM_SIZE
			);
		}
	}
}
