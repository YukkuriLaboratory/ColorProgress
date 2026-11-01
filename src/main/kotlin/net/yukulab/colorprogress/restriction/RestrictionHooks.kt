package net.yukulab.colorprogress.restriction

import me.shedaniel.autoconfig.AutoConfig
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents
import net.minecraft.resources.Identifier
import net.minecraft.server.MinecraftServer
import net.minecraft.world.entity.player.Player
import net.minecraft.world.item.DyeColor
import net.minecraft.world.item.ItemStack
import net.minecraft.world.level.Level
import net.minecraft.world.level.block.state.BlockState
import net.yukulab.colorprogress.ModConfig
import net.yukulab.colorprogress.state.ColorProgressState

object RestrictionHooks {
    @Volatile
    private var currentServer: MinecraftServer? = null

    // Called from the mod initializer. Kotlin object init is lazy; if this class is first touched
    // after SERVER_STARTED fires the handler never runs and currentServer stays null forever.
    @JvmStatic
    fun registerLifecycle() {
        ServerLifecycleEvents.SERVER_STARTED.register { currentServer = it }
        ServerLifecycleEvents.SERVER_STOPPED.register { currentServer = null }
    }

    /** No-op hook so the mod initializer force-initializes this object early (see ColorProgress.onInitialize). */
    @JvmStatic
    fun touch() {}

    @JvmStatic
    fun isUsable(level: Level, stack: ItemStack, categoryName: String): Boolean =
        RestrictionManager.isUsable(level, stack, RestrictionCategory.valueOf(categoryName))

    @JvmStatic
    fun isUsable(stack: ItemStack, categoryName: String): Boolean {
        val category = RestrictionCategory.valueOf(categoryName)
        val categoryEnabled = category.isEnabled(AutoConfig.getConfigHolder(ModConfig::class.java).config)
        val color = RestrictionManager.colorOf(stack)
        val server = currentServer
        val unlocked =
            if (server != null) {
                server.allLevels.any { level -> color in ColorProgressState.get(level.server).unlocked }
            } else {
                SidedUnlockView.clientView?.isUnlocked(color) ?: false
            }
        return RestrictionManager.isUsable(stack, categoryEnabled, unlocked)
    }

    @JvmStatic
    fun bindServer(server: MinecraftServer) {
        currentServer = server
    }

    @JvmStatic
    fun isBlockInteractable(level: Level, state: BlockState): Boolean = RestrictionManager.isBlockInteractable(level, state)

    @JvmStatic
    fun formatColorName(color: DyeColor): String = color.getName()

    @JvmStatic
    fun bossColorFor(entityId: String): String? =
        runCatching { Identifier.parse(entityId) }.getOrNull()?.let(EventHooks::bossColorFor)?.getName()

    @JvmStatic
    fun isBossDamageAllowed(level: Level, entityId: String): Boolean {
        val color = runCatching { Identifier.parse(entityId) }.getOrNull()?.let(EventHooks::bossColorFor) ?: return true
        return !RestrictionCategory.BOSS_DAMAGE.isEnabled(AutoConfig.getConfigHolder(ModConfig::class.java).config) ||
            RestrictionManager.isUnlocked(level, color)
    }

    @JvmStatic
    fun denyFeedback(player: Player, colorName: String) {
        DyeColor.byName(colorName, null)?.let { RestrictionManager.denyFeedback(player, it) }
    }
}
