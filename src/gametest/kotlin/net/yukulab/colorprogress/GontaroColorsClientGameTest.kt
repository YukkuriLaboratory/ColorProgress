package net.yukulab.colorprogress

import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext
import net.minecraft.core.BlockPos
import net.minecraft.network.chat.Component
import net.minecraft.server.level.ServerBossEvent
import net.minecraft.world.BossEvent
import net.minecraft.world.level.GameType
import net.yukulab.colorprogress.boss.BossFightController
import net.yukulab.colorprogress.boss.BossFightState
import net.yukulab.colorprogress.boss.BossPhase
import net.yukulab.colorprogress.boss.ClientBossAppearanceState
import net.yukulab.colorprogress.boss.GontaroEntity
import net.yukulab.colorprogress.bossdim.ModBossDimension
import net.yukulab.colorprogress.support.ClientShaderTestSupport.Rgb
import net.yukulab.colorprogress.support.ClientShaderTestSupport.readScreenshot
import net.yukulab.colorprogress.support.ClientShaderTestSupport.setShaderState
import net.yukulab.colorprogress.support.ClientShaderTestSupport.takeScreenshot
import net.yukulab.colorprogress.support.ClientShaderTestSupport.waitForSceneCompiledAndVisible
import org.apache.commons.lang3.function.FailableConsumer
import java.awt.image.BufferedImage
import java.util.function.Predicate

class GontaroColorsClientGameTest : FabricClientGameTest {
    override fun runTest(context: ClientGameTestContext) {
        context.worldBuilder().create().use { world ->
            lateinit var boss: GontaroEntity
            lateinit var other: ServerBossEvent
            world.server.runOnServer(
                FailableConsumer { server ->
                    val arena = checkNotNull(server.getLevel(ModBossDimension.KEY))
                    val state = BossFightState.get(server)
                    state.bossContentUnlocked = true
                    BossFightController.tick(server)
                    boss = arena.allEntities.filterIsInstance<GontaroEntity>().single()
                    boss.setYRot(180f)
                    boss.setYHeadRot(180f)
                    boss.setYBodyRot(180f)
                    val player = world.connection.serverPlayer
                    player.setGameMode(GameType.CREATIVE)
                    player.teleportTo(arena, 0.0, 10.0, -20.0, emptySet(), 0f, 0f, false)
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
                },
            )
            context.input.lookAt(BlockPos(0, 12, 0))
            world.connection.waitForChunksRender()
            fun setSceneShaderState(mask: Int, enabled: Boolean = true) {
                setShaderState(context, mask, enabled)
                world.connection.waitForChunksRender(false)
                waitForSceneCompiledAndVisible(context, BlockPos(0, 7, 0))
            }
            setSceneShaderState(0, false)
            val idle = readScreenshot(takeScreenshot(context, "gontaro-colors-idle"))
            val failures = mutableListOf<String>()
            fun verify(label: String, assertion: () -> Unit) {
                try {
                    assertion()
                } catch (failure: IllegalStateException) {
                    failures += "$label: ${failure.message}"
                }
            }
            verify("idle") {
                check(boss.getSyncedPhase() == BossPhase.BLACK.number) { "Pre-start boss is not BLACK" }
                assertBar(idle, BossPhase.BLACK)
                assertDecoration(idle)
            }
            for (phase in BossPhase.entries) {
                world.server.runOnServer(
                    FailableConsumer { server ->
                        // Keep the controller idle so combat, AI and summons cannot disturb the fixture.
                        BossFightState.get(server).bossContentUnlocked = false
                        BossFightState.get(server).currentPhase = phase.number
                        boss.setPhase(phase.number)
                    },
                )
                context.waitTicks(5)
                world.connection.waitForClientboundPackets()
                val image = readScreenshot(takeScreenshot(context, "gontaro-colors-${phase.dye.getName()}"))
                verify("bar ${phase.name}") { assertBar(image, phase) }
                verify("sky ${phase.name}") { assertSkyContrast(image, phase) }
                if (phase == BossPhase.GREEN) {
                    verify("fur") { assertGreenFur(image, idle) }
                    setSceneShaderState(0)
                    val locked = readScreenshot(takeScreenshot(context, "gontaro-colors-green-locked"))
                    verify("locked fur") { assertGreenFur(locked, idle) }
                    verify("locked bar") { assertBar(locked, phase) }
                    setSceneShaderState(65535)
                    val unlocked = readScreenshot(takeScreenshot(context, "gontaro-colors-green-unlocked"))
                    verify("unlocked fur") { assertGreenFur(unlocked, idle) }
                    verify("unlocked bar") { assertBar(unlocked, phase) }
                    setSceneShaderState(65535, false)
                }
            }
            context.runOnClient(
                FailableConsumer { client ->
                    client.options.renderDistance().set(2)
                    client.options.broadcastOptions()
                },
            )
            world.server.runOnServer(
                FailableConsumer { server ->
                    val arena = checkNotNull(server.getLevel(ModBossDimension.KEY))
                    world.connection.serverPlayer.teleportTo(arena, -23.0, 10.0, -23.0, emptySet(), 0f, 0f, false)
                },
            )
            context.waitFor(
                Predicate { client -> client.level?.entitiesForRendering()?.none { it.uuid == boss.uuid } == true },
            )
            for (phase in listOf(BossPhase.BROWN, BossPhase.CYAN)) {
                world.server.runOnServer(FailableConsumer { boss.setPhase(phase.number) })
                context.waitTicks(5)
                world.connection.waitForClientboundPackets()
                context.runOnClient(
                    FailableConsumer { client ->
                        check(client.level!!.entitiesForRendering().none { it.uuid == boss.uuid }) { "Boss must remain untracked" }
                    },
                )
                val image = readScreenshot(takeScreenshot(context, "gontaro-colors-untracked-${phase.dye.getName()}"))
                verify("untracked bar ${phase.name}") { assertBar(image, phase) }
            }
            world.server.runOnServer(
                FailableConsumer { server ->
                    val arena = checkNotNull(server.getLevel(ModBossDimension.KEY))
                    world.connection.serverPlayer.teleportTo(arena, -140.0, 10.0, -140.0, emptySet(), 0f, 0f, false)
                },
            )
            context.waitTicks(5)
            world.connection.waitForClientboundPackets()
            context.runOnClient(FailableConsumer { check(ClientBossAppearanceState.phaseFor(boss.uuid) == null) })
            world.server.runOnServer(
                FailableConsumer { server ->
                    boss.setPhase(BossPhase.BROWN.number)
                    val arena = checkNotNull(server.getLevel(ModBossDimension.KEY))
                    world.connection.serverPlayer.teleportTo(arena, -23.0, 10.0, -23.0, emptySet(), 0f, 0f, false)
                },
            )
            context.waitTicks(5)
            world.connection.waitForClientboundPackets()
            context.runOnClient(
                FailableConsumer { client -> check(client.level!!.entitiesForRendering().none { it.uuid == boss.uuid }) },
            )
            val reentered = readScreenshot(takeScreenshot(context, "gontaro-colors-untracked-reentry"))
            verify("untracked reentry") { assertBar(reentered, BossPhase.BROWN) }
            world.server.runOnServer(
                FailableConsumer {
                    boss.setPhase(BossPhase.CYAN.number)
                    boss.health = boss.maxHealth / 2
                    other = ServerBossEvent(
                        java.util.UUID.randomUUID(),
                        Component.translatable("boss.colorprogress.gontaro"),
                        BossEvent.BossBarColor.RED,
                        BossEvent.BossBarOverlay.PROGRESS,
                    )
                    other.addPlayer(world.connection.serverPlayer)
                },
            )
            context.waitTicks(10)
            world.connection.waitForClientboundPackets()
            val half = readScreenshot(takeScreenshot(context, "gontaro-colors-half-health"))
            verify("decorated half-health bar") { assertDecoration(half) }
            verify("progress and other bosses") {
                val fill = Rgb.fromArgb(half.getRGB(half.width / 2 - 40, 14))
                val empty = Rgb.fromArgb(half.getRGB(half.width / 2 + 40, 14))
                val other = Rgb.fromArgb(half.getRGB(half.width / 2, 33))
                println("Gontaro half HP: filled=$fill, empty=$empty, unrelated same-name bar=$other")
                check(fill.maxChannelDifference(Rgb.fromArgb(BossPhase.CYAN.dye.textureDiffuseColor)) <= 8)
                check(empty.maxChannelDifference(Rgb(8, 8, 8)) <= 8)
                check(other.red >= 150 && other.green < 80 && other.blue < 80)
            }
            world.server.runOnServer(FailableConsumer { boss.discard() })
            context.waitTicks(5)
            world.connection.waitForClientboundPackets()
            context.runOnClient(FailableConsumer { check(ClientBossAppearanceState.phaseFor(boss.uuid) == null) })
            val removed = readScreenshot(takeScreenshot(context, "gontaro-colors-removed"))
            verify("decoration removed with boss") {
                val remainingRope = goldRopePixels(removed)
                println("Gontaro removed: rope pixels=$remainingRope")
                check(remainingRope <= 5) { "Gontaro decoration remained after the boss was removed" }
            }
            verify("removed boss") {
                val remaining = Rgb.fromArgb(removed.getRGB(removed.width / 2, 14))
                println("Gontaro removed: unrelated same-name bar=$remaining")
                check(remaining.red >= 150 && remaining.green < 80 && remaining.blue < 80)
            }
            world.server.runOnServer(FailableConsumer { other.removeAllPlayers() })
            check(failures.isEmpty()) { "Gontaro color failures:\n${failures.joinToString("\n")}" }
        }
    }

    private fun isGold(rgb: Rgb): Boolean = rgb.red >= 130 && rgb.green >= 80 && rgb.red > rgb.green + 20 && rgb.green > rgb.blue + 20

    private fun goldRopePixels(image: BufferedImage): Int {
        val cx = image.width / 2
        // Texture row 13 (screen y 25) is the middle of the rope hanging under the gauge.
        return (cx - 76..cx + 76 step 4).count { x -> isGold(Rgb.fromArgb(image.getRGB(x, 25))) }
    }

    private fun assertDecoration(image: BufferedImage) {
        val cx = image.width / 2
        val rope = goldRopePixels(image)
        // The left and right end knots are at texture columns 11..20 and 235..243, row 8.
        val knots = listOf(cx - 112, cx + 111).map { x -> Rgb.fromArgb(image.getRGB(x, 20)) }
        // The hanging tassels are thin strands; count the two outer strand windows.
        val tassels = listOf(-105..-96, 91..100).map { window ->
            window.sumOf { dx ->
                (30..48 step 2).count { y ->
                    val rgb = Rgb.fromArgb(image.getRGB(cx + dx, y))
                    rgb.red >= 150 && rgb.green >= 100 && rgb.red > rgb.blue + 40
                }
            }
        }
        println("Gontaro decoration: rope=$rope knots=$knots tassels=$tassels")
        check(rope >= 30) { "The gold rope must hang under the HP gauge" }
        check(knots.all { isGold(it) }) { "The boss bar must have gold end knots" }
        check(tassels.all { it >= 12 }) { "The boss bar must have hanging gold tassels" }
    }

    private fun assertBar(image: BufferedImage, phase: BossPhase) {
        val expected = Rgb.fromArgb(phase.dye.textureDiffuseColor)
        val samples = (-80..80 step 8).map { x -> Rgb.fromArgb(image.getRGB(image.width / 2 + x, 14)) }
        val matching = samples.count { it.maxChannelDifference(expected) <= 8 }
        println("Gontaro bar ${phase.name}: matching=$matching/${samples.size}, expected=$expected, RGB=${samples.take(4)}")
        check(matching == samples.size) { "HP bar does not match phase: $samples" }
    }

    private fun assertSkyContrast(image: BufferedImage, phase: BossPhase) {
        val body = Rgb.fromArgb(phase.dye.textureDiffuseColor)
        val sky = Rgb.fromArgb(image.getRGB(image.width / 10, image.height / 4))
        val difference = body.maxChannelDifference(sky)
        println("Gontaro sky ${phase.name}: body=$body, sky=$sky, difference=$difference")
        check(difference >= 15) { "Sky and phase color are too similar" }
    }

    private fun assertGreenFur(image: BufferedImage, idle: BufferedImage) {
        // Locate dark fur in the idle body; never count the similarly colored sky as fur.
        val samples = (image.width / 2 - 12..image.width / 2 + 18).flatMap { x ->
            (image.height * 47 / 100..image.height * 59 / 100).mapNotNull { y ->
                val original = Rgb.fromArgb(idle.getRGB(x, y))
                if (original.channelSpread <= 12 && maxOf(original.red, original.green, original.blue) < 70) x to y else null
            }
        }
        val changed = samples.filter { (x, y) ->
            val rgb = Rgb.fromArgb(image.getRGB(x, y))
            rgb.green > rgb.red + 15 && rgb.green > rgb.blue + 15
        }
        val evidence = changed.take(5).map { (x, y) ->
            "($x,$y):${Rgb.fromArgb(idle.getRGB(x, y))}->${Rgb.fromArgb(image.getRGB(x, y))}"
        }
        println("Gontaro green fur: samples=${samples.size}, transitions=${changed.size}, RGB=$evidence")
        check(samples.size >= 400 && changed.size >= samples.size / 2) { "Provided green fur is missing from the body" }
    }
}
