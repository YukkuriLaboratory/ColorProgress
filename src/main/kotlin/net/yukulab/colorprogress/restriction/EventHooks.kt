package net.yukulab.colorprogress.restriction

import me.shedaniel.autoconfig.AutoConfig
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents
import net.fabricmc.fabric.api.event.player.AttackEntityCallback
import net.fabricmc.fabric.api.event.player.UseBlockCallback
import net.fabricmc.fabric.api.event.player.UseItemCallback
import net.minecraft.core.registries.BuiltInRegistries
import net.minecraft.resources.Identifier
import net.minecraft.server.level.ServerPlayer
import net.minecraft.world.InteractionHand
import net.minecraft.world.InteractionResult
import net.minecraft.world.entity.player.Player
import net.minecraft.world.item.BlockItem
import net.minecraft.world.item.BucketItem
import net.minecraft.world.item.DyeColor
import net.minecraft.world.item.ItemStack
import net.minecraft.world.level.Level
import net.yukulab.colorprogress.ModConfig
import net.yukulab.colorprogress.bossdim.ModBossDimension
import net.yukulab.colorprogress.registry.ModBlocks

object EventHooks {
    private var bossColors: Map<Identifier, DyeColor> = emptyMap()

    fun register() {
        bossColors = config().bossColorEntries().toMap()

        UseItemCallback.EVENT.register { player, level, hand ->
            val stack = player.getItemInHand(hand)
            if (ModBossDimension.isArena(level) && (stack.item is BlockItem || stack.item is BucketItem)) {
                return@register InteractionResult.FAIL
            }
            val usable = RestrictionManager.isUsable(level, stack, RestrictionCategory.CONSUME_USE) &&
                RestrictionManager.isUsable(level, stack, RestrictionCategory.EQUIP)
            if (usable) {
                InteractionResult.PASS
            } else {
                RestrictionManager.denyFeedback(player, RestrictionManager.colorOf(stack))
                InteractionResult.FAIL
            }
        }

        UseBlockCallback.EVENT.register { player, level, hand, hitResult ->
            val stack = player.getItemInHand(hand)
            if (ModBossDimension.isArena(level)) {
                return@register if (ArenaThrowables.isThrowable(stack)) {
                    useThrowableInsteadOfBlock(player, level, hand, stack)
                } else {
                    InteractionResult.FAIL
                }
            }
            val targetingAltar = level.getBlockState(hitResult.blockPos).`is`(ModBlocks.ALTAR)
            if (targetingAltar || stack.item is BlockItem ||
                RestrictionManager.isUsable(level, stack, RestrictionCategory.BLOCK_INTERACTION)
            ) {
                InteractionResult.PASS
            } else {
                RestrictionManager.denyFeedback(player, RestrictionManager.colorOf(stack))
                InteractionResult.FAIL
            }
        }

        AttackEntityCallback.EVENT.register { player, level, _, _, _ ->
            val stack = player.mainHandItem
            if (RestrictionManager.isUsable(level, stack, RestrictionCategory.ATTACK)) {
                InteractionResult.PASS
            } else {
                RestrictionManager.denyFeedback(player, RestrictionManager.colorOf(stack))
                InteractionResult.FAIL
            }
        }

        ServerLivingEntityEvents.ALLOW_DAMAGE.register { entity, _, _ ->
            val color = bossColorFor(BuiltInRegistries.ENTITY_TYPE.getKey(entity.type))
            color == null || !RestrictionCategory.BOSS_DAMAGE.isEnabled(config()) ||
                RestrictionManager.isUnlocked(entity.level(), color)
        }
    }

    /**
     * Arena rule: blocks can neither be placed nor interacted with, but a throwable aimed at the floor must
     * still fly. Returning FAIL (as for every other item) stops the client from falling through to the plain
     * item use, so the throw is routed through the regular item-use path here and the block is never touched.
     * The color restriction stays enforced because `ServerPlayerGameMode.useItem` runs the UseItemCallback.
     */
    private fun useThrowableInsteadOfBlock(player: Player, level: Level, hand: InteractionHand, stack: ItemStack): InteractionResult {
        if (player !is ServerPlayer) {
            // The client only predicts; the server decides whether the throw happens. Locked colors are denied up front.
            return if (RestrictionManager.isUsable(level, stack, RestrictionCategory.CONSUME_USE) &&
                RestrictionManager.isUsable(level, stack, RestrictionCategory.EQUIP)
            ) {
                InteractionResult.SUCCESS
            } else {
                InteractionResult.FAIL
            }
        }
        val result = player.gameMode.useItem(player, level, stack, hand)
        return if (result.consumesAction()) result else InteractionResult.FAIL
    }

    internal fun bossColorFor(entityId: Identifier): DyeColor? = if (bossColors.isEmpty()) {
        config().bossColorEntries().toMap()[entityId]
    } else {
        bossColors[entityId]
    }

    private fun config(): ModConfig = AutoConfig.getConfigHolder(ModConfig::class.java).config
}
