package net.yukulab.colorprogress

import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext
import net.minecraft.core.BlockPos
import net.minecraft.world.effect.MobEffectInstance
import net.minecraft.world.effect.MobEffects
import net.minecraft.world.item.DyeColor
import net.minecraft.world.level.GameType
import net.minecraft.world.level.block.Blocks
import net.yukulab.colorprogress.boss.BossFightState
import net.yukulab.colorprogress.boss.BossPhase
import net.yukulab.colorprogress.boss.GontaroEntity
import net.yukulab.colorprogress.bossdim.ModBossDimension
import net.yukulab.colorprogress.registry.ModEntities
import net.yukulab.colorprogress.support.ClientShaderTestSupport.Rgb
import net.yukulab.colorprogress.support.ClientShaderTestSupport.readScreenshot
import net.yukulab.colorprogress.support.ClientShaderTestSupport.setShaderState
import net.yukulab.colorprogress.support.ClientShaderTestSupport.takeScreenshot
import net.yukulab.colorprogress.support.ClientShaderTestSupport.waitForSceneCompiledAndVisible
import org.apache.commons.lang3.function.FailableConsumer
import java.awt.image.BufferedImage
import java.util.function.Predicate

/** Image regressions for the protection gate and Darkness in the full-bright arena. */
class BossCombatVisualClientGameTest : FabricClientGameTest {
    override fun runTest(context: ClientGameTestContext) {
        val failures = mutableListOf<String>()
        fun verify(label: String, assertion: () -> Unit) {
            try {
                assertion()
            } catch (failure: IllegalStateException) {
                failures += "$label: ${failure.message}"
            }
        }
        context.worldBuilder().create().use { world ->
            lateinit var boss: GontaroEntity
            world.server.runOnServer(
                FailableConsumer { server ->
                    val arena = checkNotNull(server.getLevel(ModBossDimension.KEY))
                    BossFightState.get(server).apply {
                        bossContentUnlocked = false
                        fightActive = false
                        currentPhase = BossPhase.GREEN.number
                    }
                    for (x in -12..12) {
                        for (z in -16..12) arena.setBlockAndUpdate(BlockPos(x, 124, z), Blocks.BEDROCK.defaultBlockState())
                    }
                    boss = GontaroEntity(ModEntities.GONTARO, arena)
                    boss.setPos(0.5, 125.0, 8.5)
                    boss.setYRot(180f)
                    boss.setYHeadRot(180f)
                    boss.setYBodyRot(180f)
                    boss.setPhase(BossPhase.GREEN.number)
                    check(!boss.isBarrierActive()) { "Barrier is active before the fight" }
                    check(arena.addFreshEntity(boss))
                    val player = world.connection.serverPlayer
                    player.setGameMode(GameType.CREATIVE)
                    player.teleportTo(arena, 0.5, 129.0, -14.5, emptySet(), 0f, 0f, false)
                    player.abilities.flying = true
                    player.onUpdateAbilities()
                },
            )
            context.waitTick()
            world.connection.waitForClientboundPackets()
            context.runOnClient(
                FailableConsumer { client ->
                    client.options.renderDistance().set(5)
                    client.options.broadcastOptions()
                    client.options.guiScale().set(1)
                    client.resizeGui()
                    client.options.bobView().set(false)
                    client.options.fov().set(70)
                    client.options.darknessEffectScale().set(1.0)
                },
            )
            context.input.lookAt(BlockPos(0, 131, 8))
            world.connection.waitForChunksRender()
            // Hold the hover, texture animation and energy-swirl time steady across comparisons.
            world.server.runOnServer(FailableConsumer { it.tickRateManager().setFrozen(true) })
            context.waitFor(Predicate { it.level?.tickRateManager()?.runsNormally() == false })
            try {
                for ((label, mask, enabled) in modes) {
                    setShaderState(context, mask, enabled)
                    world.connection.waitForChunksRender(false)
                    waitForSceneCompiledAndVisible(context, BlockPos(0, 124, 8))
                    fun capture(active: Boolean, stage: String): BufferedImage {
                        world.server.runOnServer(FailableConsumer { boss.setBarrierActive(active) })
                        world.connection.waitForClientboundPackets()
                        context.waitFor(
                            Predicate { client ->
                                (client.level?.getEntity(boss.id) as? GontaroEntity)?.isBarrierActive() == active
                            },
                        )
                        context.waitTicks(3)
                        return readScreenshot(takeScreenshot(context, "boss-combat-shield-$label-$stage"))
                    }
                    val before = capture(false, "before")
                    val protected = capture(true, "protected")
                    val cleared = capture(false, "cleared")
                    verify("shield $label") { assertBarrier(before, protected, cleared) }
                }
            } finally {
                world.server.runOnServer(FailableConsumer { it.tickRateManager().setFrozen(false) })
            }
            world.server.runOnServer(
                FailableConsumer { server ->
                    boss.discard()
                    val arena = checkNotNull(server.getLevel(ModBossDimension.KEY))
                    BossFightState.get(server).currentPhase = BossPhase.PURPLE.number
                    for (y in 125..130) {
                        for (x in -6..-4) {
                            arena.setBlockAndUpdate(
                                BlockPos(x, y, -7),
                                Blocks.CONCRETE.pick(DyeColor.RED).defaultBlockState(),
                            )
                        }
                        for (x in 4..6) arena.setBlockAndUpdate(BlockPos(x, y, 8), Blocks.CONCRETE.white().defaultBlockState())
                    }
                    world.connection.serverPlayer.teleportTo(arena, 0.5, 125.0, -14.5, emptySet(), 0f, 0f, false)
                },
            )
            context.waitTick()
            world.connection.waitForClientboundPackets()
            context.input.lookAt(BlockPos(0, 126, 8))
            for ((label, mask, enabled) in modes) {
                world.server.runOnServer(FailableConsumer { world.connection.serverPlayer.removeEffect(MobEffects.DARKNESS) })
                context.waitTicks(30)
                setShaderState(context, mask, enabled)
                world.connection.waitForChunksRender(false)
                waitForSceneCompiledAndVisible(context, BlockPos(4, 126, 8))
                val clear = captureDarknessPhase(context, "boss-combat-darkness-$label-clear")
                world.server.runOnServer(
                    FailableConsumer {
                        world.connection.serverPlayer.addEffect(MobEffectInstance(MobEffects.DARKNESS, 240, 0, false, false))
                    },
                )
                context.waitFor(Predicate { it.player?.hasEffect(MobEffects.DARKNESS) == true })
                context.waitTicks(40)
                world.connection.waitForClientboundPackets()
                val dark = captureDarknessPhase(context, "boss-combat-darkness-$label-dark")
                verify("darkness $label") { assertDarkness(clear, dark) }
            }
            world.server.runOnServer(FailableConsumer { world.connection.serverPlayer.removeEffect(MobEffects.DARKNESS) })
        }
        check(failures.isEmpty()) { "Boss combat visual failures:\n${failures.joinToString("\n")}" }
    }

    private fun captureDarknessPhase(context: ClientGameTestContext, name: String): BufferedImage {
        context.runOnClient(
            FailableConsumer { client ->
                val player = checkNotNull(client.player)
                // LightmapRenderStateExtractor pulses with max(0, cos(ticks * PI / 40)).
                // Tick 40 is the center of its zero-darkening plateau; nearby lighting
                // stays identical while the fully blended effect still applies distance fog.
                player.tickCount = 40
                player.getEffect(MobEffects.DARKNESS)?.skipBlending()
            },
        )
        context.waitTick() // Refresh the lightmap after fixing the pulse and effect blend.
        return readScreenshot(takeScreenshot(context, name))
    }

    private fun assertBarrier(before: BufferedImage, protected: BufferedImage, cleared: BufferedImage) {
        val pixels = (before.width * 35 / 100..before.width * 65 / 100).flatMap { x ->
            (before.height / 4..before.height * 3 / 4).map { y -> x to y }
        }
        val changed = pixels.filter { (x, y) ->
            Rgb.fromArgb(before.getRGB(x, y)).maxChannelDifference(Rgb.fromArgb(protected.getRGB(x, y))) >=
                20
        }
        val remaining = pixels.count { (x, y) ->
            Rgb.fromArgb(before.getRGB(x, y)).maxChannelDifference(Rgb.fromArgb(cleared.getRGB(x, y))) >=
                20
        }
        val evidence = changed.take(5).map { (x, y) ->
            "($x,$y):${Rgb.fromArgb(before.getRGB(x, y))}->${Rgb.fromArgb(protected.getRGB(x, y))}"
        }
        println("Boss shield: changed=${changed.size}, cleared=$remaining, RGB=$evidence")
        check(changed.size >= 500) { "Wither barrier is absent while the gate is closed" }
        check(remaining <= 30) { "Barrier or changed phase appearance remains after the gate opens" }
    }

    private fun assertDarkness(clear: BufferedImage, dark: BufferedImage) {
        val pixels = (clear.width / 10..clear.width * 9 / 10 step 2).flatMap { x ->
            (clear.height / 5..clear.height * 3 / 4 step 2).map { y -> x to y }
        }
        val near = pixels.filter { (x, y) ->
            val rgb = Rgb.fromArgb(clear.getRGB(x, y))
            rgb.red > 100 && rgb.red > rgb.green * 2 && rgb.red > rgb.blue * 2
        }
        val far = pixels.filter { (x, y) ->
            val rgb = Rgb.fromArgb(clear.getRGB(x, y))
            minOf(rgb.red, rgb.green, rgb.blue) > 160 && rgb.channelSpread <= 10
        }
        fun mean(image: BufferedImage, samples: List<Pair<Int, Int>>): Double = samples.map { (x, y) ->
            val rgb = Rgb.fromArgb(image.getRGB(x, y))
            maxOf(rgb.red, rgb.green, rgb.blue).toDouble()
        }.average()
        val nearRatio = mean(dark, near) / mean(clear, near)
        val farRatio = mean(dark, far) / mean(clear, far)
        val sky = Rgb.fromArgb(dark.getRGB(dark.width / 2, dark.height / 10))
        val evidence = far.take(4).map { (x, y) -> "($x,$y):${Rgb.fromArgb(clear.getRGB(x, y))}->${Rgb.fromArgb(dark.getRGB(x, y))}" }
        println("Boss darkness: near=${near.size}, far=${far.size}, nearRatio=$nearRatio, farRatio=$farRatio, sky=$sky, RGB=$evidence")
        check(near.size >= 100 && far.size >= 100) { "Distance markers are missing" }
        check(farRatio < 0.15) { "Darkness does not hide the distant arena" }
        check(nearRatio > 0.55 && nearRatio > farRatio + 0.4) { "Darkness must preserve nearby visibility and hide distance" }
        check(maxOf(sky.red, sky.green, sky.blue) <= 12) { "Phase sky tint overrides Darkness" }
    }

    private data class Mode(val label: String, val mask: Int, val enabled: Boolean)

    private val modes = listOf(Mode("vanilla", 0, false), Mode("locked", 0, true), Mode("unlocked", 65535, true))
}
