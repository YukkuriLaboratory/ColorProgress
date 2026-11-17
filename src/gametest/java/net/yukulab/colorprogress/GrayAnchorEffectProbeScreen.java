package net.yukulab.colorprogress;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

/** Untagged vanilla effect sprite: exercises the GUI HSV fallback, not item metadata. */
public final class GrayAnchorEffectProbeScreen extends Screen {
    private static final Identifier EFFECT = Identifier.fromNamespaceAndPath("minecraft", "textures/mob_effect/invisibility.png");

    public GrayAnchorEffectProbeScreen() { super(Component.literal("Gray anchor effect probe")); }

    @Override
    public boolean isInGameUi() { return true; }

    @Override
    public boolean isPauseScreen() { return false; }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta) {
        int x = width / 2 - 36;
        int y = height / 2 - 36;
        graphics.fill(x - 4, y - 4, x + 76, y + 76, 0xFF808080);
        graphics.blit(RenderPipelines.GUI_TEXTURED, EFFECT, x, y, 0, 0, 72, 72, 18, 18, 18, 18);
        // S=.16: near-neutral gray must retain its existing gray-unlock response.
        graphics.fill(x + 88, y + 24, x + 112, y + 48, 0xFF546064);
    }
}
