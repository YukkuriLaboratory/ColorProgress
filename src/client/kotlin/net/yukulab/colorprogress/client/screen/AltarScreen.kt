package net.yukulab.colorprogress.client.screen

import net.minecraft.ChatFormatting
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.client.gui.components.Button
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen
import net.minecraft.client.input.MouseButtonEvent
import net.minecraft.client.renderer.RenderPipelines
import net.minecraft.core.component.DataComponents
import net.minecraft.core.registries.BuiltInRegistries
import net.minecraft.network.chat.Component
import net.minecraft.resources.Identifier
import net.minecraft.world.entity.player.Inventory
import net.minecraft.world.item.DyeColor
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.alchemy.PotionContents
import net.yukulab.colorprogress.ClientUnlockState
import net.yukulab.colorprogress.altar.AltarMenu
import net.yukulab.colorprogress.color.ColorLookup
import java.util.Optional

class AltarScreen(menu: AltarMenu, inventory: Inventory, title: Component) :
    AbstractContainerScreen<AltarMenu>(menu, inventory, title, AltarLayout.PANEL_WIDTH, AltarLayout.PANEL_HEIGHT) {
    private var openOverlayColor: Int? = null
    private var overlayScroll = 0
    private val offerButton: Button = Button.builder(
        Component.translatable("screen.colorprogress.altar.offer"),
    ) { _ ->
        minecraft.gameMode?.handleInventoryButtonClick(this.menu.containerId, OFFER_BUTTON_ID)
    }
        .size(AltarLayout.OFFER_BUTTON.width, AltarLayout.OFFER_BUTTON.height)
        .build()

    private val chaseButton: Button = Button.builder(
        Component.translatable("screen.colorprogress.altar.chase_gontaro"),
    ) { _ ->
        minecraft.gameMode?.handleInventoryButtonClick(this.menu.containerId, CHASE_BUTTON_ID)
    }.size(AltarLayout.CHASE_BUTTON.width, AltarLayout.CHASE_BUTTON.height).build()

    override fun init() {
        super.init()
        inventoryLabelX = AltarLayout.INVENTORY_X
        inventoryLabelY = AltarLayout.INVENTORY_LABEL_Y - font.lineHeight
        offerButton.setPosition(leftPos + AltarLayout.OFFER_BUTTON.x, topPos + AltarLayout.OFFER_BUTTON.y)
        addRenderableWidget(offerButton)
        chaseButton.setPosition(leftPos + AltarLayout.CHASE_BUTTON.x, topPos + AltarLayout.CHASE_BUTTON.y)
        chaseButton.visible = ClientUnlockState.bossUnlocked
        chaseButton.active = ClientUnlockState.bossUnlocked
        addRenderableWidget(chaseButton)
    }

    override fun extractBackground(graphics: GuiGraphicsExtractor, mouseX: Int, mouseY: Int, partialTick: Float) {
        // Marks the GUI stratum boundary so the grayscale pass runs after the world and
        // HUD are drawn but before this screen's contents, keeping the altar UI colored.
        graphics.blurBeforeThisStratum()
        // Skipping super here is deliberate: its fullscreen dimming gradient would cover
        // the desaturated world and HUD that must stay visible behind the altar panel.
        minecraft.gui.hud.extractDeferredSubtitles()
        renderPanelBackground(graphics, leftPos, topPos, AltarLayout.PANEL_WIDTH, AltarLayout.PANEL_HEIGHT)
        // Draw order: non-RED pedestals -> torii -> RED pedestal -> fires.
        // The RED pedestal stands inside the gate frame on purpose (user-approved overlap),
        // so it is composited AFTER the torii instead of being buried by the roof art.
        for (color in DyeColor.entries) {
            if (color == DyeColor.RED) continue
            val rect = AltarLayout.pedestalRect(color)
            texture(graphics, SUPPORT, rect, color.textureDiffuseColor)
            texture(graphics, CAP, rect)
        }
        texture(graphics, TORII, AltarLayout.TORII)
        val redRect = AltarLayout.pedestalRect(DyeColor.RED)
        texture(graphics, SUPPORT, redRect, DyeColor.RED.textureDiffuseColor)
        texture(graphics, CAP, redRect)
        // Fires render in front of everything so each flame visibly rises out of its pedestal crown.
        for (color in DyeColor.entries) {
            if (ClientUnlockState.isUnlocked(color)) texture(graphics, FIRES.getValue(color), AltarLayout.fireRect(color))
        }
        texture(graphics, SANPOU, AltarLayout.SANPOU)
        fill(graphics, AltarLayout.INPUT_BACKING, BORDER_LIGHT)
        renderSlotBackings(graphics)
    }

    override fun extractLabels(graphics: GuiGraphicsExtractor, mouseX: Int, mouseY: Int) {
        super.extractLabels(graphics, mouseX, mouseY)
        renderInputInfo(graphics)
    }

    override fun containerTick() {
        super.containerTick()
        chaseButton.visible = ClientUnlockState.bossUnlocked
        chaseButton.active = ClientUnlockState.bossUnlocked
        val inputStack = menu.getSlot(INPUT_SLOT_INDEX).item
        offerButton.active = !inputStack.isEmpty &&
            !ClientUnlockState.isUnlocked(ColorLookup.colorOf(inputStack))
    }

    override fun extractTooltip(graphics: GuiGraphicsExtractor, mouseX: Int, mouseY: Int) {
        if (openOverlayColor != null && AltarLayout.OVERLAY.contains(mouseX - leftPos, mouseY - topPos)) return
        super.extractTooltip(graphics, mouseX, mouseY)
        val index = AltarLayout.pedestalIndexAt(mouseX - leftPos, mouseY - topPos) ?: return
        val color = DyeColor.entries[index]
        val count = ClientUnlockState.counts.getOrElse(index) { 0 }
        val required = ClientUnlockState.required.getOrElse(index) { DEFAULT_REQUIRED }
        val lines = buildList {
            add(colorName(color).append(": $count/$required"))
            if (ClientUnlockState.isUnlocked(color)) {
                add(Component.translatable("screen.colorprogress.altar.devotion_completed").withStyle(ChatFormatting.RED))
            }
        }
        graphics.setComponentTooltipForNextFrame(font, lines, mouseX, mouseY)
    }

    override fun mouseClicked(event: MouseButtonEvent, doubleClick: Boolean): Boolean {
        val x = (event.x() - leftPos).toInt()
        val y = (event.y() - topPos).toInt()
        val index = AltarLayout.pedestalIndexAt(x, y)
        if (index != null) {
            openOverlayColor = if (openOverlayColor == index) null else index
            overlayScroll = 0
            return true
        }
        if (openOverlayColor != null && AltarLayout.OVERLAY.contains(x, y)) return true
        openOverlayColor = null
        return super.mouseClicked(event, doubleClick)
    }

    override fun mouseScrolled(mouseX: Double, mouseY: Double, horizontalAmount: Double, verticalAmount: Double): Boolean {
        val index = openOverlayColor ?: return super.mouseScrolled(mouseX, mouseY, horizontalAmount, verticalAmount)
        if (!AltarLayout.OVERLAY_CONTENT.contains((mouseX - leftPos).toInt(), (mouseY - topPos).toInt())) {
            return super.mouseScrolled(mouseX, mouseY, horizontalAmount, verticalAmount)
        }
        val maximum = (ClientUnlockState.offered[index].size - overlayCapacity).coerceAtLeast(0)
        overlayScroll = (overlayScroll - verticalAmount.toInt()).coerceIn(0, maximum)
        return true
    }

    private val overlayCapacity: Int get() = AltarLayout.OVERLAY_CONTENT.height / AltarLayout.SLOT_PITCH

    override fun extractRenderState(graphics: GuiGraphicsExtractor, mouseX: Int, mouseY: Int, partialTick: Float) {
        super.extractRenderState(graphics, mouseX, mouseY, partialTick)
        val index = openOverlayColor ?: return
        graphics.nextStratum()
        val rect = AltarLayout.OVERLAY
        val content = AltarLayout.OVERLAY_CONTENT
        renderPanelBackground(graphics, leftPos + rect.x, topPos + rect.y, rect.width, rect.height)
        graphics.text(font, colorName(DyeColor.entries[index]), leftPos + content.x, topPos + rect.y + font.lineHeight, LABEL_COLOR, false)
        val offered = ClientUnlockState.offered[index].asReversed()
        val maximum = (offered.size - overlayCapacity).coerceAtLeast(0)
        overlayScroll = overlayScroll.coerceIn(0, maximum)
        graphics.enableScissor(leftPos + content.x, topPos + content.y, leftPos + content.right - 4, topPos + content.bottom)
        if (offered.isEmpty()) {
            graphics.text(font, offeredTooltipLines(emptyList()).single(), leftPos + content.x, topPos + content.y, LABEL_COLOR, false)
        }
        for ((row, id) in offered.drop(overlayScroll).take(overlayCapacity).withIndex()) {
            val stack = tintedOffering(index, id)
            val y = topPos + content.y + row * AltarLayout.SLOT_PITCH
            graphics.item(stack, leftPos + content.x, y)
            // Tinted potion contents would rename the fallback to "Uncraftable Potion"; fall back on the plain stack.
            val fallback = ItemStack(BuiltInRegistries.ITEM.getValue(id)).hoverName
            val name = ClientUnlockState.offeredNames[index][id.toString()] ?: fallback
            graphics.text(font, name, leftPos + content.x + AltarLayout.SLOT_PITCH, y, LABEL_COLOR, false)
        }
        graphics.disableScissor()
        if (maximum > 0) {
            val thumbHeight = (content.height * overlayCapacity / offered.size).coerceAtLeast(4)
            val thumbY = content.y + (content.height - thumbHeight) * overlayScroll / maximum
            fill(graphics, AltarLayout.Rect(content.right - 3, content.y, 3, content.height), BORDER_DARK)
            fill(graphics, AltarLayout.Rect(content.right - 3, thumbY, 3, thumbHeight), BORDER_LIGHT)
        }
    }

    private fun texture(graphics: GuiGraphicsExtractor, id: Identifier, rect: AltarLayout.Rect, tint: Int = -1) {
        graphics.blit(
            RenderPipelines.GUI_TEXTURED, id, leftPos + rect.x, topPos + rect.y,
            0f, 0f, rect.width, rect.height, rect.width, rect.height, tint,
        )
    }

    private fun fill(graphics: GuiGraphicsExtractor, rect: AltarLayout.Rect, color: Int) {
        graphics.fill(leftPos + rect.x, topPos + rect.y, leftPos + rect.right, topPos + rect.bottom, color)
    }

    private fun renderPanelBackground(graphics: GuiGraphicsExtractor, x: Int, y: Int, width: Int, height: Int) {
        graphics.fill(x + 1, y + 1, x + width - 1, y + height - 1, PANEL_BG)

        graphics.fill(x, y, x + width - 1, y + 1, BORDER_DARK)
        graphics.fill(x, y, x + 1, y + height - 1, BORDER_DARK)

        graphics.fill(x + 1, y + height - 1, x + width, y + height, BORDER_LIGHT)
        graphics.fill(x + width - 1, y + 1, x + width, y + height, BORDER_LIGHT)

        graphics.fill(x + 1, y + 1, x + width - 2, y + 2, BORDER_LIGHT)
        graphics.fill(x + 1, y + 1, x + 2, y + height - 2, BORDER_LIGHT)

        graphics.fill(x + 2, y + height - 2, x + width - 1, y + height - 1, BORDER_DARK)
        graphics.fill(x + width - 2, y + 2, x + width - 1, y + height - 1, BORDER_DARK)
    }

    private fun renderSlotBackings(graphics: GuiGraphicsExtractor) {
        for (y in AltarLayout.INVENTORY_ROWS + AltarLayout.HOTBAR_Y) {
            for (column in 0 until 9) {
                fill(graphics, AltarLayout.inventorySlot(column, y), SLOT_BACKING_COLOR)
            }
        }
    }

    private fun renderInputInfo(graphics: GuiGraphicsExtractor) {
        val inputStack = menu.getSlot(INPUT_SLOT_INDEX).item
        if (inputStack.isEmpty) {
            return
        }

        val columns = AltarLayout.verticalColumns(colorName(ColorLookup.colorOf(inputStack)).string)
        if (columns.isEmpty()) return
        val maxGlyphWidth = columns.maxOf { column -> column.maxOf { font.width(it.toString()) } }
        val words = AltarLayout.capColumns(columns, maxGlyphWidth).map { column -> column.map { it.toString() } }
        if (words.isEmpty()) return
        val columnStep = maxGlyphWidth + AltarLayout.PLAQUE_COLUMN_GAP
        val plaque = AltarLayout.plaqueRect(words.size, words.maxOf { it.size }, maxGlyphWidth)
        graphics.fill(plaque.x, plaque.y, plaque.right, plaque.bottom, PLAQUE_COLOR)
        words.forEachIndexed { column, glyphs ->
            val centerX = plaque.x + AltarLayout.PLAQUE_PADDING + column * columnStep + columnStep / 2
            glyphs.forEachIndexed { row, glyph ->
                graphics.text(
                    font,
                    glyph,
                    centerX - font.width(glyph) / 2,
                    plaque.y + AltarLayout.PLAQUE_PADDING + row * AltarLayout.GLYPH_STEP,
                    PLAQUE_TEXT_COLOR,
                    false,
                )
            }
        }
    }

    private fun tintedOffering(color: Int, id: Identifier): ItemStack {
        val stack = ItemStack(BuiltInRegistries.ITEM.getValue(id))
        if (ColorLookup.isPotion(id)) {
            ClientUnlockState.offeredTints.getOrNull(color)?.get(id.toString())?.let { tint ->
                stack.set(
                    DataComponents.POTION_CONTENTS,
                    PotionContents(Optional.empty(), Optional.of(tint), emptyList(), Optional.empty()),
                )
            }
        }
        return stack
    }

    companion object {
        internal fun offeredTooltipLines(offered: List<Identifier>): List<Component> = if (offered.isEmpty()) {
            listOf(Component.translatable("screen.colorprogress.altar.no_offered_items"))
        } else {
            offered.asReversed().map { ItemStack(BuiltInRegistries.ITEM.getValue(it)).hoverName }
        }

        private fun colorName(color: DyeColor) = Component.translatable("color.minecraft.${color.getName()}")

        private fun textureId(name: String) = Identifier.fromNamespaceAndPath("colorprogress", "textures/gui/$name.png")

        private val SUPPORT = textureId("ui_daiza1")
        private val CAP = textureId("ui_daiza0")
        private val TORII = textureId("ui_torii")
        private val SANPOU = textureId("ui_sanpou")
        private val FIRES = DyeColor.entries.associateWith { textureId("fox_fire_${it.getName()}") }

        private const val PANEL_BG = 0xFFC6C6C6.toInt()
        private const val BORDER_DARK = 0xFF373737.toInt()
        private const val BORDER_LIGHT = 0xFFFFFFFF.toInt()

        private const val INPUT_SLOT_INDEX = 0
        private const val OFFER_BUTTON_ID = 0
        private const val CHASE_BUTTON_ID = 1
        private const val DEFAULT_REQUIRED = 16

        private const val LABEL_COLOR = 0xFF404040.toInt()
        private const val PLAQUE_COLOR = 0xFF202024.toInt()
        private const val PLAQUE_TEXT_COLOR = 0xFFFFFFFF.toInt()
        private const val SLOT_BACKING_COLOR = 0xFF8B8B8B.toInt()
    }
}
