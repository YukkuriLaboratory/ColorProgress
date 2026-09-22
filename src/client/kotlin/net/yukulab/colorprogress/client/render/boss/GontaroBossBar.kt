package net.yukulab.colorprogress.client.render.boss

import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.world.BossEvent
import net.yukulab.colorprogress.boss.ClientBossAppearanceState

object GontaroBossBar {
    fun extract(graphics: GuiGraphicsExtractor, x: Int, y: Int, event: BossEvent): Boolean {
        val phase = ClientBossAppearanceState.phaseFor(event.id) ?: return false
        val color = phase.dye.textureDiffuseColor or -0x1000000
        // A neutral border keeps the black and white phases legible. Leave the vanilla
        // layout, title, progress interpolation, event removal and other bosses intact.
        graphics.fill(x, y, x + 182, y + 5, 0xFF909090.toInt())
        graphics.fill(x + 1, y + 1, x + 181, y + 4, 0xFF080808.toInt())
        val width = (event.progress.coerceIn(0f, 1f) * 180).toInt()
        if (width > 0) graphics.fill(x + 1, y + 1, x + 1 + width, y + 4, color)
        return true
    }
}
