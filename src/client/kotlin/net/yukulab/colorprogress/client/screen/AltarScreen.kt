package net.yukulab.colorprogress.client.screen

import me.shedaniel.autoconfig.AutoConfig
import net.minecraft.ChatFormatting
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.client.gui.components.Button
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen
import net.minecraft.client.renderer.RenderPipelines
import net.minecraft.network.chat.Component
import net.minecraft.resources.Identifier
import net.minecraft.world.entity.player.Inventory
import net.yukulab.colorprogress.ClientUnlockState
import net.yukulab.colorprogress.ModConfig
import net.yukulab.colorprogress.altar.AltarMenu
import net.yukulab.colorprogress.color.ColorLookup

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
        this.inventoryLabelY = IMAGE_HEIGHT - INVENTORY_LABEL_OFFSET
    }

    override fun init() {
        super.init()
        offerButton.setPosition(leftPos + BUTTON_X, topPos + BUTTON_Y)
        addRenderableWidget(offerButton)
    }

    override fun extractBackground(graphics: GuiGraphicsExtractor, mouseX: Int, mouseY: Int, partialTick: Float) {
        super.extractBackground(graphics, mouseX, mouseY, partialTick)
        val x = (width - imageWidth) / 2
        val y = (height - imageHeight) / 2
        graphics.blit(
            RenderPipelines.GUI_TEXTURED,
            BACKGROUND_TEXTURE,
            x,
            y,
            0.0f,
            0.0f,
            imageWidth,
            PLAYER_INVENTORY_Y,
            TEXTURE_WIDTH,
            TEXTURE_HEIGHT,
        )
        graphics.blit(
            RenderPipelines.GUI_TEXTURED,
            BACKGROUND_TEXTURE,
            x,
            y + PLAYER_INVENTORY_Y,
            0.0f,
            PLAYER_INVENTORY_TEXTURE_Y.toFloat(),
            imageWidth,
            imageHeight - PLAYER_INVENTORY_Y,
            TEXTURE_WIDTH,
            TEXTURE_HEIGHT,
        )
    }

    override fun extractLabels(graphics: GuiGraphicsExtractor, mouseX: Int, mouseY: Int) {
        super.extractLabels(graphics, mouseX, mouseY)
        val inputStack = menu.getSlot(INPUT_SLOT_INDEX).item
        if (inputStack.isEmpty) {
            return
        }

        val color = ColorLookup.colorOf(inputStack)
        val colorName = Component.translatable("color.minecraft.${color.getName()}")
        graphics.text(font, colorName, INFO_LABEL_X, INFO_LABEL_Y, LABEL_COLOR, false)

        val count = ClientUnlockState.counts.getOrElse(color.ordinal) { 0 }
        val required = AutoConfig.getConfigHolder(ModConfig::class.java)
            .config
            .requiredTypesPerColor[color.getName()]
            ?: DEFAULT_REQUIRED
        val progress = Component.literal("$count/$required")
        graphics.text(font, progress, INFO_LABEL_X, INFO_LABEL_Y + LINE_HEIGHT, LABEL_COLOR, false)

        if (ClientUnlockState.isUnlocked(color)) {
            val warning = Component.translatable("screen.colorprogress.altar.already_unlocked")
                .withStyle(ChatFormatting.RED)
            graphics.text(font, warning, INFO_LABEL_X, INFO_LABEL_Y + LINE_HEIGHT * 2, LABEL_COLOR, false)
        }
    }

    override fun containerTick() {
        super.containerTick()
        val inputStack = menu.getSlot(INPUT_SLOT_INDEX).item
        offerButton.active = !inputStack.isEmpty &&
            !ClientUnlockState.isUnlocked(ColorLookup.colorOf(inputStack))
    }

    companion object {
        private const val IMAGE_WIDTH = 176
        private const val IMAGE_HEIGHT = 166
        private const val TEXTURE_WIDTH = 256
        private const val TEXTURE_HEIGHT = 256
        private const val PLAYER_INVENTORY_Y = 84
        private const val PLAYER_INVENTORY_TEXTURE_Y = 126
        private const val INVENTORY_LABEL_OFFSET = 94

        private const val INPUT_SLOT_INDEX = 0
        private const val OFFER_BUTTON_ID = 0
        private const val DEFAULT_REQUIRED = 16

        private const val BUTTON_WIDTH = 60
        private const val BUTTON_HEIGHT = 20
        private const val BUTTON_X = 108
        private const val BUTTON_Y = 28

        private const val INFO_LABEL_X = 8
        private const val INFO_LABEL_Y = 20
        private const val LINE_HEIGHT = 10
        private const val LABEL_COLOR = 0x404040

        private val BACKGROUND_TEXTURE: Identifier = Identifier.withDefaultNamespace("textures/gui/container/generic_54.png")
    }
}
