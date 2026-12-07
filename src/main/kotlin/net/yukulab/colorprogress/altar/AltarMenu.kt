package net.yukulab.colorprogress.altar

import me.shedaniel.autoconfig.AutoConfig
import net.minecraft.core.component.DataComponents
import net.minecraft.core.registries.BuiltInRegistries
import net.minecraft.network.chat.Component
import net.minecraft.server.MinecraftServer
import net.minecraft.server.level.ServerPlayer
import net.minecraft.world.Container
import net.minecraft.world.SimpleContainer
import net.minecraft.world.entity.item.ItemEntity
import net.minecraft.world.entity.player.Inventory
import net.minecraft.world.entity.player.Player
import net.minecraft.world.inventory.AbstractContainerMenu
import net.minecraft.world.inventory.Slot
import net.minecraft.world.item.ItemStack
import net.minecraft.world.level.Level
import net.minecraft.world.level.block.Block
import net.minecraft.world.phys.AABB
import net.minecraft.world.phys.Vec3
import net.yukulab.colorprogress.ModConfig
import net.yukulab.colorprogress.boss.BossFightState
import net.yukulab.colorprogress.color.ColorLookup
import net.yukulab.colorprogress.network.UnlockSync
import net.yukulab.colorprogress.portal.ToriiStructure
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

    override fun stillValid(player: Player): Boolean {
        val altar = blockEntity ?: return player.level().isClientSide
        return isLive(altar, player.level()) && player.isWithinBlockInteractionRange(altar.blockPos, 4.0)
    }

    override fun removed(player: Player) {
        super.removed(player)
        input.stopOpen(player)
    }

    override fun clickMenuButton(player: Player, buttonId: Int): Boolean {
        if (player !is ServerPlayer) return false
        if (buttonId == CHASE_BUTTON) return chase(player)
        if (buttonId != OFFER_BUTTON) return false
        // A screen kept open past the altar's removal must not consume anything.
        val altar = blockEntity
        if (altar == null || !isLive(altar, player.level())) return false
        val stack = input.getItem(INPUT_SLOT)
        if (stack.isEmpty) return true

        val color = ColorLookup.colorOf(stack)
        val required = AutoConfig
            .getConfigHolder(ModConfig::class.java)
            .config.requiredTypesFor(color)
        val server = player.level().server
        val state = ColorProgressState.get(server)
        val displayName = stack.hoverName
        val isPotion = stack.has(DataComponents.POTION_CONTENTS)
        val potionTint = if (isPotion) stack.get(DataComponents.POTION_CONTENTS)?.color else null
        val result = UnlockManager.offer(
            state,
            player,
            BuiltInRegistries.ITEM.getKey(stack.item),
            color,
            required,
            displayName,
            potionTint,
        )
        val colorName = Component.translatable("color.minecraft.${color.getName()}")

        when (result) {
            is OfferResult.Accepted -> {
                consumeOffering()
                UnlockSync.broadcast(server, state.unlockedMask(), state.counts())
                player.sendOverlayMessage(
                    if (isPotion) {
                        Component.translatable(
                            "message.colorprogress.accepted_potion",
                            colorName,
                            result.count,
                            result.required,
                            displayName,
                        )
                    } else {
                        Component.translatable("message.colorprogress.accepted_progress", colorName, result.count, result.required)
                    },
                )
            }

            is OfferResult.Unlocked -> {
                consumeOffering()
                if (isPotion) {
                    player.sendOverlayMessage(
                        Component.translatable(
                            "message.colorprogress.unlocked_potion",
                            colorName,
                            result.count,
                            result.required,
                            displayName,
                        ),
                    )
                }
                if (state.allColorsUnlocked()) completeAllColors(server, state)
                UnlockSync.broadcast(server, state.unlockedMask(), state.counts())
            }

            is OfferResult.AlreadyUnlocked ->
                player.sendOverlayMessage(Component.translatable("message.colorprogress.already_unlocked", colorName))

            is OfferResult.AlreadyOffered ->
                player.sendOverlayMessage(Component.translatable("message.colorprogress.already_offered", colorName))
        }
        return true
    }

    /**
     * The last color was offered: the world turns grayscale and the boss content opens, once. A world that already
     * opened the boss content (for example by the admin command) keeps its current grayscale setting.
     */
    private fun completeAllColors(server: MinecraftServer, state: ColorProgressState) {
        val boss = BossFightState.get(server)
        if (!boss.bossContentUnlocked) {
            state.setGrayscaleForced(true)
            boss.bossContentUnlocked = true
        }
        // The altar stands in the Overworld whichever dimension the last offering came from.
        val level = server.overworld()
        state.altarPos?.takeIf(level::hasChunkAt)?.let { pos ->
            val altarState = level.getBlockState(pos)
            if (altarState.`is`(ModBlocks.ALTAR)) level.setBlock(pos, altarState.setValue(AltarBlock.FOX, false), Block.UPDATE_ALL)
        }
    }

    private fun chase(player: ServerPlayer): Boolean {
        val server = player.level().server
        fun reject(reason: String): Boolean {
            player.sendOverlayMessage(Component.translatable("message.colorprogress.chase.$reason"))
            return false
        }
        if (!BossFightState.get(server).bossContentUnlocked) return reject("locked")
        val progress = ColorProgressState.get(server)
        val altar = blockEntity ?: return reject("missing_altar")
        val anchor = progress.altarPos ?: return reject("missing_altar")
        val level = server.overworld()
        if (altar.blockPos != anchor || altar.level !== level || !stillValid(player)) return reject("missing_altar")
        val facing = level.getBlockState(anchor).getValue(AltarBlock.FACING)
        val placement = ToriiStructure.prepare(level, anchor, facing) ?: return reject("blocked")
        val dropsBefore = level.allEntities.filterIsInstance<ItemEntity>().map { it.uuid }.toSet()
        // Closing each live menu returns its cursor stack; replacing the BE itself drops its input exactly once.
        closeViewers(server, altar)
        if (!placement.place()) return reject("blocked")
        val volumePos = ToriiStructure.volumePositions(anchor, facing)
        val volume = AABB(
            volumePos.minOf { it.x }.toDouble(),
            volumePos.minOf { it.y }.toDouble(),
            volumePos.minOf { it.z }.toDouble(),
            volumePos.maxOf { it.x } + 1.0,
            volumePos.maxOf { it.y } + 1.0,
            volumePos.maxOf { it.z } + 1.0,
        )
        val front = Vec3.atBottomCenterOf(ToriiStructure.frontOf(anchor, facing)).add(0.0, 0.1, 0.0)
        level.allEntities.filterIsInstance<ItemEntity>().filter {
            it.uuid !in dropsBefore && volume.contains(it.position())
        }.forEach {
            it.setPos(front)
            it.deltaMovement = Vec3.ZERO
        }
        BossFightState.get(server).entryPortalPos = anchor.immutable()
        progress.setAltarPos(null)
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
        private fun isLive(altar: AltarBlockEntity, level: Level): Boolean = !altar.isRemoved && altar.level === level &&
            level.getBlockEntity(altar.blockPos) === altar && level.getBlockState(altar.blockPos).`is`(ModBlocks.ALTAR)

        /** Closes every altar screen open on [altar]; each viewer's cursor stack goes back to that viewer. */
        fun closeViewers(server: MinecraftServer, altar: AltarBlockEntity) {
            server.playerList.players.filter { (it.containerMenu as? AltarMenu)?.blockEntity === altar }.forEach { it.closeContainer() }
        }

        private const val INPUT_SLOT = 0
        private const val PLAYER_INVENTORY_START = 1
        private const val OFFER_BUTTON = 0
        private const val CHASE_BUTTON = 1
    }
}
