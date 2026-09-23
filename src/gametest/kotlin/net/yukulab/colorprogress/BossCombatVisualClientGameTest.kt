package net.yukulab.colorprogress

import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext
import net.minecraft.client.gui.screens.worldselection.WorldCreationUiState
import net.minecraft.core.BlockPos
import net.minecraft.core.registries.Registries
import net.minecraft.world.effect.MobEffectInstance
import net.minecraft.world.effect.MobEffects
import net.minecraft.world.item.DyeColor
import net.minecraft.world.level.GameType
import net.minecraft.world.level.block.Blocks
import net.minecraft.world.level.levelgen.presets.WorldPresets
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

/** Image regressions for the protection gate and status-effect fog at the actual arena floor. */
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
        context.worldBuilder().adjustSettings { settings ->
            val normal = settings.settings.worldgenLoadContext().lookupOrThrow(Registries.WORLD_PRESET).getOrThrow(WorldPresets.NORMAL)
            settings.setWorldType(WorldCreationUiState.WorldTypeEntry(normal))
        }.create().use { world ->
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
                        for (z in -16..12) arena.setBlockAndUpdate(BlockPos(x, 0, z), Blocks.BEDROCK.defaultBlockState())
                    }
                    boss = GontaroEntity(ModEntities.GONTARO, arena)
                    boss.setPos(0.5, 1.0, 8.5)
                    boss.setYRot(180f)
                    boss.setYHeadRot(180f)
                    boss.setYBodyRot(180f)
                    boss.setPhase(BossPhase.GREEN.number)
                    check(!boss.isBarrierActive()) { "Barrier is active before the fight" }
                    check(arena.addFreshEntity(boss))
                    val player = world.connection.serverPlayer
                    player.setGameMode(GameType.CREATIVE)
                    player.teleportTo(arena, 0.5, 5.0, -14.5, emptySet(), 0f, 0f, false)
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
            context.input.lookAt(BlockPos(0, 7, 8))
            world.connection.waitForChunksRender()
            // Hold the hover, texture animation and energy-swirl time steady across comparisons.
            world.server.runOnServer(FailableConsumer { it.tickRateManager().setFrozen(true) })
            context.waitFor(Predicate { it.level?.tickRateManager()?.runsNormally() == false })
            try {
                for ((label, mask, enabled) in modes) {
                    setShaderState(context, mask, enabled)
                    world.connection.waitForChunksRender(false)
                    waitForSceneCompiledAndVisible(context, BlockPos(0, 0, 8))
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
                    for (y in 1..6) {
                        for (x in -6..-4) {
                            arena.setBlockAndUpdate(
                                BlockPos(x, y, -7),
                                Blocks.CONCRETE.pick(DyeColor.RED).defaultBlockState(),
                            )
                        }
                        for (x in 4..6) arena.setBlockAndUpdate(BlockPos(x, y, 8), Blocks.CONCRETE.white().defaultBlockState())
                    }
                    world.connection.serverPlayer.teleportTo(arena, 0.5, 1.0, -14.5, emptySet(), 0f, 0f, false)
                },
            )
            context.waitTick()
            world.connection.waitForClientboundPackets()
            context.input.lookAt(BlockPos(0, 2, 8))
            for ((label, mask, enabled) in modes) {
                setShaderState(context, mask, enabled)
                world.connection.waitForChunksRender(false)
                waitForSceneCompiledAndVisible(context, BlockPos(4, 2, 8))
                for ((effectLabel, effect) in listOf("darkness" to MobEffects.DARKNESS, "blindness" to MobEffects.BLINDNESS)) {
                    val clear = captureFogPhase(context, "boss-combat-$effectLabel-$label-clear")
                    world.server.runOnServer(
                        FailableConsumer {
                            world.connection.serverPlayer.addEffect(MobEffectInstance(effect, 240, 0, false, false))
                        },
                    )
                    context.waitFor(Predicate { it.player?.hasEffect(effect) == true })
                    context.waitTicks(40)
                    world.connection.waitForClientboundPackets()
                    val dark = captureFogPhase(context, "boss-combat-$effectLabel-$label-dark")
                    verify("$effectLabel $label") { assertFog(clear, dark, effectLabel, effect == MobEffects.DARKNESS) }
                    world.server.runOnServer(FailableConsumer { world.connection.serverPlayer.removeEffect(effect) })
                    context.waitFor(Predicate { it.player?.hasEffect(effect) == false })
                    context.waitTicks(30)
                    val recovered = captureFogPhase(context, "boss-combat-$effectLabel-$label-recovered")
                    verify("$effectLabel $label recovery") { assertSkyRecovered(clear, recovered, effectLabel) }
                }
            }
        }
        check(failures.isEmpty()) { "Boss combat visual failures:\n${failures.joinToString("\n")}" }
    }

    private fun captureFogPhase(context: ClientGameTestContext, name: String): BufferedImage {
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

    private fun assertFog(clear: BufferedImage, dark: BufferedImage, effectLabel: String, preservesNear: Boolean) {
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
        val clearSky = Rgb.fromArgb(clear.getRGB(clear.width / 2, clear.height / 10))
        val sky = Rgb.fromArgb(dark.getRGB(dark.width / 2, dark.height / 10))
        val evidence = far.take(4).map { (x, y) -> "($x,$y):${Rgb.fromArgb(clear.getRGB(x, y))}->${Rgb.fromArgb(dark.getRGB(x, y))}" }
        println(
            "Boss $effectLabel: near=${near.size}, far=${far.size}, nearRatio=$nearRatio, farRatio=$farRatio, " +
                "sky=$clearSky->$sky, RGB=$evidence",
        )
        check(near.size >= 100 && far.size >= 100) { "Distance markers are missing" }
        check(maxOf(clearSky.red, clearSky.green, clearSky.blue) > 20) {
            "Phase sky is already black before $effectLabel at the arena floor"
        }
        check(farRatio < 0.15) { "$effectLabel does not hide the distant arena" }
        if (preservesNear) {
            check(nearRatio > 0.55 && nearRatio > farRatio + 0.4) { "Darkness must preserve nearby visibility and hide distance" }
        }
        check(maxOf(sky.red, sky.green, sky.blue) <= 12) { "Phase sky tint overrides $effectLabel" }
    }

    private fun assertSkyRecovered(clear: BufferedImage, recovered: BufferedImage, effectLabel: String) {
        val before = Rgb.fromArgb(clear.getRGB(clear.width / 2, clear.height / 10))
        val after = Rgb.fromArgb(recovered.getRGB(recovered.width / 2, recovered.height / 10))
        println("Boss $effectLabel recovery: sky=$before->$after")
        check(maxOf(after.red, after.green, after.blue) > 20 && before.maxChannelDifference(after) <= 5) {
            "Phase sky does not recover after $effectLabel expires"
        }
    }

    private data class Mode(val label: String, val mask: Int, val enabled: Boolean)

    private val modes = listOf(Mode("vanilla", 0, false), Mode("locked", 0, true), Mode("unlocked", 65535, true))
}
