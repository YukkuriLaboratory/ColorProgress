package net.yukulab.colorprogress

import com.mojang.authlib.GameProfile
import io.netty.channel.embedded.EmbeddedChannel
import net.fabricmc.fabric.api.gametest.v1.GameTest
import net.minecraft.core.BlockPos
import net.minecraft.core.component.DataComponents
import net.minecraft.gametest.framework.GameTestHelper
import net.minecraft.network.Connection
import net.minecraft.network.protocol.PacketFlow
import net.minecraft.server.level.ClientInformation
import net.minecraft.server.level.ServerPlayer
import net.minecraft.server.network.CommonListenerCookie
import net.minecraft.server.network.ServerGamePacketListenerImpl
import net.minecraft.tags.EnchantmentTags
import net.minecraft.world.entity.item.ItemEntity
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items
import net.minecraft.world.item.alchemy.Potions
import net.minecraft.world.level.GameType
import net.minecraft.world.phys.Vec3
import java.util.UUID

class DevelopmentBattleKitGameTest {
    @GameTest
    fun kitGivesEnchantedEquipmentAndExactSupplies(helper: GameTestHelper) = withPlayer(helper) { player, drops ->
        execute(player)
        check(drops().isEmpty()) { "A complete kit must fit into an empty inventory" }
        assertKit(inventoryStacks(player))
    }

    @GameTest
    fun kitDropsEveryItemWhenSurvivalInventoryIsFull(helper: GameTestHelper) = withPlayer(helper) { player, drops ->
        check(player.gameMode() == GameType.SURVIVAL)
        fillInventory(player)
        execute(player)
        assertKit(drops().map { it.item })
        check(inventoryStacks(player).all { it.`is`(Items.STONE) && it.count == 64 }) {
            "Giving a kit must preserve existing inventory contents"
        }
        check(drops().all { !it.hasPickUpDelay() }) { "Overflow must be immediately collectible" }
    }

    @GameTest
    fun kitPreservesOverflowInCreativeMode(helper: GameTestHelper) = withPlayer(helper) { player, drops ->
        player.setGameMode(GameType.CREATIVE)
        fillInventory(player)
        execute(player)
        assertKit(drops().map { it.item })
        check(inventoryStacks(player).all { it.`is`(Items.STONE) && it.count == 64 })
        check(player.gameMode() == GameType.CREATIVE) { "Obtaining a kit must not change game mode" }
    }

    @GameTest
    fun kitSplitsPartiallyFittingStacksWithoutLosingItems(helper: GameTestHelper) = withPlayer(helper) { player, drops ->
        fillInventory(player)
        player.inventory.setItem(0, ItemStack(Items.ARROW, 60))
        execute(player)
        check(player.inventory.getItem(0).count == 64)
        check(drops().filter { it.item.`is`(Items.ARROW) }.sumOf { it.item.count } == 252) {
            "Only four of the 256 granted arrows fit; the remaining 252 must drop"
        }
        assertKit(
            inventoryStacks(player).filterNot { it.`is`(Items.STONE) }.map { stack ->
                if (stack.`is`(Items.ARROW)) stack.copyWithCount(stack.count - 60) else stack
            } + drops().map { it.item },
        )
        check((1 until player.inventory.containerSize).all { player.inventory.getItem(it).`is`(Items.STONE) })
    }

    private fun execute(player: ServerPlayer) {
        val server = player.level().server
        check(
            server.commands.dispatcher.execute(
                "colorprogress dev kit",
                server.createCommandSourceStack().withEntity(player),
            ) == 1,
        ) { "Development kit command must succeed for a player" }
    }

    private fun fillInventory(player: ServerPlayer) {
        for (slot in 0 until player.inventory.containerSize) {
            player.inventory.setItem(slot, ItemStack(Items.STONE, 64))
        }
    }

    private fun inventoryStacks(player: ServerPlayer): List<ItemStack> =
        (0 until player.inventory.containerSize).map { player.inventory.getItem(it) }.filterNot(ItemStack::isEmpty)

    private fun assertKit(stacks: List<ItemStack>) {
        val equipment = setOf(
            Items.NETHERITE_HELMET,
            Items.NETHERITE_CHESTPLATE,
            Items.NETHERITE_LEGGINGS,
            Items.NETHERITE_BOOTS,
            Items.NETHERITE_SWORD,
            Items.BOW,
        )
        val expectedCounts = equipment.associateWith { 1 } + mapOf(
            Items.ARROW to 256,
            Items.COOKED_BEEF to 64,
            Items.GOLDEN_APPLE to 10,
            Items.SPLASH_POTION to 10,
        )
        val actualCounts = stacks.groupBy { it.item }.mapValues { (_, items) -> items.sumOf { it.count } }
        check(actualCounts == expectedCounts) { "Incorrect battle kit counts: $actualCounts" }
        check(stacks.all { it.count in 1..it.maxStackSize }) { "Kit must respect every item's stack limit" }
        stacks.filter { it.item in equipment }.forEach { stack ->
            check(stack.isEnchanted) { "Missing random enchantments on ${stack.item}" }
            stack.enchantments.entrySet().forEach { enchantment ->
                check(enchantment.key.`is`(EnchantmentTags.IN_ENCHANTING_TABLE)) {
                    "Kit must only use enchanting-table enchantments"
                }
                check(enchantment.key.value().canEnchant(stack)) { "Incompatible enchantment on ${stack.item}" }
                check(enchantment.intValue in 1..enchantment.key.value().maxLevel)
            }
        }
        stacks.filter { it.`is`(Items.SPLASH_POTION) }.forEach { stack ->
            check(stack.count == 1 && stack.get(DataComponents.POTION_CONTENTS)?.`is`(Potions.HEALING) == true) {
                "Kit must contain ten individual splash potions of Healing I"
            }
        }
    }

    private fun withPlayer(helper: GameTestHelper, test: (ServerPlayer, () -> List<ItemEntity>) -> Unit) {
        val level = helper.level
        val previousItems = level.allEntities.filterIsInstance<ItemEntity>().map { it.uuid }.toSet()
        val player = ServerPlayer(level.server, level, GameProfile(UUID.randomUUID(), "kit_tester"), ClientInformation.createDefault())
        val connection = Connection(PacketFlow.SERVERBOUND)
        val channel = EmbeddedChannel(connection)
        player.connection = ServerGamePacketListenerImpl(
            level.server,
            connection,
            player,
            CommonListenerCookie.createInitial(player.gameProfile, false),
        )
        fun drops(): List<ItemEntity> = level.allEntities.filterIsInstance<ItemEntity>().filter { it.uuid !in previousItems }
        try {
            player.setGameMode(GameType.SURVIVAL)
            check(player.gameMode() == GameType.SURVIVAL) { "Kit tests must start with an actual survival player" }
            player.setPos(Vec3.atBottomCenterOf(helper.absolutePos(BlockPos(1, 2, 1))))
            level.addNewPlayer(player)
            test(player, ::drops)
            helper.succeed()
        } finally {
            drops().forEach { it.discard() }
            player.inventory.clearContent()
            player.discard()
            channel.finishAndReleaseAll()
        }
    }
}
