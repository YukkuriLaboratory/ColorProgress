package net.yukulab.colorprogress.client.render.boss

import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.client.renderer.RenderPipelines
import net.minecraft.resources.Identifier
import net.minecraft.world.BossEvent
import net.yukulab.colorprogress.boss.ClientBossAppearanceState

object GontaroBossBar {
    private val decoration = Identifier.fromNamespaceAndPath("colorprogress", "textures/gui/gontaro_boss_bar.png")
    private const val DECORATION_WIDTH = 256
    private const val DECORATION_HEIGHT = 13
    private const val DECORATION_X_OFFSET = 37
    private const val DECORATION_Y_OFFSET = 2

    fun extract(graphics: GuiGraphicsExtractor, x: Int, y: Int, event: BossEvent): Boolean {
        val phase = ClientBossAppearanceState.phaseFor(event.id) ?: return false
        val color = phase.dye.textureDiffuseColor or -0x1000000
        // The transparent centre leaves the existing phase-coloured gauge readable.
        // It fits between the vanilla title and the next boss bar's title row.
        graphics.blit(
            RenderPipelines.GUI_TEXTURED,
            decoration,
            x - DECORATION_X_OFFSET,
            y - DECORATION_Y_OFFSET,
            0f,
            0f,
            DECORATION_WIDTH,
            DECORATION_HEIGHT,
            DECORATION_WIDTH,
            DECORATION_HEIGHT,
            -1,
        )
        graphics.fill(x, y, x + 182, y + 5, 0xFF909090.toInt())
        graphics.fill(x + 1, y + 1, x + 181, y + 4, 0xFF080808.toInt())
        val width = (event.progress.coerceIn(0f, 1f) * 180).toInt()
        if (width > 0) graphics.fill(x + 1, y + 1, x + 1 + width, y + 4, color)
        return true
    }
}
