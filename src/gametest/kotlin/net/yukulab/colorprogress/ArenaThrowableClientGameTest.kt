package net.yukulab.colorprogress

import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents
import net.minecraft.core.BlockPos
import net.minecraft.core.component.DataComponents
import net.minecraft.world.InteractionHand
import net.minecraft.world.entity.projectile.Projectile
import net.minecraft.world.item.DyeColor
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items
import net.minecraft.world.item.alchemy.PotionContents
import net.minecraft.world.item.alchemy.Potions
import net.minecraft.world.level.GameType
import net.yukulab.colorprogress.bossdim.ModBossDimension
import net.yukulab.colorprogress.network.UnlockSync
import net.yukulab.colorprogress.state.ColorProgressState
import org.apache.commons.lang3.function.FailableConsumer
import java.util.concurrent.CopyOnWriteArrayList

/**
 * Real right-click regression for throwables in the boss arena: the crosshair points at the floor, the use
 * button is pressed through the client input pipeline, and the server must end up with the projectile.
 * Covers the main hand, the off hand behind a non-throwing main hand, and a view that was moved from the
 * horizon to the floor right before the click (the throw must use the current pitch, not a stale one).
 */
class ArenaThrowableClientGameTest : FabricClientGameTest {
    private data class Outcome(
        val projectiles: List<String>,
        val minVerticalSpeed: Double,
        val mainCount: Int,
        val offhandCount: Int,
        val blockAboveFloorAir: Boolean,
    )

    /** Projectiles as they were added to the arena (type, launch vertical speed); they land within a few ticks. */
    private val spawned = CopyOnWriteArrayList<Pair<String, Double>>()

    private fun splash(count: Int) = ItemStack(Items.SPLASH_POTION, count).also {
        it.set(DataComponents.POTION_CONTENTS, PotionContents(Potions.HEALING))
    }

    override fun runTest(context: ClientGameTestContext) {
        val failures = mutableListOf<String>()
        ServerEntityEvents.ENTITY_LOAD.register { entity, level ->
            if (entity is Projectile && ModBossDimension.isArena(level)) {
                spawned += entity.type.toShortString() to entity.deltaMovement.y
            }
        }
        context.worldBuilder().create().use { world ->
            world.server.runOnServer(
                FailableConsumer { server ->
                    val progress = ColorProgressState.get(server)
                    DyeColor.entries.forEach(progress::unlock)
                    UnlockSync.broadcast(server, progress.unlockedMask(), progress.counts())
                },
            )
            world.connection.waitForClientboundPackets()

            fun setup(main: ItemStack, offhand: ItemStack) {
                world.server.runOnServer(
                    FailableConsumer { server ->
                        val arena = checkNotNull(server.getLevel(ModBossDimension.KEY))
                        spawned.clear()
                        val player = world.connection.serverPlayer
                        player.setGameMode(GameType.SURVIVAL)
                        player.abilities.invulnerable = true
                        player.onUpdateAbilities()
                        player.teleportTo(arena, 0.5, 2.0, 0.5, emptySet(), 0f, 0f, false)
                        player.setItemInHand(InteractionHand.MAIN_HAND, main)
                        player.setItemInHand(InteractionHand.OFF_HAND, offhand)
                        player.inventoryMenu.broadcastChanges()
                    },
                )
                world.connection.waitForClientboundPackets()
                context.waitTicks(5)
            }

            fun lookAtHorizonThenFloorAndUse(holdTicks: Int) {
                context.runOnClient(FailableConsumer { it.player!!.xRot = 0f })
                context.waitTicks(3)
                context.runOnClient(FailableConsumer { it.player!!.xRot = 90f })
                if (holdTicks > 0) {
                    context.input.holdKeyFor({ options -> options.keyUse }, holdTicks)
                } else {
                    context.input.pressKey { options -> options.keyUse }
                }
                context.waitTicks(5)
                world.connection.waitForClientboundPackets()
            }

            fun outcome(): Outcome {
                var result: Outcome? = null
                world.server.runOnServer(
                    FailableConsumer { server ->
                        val arena = checkNotNull(server.getLevel(ModBossDimension.KEY))
                        val player = world.connection.serverPlayer
                        val launches = spawned.toList()
                        result = Outcome(
                            launches.map { it.first },
                            launches.minOfOrNull { it.second } ?: Double.NaN,
                            player.mainHandItem.count,
                            player.offhandItem.count,
                            arena.getBlockState(BlockPos(0, arena.minY + 1, 0)).isAir,
                        )
                    },
                )
                return checkNotNull(result)
            }

            fun check(label: String, main: ItemStack, offhand: ItemStack, holdTicks: Int = 0, verify: (Outcome) -> String?) {
                setup(main, offhand)
                lookAtHorizonThenFloorAndUse(holdTicks)
                val outcome = outcome()
                val problem = verify(outcome)
                println("ColorProgress arena-throwable evidence [$label]: $outcome ${problem ?: "OK"}")
                if (problem != null) failures += "$label: $problem ($outcome)"
            }

            val thrownDownwards = { o: Outcome ->
                when {
                    o.projectiles.isEmpty() -> "no projectile spawned"
                    !(o.minVerticalSpeed < 0.0) -> "projectile launched with a stale (non-downward) pitch: vy=${o.minVerticalSpeed}"
                    else -> null
                }
            }

            check("main hand splash potion at floor", splash(2), ItemStack.EMPTY) { o ->
                thrownDownwards(o) ?: if (o.mainCount != 1) "main stack not consumed (${o.mainCount})" else null
            }
            check("off hand splash potion behind empty main hand", ItemStack.EMPTY, splash(2)) { o ->
                thrownDownwards(o) ?: if (o.offhandCount != 1) "off hand stack not consumed (${o.offhandCount})" else null
            }
            check("off hand splash potion behind sword", ItemStack(Items.IRON_SWORD), splash(2)) { o ->
                thrownDownwards(o) ?: if (o.offhandCount != 1) "off hand stack not consumed (${o.offhandCount})" else null
            }
            check("off hand splash potion behind block item", ItemStack(Items.STONE, 4), splash(2)) { o ->
                thrownDownwards(o)
                    ?: if (o.mainCount != 4 || !o.blockAboveFloorAir) "block item placed or consumed (${o.mainCount})" else null
            }
            check("main hand snowball at floor", ItemStack(Items.SNOWBALL, 2), ItemStack.EMPTY) { o ->
                thrownDownwards(o) ?: if (o.mainCount != 1) "snowball not consumed (${o.mainCount})" else null
            }
            check("block item at floor is still refused", ItemStack(Items.STONE, 4), ItemStack.EMPTY) { o ->
                if (o.mainCount != 4 || !o.blockAboveFloorAir || o.projectiles.isNotEmpty()) "block placed or consumed" else null
            }
            check("sword at floor does nothing", ItemStack(Items.IRON_SWORD), ItemStack.EMPTY) { o ->
                if (o.projectiles.isNotEmpty() || !o.blockAboveFloorAir) "unexpected effect" else null
            }
            check("trident charged and released at floor", ItemStack(Items.TRIDENT), ItemStack.EMPTY, holdTicks = 30) { o ->
                if (o.projectiles.isEmpty()) "trident was not thrown" else null
            }
        }
        check(failures.isEmpty()) { "Arena throwable regressions:\n" + failures.joinToString("\n") }
    }
}
