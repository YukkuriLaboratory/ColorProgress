package net.yukulab.colorprogress.altar

import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.server.level.ServerLevel
import net.minecraft.world.InteractionResult
import net.minecraft.world.entity.player.Player
import net.minecraft.world.item.context.BlockPlaceContext
import net.minecraft.world.level.Level
import net.minecraft.world.level.block.BaseEntityBlock
import net.minecraft.world.level.block.Block
import net.minecraft.world.level.block.entity.BlockEntity
import net.minecraft.world.level.block.state.BlockBehaviour
import net.minecraft.world.level.block.state.BlockState
import net.minecraft.world.level.block.state.StateDefinition
import net.minecraft.world.level.block.state.properties.BlockStateProperties
import net.minecraft.world.level.block.state.properties.BooleanProperty
import net.minecraft.world.level.block.state.properties.EnumProperty
import net.minecraft.world.phys.BlockHitResult
import net.yukulab.colorprogress.state.ColorProgressState

class AltarBlock(properties: BlockBehaviour.Properties) : BaseEntityBlock(properties) {
    init {
        registerDefaultState(stateDefinition.any().setValue(FOX, true).setValue(FACING, Direction.NORTH))
    }

    override fun createBlockStateDefinition(builder: StateDefinition.Builder<Block, BlockState>) {
        builder.add(FOX, FACING)
    }

    // Faces the placer; the fox keeps watch until every color is unlocked. The client cannot know the progress, the server decides.
    override fun getStateForPlacement(context: BlockPlaceContext): BlockState? {
        val level = context.level
        val fox = (level as? ServerLevel)?.let { !ColorProgressState.get(it.server).allColorsUnlocked() } ?: true
        return defaultBlockState().setValue(FACING, facingFor(context)).setValue(FOX, fox)
    }

    override fun newBlockEntity(worldPosition: BlockPos, blockState: BlockState): BlockEntity = AltarBlockEntity(worldPosition, blockState)

    override fun useWithoutItem(
        state: BlockState,
        level: Level,
        pos: BlockPos,
        player: Player,
        hitResult: BlockHitResult,
    ): InteractionResult {
        if (!level.isClientSide) {
            player.openMenu(level.getBlockEntity(pos) as? AltarBlockEntity)
        }
        return InteractionResult.SUCCESS_SERVER
    }

    override fun affectNeighborsAfterRemoval(state: BlockState, level: ServerLevel, pos: BlockPos, movedByPiston: Boolean) {
        super.affectNeighborsAfterRemoval(state, level, pos, movedByPiston)
    }

    companion object {
        val FOX: BooleanProperty = BooleanProperty.create("fox")
        val FACING: EnumProperty<Direction> = BlockStateProperties.HORIZONTAL_FACING

        /** The side of the altar the placer stands on. */
        fun facingFor(context: BlockPlaceContext): Direction = context.horizontalDirection.opposite
    }
}
