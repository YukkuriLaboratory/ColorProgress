package net.yukulab.colorprogress;

import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.pipeline.ColorTargetState;
import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import java.util.Optional;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/** Controlled before/after-dimmer blits, including PopupScreen's two traversal ranges. */
public final class GuiMetadataProbeScreen extends Screen {
	public enum Mode { OVERLAP, METADATA, POPUP, POPUP_EMPTY }
	public static final Identifier TEXTURE = Identifier.fromNamespaceAndPath("colorprogress-test", "textures/gui_metadata_probe.png");
	public static final RenderPipeline[] TAGS = new RenderPipeline[6];
	public static int firstAfterBlur;
	public static final RenderPipeline METADATA = RenderPipelines.register(
		RenderPipeline.builder(RenderPipelines.GUI_TEXTURED_SNIPPET)
			.withLocation(Identifier.fromNamespaceAndPath("colorprogress-test", "pipeline/probe_metadata"))
			.withFragmentShader(Identifier.fromNamespaceAndPath("colorprogress-test", "core/probe_metadata"))
			.withColorTargetState(new ColorTargetState(Optional.empty(), GpuFormat.RG8_UNORM, ColorTargetState.WRITE_ALL)).build());
	static {
		for (int i = 0; i < TAGS.length; i++) {
			TAGS[i] = RenderPipelines.register(RenderPipeline.builder(RenderPipelines.GUI_TEXTURED_SNIPPET)
				.withLocation(Identifier.fromNamespaceAndPath("colorprogress-test", "pipeline/probe_" + i)).build());
		}
	}
	public final Mode mode;

	public GuiMetadataProbeScreen(Mode mode) {
		super(Component.literal("Metadata probe"));
		this.mode = mode;
	}

	@Override
	public boolean isInGameUi() { return true; }

	@Override
	public boolean isPauseScreen() { return false; }

	@Override
	public void extractBackground(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta) {
		if (mode == Mode.METADATA) {
			int x = width / 2 - 54;
			int y = height / 2 - 6;
			graphics.fill(x - 2, y - 2, x + 104, y + 14, 0xFF808080);
			graphics.nextStratum();
			for (int i = 0; i < TAGS.length; i++) {
				graphics.blit(TAGS[i], TEXTURE, x + i * 18, y, 0, 0, 12, 12, 2, 1, 2, 1);
			}
			// No opaque substrate here: RGBA readback must observe the source's half-alpha texels.
			graphics.blit(TAGS[0], TEXTURE, x, y + 20, 0, 0, 12, 12, 2, 1, 2, 1);
			graphics.nextStratum();
		} else if (mode == Mode.POPUP || mode == Mode.POPUP_EMPTY) {
			graphics.blurBeforeThisStratum();
			if (mode == Mode.POPUP) {
				graphics.item(new ItemStack(Items.DYE.pick(DyeColor.LIGHT_BLUE)), width / 2 - 8, height / 2 - 8);
				graphics.nextStratum();
			}
		}
		extractTransparentBackground(graphics);
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta) {
		if (mode != Mode.OVERLAP) return;
		int x = width / 2 - 88;
		int y = height - 19;
		// Both samples are opaque, unregistered RED-anchor pixels. Only the first covers HUD item metadata.
		graphics.blit(RenderPipelines.GUI_TEXTURED, TEXTURE, x, y, 0, 0, 16, 16, 1, 1, 2, 1);
		graphics.blit(RenderPipelines.GUI_TEXTURED, TEXTURE, x + 50, y, 0, 0, 16, 16, 1, 1, 2, 1);
	}
}
