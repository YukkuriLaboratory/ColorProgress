package net.yukulab.colorprogress.client.postprocess;

import com.mojang.blaze3d.buffers.Std140Builder;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.buffers.GpuBuffer;
import com.mojang.renderpearl.api.commands.CommandEncoder;
import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.renderpearl.api.pipeline.BindGroupLayout;
import com.mojang.renderpearl.api.pipeline.ColorTargetState;
import com.mojang.renderpearl.api.pipeline.PrimitiveTopology;
import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import com.mojang.renderpearl.api.pipeline.UniformType;
import com.mojang.renderpearl.api.textures.FilterMode;
import java.util.Optional;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.resources.Identifier;
import net.yukulab.colorprogress.boss.ClientBossState;
import org.lwjgl.system.MemoryStack;

/** Invert the completed world and HUD together, after Iris and GUI color processing. */
public final class BossTransitionPass {
	private static final RenderPipeline PIPELINE = RenderPipelines.register(
		RenderPipeline.builder(RenderPipelines.POST_PROCESSING_SNIPPET)
			.withLocation(Identifier.fromNamespaceAndPath("colorprogress", "pipeline/boss_transition"))
			.withVertexShader(Identifier.withDefaultNamespace("core/screenquad"))
			.withFragmentShader(Identifier.fromNamespaceAndPath("colorprogress", "post/boss_transition"))
			.withBindGroupLayout(BindGroupLayout.builder()
				.withUniform("InSampler", UniformType.COMBINED_IMAGE_SAMPLER)
				.withUniform("TransitionConfig", UniformType.UNIFORM_BUFFER)
				.build())
			.withColorTargetState(ColorTargetState.DEFAULT)
			.withPrimitiveTopology(PrimitiveTopology.TRIANGLES)
			.build()
	);
	private static TextureTarget scene;
	private static GpuBuffer strengthUniform;

	private BossTransitionPass() {
	}

	public static void process() {
		float strength = ClientBossState.INSTANCE.getInversionStrength();
		if (strength <= 0.0f) return;
		RenderSystem.assertOnRenderThread();
		RenderTarget target = Minecraft.getInstance().gameRenderer.mainRenderTarget();
		if (scene == null) {
			scene = new TextureTarget("ColorProgress boss transition", target.width, target.height, GpuFormat.RGBA8_UNORM, null);
		} else if (scene.width != target.width || scene.height != target.height) {
			scene.resize(target.width, target.height);
		}
		if (strengthUniform == null) {
			strengthUniform = RenderSystem.getDevice().createBuffer(
				() -> "ColorProgress transition strength", GpuBuffer.USAGE_UNIFORM | GpuBuffer.USAGE_COPY_DST, 16
			);
		}
		scene.copyColorFrom(target);
		CommandEncoder encoder = RenderSystem.getDevice().createCommandEncoder();
		try (MemoryStack stack = MemoryStack.stackPush()) {
			encoder.writeToBuffer(strengthUniform.slice(), Std140Builder.onStack(stack, 16)
				.putFloat(strength).putFloat(0f).putFloat(0f).putFloat(0f).get());
		}
		try (RenderPass pass = encoder.createRenderPass(
			() -> "ColorProgress boss transition", target.getColorTextureView(), Optional.empty()
		)) {
			pass.setPipeline(RenderSystem.getCompiledPipeline(PIPELINE));
			RenderSystem.bindDefaultUniforms(pass);
			pass.setUniform("TransitionConfig", strengthUniform);
			pass.setUniform("InSampler", scene.getColorTextureView(), RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST));
			pass.draw(3, 1, 0, 0);
		}
	}
}
