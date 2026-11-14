package net.yukulab.colorprogress

import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.screens.inventory.ContainerScreen
import net.minecraft.client.gui.screens.inventory.InventoryScreen
import net.minecraft.client.renderer.state.gui.GuiRenderState.TraverseRange.AFTER_BLUR
import net.minecraft.network.chat.Component
import net.minecraft.resources.Identifier
import net.minecraft.server.level.ServerBossEvent
import net.minecraft.world.BossEvent
import net.minecraft.world.SimpleContainer
import net.minecraft.world.effect.MobEffectInstance
import net.minecraft.world.effect.MobEffects
import net.minecraft.world.inventory.ChestMenu
import net.minecraft.world.item.DyeColor
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items
import net.yukulab.colorprogress.client.postprocess.GuiBoundaryPlan
import net.yukulab.colorprogress.client.postprocess.GuiGrayscalePass
import net.yukulab.colorprogress.client.postprocess.GuiItemMetadataPass
import net.yukulab.colorprogress.support.ClientShaderTestSupport.Rgb
import net.yukulab.colorprogress.support.ClientShaderTestSupport.readScreenshot
import net.yukulab.colorprogress.support.ClientShaderTestSupport.setShaderState
import net.yukulab.colorprogress.support.ClientShaderTestSupport.takeScreenshot
import org.apache.commons.lang3.function.FailableConsumer
import org.apache.commons.lang3.function.FailableFunction
import java.awt.image.BufferedImage
import java.nio.file.Files
import java.util.UUID
import java.util.function.Predicate
import javax.imageio.ImageIO
import kotlin.math.abs
import kotlin.math.roundToInt

/** Test-only legacy switch; production has no switch for the dimmer transfer. */
object GuiDimMetadataFixture {
    @JvmField
    @Volatile
    var legacy = false

    @JvmField
    @Volatile
    var active = false

    private fun bit(color: DyeColor) = 1 shl color.ordinal

    fun run(
        context: ClientGameTestContext,
        world: TestSingleplayerContext,
        setFrozen: (ClientGameTestContext, TestSingleplayerContext, Boolean) -> Unit,
    ) {
        active = true
        val baseline = java.lang.Boolean.getBoolean("colorprogress.dimBaseline")
        val enabled = GuiItemMetadataPass.enabled()
        val initialBytes = context.computeOnClient(FailableFunction { GuiGrayscalePass.frameStats().accumulationBytes() })
        val boss =
            ServerBossEvent(
                UUID(0, 42),
                Component.literal("Metadata control"),
                BossEvent.BossBarColor.PINK,
                BossEvent.BossBarOverlay.PROGRESS,
            )
        var baselineLeaks = 0
        val masks = listOf(
            "all" to 65535,
            "blue-locked" to (65535 xor (bit(DyeColor.LIGHT_BLUE) or bit(DyeColor.CYAN) or bit(DyeColor.BLUE))),
            "light" to bit(DyeColor.LIGHT_BLUE),
            "cyan" to bit(DyeColor.CYAN),
            "blue" to bit(DyeColor.BLUE),
            "light-cyan" to (bit(DyeColor.LIGHT_BLUE) or bit(DyeColor.CYAN)),
            "light-gray" to (bit(DyeColor.LIGHT_BLUE) or bit(DyeColor.GRAY)),
            "cyan-gray" to (bit(DyeColor.CYAN) or bit(DyeColor.GRAY)),
            "blue-gray" to (bit(DyeColor.BLUE) or bit(DyeColor.GRAY)),
            "light-cyan-gray" to (bit(DyeColor.LIGHT_BLUE) or bit(DyeColor.CYAN) or bit(DyeColor.GRAY)),
            "blue-locked-no-gray" to
                (65535 xor (bit(DyeColor.LIGHT_BLUE) or bit(DyeColor.CYAN) or bit(DyeColor.BLUE) or bit(DyeColor.GRAY))),
            "red" to bit(DyeColor.RED),
            "pink" to bit(DyeColor.PINK),
        )
        world.server.runOnServer(
            FailableConsumer {
                val player = world.connection.serverPlayer
                player.inventory.setItem(0, ItemStack(Items.DYE.pick(DyeColor.LIGHT_BLUE)))
                player.inventory.setItem(1, ItemStack(Items.DYE.pick(DyeColor.CYAN)))
                player.inventory.setItem(9, ItemStack(Items.DYE.pick(DyeColor.LIGHT_BLUE)))
                player.inventory.setItem(10, ItemStack(Items.DYE.pick(DyeColor.CYAN)))
                player.giveExperiencePoints(80)
                player.addEffect(MobEffectInstance(MobEffects.FIRE_RESISTANCE, -1, 0, true, false, true))
                boss.progress = 0.6f
                boss.addPlayer(player)
                player.inventoryMenu.broadcastChanges()
            },
        )
        context.waitTick()
        world.connection.waitForClientboundPackets()
        context.waitTicks(45) // Selected-item-name fade and item pop animation.
        context.runOnClient(FailableConsumer { it.gui.toastManager().clear() })
        try {
            for (frozen in listOf(false, true)) {
                setFrozen(context, world, frozen)
                for (screen in listOf("none", "inventory", "chest")) {
                    // Do not allocate with the previous scene's locked mask while opening the cold bypass screen.
                    setShaderState(context, 65535)
                    context.setScreen {
                        val player = checkNotNull(Minecraft.getInstance().player)
                        when (screen) {
                            "inventory" -> InventoryScreen(player)

                            "chest" -> {
                                val chest = SimpleContainer(27)
                                chest.setItem(0, ItemStack(Items.DYE.pick(DyeColor.LIGHT_BLUE)))
                                chest.setItem(1, ItemStack(Items.DYE.pick(DyeColor.CYAN)))
                                ContainerScreen(
                                    ChestMenu.threeRows(7, player.inventory, chest),
                                    player.inventory,
                                    Component.literal("Metadata"),
                                )
                            }

                            else -> null
                        }
                    }
                    context.waitTicks(5)
                    val geometry = context.computeOnClient(FailableFunction { it.window.guiScaledWidth to it.window.guiScaledHeight })
                    val rois = rois(context, geometry.first, geometry.second, frozen, screen)
                    var reference: BufferedImage? = null
                    val captures = mutableMapOf<String, BufferedImage>()
                    for ((name, mask) in masks) {
                        val retained = context.computeOnClient(FailableFunction { GuiGrayscalePass.frameStats().accumulationBytes() })
                        setShaderState(context, mask)
                        world.connection.waitForChunksRender(false)
                        val label = "dim-$screen-${if (frozen) "frozen" else "normal"}-$name"
                        legacy = true
                        context.waitTicks(3)
                        val oldPath = takeScreenshot(context, "$label-legacy")
                        val old = readScreenshot(oldPath)
                        val saved = oldPath.parent.resolve("dim-baseline-205d170").resolve("$label.png")
                        if (baseline) {
                            Files.createDirectories(saved.parent)
                            ImageIO.write(old, "png", saved.toFile())
                        } else if (enabled && Files.isRegularFile(saved)) {
                            compare("$label legacy/205d170", readScreenshot(saved), old, if (name == "all") 0 else 2) { _, _ -> true }
                        }
                        legacy = false
                        context.waitTicks(3)
                        val path = takeScreenshot(context, label)
                        val fixed = readScreenshot(path)
                        captures[name] = fixed
                        val stats = context.computeOnClient(FailableFunction { GuiGrayscalePass.frameStats() })
                        println("ColorProgress dim [$path] $stats")
                        if (!baseline) {
                            verifyStats(stats, frozen, screen != "none", mask == 65535 || !enabled)
                            if (mask == 65535) {
                                check(stats.accumulationBytes() == retained)
                                compare("$label all-unlocked full frame", old, fixed, 0) { _, _ -> true }
                            }
                            if (!frozen && screen == "inventory" && name == "all" && initialBytes == 0L) {
                                check(stats.accumulationBytes() == 0L)
                                println("ColorProgress dim COLD all-unlocked inventory bytes=0")
                            }
                        }
                        if (name == "all") {
                            reference = fixed
                            verifyControlColors("$screen/$frozen", fixed, geometry.first, geometry.second, frozen)
                        }
                        for (roi in rois) {
                            val restored = mask and bit(roi.color) != 0
                            val pixels = roi.pixels
                            check(
                                pixels.size >= if (roi.name ==
                                    "HUD-frozen-hearts"
                                ) {
                                    1024
                                } else {
                                    128
                                },
                            ) { "$label ${roi.name} empty ROI: ${pixels.size}" }
                            val spread = pixels.maxOf { (x, y) -> Rgb.fromArgb(fixed.getRGB(x, y)).channelSpread }
                            val leaked = pixels.count { (x, y) -> Rgb.fromArgb(old.getRGB(x, y)).channelSpread > 2 }
                            if (baseline && frozen && screen != "none" && name == "blue-locked") baselineLeaks += leaked
                            val point = pixels.maxBy { (x, y) -> Rgb.fromArgb(old.getRGB(x, y)).channelSpread }
                            println(
                                "ColorProgress dim $label ${roi.name} n=${pixels.size} " +
                                    "bounds=[${pixels.minOf {
                                        it.first
                                    }},${pixels.minOf { it.second }}..${pixels.maxOf { it.first }},${pixels.maxOf { it.second }}] " +
                                    "maxSpread=$spread legacyColored=$leaked " +
                                    "at=$point old=${Rgb.fromArgb(old.getRGB(point.first, point.second))} " +
                                    "fixed=${Rgb.fromArgb(fixed.getRGB(point.first, point.second))}",
                            )
                            if (!baseline && enabled) {
                                if (restored) {
                                    compare("$label ${roi.name} restored", checkNotNull(reference), fixed, roi = roi::contains)
                                } else {
                                    check(spread <= 2) { "$label ${roi.name} leaked spread=$spread" }
                                }
                            }
                        }
                        if (!baseline) {
                            // Only source-alpha-selected HUD metadata may change, never the surrounding HUD/world/screen.
                            val hudRois = rois.filter { it.name.startsWith("HUD") }
                            check(hudRois.sumOf { it.pixels.size } <= 4096)
                            compare("$label non-target", old, fixed) { x, y -> hudRois.none { it.contains(x, y) } }
                        }
                    }
                    if (!baseline && enabled) {
                        for ((without, withGray) in listOf(
                            "light" to "light-gray",
                            "cyan" to "cyan-gray",
                            "blue" to "blue-gray",
                            "light-cyan" to "light-cyan-gray",
                            "blue-locked-no-gray" to "blue-locked",
                        )) {
                            for (roi in rois) {
                                compare(
                                    "$screen/$frozen GRAY invariance $without ${roi.name}",
                                    captures.getValue(without),
                                    captures.getValue(withGray),
                                    roi = roi::contains,
                                )
                            }
                        }
                    }
                }
            }
            if (baseline) {
                check(baselineLeaks >= 100) { "205d170 must reproduce the metadata leak: $baselineLeaks" }
                println("ColorProgress dim BASELINE reproduced colored target samples=$baselineLeaks")
            }
            if (!baseline && enabled) {
                verifyTooltips(context, world, setFrozen)
                verifyProbes(context, world, setFrozen)
            }
        } finally {
            legacy = false
            GuiMetadataReadback.requested = false
            GuiMetadataReadback.images.clear()
            active = false
            context.setScreen { null }
            context.waitForScreen(null)
            world.server.runOnServer(
                FailableConsumer {
                    val player = world.connection.serverPlayer
                    boss.removeAllPlayers()
                    player.inventory.clearContent()
                    player.giveExperiencePoints(-player.totalExperience)
                    player.inventoryMenu.broadcastChanges()
                },
            )
            context.waitTick()
            world.connection.waitForClientboundPackets()
        }
    }

    private fun verifyStats(s: GuiGrayscalePass.FrameStats, frozen: Boolean, screen: Boolean, bypass: Boolean) {
        check(s.accumulationAllocations() == 0 && s.accumulationResizes() == 0)
        val boundary = if (bypass) 0 else (if (frozen) 2 else 0) + (if (screen) 1 else 0)
        check(s.boundaryFlushes() == boundary)
        check(
            s.segmentClassifications() == if (boundary == 0) {
                0
            } else if (frozen) {
                3
            } else {
                1
            },
        )
        check(s.accumulationComposites() == if (boundary == 0) 0 else 1)
        check(s.extraColorClears() == if (boundary == 0) 0 else (if (frozen) 5 else 1) + if (screen) 1 else 0)
        check(s.metadataExtractions() == if (!bypass && screen) 1 else 0)
        check(s.metadataHolePasses() == s.metadataExtractions())
        if (boundary == 0) check(s.extraGuiDrawPasses() == 0 && s.boundaryMetadataPasses() == 0)
        if (!GuiItemMetadataPass.enabled()) check(s.accumulationBytes() == 0L)
    }

    private fun verifyControlColors(label: String, image: BufferedImage, width: Int, height: Int, frozen: Boolean) {
        val regions = buildMap {
            if (!frozen) put("normal hearts", listOf(width / 2 - 91, height - 39, 80, 9))
            put("food", listOf(width / 2 + 10, height - 39, 81, 9))
            put("XP", listOf(width / 2 - 91, height - 31, 182, 9))
            put("effect icon", listOf(width - 25, 3, 22, 22))
            put("pink boss bar", listOf(width / 2 - 91, 12, 182, 5))
        }
        for ((name, rect) in regions) {
            val (left, top, w, h) = rect
            var colored = 0
            var representative = ""
            for (y in top * 2 until (top + h) * 2) {
                for (x in left * 2 until (left + w) * 2) {
                    val rgb = Rgb.fromArgb(image.getRGB(x, y))
                    if (rgb.channelSpread >= 4) {
                        colored++
                        representative = "($x,$y)=$rgb"
                    }
                }
            }
            println("ColorProgress dim control $label $name ROI=$rect colored=$colored sample=$representative")
            check(colored >= 32) { "$label $name not visibly colored" }
        }
    }

    private fun verifyTooltips(
        context: ClientGameTestContext,
        world: TestSingleplayerContext,
        setFrozen: (ClientGameTestContext, TestSingleplayerContext, Boolean) -> Unit,
    ) {
        val (width, height) = context.computeOnClient(FailableFunction { it.window.guiScaledWidth to it.window.guiScaledHeight })
        for (frozen in listOf(false, true)) {
            setFrozen(context, world, frozen)
            for (chest in listOf(false, true)) {
                context.setScreen {
                    val player = checkNotNull(Minecraft.getInstance().player)
                    if (chest) {
                        val items = SimpleContainer(27)
                        items.setItem(0, ItemStack(Items.DYE.pick(DyeColor.LIGHT_BLUE)))
                        ContainerScreen(ChestMenu.threeRows(9, player.inventory, items), player.inventory, Component.literal("Tooltip"))
                    } else {
                        InventoryScreen(player)
                    }
                }
                val x = (width - 176) / 2 + 12
                val y = (height - if (chest) 168 else 166) / 2 + if (chest) 22 else 88
                context.input.setCursorPos(x * 2.0, y * 2.0)
                context.waitTicks(4)
                setShaderState(context, bit(DyeColor.LIGHT_BLUE))
                legacy = true
                context.waitTicks(3)
                val old = readScreenshot(takeScreenshot(context, "dim-tooltip-$chest-$frozen-legacy"))
                legacy = false
                context.waitTicks(3)
                val fixed = readScreenshot(takeScreenshot(context, "dim-tooltip-$chest-$frozen"))
                val tooltipBackground = Rgb.fromArgb(fixed.getRGB((x + 10) * 2, (y - 10) * 2))
                check(maxOf(tooltipBackground.red, tooltipBackground.green, tooltipBackground.blue) <= 64) {
                    "Tooltip background missing at expected cursor-relative coordinate: $tooltipBackground"
                }
                println("ColorProgress dim tooltip visible chest=$chest frozen=$frozen background=$tooltipBackground")
                val targets = rois(context, width, height, frozen, "none")
                compare("tooltip non-target chest=$chest frozen=$frozen", old, fixed) { px, py ->
                    targets.none { it.contains(px, py) }
                }
            }
        }
        context.input.setCursorPos(0.0, 0.0)
    }

    private fun verifyProbes(
        context: ClientGameTestContext,
        world: TestSingleplayerContext,
        setFrozen: (ClientGameTestContext, TestSingleplayerContext, Boolean) -> Unit,
    ) {
        val (width, height) = context.computeOnClient(FailableFunction { it.window.guiScaledWidth to it.window.guiScaledHeight })
        for (frozen in listOf(false, true)) {
            setFrozen(context, world, frozen)
            for (mode in GuiMetadataProbeScreen.Mode.values()) {
                context.setScreen { GuiMetadataProbeScreen(mode) }
                context.waitForScreen(GuiMetadataProbeScreen::class.java)
                val frames = mutableMapOf<String, BufferedImage>()
                for ((name, mask) in listOf("all" to 65535, "light" to bit(DyeColor.LIGHT_BLUE), "red" to bit(DyeColor.RED))) {
                    setShaderState(context, mask)
                    legacy = true
                    context.waitTicks(3)
                    val old = readScreenshot(takeScreenshot(context, "dim-probe-$mode-$frozen-$name-legacy"))
                    legacy = false
                    if (mode == GuiMetadataProbeScreen.Mode.METADATA && name != "all") {
                        GuiMetadataReadback.images.clear()
                        GuiMetadataReadback.label = "dim-rgba-$frozen-$name"
                        GuiMetadataReadback.requested = true
                    }
                    context.waitTicks(3)
                    val label = "dim-probe-$mode-$frozen-$name"
                    val fixed = readScreenshot(takeScreenshot(context, label))
                    frames[name] = fixed
                    val stats = context.computeOnClient(FailableFunction { GuiGrayscalePass.frameStats() })
                    println("ColorProgress dim probe $label $stats")
                    if (name == "all") {
                        compare("$label full all-unlocked", old, fixed, 0) { _, _ -> true }
                        continue
                    }
                    when (mode) {
                        GuiMetadataProbeScreen.Mode.OVERLAP -> {
                            val left = (width / 2 - 88) * 2
                            val top = (height - 19) * 2
                            var overlap = 0
                            val source = rois(context, width, height, frozen, "none").first().pixels
                            for (y in top until top + 32) {
                                for (x in left until left + 32) {
                                    if (x to y in source) overlap++
                                    val actual = Rgb.fromArgb(fixed.getRGB(x, y))
                                    val control = Rgb.fromArgb(fixed.getRGB(x + 100, y))
                                    check(actual.maxChannelDifference(control) <= 2) {
                                        "$label inherited HUD category at $x,$y: $actual / $control"
                                    }
                                    if (name == "light") {
                                        check(actual.channelSpread <= 2) { "$label RED should be locked: $actual" }
                                    } else {
                                        check(actual.maxChannelDifference(Rgb.fromArgb(checkNotNull(frames["all"]).getRGB(x, y))) <= 2)
                                    }
                                }
                            }
                            println("ColorProgress dim probe $label opaque unregistered RED overlap=$overlap controlPixels=1024")
                            check(overlap >= 32)
                        }

                        GuiMetadataProbeScreen.Mode.METADATA -> {
                            context.waitFor(Predicate { GuiMetadataReadback.images.size == 5 }, 100)
                            verifyTargetRgba("$frozen/$name", width, height, name == "light")
                            val left = (width / 2 - 54) * 2
                            val top = (height / 2 - 6) * 2
                            for (i in 0..5) {
                                val valid = i == 0 || i == 4
                                val roi: (Int, Int) -> Boolean = { x, y ->
                                    x in left + i * 36 until left + i * 36 + 24 &&
                                        y in top until top + 24
                                }
                                if (!valid) {
                                    compare("$label invalid/neighbor $i unchanged", old, fixed, roi = roi)
                                } else if (name ==
                                    "light"
                                ) {
                                    compare("$label valid $i RGBA reference", checkNotNull(frames["all"]), fixed, roi = roi)
                                } else {
                                    var count = 0
                                    for (y in top until top + 24) {
                                        for (x in left + i * 36 until left + i * 36 + 24) {
                                            count++
                                            check(Rgb.fromArgb(fixed.getRGB(x, y)).channelSpread <= 2)
                                        }
                                    }
                                    println("ColorProgress dim probe $label valid $i locked gray n=$count")
                                }
                            }
                            // Same input RGBA, differing only in metadata coverage 1 versus 128/255.
                            for (y in top until top + 24) {
                                for (x in left until left + 24) {
                                    check(
                                        Rgb.fromArgb(fixed.getRGB(x, y)).maxChannelDifference(Rgb.fromArgb(fixed.getRGB(x + 144, y))) <= 2,
                                    )
                                }
                            }
                            println("ColorProgress dim probe $label coverage invariance n=576 (includes 288 half-alpha scene pixels)")
                        }

                        else -> {
                            val cuts = context.computeOnClient(
                                FailableFunction {
                                    GuiItemMetadataPass.boundaries().cuts(AFTER_BLUR, 0, Int.MAX_VALUE)
                                },
                            )
                            val cut = cuts.single { it.operation() == GuiBoundaryPlan.Operation.METADATA_ONLY }
                            if (mode == GuiMetadataProbeScreen.Mode.POPUP_EMPTY) {
                                check(cut.drawIndex() == GuiMetadataProbeScreen.firstAfterBlur) { "$label not at AFTER_BLUR start: $cut" }
                            }
                            check(stats.boundaryMetadataPasses() >= if (mode == GuiMetadataProbeScreen.Mode.POPUP && !frozen) 2 else 1)
                            val targets = rois(context, width, height, frozen, "none").filter { it.color == DyeColor.LIGHT_BLUE }
                            for (target in targets) {
                                if (name ==
                                    "light"
                                ) {
                                    compare("$label prefix ${target.name}", checkNotNull(frames["all"]), fixed, roi = target::contains)
                                } else {
                                    for ((x, y) in target.pixels) check(Rgb.fromArgb(fixed.getRGB(x, y)).channelSpread <= 2)
                                }
                            }
                            if (mode == GuiMetadataProbeScreen.Mode.POPUP) {
                                val source = targets.first().pixels.map { (x, y) ->
                                    x + 160 to y + (height / 2 - 8 - (height - 19)) * 2
                                }.toSet()
                                if (name ==
                                    "light"
                                ) {
                                    compare("$label background screen slot", checkNotNull(frames["all"]), fixed) { x, y ->
                                        x to y in
                                            source
                                    }
                                } else {
                                    for ((x, y) in source) check(Rgb.fromArgb(fixed.getRGB(x, y)).channelSpread <= 2)
                                }
                            }
                            println(
                                "ColorProgress dim probe $label AFTER_BLUR cut=$cut firstAfter=${GuiMetadataProbeScreen.firstAfterBlur}",
                            )
                            context.runOnClient(
                                FailableConsumer {
                                    val before = GuiGrayscalePass.frameStats()
                                    GuiItemMetadataPass.executeBefore(Int.MAX_VALUE)
                                    check(before == GuiGrayscalePass.frameStats()) { "Consumed metadata replayed" }
                                },
                            )
                        }
                    }
                }
            }
        }
    }

    private fun verifyTargetRgba(label: String, width: Int, height: Int, unlocked: Boolean) {
        val images = GuiMetadataReadback.images
        val before = checkNotNull(images["working-before"])
        val after = checkNotNull(images["working-after"])
        val accumulated = checkNotNull(images["accumulation"])
        val meta = checkNotNull(images["meta-before"])
        val cleared = checkNotNull(images["meta-after"])
        val left = (width / 2 - 54) * 2
        val top = (height / 2 - 6) * 2
        for (i in 0..5) {
            val valid = i == 0 || i == 4
            val red = if (i == 1 || i == 5) {
                0
            } else if (i == 2) {
                17
            } else {
                4
            }
            val coverage = if (i == 3 || i == 5) {
                0
            } else if (i == 4) {
                128
            } else {
                255
            }
            for (y in top until top + 24) {
                for (x in left + i * 36 until left + i * 36 + 24) {
                    val metadata = meta.getRGB(x, y)
                    check(metadata shr 16 and 255 == red && metadata shr 8 and 255 == coverage)
                    if (valid) {
                        check(after.getRGB(x, y) == 0) { "$label valid pixel not punched: ($x,$y)" }
                    } else {
                        check(after.getRGB(x, y) == before.getRGB(x, y)) { "$label invalid/neighbor was punched: ($x,$y)" }
                    }
                }
            }
        }
        var maximum = 0
        var count = 0
        var sample = ""
        for (y in top + 40 until top + 64) {
            for (x in left until left + 24) {
                val source = before.getRGB(x, y)
                val result = accumulated.getRGB(x, y)
                val rgb = Rgb.fromArgb(source)
                val expected = if (unlocked) {
                    rgb
                } else {
                    val luminance = (rgb.red * 0.2126 + rgb.green * 0.7152 + rgb.blue * 0.0722).roundToInt()
                    Rgb(luminance, luminance, luminance)
                }
                val alpha = source ushr 24
                check(alpha == if (x < left + 12) 255 else 128) { "$label fixture alpha=$alpha at $x,$y" }
                val difference = maxOf(expected.maxChannelDifference(Rgb.fromArgb(result)), abs(alpha - (result ushr 24)))
                maximum = maxOf(maximum, difference)
                check(difference <= 2) {
                    "$label RGBA changed: expected=$expected a=$alpha result=${Rgb.fromArgb(result)} a=${result ushr 24}"
                }
                check(after.getRGB(x, y) == 0)
                count++
                if (x == left + 12 && y == top + 40) sample = "($x,$y) source=$rgb a=$alpha -> ${Rgb.fromArgb(result)} a=${result ushr 24}"
            }
        }
        for (y in 0 until cleared.height) for (x in 0 until cleared.width) check(cleared.getRGB(x, y) and 0xFFFFFF == 0)
        println(
            "ColorProgress dim RGBA $label n=$count halfAlpha=288 maxDiff=$maximum $sample; " +
                "valid punch=0 invalid/neighbor unchanged; meta clear all zero",
        )
    }

    private data class Roi(val name: String, val color: DyeColor, val pixels: Set<Pair<Int, Int>>) {
        fun contains(x: Int, y: Int) = x to y in pixels
    }

    private fun rois(context: ClientGameTestContext, width: Int, height: Int, frozen: Boolean, screen: String): List<Roi> {
        fun texture(path: String) = context.computeOnClient(
            FailableFunction { client ->
                client.resourceManager.getResource(Identifier.withDefaultNamespace(path)).orElseThrow().open().use { ImageIO.read(it) }
            },
        )
        fun shape(image: BufferedImage, x: Int, y: Int, palette: Set<Int>? = null): Set<Pair<Int, Int>> = buildSet {
            for (v in 0 until image.height) {
                for (u in 0 until image.width) {
                    val pixel = image.getRGB(u, v)
                    if (pixel ushr 24 != 0 && (palette == null || pixel and 0xFFFFFF in palette)) {
                        for (dy in 0..1) for (dx in 0..1) add((x + u) * 2 + dx to (y + v) * 2 + dy)
                    }
                }
            }
        }
        val result = mutableListOf<Roi>()
        for ((slot, color) in listOf(DyeColor.LIGHT_BLUE, DyeColor.CYAN).withIndex()) {
            val dye = texture("textures/item/${color.name.lowercase()}_dye.png")
            result += Roi("HUD-${color.name}", color, shape(dye, width / 2 - 88 + slot * 20, height - 19))
            if (screen != "none") {
                val imageHeight = if (screen == "chest") 168 else 166
                result += Roi(
                    "SLOT-${color.name}",
                    color,
                    shape(dye, (width - 176) / 2 + 8 + slot * 18, (height - imageHeight) / 2 + if (screen == "chest") 18 else 84),
                )
            }
        }
        if (frozen) {
            val heart = texture("textures/gui/sprites/hud/heart/frozen_full.png")
            result += Roi(
                "HUD-frozen-hearts",
                DyeColor.LIGHT_BLUE,
                (0 until 8).flatMap { shape(heart, width / 2 - 91 + it * 8, height - 39) }.toSet(),
            )
            result += Roi(
                "HUD-pale-hearts",
                DyeColor.LIGHT_BLUE,
                (0 until 8).flatMap {
                    shape(heart, width / 2 - 91 + it * 8, height - 39, setOf(0xA8F7FF, 0x8DE4F4, 0xE1FCFF))
                }.toSet(),
            )
        }
        return result
    }

    private fun compare(label: String, expected: BufferedImage, actual: BufferedImage, tolerance: Int = 2, roi: (Int, Int) -> Boolean) {
        check(expected.width == actual.width && expected.height == actual.height)
        var count = 0
        var maximum = 0
        var evidence = ""
        var first = ""
        for (y in 0 until actual.height) {
            for (x in 0 until actual.width) {
                if (!roi(x, y)) continue
                count++
                val before = Rgb.fromArgb(expected.getRGB(x, y))
                val after = Rgb.fromArgb(actual.getRGB(x, y))
                if (count == 1) first = "first=($x,$y) $before -> $after"
                val difference = before.maxChannelDifference(after)
                if (difference > maximum) {
                    maximum = difference
                    evidence = "($x,$y) $before -> $after"
                }
            }
        }
        println("ColorProgress dim compare $label n=$count maxDiff=$maximum $first $evidence")
        check(count > 0 && maximum <= tolerance) { "$label maxDiff=$maximum $evidence" }
    }
}
