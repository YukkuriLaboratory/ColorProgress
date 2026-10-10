package net.yukulab.colorprogress.client.render.boss

import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.client.renderer.RenderPipelines
import net.minecraft.resources.Identifier
import net.minecraft.world.BossEvent
import net.yukulab.colorprogress.boss.ClientBossAppearanceState

object GontaroBossBar {
    private val decoration = Identifier.fromNamespaceAndPath("colorprogress", "textures/gui/gontaro_boss_bar.png")
    private const val DECORATION_WIDTH = 256

    // The provided ornament is 39 rows tall, with rope and hanging tassels in rows 7..38.
    // The opaque gauge covers texture rows 10..14 at the rope's centre; no transparency edits are needed.
    // See docs/dev/gontaro-boss-bar-art.md.
    private const val DECORATION_HEIGHT = 39
    private const val DECORATION_X_OFFSET = 37
    private const val DECORATION_Y_OFFSET = 2
    private const val GAUGE_Y_OFFSET = 8

    fun extract(graphics: GuiGraphicsExtractor, x: Int, y: Int, event: BossEvent): Boolean {
        val phase = ClientBossAppearanceState.phaseFor(event.id) ?: return false
        val color = phase.dye.textureDiffuseColor or -0x1000000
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
        val gaugeY = y + GAUGE_Y_OFFSET
        graphics.fill(x, gaugeY, x + 182, gaugeY + 5, 0xFF909090.toInt())
        graphics.fill(x + 1, gaugeY + 1, x + 181, gaugeY + 4, 0xFF080808.toInt())
        val width = (event.progress.coerceIn(0f, 1f) * 180).toInt()
        if (width > 0) graphics.fill(x + 1, gaugeY + 1, x + 1 + width, gaugeY + 4, color)
        return true
    }
}
