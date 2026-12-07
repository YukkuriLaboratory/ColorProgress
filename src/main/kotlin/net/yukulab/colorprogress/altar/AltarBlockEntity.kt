package net.yukulab.colorprogress.altar

import net.minecraft.core.BlockPos
import net.minecraft.network.chat.Component
import net.minecraft.server.level.ServerLevel
import net.minecraft.world.Containers
import net.minecraft.world.SimpleContainer
import net.minecraft.world.entity.player.Inventory
import net.minecraft.world.entity.player.Player
import net.minecraft.world.inventory.AbstractContainerMenu
import net.minecraft.world.item.ItemStack
import net.minecraft.world.level.Level
import net.minecraft.world.level.block.entity.BlockEntity
import net.minecraft.world.level.block.state.BlockState
import net.minecraft.world.level.storage.ValueInput
import net.minecraft.world.level.storage.ValueOutput
import net.yukulab.colorprogress.registry.ModBlockEntities
import net.yukulab.colorprogress.state.ColorProgressState

class AltarBlockEntity(position: BlockPos, state: BlockState) :
    BlockEntity(ModBlockEntities.ALTAR, position, state),
    net.minecraft.world.MenuProvider {
    val container: SimpleContainer = object : SimpleContainer(1) {
        override fun setChanged() {
            super.setChanged()
            this@AltarBlockEntity.setChanged()
        }
    }

    override fun getDisplayName(): Component = Component.translatable("container.colorprogress.altar")

    override fun createMenu(containerId: Int, inventory: Inventory, player: Player): AbstractContainerMenu =
        AltarMenu(containerId, inventory, this)

    override fun preRemoveSideEffects(pos: BlockPos, state: BlockState) {
        val currentLevel = level ?: return
        if (currentLevel is ServerLevel) {
            AltarMenu.closeViewers(currentLevel.server, this)
            if (currentLevel.dimension() == Level.OVERWORLD) {
                val progress = ColorProgressState.get(currentLevel.server)
                if (progress.altarPos == pos) progress.setAltarPos(null)
            }
        }
        Containers.dropContents(currentLevel, pos, container)
    }

    override fun loadAdditional(input: ValueInput) {
        super.loadAdditional(input)
        container.fromItemList(input.listOrEmpty("Items", ItemStack.CODEC))
    }

    override fun saveAdditional(output: ValueOutput) {
        super.saveAdditional(output)
        container.storeAsItemList(output.list("Items", ItemStack.CODEC))
    }
}
