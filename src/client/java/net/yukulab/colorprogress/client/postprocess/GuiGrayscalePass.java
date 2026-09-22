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
	private static final RenderPipeline PIPELINE = RenderPipelines.register(
		RenderPipeline.builder(RenderPipelines.POST_PROCESSING_SNIPPET)
			.withLocation(Identifier.fromNamespaceAndPath("colorprogress", "pipeline/gui_grayscale"))
			.withVertexShader(Identifier.withDefaultNamespace("core/screenquad"))
			.withFragmentShader(Identifier.fromNamespaceAndPath("colorprogress", "post/gui_grayscale"))
			.withBindGroupLayout(BindGroupLayout.builder()
				.withUniform("InSampler", UniformType.COMBINED_IMAGE_SAMPLER)
				.withUniform("MetaSampler", UniformType.COMBINED_IMAGE_SAMPLER)
				.withUniform("ColorProgressConfig", UniformType.UNIFORM_BUFFER)
				.build())
			.withColorTargetState(new ColorTargetState(BlendFunction.TRANSLUCENT))
			.withPrimitiveTopology(PrimitiveTopology.TRIANGLES)
			.build()
	);

	private static TextureTarget guiTarget;
	private static TextureTarget metaTarget;
	private static GpuBuffer maskUniform;

	private GuiGrayscalePass() {
	}

	public static void beginFrame() {
		RenderSystem.assertOnRenderThread();
		RenderTarget mainTarget = Minecraft.getInstance().gameRenderer.mainRenderTarget();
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
		if (unlockedMask == 0xFFFF) {
			guiTarget.blitAndBlendToTexture(mainTarget.getColorTextureView(), mainTarget.getDepthTextureView());
			clearGuiTarget();
			clearMetaTarget();
			return;
		}

		CommandEncoder commandEncoder = RenderSystem.getDevice().createCommandEncoder();
		try (MemoryStack stack = MemoryStack.stackPush()) {
			ByteBuffer data = Std140Builder.onStack(stack, MASK_UNIFORM_SIZE)
				.putInt(unlockedMask)
				.putInt(ClientBossState.INSTANCE.getInBossDim() ? 1 : 0)
				.putInt(0)
				.putInt(0)
				.get();
			commandEncoder.writeToBuffer(maskUniform.slice(), data);
		}

		try (RenderPass renderPass = commandEncoder.createRenderPass(
			() -> "ColorProgress GUI grayscale",
			mainTarget.getColorTextureView(),
			Optional.empty(),
			mainTarget.getDepthTextureView(),
			OptionalDouble.empty()
		)) {
			renderPass.setPipeline(RenderSystem.getCompiledPipeline(PIPELINE));
			RenderSystem.bindDefaultUniforms(renderPass);
			renderPass.setUniform("ColorProgressConfig", maskUniform);
			renderPass.setUniform(
				"InSampler",
				guiTarget.getColorTextureView(),
				RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST)
			);
			renderPass.setUniform(
				"MetaSampler",
				metaTarget.getColorTextureView(),
				RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST)
			);
			renderPass.draw(3, 1, 0, 0);
		}
		clearGuiTarget();
		clearMetaTarget();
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
