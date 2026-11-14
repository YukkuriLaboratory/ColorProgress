package net.yukulab.colorprogress.client.postprocess;

import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.resources.Identifier;

/** Identity tag only; every render state is vanilla GUI's. */
public final class GuiDimmerPipeline {
	public static final RenderPipeline DIMMER = RenderPipelines.register(
		RenderPipeline.builder(RenderPipelines.GUI_SNIPPET)
			.withLocation(Identifier.fromNamespaceAndPath("colorprogress", "pipeline/gui_container_dimmer")).build()
	);

	private GuiDimmerPipeline() {}
}
