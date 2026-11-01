package net.yukulab.colorprogress.restriction

import me.shedaniel.autoconfig.AutoConfig
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents
import net.fabricmc.fabric.api.event.player.AttackEntityCallback
import net.fabricmc.fabric.api.event.player.UseBlockCallback
import net.fabricmc.fabric.api.event.player.UseItemCallback
import net.minecraft.core.registries.BuiltInRegistries
import net.minecraft.resources.Identifier
import net.minecraft.world.InteractionResult
import net.minecraft.world.item.BlockItem
import net.minecraft.world.item.BucketItem
import net.minecraft.world.item.DyeColor
import net.minecraft.world.item.Items
import net.minecraft.world.level.block.Blocks
import net.minecraft.world.level.block.EndPortalFrameBlock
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
            if (ModBossDimension.isArena(level)) return@register InteractionResult.FAIL
            val stack = player.getItemInHand(hand)
            val targetState = level.getBlockState(hitResult.blockPos)
            if (stack.item === Items.ENDER_EYE &&
                targetState.`is`(Blocks.END_PORTAL_FRAME) &&
                !targetState.getValue(EndPortalFrameBlock.HAS_EYE) &&
                RestrictionCategory.END_PORTAL.isEnabled(config()) &&
                !RestrictionManager.isUnlocked(level, DyeColor.LIME)
            ) {
                RestrictionManager.denyFeedback(player, DyeColor.LIME)
                return@register InteractionResult.FAIL
            }
            val targetingAltar = targetState.`is`(ModBlocks.ALTAR)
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

    internal fun bossColorFor(entityId: Identifier): DyeColor? = if (bossColors.isEmpty()) {
        config().bossColorEntries().toMap()[entityId]
    } else {
        bossColors[entityId]
    }

    private fun config(): ModConfig = AutoConfig.getConfigHolder(ModConfig::class.java).config
}
