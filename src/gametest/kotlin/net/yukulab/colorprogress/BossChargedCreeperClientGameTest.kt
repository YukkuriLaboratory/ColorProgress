package net.yukulab.colorprogress

import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext
import net.minecraft.core.BlockPos
import net.minecraft.world.entity.EntitySpawnReason
import net.minecraft.world.entity.EntityTypes
import net.minecraft.world.entity.ai.attributes.Attributes
import net.minecraft.world.entity.monster.Creeper
import net.minecraft.world.level.GameType
import net.minecraft.world.level.block.Blocks
import net.minecraft.world.level.gamerules.GameRules
import net.yukulab.colorprogress.boss.BossFightState
import net.yukulab.colorprogress.boss.BossSummonSpawner
import net.yukulab.colorprogress.boss.SummonFlags
import net.yukulab.colorprogress.bossdim.ModBossDimension
import net.yukulab.colorprogress.support.ClientShaderTestSupport.Rgb
import net.yukulab.colorprogress.support.ClientShaderTestSupport.readScreenshot
import net.yukulab.colorprogress.support.ClientShaderTestSupport.setShaderState
import net.yukulab.colorprogress.support.ClientShaderTestSupport.takeScreenshot
import net.yukulab.colorprogress.support.ClientShaderTestSupport.waitForSceneCompiledAndVisible
import org.apache.commons.lang3.function.FailableConsumer
import java.awt.image.BufferedImage
import java.util.function.Predicate

/** A surviving charged summon must visibly stop priming while its real AI waits to rearm. */
class BossChargedCreeperClientGameTest : FabricClientGameTest {
    override fun runTest(context: ClientGameTestContext) {
        val failures = mutableListOf<String>()
        context.worldBuilder().create().use { world ->
            world.server.runOnServer(
                FailableConsumer { server ->
                    val arena = checkNotNull(server.getLevel(ModBossDimension.KEY))
                    arena.gameRules.set(GameRules.MOB_GRIEFING, false, server)
                    BossFightState.get(server).apply {
                        bossContentUnlocked = false
                        fightActive = false
                    }
                    for (x in -8..8) {
                        for (z in -5..5) arena.setBlockAndUpdate(BlockPos(x, 124, z), Blocks.BEDROCK.defaultBlockState())
                        for (y in 125..132) arena.setBlockAndUpdate(BlockPos(x, y, 3), Blocks.CONCRETE.white().defaultBlockState())
                    }
                    val player = world.connection.serverPlayer
                    player.setGameMode(GameType.SURVIVAL)
                    checkNotNull(player.getAttribute(Attributes.MAX_HEALTH)).baseValue = 1024.0
                    checkNotNull(player.getAttribute(Attributes.EXPLOSION_KNOCKBACK_RESISTANCE)).baseValue = 1.0
                    player.health = 1024f
                    player.isNoGravity = true
                    player.teleportTo(arena, 0.5, 125.0, -2.0, emptySet(), 0f, 0f, false)
                },
            )
            context.waitTick()
            world.connection.waitForClientboundPackets()
            context.runOnClient(
                FailableConsumer { client ->
                    client.options.renderDistance().set(5)
                    client.options.broadcastOptions()
                    client.options.bobView().set(false)
                    client.options.damageTiltStrength().set(0.0)
                    client.options.fov().set(70)
                    if (!client.gui.hud.isHidden) client.gui.hud.toggle()
                },
            )
            context.input.lookAt(BlockPos(0, 126, 0))
            world.connection.waitForChunksRender()
            try {
                for ((label, mask, enabled) in modes) {
                    lateinit var creeper: Creeper
                    world.server.runOnServer(
                        FailableConsumer { server ->
                            val arena = checkNotNull(server.getLevel(ModBossDimension.KEY))
                            world.connection.serverPlayer.health = 1024f
                            creeper = checkNotNull(EntityTypes.CREEPER.create(arena, EntitySpawnReason.EVENT))
                            BossSummonSpawner.applyFlags(creeper, SummonFlags(charged = true), arena)
                            creeper.addTag(BossSummonSpawner.SUMMON_TAG)
                            creeper.setPos(0.5, 125.0, 0.5)
                            creeper.setYRot(180f)
                            creeper.setYBodyRot(180f)
                            creeper.setYHeadRot(180f)
                            creeper.isNoAi = true
                            creeper.isNoGravity = true
                            creeper.setPersistenceRequired()
                            checkNotNull(creeper.getAttribute(Attributes.MOVEMENT_SPEED)).baseValue = 0.0
                            check(arena.addFreshEntity(creeper))
                        },
                    )
                    world.connection.waitForClientboundPackets()
                    context.waitFor(Predicate { it.level?.getEntity(creeper.id) is Creeper })
                    setShaderState(context, mask, enabled)
                    world.connection.waitForChunksRender(false)
                    waitForSceneCompiledAndVisible(context, BlockPos(0, 126, 3))
                    fun freeze(frozen: Boolean) {
                        world.server.runOnServer(FailableConsumer { it.tickRateManager().setFrozen(frozen) })
                        context.waitFor(Predicate { it.level?.tickRateManager()?.runsNormally() == !frozen })
                    }
                    fun capture(stage: String): Pair<BufferedImage, Float> {
                        var swelling = -1f
                        context.runOnClient(
                            FailableConsumer { client ->
                                val entity = checkNotNull(client.level?.getEntity(creeper.id) as? Creeper)
                                // Fix the charged armor's texture phase; leave the synchronized fuse untouched.
                                entity.tickCount = 40
                                swelling = entity.getSwelling(1f)
                            },
                        )
                        context.waitTick()
                        return readScreenshot(takeScreenshot(context, "boss-charged-creeper-$label-$stage")) to swelling
                    }
                    freeze(true)
                    val reference = capture("reference")
                    freeze(false)
                    world.server.runOnServer(
                        FailableConsumer {
                            creeper.isNoAi = false
                            creeper.target = world.connection.serverPlayer
                        },
                    )
                    // The actual SwellGoal, fuse and explosion must damage the nearby survival player.
                    context.waitFor(Predicate { (it.player?.health ?: 1024f) < 1024f })
                    context.waitTicks(3)
                    world.connection.waitForClientboundPackets()
                    freeze(true)
                    val afterBlast = capture("after-blast")
                    freeze(false)
                    context.waitTicks(40)
                    freeze(true)
                    val waiting = capture("waiting")
                    world.server.runOnServer(
                        FailableConsumer {
                            check(creeper.isAlive && !creeper.isRemoved && creeper.getSwelling(1f) == 0f) {
                                "Server creeper is not waiting after its real AI explosion"
                            }
                        },
                    )
                    for ((stage, actual) in listOf("after-blast" to afterBlast, "waiting" to waiting)) {
                        try {
                            assertWaiting(label, stage, reference.first, actual.first, actual.second)
                        } catch (failure: IllegalStateException) {
                            failures += "$label/$stage: ${failure.message}"
                        }
                    }
                    var afterFirstBlastHealth = 0f
                    context.runOnClient(FailableConsumer { afterFirstBlastHealth = checkNotNull(it.player).health })
                    freeze(false)
                    context.waitFor(
                        Predicate { client ->
                            val entity = client.level?.getEntity(creeper.id) as? Creeper
                            entity != null && entity.getSwelling(1f) > 0.5f
                        },
                    )
                    freeze(true)
                    val rearmed = capture("rearmed")
                    println("Charged creeper $label/rearmed: swelling=${rearmed.second}, previousHealth=$afterFirstBlastHealth")
                    check(rearmed.second > 0.5f) { "Client fuse did not restart after the synchronized wait" }
                    freeze(false)
                    context.waitFor(Predicate { (it.player?.health ?: afterFirstBlastHealth) < afterFirstBlastHealth })
                    world.server.runOnServer(
                        FailableConsumer {
                            check(creeper.isAlive)
                            creeper.discard()
                        },
                    )
                }
            } finally {
                world.server.runOnServer(FailableConsumer { it.tickRateManager().setFrozen(false) })
                context.runOnClient(FailableConsumer { if (it.gui.hud.isHidden) it.gui.hud.toggle() })
            }
        }
        check(failures.isEmpty()) { "Charged creeper cooldown visual failures:\n${failures.joinToString("\n")}" }
    }

    private fun assertWaiting(label: String, stage: String, reference: BufferedImage, actual: BufferedImage, swelling: Float) {
        fun colored(image: BufferedImage): List<Pair<Int, Int>> = buildList {
            for (y in image.height / 10..image.height * 9 / 10) {
                for (x in image.width / 5..image.width * 4 / 5) {
                    val rgb = Rgb.fromArgb(image.getRGB(x, y))
                    if (rgb.channelSpread >= 25 && rgb.green > rgb.red * 1.15) add(x to y)
                }
            }
        }
        val before = colored(reference)
        val after = colored(actual)
        fun width(pixels: List<Pair<Int, Int>>): Int = if (pixels.isEmpty()) {
            0
        } else {
            pixels.maxOf { it.first } - pixels.minOf { it.first } + 1
        }
        val referenceWidth = width(before)
        val actualWidth = width(after)
        val evidence = after.take(5).map { (x, y) ->
            "($x,$y):${Rgb.fromArgb(reference.getRGB(x, y))}->${Rgb.fromArgb(actual.getRGB(x, y))}"
        }
        println(
            "Charged creeper $label/$stage: swelling=$swelling, colored=${before.size}->${after.size}, " +
                "width=$referenceWidth->$actualWidth, RGB=$evidence",
        )
        check(before.size >= 500 && after.size >= 500) { "Creeper pixels are missing" }
        check(actualWidth <= referenceWidth * 1.1 + 3) { "Waiting creeper is still visibly expanded" }
        check(swelling == 0f) { "Client fuse remains active during the server cooldown: $swelling" }
    }

    private data class Mode(val label: String, val mask: Int, val enabled: Boolean)

    private val modes = listOf(Mode("vanilla", 0, false), Mode("locked", 0, true), Mode("unlocked", 65535, true))
}
