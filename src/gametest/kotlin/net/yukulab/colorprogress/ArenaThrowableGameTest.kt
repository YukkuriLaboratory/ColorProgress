package net.yukulab.colorprogress

import net.fabricmc.fabric.api.gametest.v1.GameTest
import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.core.component.DataComponents
import net.minecraft.core.registries.Registries
import net.minecraft.gametest.framework.GameTestHelper
import net.minecraft.resources.Identifier
import net.minecraft.resources.ResourceKey
import net.minecraft.server.level.ServerLevel
import net.minecraft.server.level.ServerPlayer
import net.minecraft.world.InteractionHand
import net.minecraft.world.InteractionResult
import net.minecraft.world.entity.projectile.Projectile
import net.minecraft.world.item.DyeColor
import net.minecraft.world.item.Item
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items
import net.minecraft.world.item.alchemy.PotionContents
import net.minecraft.world.item.alchemy.Potions
import net.minecraft.world.level.GameType
import net.minecraft.world.phys.BlockHitResult
import net.minecraft.world.phys.Vec3
import net.yukulab.colorprogress.restriction.ArenaThrowables
import net.yukulab.colorprogress.restriction.RestrictionCategory
import net.yukulab.colorprogress.restriction.RestrictionManager
import net.yukulab.colorprogress.state.ColorProgressState

/**
 * Regression for the boss-arena bug where aiming a splash potion (or any other throwable) at the floor did
 * nothing because the arena-wide UseBlockCallback answered FAIL regardless of the held item. The real-click
 * flow is covered by [ArenaThrowableClientGameTest]; here the server contract is pinned: every use-on-block
 * packet is refused, while the plain item-use packet the client now falls back to throws the item.
 */
class ArenaThrowableGameTest {
    private fun arena(helper: GameTestHelper): ServerLevel = requireNotNull(
        helper.level.server.getLevel(
            ResourceKey.create(Registries.DIMENSION, Identifier.fromNamespaceAndPath("colorprogress", "boss_arena")),
        ),
    ) { "boss_arena dimension must exist" }

    private fun potion(item: Item): ItemStack = ItemStack(item, 2).also {
        it.set(DataComponents.POTION_CONTENTS, PotionContents(Potions.HEALING))
    }

    private fun withArenaPlayer(helper: GameTestHelper, block: (ServerLevel, ServerPlayer, BlockHitResult) -> Unit) {
        val level = arena(helper)
        val player = helper.makeMockServerPlayerInLevel()
        try {
            player.setGameMode(GameType.SURVIVAL)
            player.teleportTo(level, 0.5, 2.0, 0.5, emptySet(), 0f, 90f, false)
            val floor = BlockPos(0, level.minY, 0)
            block(level, player, BlockHitResult(Vec3.atCenterOf(floor).add(0.0, 0.5, 0.0), Direction.UP, floor, false))
        } finally {
            level.getEntitiesOfClass(Projectile::class.java, player.boundingBox.inflate(32.0)).forEach { it.discard() }
            level.server.playerList.remove(player)
        }
    }

    private fun projectilesNear(level: ServerLevel, player: ServerPlayer) =
        level.getEntitiesOfClass(Projectile::class.java, player.boundingBox.inflate(16.0))

    @GameTest
    fun throwablesAreThrownThroughItemUse(helper: GameTestHelper) {
        val throwables = listOf(
            "splash_potion" to potion(Items.SPLASH_POTION),
            "lingering_potion" to potion(Items.LINGERING_POTION),
            "snowball" to ItemStack(Items.SNOWBALL, 2),
            "egg" to ItemStack(Items.EGG, 2),
            "blue_egg" to ItemStack(Items.BLUE_EGG, 2),
            "brown_egg" to ItemStack(Items.BROWN_EGG, 2),
            "ender_pearl" to ItemStack(Items.ENDER_PEARL, 2),
            "experience_bottle" to ItemStack(Items.EXPERIENCE_BOTTLE, 2),
            "wind_charge" to ItemStack(Items.WIND_CHARGE, 2),
        )
        withArenaPlayer(helper) { level, player, _ ->
            val state = ColorProgressState.get(level.server)
            val locked = state.unlocked.toSet()
            try {
                DyeColor.entries.forEach { state.unlock(it) }
                for ((name, stack) in throwables) {
                    level.getEntitiesOfClass(Projectile::class.java, player.boundingBox.inflate(32.0)).forEach { it.discard() }
                    player.teleportTo(level, 0.5, 2.0, 0.5, emptySet(), 0f, 90f, false)
                    player.setItemInHand(InteractionHand.MAIN_HAND, stack)
                    val before = stack.count
                    val result = player.gameMode.useItem(player, level, stack, InteractionHand.MAIN_HAND)
                    helper.assertTrue(result.consumesAction(), "$name must be thrown through the plain item use, got $result")
                    helper.assertTrue(
                        projectilesNear(level, player).isNotEmpty() || name == "ender_pearl",
                        "$name must spawn a projectile entity",
                    )
                    helper.assertValueEqual(player.mainHandItem.count, before - 1, "$name must consume one item")
                }
            } finally {
                DyeColor.entries.filter { it !in locked }.forEach { state.removeUnlocked(it) }
            }
        }
        helper.succeed()
    }

    @GameTest
    fun useOnBlockPacketDeniedForEveryItem(helper: GameTestHelper) {
        withArenaPlayer(helper) { level, player, hit ->
            val denied = listOf(
                ItemStack(Items.STONE, 2),
                potion(Items.SPLASH_POTION),
                ItemStack(Items.SNOWBALL, 2),
                ItemStack(Items.ENDER_PEARL, 2),
                ItemStack(Items.FIRE_CHARGE, 2),
                ItemStack(Items.FIREWORK_ROCKET, 2),
                ItemStack(Items.FLINT_AND_STEEL),
                ItemStack(Items.ARROW, 2),
                ItemStack(Items.WATER_BUCKET),
                ItemStack(Items.BONE_MEAL, 2),
                ItemStack.EMPTY,
            )
            for (stack in denied) {
                val before = stack.count
                player.setItemInHand(InteractionHand.MAIN_HAND, stack)
                val result = player.gameMode.useItemOn(player, level, stack, InteractionHand.MAIN_HAND, hit)
                helper.assertValueEqual(result, InteractionResult.FAIL, "${stack.item} on arena block")
                helper.assertTrue(level.getBlockState(hit.blockPos.above()).isAir, "${stack.item} must not change blocks")
                helper.assertTrue(projectilesNear(level, player).isEmpty(), "${stack.item} must not spawn a projectile")
                helper.assertValueEqual(stack.count, before, "${stack.item} must not be consumed")
            }
        }
        helper.succeed()
    }

    @GameTest
    fun lockedThrowableStillDenied(helper: GameTestHelper) {
        withArenaPlayer(helper) { level, player, _ ->
            val stack = ItemStack(Items.SNOWBALL, 2)
            val color = RestrictionManager.colorOf(stack)
            val state = ColorProgressState.get(level.server)
            val wasUnlocked = color in state.unlocked
            state.removeUnlocked(color)
            try {
                helper.assertFalse(
                    RestrictionManager.isUsable(level, stack, RestrictionCategory.CONSUME_USE),
                    "precondition: snowball color $color must be locked with consume_use restriction enabled",
                )
                player.setItemInHand(InteractionHand.MAIN_HAND, stack)
                val result = player.gameMode.useItem(player, level, stack, InteractionHand.MAIN_HAND)
                helper.assertValueEqual(result, InteractionResult.FAIL, "locked snowball item use")
                helper.assertValueEqual(stack.count, 2, "locked snowball must not be consumed")
                helper.assertTrue(projectilesNear(level, player).isEmpty(), "locked snowball must not fly")
            } finally {
                if (wasUnlocked) state.unlock(color)
            }
        }
        helper.succeed()
    }

    @GameTest
    fun throwableClassification(helper: GameTestHelper) {
        helper.assertTrue(ArenaThrowables.isThrowable(potion(Items.SPLASH_POTION)), "splash potion")
        helper.assertTrue(ArenaThrowables.isThrowable(ItemStack(Items.ENDER_PEARL)), "ender pearl (not a ProjectileItem)")
        helper.assertFalse(ArenaThrowables.isThrowable(ItemStack(Items.FIRE_CHARGE)), "fire charge is a ProjectileItem but places fire")
        helper.assertFalse(ArenaThrowables.isThrowable(ItemStack(Items.ARROW)), "arrow is a ProjectileItem but is not thrown by hand")
        helper.assertFalse(ArenaThrowables.isThrowable(ItemStack.EMPTY), "empty hand")
        helper.assertFalse(ArenaThrowables.isThrowable(ItemStack(Items.STONE)), "block item")
        helper.succeed()
    }
}
