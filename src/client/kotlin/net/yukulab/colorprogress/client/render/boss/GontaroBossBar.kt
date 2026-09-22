package net.yukulab.colorprogress.client.render.boss

import net.minecraft.client.Minecraft
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.world.BossEvent
import net.yukulab.colorprogress.boss.BossPhase
import net.yukulab.colorprogress.boss.GontaroEntity

object GontaroBossBar {
    fun extract(graphics: GuiGraphicsExtractor, x: Int, y: Int, event: BossEvent): Boolean {
        val level = Minecraft.getInstance().level ?: return false
        val boss =
            level.entitiesForRendering().asSequence().filterIsInstance<GontaroEntity>().firstOrNull { it.uuid == event.id } ?: return false
        val color = BossPhase.entries[boss.getSyncedPhase() - 1].dye.textureDiffuseColor or -0x1000000
        // A neutral border keeps the black and white phases legible. Leave the vanilla
        // layout, title, progress interpolation, event removal and other bosses intact.
        graphics.fill(x, y, x + 182, y + 5, 0xFF909090.toInt())
        graphics.fill(x + 1, y + 1, x + 181, y + 4, 0xFF080808.toInt())
        val width = (event.progress.coerceIn(0f, 1f) * 180).toInt()
        if (width > 0) graphics.fill(x + 1, y + 1, x + 1 + width, y + 4, color)
        return true
    }
}
