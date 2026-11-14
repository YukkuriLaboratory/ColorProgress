package net.yukulab.colorprogress.client.postprocess;

import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import java.util.Set;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.resources.Identifier;

/** Identity tags only: both pipelines have precisely vanilla GUI_TEXTURED's render state. */
public final class GuiFreezePipelines {
	public static final Identifier POWDER_SNOW = Identifier.withDefaultNamespace("textures/misc/powder_snow_outline.png");
	private static final Set<Identifier> FROZEN_HEARTS = Set.of(
		Identifier.withDefaultNamespace("hud/heart/frozen_full"),
		Identifier.withDefaultNamespace("hud/heart/frozen_full_blinking"),
		Identifier.withDefaultNamespace("hud/heart/frozen_half"),
		Identifier.withDefaultNamespace("hud/heart/frozen_half_blinking"),
		Identifier.withDefaultNamespace("hud/heart/frozen_hardcore_full"),
		Identifier.withDefaultNamespace("hud/heart/frozen_hardcore_full_blinking"),
		Identifier.withDefaultNamespace("hud/heart/frozen_hardcore_half"),
		Identifier.withDefaultNamespace("hud/heart/frozen_hardcore_half_blinking")
	);
	public static final RenderPipeline FROST = tagged("gui_frost");
	public static final RenderPipeline FROZEN_HEART = tagged("gui_frozen_heart");

	private GuiFreezePipelines() {
	}

	private static RenderPipeline tagged(String name) {
		return RenderPipelines.register(RenderPipeline.builder(RenderPipelines.GUI_TEXTURED_SNIPPET)
			.withLocation(Identifier.fromNamespaceAndPath("colorprogress", "pipeline/" + name)).build());
	}

	public static boolean isFrozenHeart(Identifier sprite) {
		return FROZEN_HEARTS.contains(sprite);
	}
}
