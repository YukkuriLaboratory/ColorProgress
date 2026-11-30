package net.yukulab.colorprogress.command

import com.mojang.brigadier.arguments.StringArgumentType
import com.mojang.brigadier.context.CommandContext
import com.mojang.brigadier.exceptions.DynamicCommandExceptionType
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback
import net.minecraft.commands.CommandSourceStack
import net.minecraft.commands.Commands
import net.minecraft.commands.SharedSuggestionProvider
import net.minecraft.commands.arguments.IdentifierArgument
import net.minecraft.commands.arguments.coordinates.BlockPosArgument
import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.core.registries.BuiltInRegistries
import net.minecraft.network.chat.Component
import net.minecraft.resources.Identifier
import net.minecraft.world.item.DyeColor
import net.minecraft.world.level.block.Block
import net.minecraft.world.phys.BlockHitResult
import net.minecraft.world.phys.HitResult
import net.yukulab.colorprogress.altar.AltarBlock
import net.yukulab.colorprogress.boss.BossFightController
import net.yukulab.colorprogress.boss.BossFightState
import net.yukulab.colorprogress.color.ColorLookup
import net.yukulab.colorprogress.color.ColorOverrides
import net.yukulab.colorprogress.color.CuratedStateColors
import net.yukulab.colorprogress.network.ColorAssignmentSync
import net.yukulab.colorprogress.network.UnlockSync
import net.yukulab.colorprogress.registry.ModBlocks
import net.yukulab.colorprogress.state.ColorProgressState
import org.slf4j.LoggerFactory
import java.io.IOException

object AltarCommands {
    private const val REMOVE_PICK_RANGE = 8.0
    private val logger = LoggerFactory.getLogger(AltarCommands::class.java)
    private val colors = DyeColor.VALUES.associateBy(DyeColor::getName)
    private val facings = Direction.Plane.HORIZONTAL.associateBy(Direction::getSerializedName)

    fun register() {
        CommandRegistrationCallback.EVENT.register { dispatcher, _, _ ->
            dispatcher.register(
                Commands.literal("colorprogress")
                    .requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS))
                    .then(colorCommands())
                    .then(
                        Commands.literal("grayscale")
                            .then(Commands.literal("on").executes { setGrayscale(it.source, true) })
                            .then(Commands.literal("off").executes { setGrayscale(it.source, false) }),
                    )
                    .then(
                        Commands.literal("boss")
                            .then(Commands.literal("unlock").executes { unlockBoss(it.source) })
                            .then(Commands.literal("start").executes { startBoss(it.source) })
                            .then(Commands.literal("stop").executes { stopBoss(it.source) }),
                    )
                    .then(
                        Commands.literal("altar")
                            .then(
                                Commands.literal("place")
                                    .executes { context -> place(context, null, Direction.NORTH) }
                                    .then(
                                        Commands.argument("pos", BlockPosArgument.blockPos())
                                            .executes { context ->
                                                place(context, BlockPosArgument.getLoadedBlockPos(context, "pos"), Direction.NORTH)
                                            }
                                            .then(
                                                Commands.argument("facing", StringArgumentType.word())
                                                    .suggests { _, builder -> SharedSuggestionProvider.suggest(facings.keys, builder) }
                                                    .executes { context -> placeWithFacing(context) },
                                            ),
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

    private fun placeWithFacing(context: CommandContext<CommandSourceStack>): Int {
        val name = StringArgumentType.getString(context, "facing")
        val facing = facings[name]
        if (facing == null) {
            context.source.sendFailure(Component.translatable("commands.colorprogress.altar.place.invalid_facing", name))
            return 0
        }
        return place(context, BlockPosArgument.getLoadedBlockPos(context, "pos"), facing)
    }

    private fun place(context: CommandContext<CommandSourceStack>, pos: BlockPos?, facing: Direction): Int {
        val source = context.source
        val target = pos ?: BlockPos.containing(source.position)
        val level = source.level
        if (!level.getBlockState(target).canBeReplaced()) {
            source.sendFailure(
                Component.translatable("commands.colorprogress.altar.place.blocked", target.x, target.y, target.z),
            )
            return 0
        }
        val state = ColorProgressState.get(source.server)
        val altarState = ModBlocks.ALTAR.defaultBlockState()
            .setValue(AltarBlock.FOX, !state.allColorsUnlocked())
            .setValue(AltarBlock.FACING, facing)
        level.setBlock(target, altarState, Block.UPDATE_ALL)
        state.setAltarPos(target)
        source.sendSuccess(
            { Component.translatable("commands.colorprogress.altar.place.success", target.x, target.y, target.z) },
            true,
        )
        return 1
    }

    private fun setGrayscale(source: CommandSourceStack, forced: Boolean): Int {
        val state = ColorProgressState.get(source.server)
        state.setGrayscaleForced(forced)
        UnlockSync.broadcast(source.server, state.unlockedMask(), state.counts())
        val action = if (forced) "on" else "off"
        source.sendSuccess({ Component.translatable("commands.colorprogress.grayscale.$action.success") }, true)
        return 1
    }

    private fun unlockBoss(source: CommandSourceStack): Int {
        val boss = BossFightState.get(source.server)
        val progress = ColorProgressState.get(source.server)
        val error = when {
            boss.bossContentUnlocked -> "unlock.already_unlocked"
            !progress.allColorsUnlocked() -> "unlock.incomplete"
            else -> null
        }
        if (error != null) {
            source.sendFailure(Component.translatable("commands.colorprogress.boss.$error"))
            return 0
        }
        boss.bossContentUnlocked = true
        UnlockSync.broadcast(source.server, progress.unlockedMask(), progress.counts())
        source.sendSuccess({ Component.translatable("commands.colorprogress.boss.unlock.success") }, true)
        return 1
    }

    private fun startBoss(source: CommandSourceStack): Int {
        val boss = BossFightState.get(source.server)
        val error = when {
            !boss.bossContentUnlocked -> "start.locked"
            boss.fightActive -> "start.already_active"
            else -> null
        }
        if (error != null) {
            source.sendFailure(Component.translatable("commands.colorprogress.boss.$error"))
            return 0
        }
        BossFightController.start(source.server)
        if (!boss.fightActive) {
            source.sendFailure(Component.translatable("commands.colorprogress.boss.start.unavailable"))
            return 0
        }
        source.sendSuccess({ Component.translatable("commands.colorprogress.boss.start.success") }, true)
        return 1
    }

    private fun stopBoss(source: CommandSourceStack): Int {
        if (!BossFightController.stop(source.server)) {
            source.sendFailure(Component.translatable("commands.colorprogress.boss.stop.not_active"))
            return 0
        }
        source.sendSuccess({ Component.translatable("commands.colorprogress.boss.stop.success") }, true)
        return 1
    }

    internal fun colorCommands() = Commands.literal("color")
        .then(
            Commands.literal("override").then(
                targetArgument().then(
                    Commands.argument("color", StringArgumentType.word())
                        .suggests { _, builder -> SharedSuggestionProvider.suggest(colors.keys, builder) }
                        .executes { context -> editColor(context, false) },
                ),
            ),
        )
        .then(
            Commands.literal("remove").then(
                targetArgument()
                    .executes { context -> editColor(context, true) },
            ),
        )
        .then(
            Commands.literal("query").then(
                targetArgument()
                    .executes { context ->
                        val id = targetId(context)
                        val (color, source) = ColorLookup.resolveSource(id)
                        context.source.sendSuccess(
                            {
                                Component.translatable(
                                    "commands.colorprogress.color.query",
                                    id.toString(),
                                    color.getName(),
                                    source.label,
                                )
                            },
                            false,
                        )
                        if (ColorOverrides.colorFor(id) == null) {
                            CuratedStateColors.variants[id].orEmpty().forEach { variant ->
                                context.source.sendSuccess(
                                    {
                                        Component.translatable(
                                            "commands.colorprogress.color.query.state",
                                            id.toString(),
                                            variant.property,
                                            variant.value,
                                            variant.color.getName(),
                                        )
                                    },
                                    false,
                                )
                            }
                        }
                        1
                    },
            ),
        )
        .then(
            Commands.literal("list").executes { context ->
                val entries = ColorOverrides.entries().entries.sortedBy { it.key.toString() }
                if (entries.isEmpty()) {
                    context.source.sendSuccess({ Component.translatable("commands.colorprogress.color.list.empty") }, false)
                }
                entries.forEach { (id, color) ->
                    context.source.sendSuccess(
                        { Component.translatable("commands.colorprogress.color.list.entry", id.toString(), color.getName()) },
                        false,
                    )
                }
                entries.size
            },
        )

    private val unknownTarget = DynamicCommandExceptionType { id ->
        Component.translatableEscape("commands.colorprogress.color.unknown_id", id)
    }

    /** Overrides key on item or block identifiers, so block-only plants such as tall seagrass are assignable too. */
    private fun targetArgument() = Commands.argument("id", IdentifierArgument.id())
        .suggests { _, builder ->
            SharedSuggestionProvider.suggestResource(BuiltInRegistries.ITEM.keySet() + BuiltInRegistries.BLOCK.keySet(), builder)
        }

    internal fun requireKnownTarget(id: Identifier): Identifier = if (ColorOverrides.isKnown(id)) {
        id
    } else {
        throw unknownTarget.create(id.toString())
    }

    private fun targetId(context: CommandContext<CommandSourceStack>): Identifier =
        requireKnownTarget(IdentifierArgument.getId(context, "id"))

    private fun editColor(context: CommandContext<CommandSourceStack>, remove: Boolean): Int {
        val id = targetId(context)
        try {
            if (remove) {
                if (!ColorOverrides.remove(id)) {
                    context.source.sendFailure(Component.translatable("commands.colorprogress.color.remove.missing", id.toString()))
                    return 0
                }
                context.source.sendSuccess({ Component.translatable("commands.colorprogress.color.remove.success", id.toString()) }, true)
            } else {
                val name = StringArgumentType.getString(context, "color")
                val color = colors[name]
                if (color == null) {
                    context.source.sendFailure(Component.translatable("commands.colorprogress.color.invalid", name))
                    return 0
                }
                ColorOverrides.set(id, color)
                context.source.sendSuccess(
                    { Component.translatable("commands.colorprogress.color.override.success", id.toString(), color.getName()) },
                    true,
                )
            }
        } catch (exception: IOException) {
            logger.warn("Unable to persist ColorProgress color assignments", exception)
            context.source.sendFailure(Component.translatable("commands.colorprogress.color.save_failed"))
            return 0
        }
        ColorLookup.invalidateCache()
        ColorAssignmentSync.broadcast(context.source.server)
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
        val state = ColorProgressState.get(source.server)
        if (state.altarPos == target) {
            state.setAltarPos(null)
        }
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
