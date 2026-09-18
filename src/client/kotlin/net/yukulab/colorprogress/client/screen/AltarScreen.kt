package net.yukulab.colorprogress.client.screen

import net.minecraft.ChatFormatting
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.client.gui.components.Button
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen
import net.minecraft.core.registries.BuiltInRegistries
import net.minecraft.network.chat.Component
import net.minecraft.world.entity.player.Inventory
import net.minecraft.world.item.DyeColor
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items
import net.yukulab.colorprogress.ClientUnlockState
import net.yukulab.colorprogress.altar.AltarMenu
import net.yukulab.colorprogress.color.ColorLookup

/**
 * 16-color altar overview panel.
 *
 * Layout (coordinates relative to panel top-left):
 * - 4x4 color grid at (8, 18), cells 76x28
 * - offer info / input slot / offer button row at y=140
 * - player inventory label at y=170, slots at y=182/200/218, hotbar at y=236
 *
 * Panel size: 320x254. Background is a flat vanilla-style beveled panel drawn
 * programmatically so it works at any width without texture clamping issues.
 */
class AltarScreen(menu: AltarMenu, inventory: Inventory, title: Component) :
    AbstractContainerScreen<AltarMenu>(menu, inventory, title, IMAGE_WIDTH, IMAGE_HEIGHT) {
    private val offerButton: Button = Button.builder(
        Component.translatable("screen.colorprogress.altar.offer"),
    ) { _ ->
        minecraft.gameMode?.handleInventoryButtonClick(this.menu.containerId, OFFER_BUTTON_ID)
    }
        .size(BUTTON_WIDTH, BUTTON_HEIGHT)
        .build()

    init {
        titleLabelY = TITLE_LABEL_Y
        inventoryLabelY = INVENTORY_LABEL_Y
    }

    private val chaseButton: Button = Button.builder(
        Component.translatable("screen.colorprogress.altar.chase_gontaro"),
    ) { _ ->
        minecraft.gameMode?.handleInventoryButtonClick(this.menu.containerId, CHASE_BUTTON_ID)
    }.size(CHASE_BUTTON_WIDTH, BUTTON_HEIGHT).build()

    override fun init() {
        super.init()
        offerButton.setPosition(leftPos + BUTTON_X, topPos + BUTTON_Y)
        addRenderableWidget(offerButton)
        chaseButton.setPosition(leftPos + CHASE_BUTTON_X, topPos + CHASE_BUTTON_Y)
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
        renderPanelBackground(graphics, leftPos, topPos, IMAGE_WIDTH, IMAGE_HEIGHT)
        renderSlotBackings(graphics)
    }

    override fun extractLabels(graphics: GuiGraphicsExtractor, mouseX: Int, mouseY: Int) {
        super.extractLabels(graphics, mouseX, mouseY)
        renderColorGrid(graphics)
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
        super.extractTooltip(graphics, mouseX, mouseY)
        val x = mouseX - leftPos - GRID_X
        val y = mouseY - topPos - GRID_Y
        if (x !in 0 until COLUMNS * CELL_WIDTH || y !in 0 until (COLOR_COUNT / COLUMNS) * CELL_HEIGHT) return

        val index = (y / CELL_HEIGHT) * COLUMNS + x / CELL_WIDTH
        val offered = ClientUnlockState.offered[index]
        val lines = offered.take(MAX_OFFERED_NAMES).map { itemId ->
            ItemStack(BuiltInRegistries.ITEM.getValue(itemId)).hoverName
        }.toMutableList()
        if (offered.isEmpty()) {
            lines += Component.translatable("screen.colorprogress.altar.no_offered_items")
        } else if (offered.size > MAX_OFFERED_NAMES) {
            lines += Component.translatable("screen.colorprogress.altar.offered_more", offered.size - MAX_OFFERED_NAMES)
        }
        graphics.setComponentTooltipForNextFrame(font, lines, mouseX, mouseY)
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
        for (slot in menu.slots) {
            if (!slot.isActive) continue
            graphics.fill(
                leftPos + slot.x,
                topPos + slot.y,
                leftPos + slot.x + SLOT_SIZE,
                topPos + slot.y + SLOT_SIZE,
                SLOT_BACKING_COLOR,
            )
        }
    }

    private fun renderColorGrid(graphics: GuiGraphicsExtractor) {
        for (index in 0 until COLOR_COUNT) {
            val row = index / COLUMNS
            val column = index % COLUMNS
            val cellX = GRID_X + column * CELL_WIDTH
            val cellY = GRID_Y + row * CELL_HEIGHT
            val color = DyeColor.entries[index]

            graphics.fill(
                cellX + SLOT_PAD,
                cellY + SLOT_PAD,
                cellX + SLOT_PAD + SLOT_SIZE,
                cellY + SLOT_PAD + SLOT_SIZE,
                SLOT_BACKING_COLOR,
            )

            val wool = Items.WOOL.pick(color)
            graphics.item(ItemStack(wool), cellX + SLOT_PAD, cellY + SLOT_PAD)

            val text = if (ClientUnlockState.isUnlocked(color)) {
                Component.translatable("screen.colorprogress.altar.unlocked")
                    .withStyle(ChatFormatting.RED)
            } else {
                val count = ClientUnlockState.counts.getOrElse(index) { 0 }
                val required = ClientUnlockState.required.getOrElse(index) { DEFAULT_REQUIRED }
                Component.literal("$count/$required")
            }

            val textColor = if (ClientUnlockState.isUnlocked(color)) 0xFFFFFFFF.toInt() else LABEL_COLOR
            val textWidth = font.width(text)
            val textX = cellX + TEXT_OFFSET_X + (TEXT_AREA_WIDTH - textWidth) / 2
            graphics.text(font, text, textX, cellY + TEXT_OFFSET_Y, textColor, false)
        }
    }

    private fun renderInputInfo(graphics: GuiGraphicsExtractor) {
        val inputStack = menu.getSlot(INPUT_SLOT_INDEX).item
        if (inputStack.isEmpty) {
            return
        }

        val color = ColorLookup.colorOf(inputStack)
        val colorName = Component.translatable("color.minecraft.${color.getName()}")
        graphics.text(font, colorName, INFO_LABEL_X, INFO_LABEL_Y, LABEL_COLOR, false)

        if (ClientUnlockState.isUnlocked(color)) {
            val warning = Component.translatable("screen.colorprogress.altar.already_unlocked")
                .withStyle(ChatFormatting.RED)
            graphics.text(font, warning, INFO_LABEL_X, INFO_LABEL_Y + LINE_HEIGHT, LABEL_COLOR, false)
        }
    }

    companion object {
        private const val IMAGE_WIDTH = 320
        private const val IMAGE_HEIGHT = 254

        private const val PANEL_BG = 0xFFC6C6C6.toInt()
        private const val BORDER_DARK = 0xFF373737.toInt()
        private const val BORDER_LIGHT = 0xFFFFFFFF.toInt()

        private const val COLOR_COUNT = 16
        private const val MAX_OFFERED_NAMES = 8
        private const val COLUMNS = 4
        private const val CELL_WIDTH = 76
        private const val CELL_HEIGHT = 28
        private const val GRID_X = 8
        private const val GRID_Y = 18
        private const val SLOT_PAD = 4
        private const val SLOT_SIZE = 16
        private const val TEXT_OFFSET_X = 24
        private const val TEXT_OFFSET_Y = 10
        private const val TEXT_AREA_WIDTH = CELL_WIDTH - TEXT_OFFSET_X

        private const val INPUT_SLOT_INDEX = 0
        private const val OFFER_BUTTON_ID = 0
        private const val CHASE_BUTTON_ID = 1
        private const val CHASE_BUTTON_X = 176
        private const val CHASE_BUTTON_Y = 182
        private const val CHASE_BUTTON_WIDTH = 136
        private const val DEFAULT_REQUIRED = 16

        private const val BUTTON_WIDTH = 56
        private const val BUTTON_HEIGHT = 20
        private const val BUTTON_X = 256
        private const val BUTTON_Y = 140

        private const val INFO_LABEL_X = 12
        private const val INFO_LABEL_Y = 142
        private const val LINE_HEIGHT = 10
        private const val LABEL_COLOR = 0xFF404040.toInt()
        private const val SLOT_BACKING_COLOR = 0xFF8B8B8B.toInt()

        private const val TITLE_LABEL_Y = 8
        private const val INVENTORY_LABEL_Y = 170
    }
}
