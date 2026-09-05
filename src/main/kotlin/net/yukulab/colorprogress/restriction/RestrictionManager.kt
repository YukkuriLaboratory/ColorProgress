package net.yukulab.colorprogress.restriction

import me.shedaniel.autoconfig.AutoConfig
import net.minecraft.network.chat.Component
import net.minecraft.server.level.ServerLevel
import net.minecraft.world.entity.player.Player
import net.minecraft.world.item.DyeColor
import net.minecraft.world.item.ItemStack
import net.minecraft.world.level.Level
import net.minecraft.world.level.block.state.BlockState
import net.yukulab.colorprogress.ModConfig
import net.yukulab.colorprogress.color.ColorLookup
import net.yukulab.colorprogress.registry.ModBlocks
import net.yukulab.colorprogress.state.ColorProgressState
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

object RestrictionManager {
    private const val FEEDBACK_INTERVAL_TICKS = 40L
    private val lastFeedbackTicks = ConcurrentHashMap<FeedbackKey, Long>()

    fun colorOf(stack: ItemStack): DyeColor = ColorLookup.colorOf(stack)

    fun colorOf(state: BlockState): DyeColor = ColorLookup.colorOf(state)

    fun isUnlocked(level: Level, color: DyeColor): Boolean = if (level is ServerLevel) {
        color in ColorProgressState.get(level.server).unlocked
    } else {
        // Client state is installed by the client entrypoint. Absent state stays locked as the safe enforcement default.
        SidedUnlockView.clientView?.isUnlocked(color) ?: false
    }

    fun isUsable(level: Level, stack: ItemStack, category: RestrictionCategory): Boolean = isUsable(
        stack,
        category.isEnabled(config()),
        stack.isEmpty || isUnlocked(level, colorOf(stack)),
    )

    fun isBlockInteractable(level: Level, state: BlockState): Boolean =
        // The altar unlocks colors, so gating it behind an unlocked color would deadlock the game.
        state.`is`(ModBlocks.ALTAR) ||
            !RestrictionCategory.BLOCK_INTERACTION.isEnabled(config()) ||
            isUnlocked(level, colorOf(state))

    fun denyFeedback(player: Player, color: DyeColor) {
        val gameTime = player.level().gameTime
        val key = FeedbackKey(player.uuid, color)
        val previous = lastFeedbackTicks.putIfAbsent(key, gameTime)
        if (previous == null || gameTime - previous >= FEEDBACK_INTERVAL_TICKS) {
            lastFeedbackTicks[key] = gameTime
            player.sendOverlayMessage(
                Component.translatable(
                    "message.colorprogress.locked_item",
                    Component.translatable("color.minecraft.${color.getName()}"),
                ),
            )
        }
    }

    internal fun isUsable(stack: ItemStack, categoryEnabled: Boolean, colorUnlocked: Boolean): Boolean =
        !categoryEnabled || stack.isEmpty || colorUnlocked

    private fun config(): ModConfig = AutoConfig.getConfigHolder(ModConfig::class.java).config

    private data class FeedbackKey(val playerId: UUID, val color: DyeColor)
}
