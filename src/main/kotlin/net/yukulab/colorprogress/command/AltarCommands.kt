package net.yukulab.colorprogress.command

import com.mojang.brigadier.CommandDispatcher
import com.mojang.brigadier.context.CommandContext
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback
import net.minecraft.commands.CommandSourceStack
import net.minecraft.commands.Commands
import net.minecraft.commands.arguments.coordinates.BlockPosArgument
import net.minecraft.core.BlockPos
import net.minecraft.network.chat.Component
import net.minecraft.world.level.block.Block
import net.minecraft.world.phys.BlockHitResult
import net.minecraft.world.phys.HitResult
import net.yukulab.colorprogress.registry.ModBlocks

object AltarCommands {
    private const val REMOVE_PICK_RANGE = 8.0

    fun register() {
        CommandRegistrationCallback.EVENT.register { dispatcher, _, _ ->
            dispatcher.register(
                Commands.literal("colorprogress")
                    .requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS))
                    .then(
                        Commands.literal("altar")
                            .then(
                                Commands.literal("place")
                                    .executes { context -> place(context, null) }
                                    .then(
                                        Commands.argument("pos", BlockPosArgument.blockPos())
                                            .executes { context -> place(context, BlockPosArgument.getLoadedBlockPos(context, "pos")) },
                                    ),
                            )
                            .then(
                                Commands.literal("remove")
                                    .executes { context -> remove(context, null) }
                                    .then(
                                        Commands.argument("pos", BlockPosArgument.blockPos())
                                            .executes { context -> remove(context, BlockPosArgument.getLoadedBlockPos(context, "pos")) },
                                    ),
                            ),
                    ),
            )
        }
    }

    private fun place(context: CommandContext<CommandSourceStack>, pos: BlockPos?): Int {
        val source = context.source
        val target = pos ?: BlockPos.containing(source.position)
        val level = source.level
        if (!level.getBlockState(target).canBeReplaced()) {
            source.sendFailure(
                Component.translatable("commands.colorprogress.altar.place.blocked", target.x, target.y, target.z),
            )
            return 0
        }
        level.setBlock(target, ModBlocks.ALTAR.defaultBlockState(), Block.UPDATE_ALL)
        source.sendSuccess(
            { Component.translatable("commands.colorprogress.altar.place.success", target.x, target.y, target.z) },
            true,
        )
        return 1
    }

    private fun remove(context: CommandContext<CommandSourceStack>, pos: BlockPos?): Int {
        val source = context.source
        val level = source.level
        val target = pos ?: lookedAtPos(source)
        if (target == null) {
            source.sendFailure(Component.translatable("commands.colorprogress.altar.remove.need_pos"))
            return 0
        }
        if (level.getBlockState(target).block != ModBlocks.ALTAR) {
            source.sendFailure(
                Component.translatable("commands.colorprogress.altar.remove.not_altar", target.x, target.y, target.z),
            )
            return 0
        }
        level.removeBlock(target, false)
        source.sendSuccess(
            { Component.translatable("commands.colorprogress.altar.remove.success", target.x, target.y, target.z) },
            true,
        )
        return 1
    }

    private fun lookedAtPos(source: CommandSourceStack): BlockPos? {
        val player = runCatching { source.playerOrException }.getOrNull() ?: return null
        val hit = player.pick(REMOVE_PICK_RANGE, 1.0F, false)
        return (hit as? BlockHitResult)?.takeIf { it.type == HitResult.Type.BLOCK }?.blockPos
    }
}
