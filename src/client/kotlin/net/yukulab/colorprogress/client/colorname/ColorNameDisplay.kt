package net.yukulab.colorprogress.client.colorname

import net.fabricmc.fabric.api.client.item.v1.ItemTooltipCallback
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry
import net.minecraft.ChatFormatting
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.network.chat.Component
import net.minecraft.network.chat.Style
import net.minecraft.resources.Identifier
import net.minecraft.world.item.DyeColor
import net.minecraft.world.phys.BlockHitResult
import net.minecraft.world.phys.HitResult
import net.yukulab.colorprogress.ClientUnlockState
import net.yukulab.colorprogress.color.ColorLookup

/**
 * Shows the resolved 16-color category name in item tooltips and next to the crosshair.
 *
 * The text uses the vanilla `color.minecraft.<name>` translation keys, so it already
 * follows the client locale (en: Brown, ja: 茶色) without extra lang entries.
 */
object ColorNameDisplay {
    private const val TEXT_COLOR = 0xFFFFFF
    private const val CROSSHAIR_OFFSET = 8
    private const val MOD_ID = "colorprogress"
    private val HUD_ELEMENT_ID: Identifier = Identifier.fromNamespaceAndPath(MOD_ID, "color_name")

    fun install() {
        ItemTooltipCallback.EVENT.register { stack, _, _, tooltip ->
            if (!stack.isEmpty) {
                tooltip.add(colorName(ColorLookup.colorOf(stack)))
            }
        }
        HudElementRegistry.addLast(HUD_ELEMENT_ID) { graphics, _ -> renderCrosshairColorName(graphics) }
    }

    private fun renderCrosshairColorName(graphics: GuiGraphicsExtractor) {
        val minecraft = Minecraft.getInstance()
        val hit = minecraft.hitResult ?: return
        if (hit.type != HitResult.Type.BLOCK) return
        val level = minecraft.level ?: return
        val blockHit = hit as BlockHitResult
        val name = colorName(ColorLookup.colorOf(level.getBlockState(blockHit.blockPos)))
        val font = minecraft.font
        val x = graphics.guiWidth() / 2 + CROSSHAIR_OFFSET
        val y = graphics.guiHeight() / 2 + CROSSHAIR_OFFSET
        graphics.textWithBackdrop(font, name, x, y, font.width(name), TEXT_COLOR)
    }

    private fun colorName(color: DyeColor): Component {
        val component = Component.translatable("color.minecraft.${color.getName()}")
        return if (ClientUnlockState.isUnlocked(color)) {
            component.withStyle(Style.EMPTY.withColor(color.getTextColor()))
        } else {
            component.withStyle(ChatFormatting.GRAY, ChatFormatting.ITALIC)
        }
    }
}
