package net.yukulab.colorprogress.altar

import me.shedaniel.autoconfig.AutoConfig
import net.minecraft.core.registries.BuiltInRegistries
import net.minecraft.network.chat.Component
import net.minecraft.server.level.ServerPlayer
import net.minecraft.world.Container
import net.minecraft.world.SimpleContainer
import net.minecraft.world.entity.player.Inventory
import net.minecraft.world.entity.player.Player
import net.minecraft.world.inventory.AbstractContainerMenu
import net.minecraft.world.inventory.Slot
import net.minecraft.world.item.ItemStack
import net.minecraft.world.level.block.Block
import net.yukulab.colorprogress.ModConfig
import net.yukulab.colorprogress.boss.BossFightState
import net.yukulab.colorprogress.color.ColorLookup
import net.yukulab.colorprogress.network.UnlockSync
import net.yukulab.colorprogress.registry.ModBlocks
import net.yukulab.colorprogress.registry.ModMenus
import net.yukulab.colorprogress.state.ColorProgressState
import net.yukulab.colorprogress.state.OfferResult
import net.yukulab.colorprogress.state.UnlockManager

class AltarMenu(containerId: Int, playerInventory: Inventory, private val blockEntity: AltarBlockEntity?) :
    AbstractContainerMenu(ModMenus.ALTAR, containerId) {
    private val input: Container = blockEntity?.container ?: SimpleContainer(1)

    constructor(containerId: Int, playerInventory: Inventory) : this(containerId, playerInventory, null)

    init {
        checkContainerSize(input, 1)
        input.startOpen(playerInventory.player)
        // must match client AltarLayout
        addSlot(Slot(input, INPUT_SLOT, 100, 96))
        for (row in 0 until 3) {
            for (column in 0 until 9) {
                addSlot(Slot(playerInventory, column + row * 9 + 9, 27 + column * 18, 160 + row * 18))
            }
        }
        for (column in 0 until 9) {
            addSlot(Slot(playerInventory, column, 27 + column * 18, 218))
        }
    }

    override fun stillValid(player: Player): Boolean = input.stillValid(player)

    override fun removed(player: Player) {
        super.removed(player)
        input.stopOpen(player)
    }

    override fun clickMenuButton(player: Player, buttonId: Int): Boolean {
        if (player !is ServerPlayer) return false
        if (buttonId == CHASE_BUTTON) return chase(player)
        if (buttonId != OFFER_BUTTON) return false
        val stack = input.getItem(INPUT_SLOT)
        if (stack.isEmpty) return true

        val color = ColorLookup.colorOf(stack)
        val required = AutoConfig
            .getConfigHolder(ModConfig::class.java)
            .config.requiredTypesFor(color)
        val server = player.level().server
        val state = ColorProgressState.get(server)
        val result = UnlockManager.offer(
            state,
            player,
            BuiltInRegistries.ITEM.getKey(stack.item),
            color,
            required,
        )
        val colorName = Component.translatable("color.minecraft.${color.getName()}")

        when (result) {
            is OfferResult.Accepted -> {
                consumeOffering()
                UnlockSync.broadcast(server, state.unlockedMask(), state.counts())
                player.sendOverlayMessage(
                    Component.translatable("message.colorprogress.accepted_progress", colorName, result.count, result.required),
                )
            }

            is OfferResult.Unlocked -> {
                consumeOffering()
                if (state.allColorsUnlocked()) {
                    state.setGrayscaleForced(true)
                    state.altarPos?.let { pos ->
                        val level = player.level()
                        val altarState = level.getBlockState(pos)
                        if (altarState.`is`(ModBlocks.ALTAR)) {
                            level.setBlock(pos, altarState.setValue(AltarBlock.FOX, false), Block.UPDATE_ALL)
                        }
                    }
                }
                UnlockSync.broadcast(server, state.unlockedMask(), state.counts())
            }

            is OfferResult.AlreadyUnlocked ->
                player.sendOverlayMessage(Component.translatable("message.colorprogress.already_unlocked", colorName))

            is OfferResult.AlreadyOffered ->
                player.sendOverlayMessage(Component.translatable("message.colorprogress.already_offered", colorName))
        }
        return true
    }

    private fun chase(player: ServerPlayer): Boolean {
        val server = player.level().server
        fun reject(reason: String): Boolean {
            player.sendOverlayMessage(Component.translatable("message.colorprogress.chase.$reason"))
            return false
        }
        if (!BossFightState.get(server).bossContentUnlocked) return reject("locked")
        val altar = ColorProgressState.get(server).altarPos ?: return reject("missing_altar")
        val level = server.overworld()
        val target = listOf(altar.north(), altar.south(), altar.west(), altar.east(), altar.above())
            .firstOrNull { level.getBlockState(it).canBeReplaced() } ?: return reject("blocked")
        if (!level.setBlock(target, ModBlocks.TORII_PORTAL.defaultBlockState(), Block.UPDATE_ALL)) return reject("blocked")
        player.sendOverlayMessage(Component.translatable("message.colorprogress.chase.success"))
        return true
    }

    override fun quickMoveStack(player: Player, slotIndex: Int): ItemStack {
        val slot = slots.getOrNull(slotIndex) ?: return ItemStack.EMPTY
        if (!slot.hasItem()) return ItemStack.EMPTY
        val stack = slot.item
        val original = stack.copy()
        val moved = if (slotIndex == INPUT_SLOT) {
            moveItemStackTo(stack, PLAYER_INVENTORY_START, slots.size, true)
        } else {
            moveItemStackTo(stack, INPUT_SLOT, PLAYER_INVENTORY_START, false)
        }
        if (!moved) return ItemStack.EMPTY
        if (stack.isEmpty) slot.setByPlayer(ItemStack.EMPTY) else slot.setChanged()
        slot.onTake(player, stack)
        return original
    }

    private fun consumeOffering() {
        input.setItem(INPUT_SLOT, ItemStack.EMPTY)
        blockEntity?.setChanged()
    }

    companion object {
        private const val INPUT_SLOT = 0
        private const val PLAYER_INVENTORY_START = 1
        private const val OFFER_BUTTON = 0
        private const val CHASE_BUTTON = 1
    }
}
