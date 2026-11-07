package net.yukulab.colorprogress.command

import com.mojang.brigadier.CommandDispatcher
import com.mojang.brigadier.arguments.IntegerArgumentType
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback
import net.fabricmc.loader.api.FabricLoader
import net.minecraft.commands.CommandSourceStack
import net.minecraft.commands.Commands
import net.minecraft.core.Direction
import net.minecraft.network.chat.Component
import net.minecraft.world.item.DyeColor
import net.minecraft.world.level.GameType
import net.minecraft.world.phys.Vec3
import net.yukulab.colorprogress.boss.BossFightController
import net.yukulab.colorprogress.boss.BossFightState
import net.yukulab.colorprogress.boss.BossPhase
import net.yukulab.colorprogress.bossdim.ModBossDimension
import net.yukulab.colorprogress.network.UnlockSync
import net.yukulab.colorprogress.portal.ToriiStructure
import net.yukulab.colorprogress.state.ColorProgressState

object DevelopmentCommands {
    fun register() {
        if (!FabricLoader.getInstance().isDevelopmentEnvironment) return
        CommandRegistrationCallback.EVENT.register { dispatcher, _, _ -> register(dispatcher, true) }
    }

    internal fun register(dispatcher: CommandDispatcher<CommandSourceStack>, developmentEnvironment: Boolean) {
        if (!developmentEnvironment) return
        dispatcher.register(
            Commands.literal("colorprogress")
                .requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS))
                .then(
                    Commands.literal("dev")
                        .then(
                            Commands.literal("boss").then(
                                Commands.literal("start").then(
                                    Commands.argument("phase", IntegerArgumentType.integer(1, BossPhase.entries.size))
                                        .executes { context ->
                                            val phase = BossPhase.entries[IntegerArgumentType.getInteger(context, "phase") - 1]
                                            startBoss(context.source, phase)
                                        },
                                ),
                            ),
                        )
                        .then(
                            Commands.literal("kit").executes { context ->
                                DevelopmentBattleKit.give(context.source.playerOrException)
                                context.source.sendSuccess({ Component.translatable("commands.colorprogress.dev.kit.success") }, false)
                                1
                            },
                        ),
                ),
        )
    }

    private fun startBoss(source: CommandSourceStack, phase: BossPhase): Int {
        val player = source.playerOrException
        val state = BossFightState.get(source.server)
        if (state.fightActive && !state.awaitingReentry) {
            source.sendFailure(Component.translatable("commands.colorprogress.boss.start.already_active"))
            return 0
        }
        val arena = source.server.getLevel(ModBossDimension.KEY)
        if (arena == null) {
            source.sendFailure(Component.translatable("commands.colorprogress.boss.start.unavailable"))
            return 0
        }
        val facing = ToriiStructure.findFacing(arena, ToriiStructure.RETURN_ANCHOR) ?: Direction.NORTH
        val destination = Vec3.atBottomCenterOf(ToriiStructure.frontOf(ToriiStructure.RETURN_ANCHOR, facing))
        if (!player.teleportTo(arena, destination.x, destination.y, destination.z, emptySet(), player.yRot, player.xRot, false)) {
            source.sendFailure(Component.translatable("commands.colorprogress.boss.start.unavailable"))
            return 0
        }
        player.setGameMode(GameType.SURVIVAL)
        player.deltaMovement = Vec3.ZERO
        player.resetFallDistance()
        val progress = ColorProgressState.get(source.server)
        DyeColor.entries.forEach(progress::unlock)
        state.bossContentUnlocked = true
        UnlockSync.broadcast(source.server, progress.unlockedMask(), progress.counts())
        BossFightController.start(source.server, phase, allowReentry = true)
        source.sendSuccess(
            {
                Component.translatable(
                    "commands.colorprogress.dev.boss.start.success",
                    phase.number,
                    Component.translatable("color.minecraft.${phase.dye.getName()}"),
                )
            },
            true,
        )
        return 1
    }
}
