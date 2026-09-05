package net.yukulab.colorprogress.client.screen

import net.minecraft.ChatFormatting
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.client.gui.components.Button
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen
import net.minecraft.client.renderer.RenderPipelines
import net.minecraft.network.chat.Component
import net.minecraft.resources.Identifier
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
 * - 4x4 color grid at (8, 18), cells 60x26
 * - color name / warning lines at y=128/138
 * - offer input slot at (119, 150)
 * - offer button at (141, 150)
 * - player inventory at y=166/184/202/220
 *
 * Panel size: 256x239. The background is assembled from vanilla generic_54
 * texture pieces so the result matches the vanilla container look.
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
        inventoryLabelY = INVENTORY_LABEL_Y
    }

    override fun init() {
        super.init()
        offerButton.setPosition(leftPos + BUTTON_X, topPos + BUTTON_Y)
        addRenderableWidget(offerButton)
    }

    override fun extractBackground(graphics: GuiGraphicsExtractor, mouseX: Int, mouseY: Int, partialTick: Float) {
        super.extractBackground(graphics, mouseX, mouseY, partialTick)
        val x = leftPos
        val y = topPos

        graphics.blit(
            RenderPipelines.GUI_TEXTURED,
            BACKGROUND_TEXTURE,
            x,
            y,
            0.0f,
            0.0f,
            IMAGE_WIDTH,
            TOP_CAP_HEIGHT,
            TEXTURE_WIDTH,
            TEXTURE_HEIGHT,
        )

        for (row in 0 until MIDDLE_ROWS) {
            graphics.blit(
                RenderPipelines.GUI_TEXTURED,
                BACKGROUND_TEXTURE,
                x,
                y + TOP_CAP_HEIGHT + row * ROW_HEIGHT,
                0.0f,
                TOP_CAP_HEIGHT.toFloat(),
                IMAGE_WIDTH,
                ROW_HEIGHT,
                TEXTURE_WIDTH,
                TEXTURE_HEIGHT,
            )
        }

        graphics.blit(
            RenderPipelines.GUI_TEXTURED,
            BACKGROUND_TEXTURE,
            x,
            y + PLAYER_INVENTORY_Y,
            0.0f,
            PLAYER_INVENTORY_TEXTURE_Y.toFloat(),
            IMAGE_WIDTH,
            PLAYER_INVENTORY_HEIGHT,
            TEXTURE_WIDTH,
            TEXTURE_HEIGHT,
        )
    }

    override fun extractLabels(graphics: GuiGraphicsExtractor, mouseX: Int, mouseY: Int) {
        super.extractLabels(graphics, mouseX, mouseY)
        renderColorGrid(graphics)
        renderInputInfo(graphics)
    }

    override fun containerTick() {
        super.containerTick()
        val inputStack = menu.getSlot(INPUT_SLOT_INDEX).item
        offerButton.active = !inputStack.isEmpty &&
            !ClientUnlockState.isUnlocked(ColorLookup.colorOf(inputStack))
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

            if (ClientUnlockState.isUnlocked(color)) {
                renderUnlockedLabel(graphics, cellX, cellY)
            } else {
                val count = ClientUnlockState.counts.getOrElse(index) { 0 }
                val required = ClientUnlockState.required.getOrElse(index) { DEFAULT_REQUIRED }
                val progress = Component.literal("$count/$required")
                graphics.text(font, progress, cellX + TEXT_OFFSET_X, cellY + TEXT_OFFSET_Y, LABEL_COLOR, false)
            }
        }
    }

    private fun renderUnlockedLabel(graphics: GuiGraphicsExtractor, cellX: Int, cellY: Int) {
        val label = Component.translatable("screen.colorprogress.altar.unlocked")
            .withStyle(ChatFormatting.RED)
        val scaledWidth = font.width(label) * UNLOCKED_LABEL_SCALE
        val textX = cellX + (CELL_WIDTH - scaledWidth) / 2.0f
        val textY = cellY + (CELL_HEIGHT - FONT_HEIGHT * UNLOCKED_LABEL_SCALE) / 2.0f
        graphics.pose().pushMatrix()
        graphics.pose().translate(textX, textY)
        graphics.pose().scale(UNLOCKED_LABEL_SCALE, UNLOCKED_LABEL_SCALE)
        graphics.text(font, label, 0, 0, 0xFFFFFF, false)
        graphics.pose().popMatrix()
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
        private const val IMAGE_WIDTH = 256
        private const val IMAGE_HEIGHT = 239
        private const val TEXTURE_WIDTH = 256
        private const val TEXTURE_HEIGHT = 256
        private const val TOP_CAP_HEIGHT = 17
        private const val ROW_HEIGHT = 18
        private const val MIDDLE_ROWS = 8
        private const val PLAYER_INVENTORY_Y = 161
        private const val PLAYER_INVENTORY_TEXTURE_Y = 126
        private const val PLAYER_INVENTORY_HEIGHT = 78
        private const val INVENTORY_LABEL_Y = 149

        private const val COLOR_COUNT = 16
        private const val COLUMNS = 4
        private const val CELL_WIDTH = 60
        private const val CELL_HEIGHT = 26
        private const val GRID_X = 8
        private const val GRID_Y = 18
        private const val SLOT_PAD = 4
        private const val SLOT_SIZE = 16
        private const val TEXT_OFFSET_X = 24
        private const val TEXT_OFFSET_Y = 9
        private const val FONT_HEIGHT = 8
        private const val UNLOCKED_LABEL_SCALE = 0.75f

        private const val INPUT_SLOT_INDEX = 0
        private const val OFFER_BUTTON_ID = 0
        private const val DEFAULT_REQUIRED = 16

        private const val BUTTON_WIDTH = 90
        private const val BUTTON_HEIGHT = 20
        private const val BUTTON_X = 141
        private const val BUTTON_Y = 150

        private const val INFO_LABEL_X = 8
        private const val INFO_LABEL_Y = 128
        private const val LINE_HEIGHT = 10
        private const val LABEL_COLOR = 0x404040
        private const val SLOT_BACKING_COLOR = 0xFF8B8B8B.toInt()

        private val BACKGROUND_TEXTURE: Identifier = Identifier.withDefaultNamespace("textures/gui/container/generic_54.png")
    }
}
