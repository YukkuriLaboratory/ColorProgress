package net.yukulab.colorprogress

import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext
import net.fabricmc.loader.api.FabricLoader
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.screens.TitleScreen
import net.minecraft.client.gui.screens.inventory.InventoryScreen
import net.minecraft.core.BlockPos
import net.minecraft.network.chat.Component
import net.minecraft.resources.Identifier
import net.minecraft.world.effect.MobEffectInstance
import net.minecraft.world.effect.MobEffects
import net.minecraft.world.item.DyeColor
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items
import net.minecraft.world.level.GameType
import net.minecraft.world.level.block.Blocks
import net.minecraft.world.level.gamerules.GameRules
import net.yukulab.colorprogress.altar.AltarMenu
import net.yukulab.colorprogress.boss.ClientBossState
import net.yukulab.colorprogress.bossdim.ModBossDimension
import net.yukulab.colorprogress.client.postprocess.GuiGrayscalePass
import net.yukulab.colorprogress.client.postprocess.GuiItemMetadataPass
import net.yukulab.colorprogress.client.screen.AltarScreen
import net.yukulab.colorprogress.support.ClientShaderTestSupport.Rgb
import net.yukulab.colorprogress.support.ClientShaderTestSupport.readScreenshot
import net.yukulab.colorprogress.support.ClientShaderTestSupport.setShaderState
import net.yukulab.colorprogress.support.ClientShaderTestSupport.takeScreenshot
import org.apache.commons.lang3.function.FailableConsumer
import org.apache.commons.lang3.function.FailableFunction
import java.awt.image.BufferedImage
import java.nio.file.Files
import java.nio.file.Path
import javax.imageio.ImageIO

/**
 * Freeze (powder snow) feedback must obey the grayscale rule: while blue is locked the frost
 * vignette (`powder_snow_outline`) and the frozen hearts must not show blue tint.
 *
 * Scenario: survival player in a sealed white-concrete room whose `ticksFrozen` is forced to a
 * fully-frozen value (overlay alpha 1.0, `Hud.HeartType.FROZEN` hearts) after a freeze hit. The same
 * view is captured for { all unlocked, all locked, everything except the blue dyes unlocked } x
 * { not frozen, frozen }. The all-unlocked frozen capture proves the scenario really produces blue;
 * the locked captures must be grayscale (R ~ G ~ B) in both the screen-edge ring and the heart row.
 */
class GrayscaleFreezeClientGameTest : FabricClientGameTest {
    override fun runTest(context: ClientGameTestContext) {
        stableLighting = true
        var guiScale = 0
        var fov = 70
        var fovEffectScale = 1.0
        var bobView = true
        var windowWidth = 0
        var windowHeight = 0
        context.runOnClient(
            FailableConsumer { client ->
                windowWidth = client.window.width
                windowHeight = client.window.height
                guiScale = client.options.guiScale().get()
                fov = client.options.fov().get()
                fovEffectScale = client.options.fovEffectScale().get()
                bobView = client.options.bobView().get()
            },
        )
        val results = mutableListOf<CaseResult>()
        try {
            context.input.resizeWindow(854, 480)
            setShaderState(context, ALL_UNLOCKED)
            context.worldBuilder().create().use { world ->
                buildRoom(world)
                context.waitTick()
                world.connection.waitForClientboundPackets()
                context.runOnClient(
                    FailableConsumer { client ->
                        client.options.guiScale().set(GUI_SCALE)
                        client.resizeGui()
                        client.options.fov().set(70)
                        client.options.fovEffectScale().set(0.0)
                        client.options.bobView().set(false)
                    },
                )
                context.input.lookAt(BlockPos(0, 126, 6))
                world.connection.waitForChunksRender()
                // Joining a world receives the server mask again; keep the initial frozen bypass cold.
                setShaderState(context, ALL_UNLOCKED)

                // One real freeze hit so the hearts carry damage, as in the user report.
                setFrozen(context, world, true)
                world.server.runOnServer(
                    FailableConsumer { server ->
                        val player = world.connection.serverPlayer
                        player.hurtServer(server.overworld(), server.overworld().damageSources().freeze(), HURT_AMOUNT)
                        player.abilities.invulnerable = true
                    },
                )
                context.waitTicks(HURT_SETTLE_TICKS)

                GuiDimMetadataFixture.run(context, world, ::setFrozen)
                if (java.lang.Boolean.getBoolean("colorprogress.dimBaseline")) return

                for ((maskName, mask) in MASKS) {
                    setShaderState(context, mask)
                    world.connection.waitForChunksRender(false)
                    for (frozen in listOf(false, true)) {
                        setFrozen(context, world, frozen)
                        val state = clientFreezeState(context)
                        val name = "freeze-$maskName-${if (frozen) "frozen" else "normal"}"
                        val path = takeScreenshot(context, name)
                        val image = readScreenshot(path)
                        if (java.lang.Boolean.getBoolean("colorprogress.freezeBaseline")) {
                            val baseline = path.parent.resolve("freeze-baseline")
                            Files.createDirectories(baseline)
                            ImageIO.write(image, "png", baseline.resolve("$name.png").toFile())
                        }
                        val geometry = context.computeOnClient(
                            FailableFunction { client ->
                                Geometry(client.window.guiScaledWidth, client.window.guiScaledHeight)
                            },
                        )
                        val edge = measure(image, edgeRing(image, geometry))
                        val hearts = measure(image, heartRow(image, geometry))
                        println(
                            "ColorProgress freeze [$path] state=$state image=${image.width}x${image.height} " +
                                "gui=${geometry.width}x${geometry.height}",
                        )
                        println("ColorProgress freeze [$name] EDGE   ${edge.describe()}")
                        println("ColorProgress freeze [$name] HEARTS ${hearts.describe()}")
                        check(state.fullyFrozen == frozen && (state.percent >= 1.0f) == frozen) {
                            "Freeze fixture not in expected state for $name: $state"
                        }
                        results += CaseResult(maskName, mask, frozen, edge, hearts, image, geometry, path)
                    }
                }
                if (!java.lang.Boolean.getBoolean("colorprogress.freezeBaseline") && GuiItemMetadataPass.enabled()) {
                    verifyPixels(context, results)
                    verifyBackground(context, world)
                    verifyOtherHearts(context, world)
                    verifyPassCounts(context, world)
                    verifyBlurBoundaries(context, world)
                    verifyBossBypass(context, world)
                } else {
                    checkNoAddedWork(context, "legacy/bypass")
                }
            }
        } finally {
            stableLighting = false
            context.input.resizeWindow(windowWidth, windowHeight)
            context.runOnClient(
                FailableConsumer { client ->
                    client.options.guiScale().set(guiScale)
                    client.options.fov().set(fov)
                    client.options.fovEffectScale().set(fovEffectScale)
                    client.options.bobView().set(bobView)
                    client.resizeGui()
                },
            )
        }
        context.waitForScreen(TitleScreen::class.java)

        val failures = mutableListOf<String>()
        val reference = results.first { it.maskName == "all-unlocked" && it.frozen }
        val referenceNormal = results.first { it.maskName == "all-unlocked" && !it.frozen }
        println(
            "ColorProgress freeze summary: reference(all-unlocked, frozen) edgeBlue=${reference.edge.blueCount}, " +
                "edgeCool=${reference.edge.coolCount}, heartCool=${reference.hearts.coolCount}, " +
                "heartBlue=${reference.hearts.blueCount}; reference(normal) edgeBlue=${referenceNormal.edge.blueCount}, " +
                "heartBlue=${referenceNormal.hearts.blueCount}",
        )
        if (reference.edge.blueCount < REQUIRED_REFERENCE_EDGE_BLUE) {
            failures += "scenario invalid: frost vignette showed only ${reference.edge.blueCount} blue pixels with all colors unlocked"
        }
        if (reference.hearts.blueCount < REQUIRED_REFERENCE_HEART_BLUE) {
            failures += "scenario invalid: frozen hearts showed only ${reference.hearts.blueCount} blue pixels with all colors unlocked"
        }
        for (case in results.filter { it.maskName in LOCKED_CASES }) {
            val label = "${case.maskName}/${if (case.frozen) "frozen" else "normal"}"
            val edgeLimit = (case.edge.total * MAX_LEAK_RATIO).toInt()
            val heartLimit = (case.hearts.total * MAX_LEAK_RATIO).toInt()
            if (maxOf(case.edge.blueCount, case.edge.coolCount) > edgeLimit) {
                failures += "$label EDGE has blue tint: blue=${case.edge.blueCount}, cool=${case.edge.coolCount} of " +
                    "${case.edge.total} (limit $edgeLimit), representative=${case.edge.representative}"
            }
            if (maxOf(case.hearts.blueCount, case.hearts.coolCount) > heartLimit) {
                failures += "$label HEARTS have blue tint: blue=${case.hearts.blueCount}, cool=${case.hearts.coolCount} of " +
                    "${case.hearts.total} (limit $heartLimit), representative=${case.hearts.representative}"
            }
        }
        if (java.lang.Boolean.getBoolean("colorprogress.freezeBaseline") || !GuiItemMetadataPass.enabled()) {
            check(failures.any { it.contains("blue-locked/frozen") }) { "Baseline must reproduce the blue-locked bug" }
            println("ColorProgress freeze BASELINE reproduced: ${failures.joinToString("; ")}")
            return
        }
        check(failures.isEmpty()) { "Freeze visuals are not grayscale:\n" + failures.joinToString("\n") }
    }

    private fun verifyPixels(context: ClientGameTestContext, results: List<CaseResult>) {
        fun capture(mask: String, frozen: Boolean = true) = results.single { it.maskName == mask && it.frozen == frozen }
        val full = capture("all-unlocked")
        val light = capture("light-blue-only")
        val frost = texture(context, "textures/misc/powder_snow_outline.png")
        val icon = texture(context, "textures/mob_effect/fire_resistance.png")
        val heartRoi = heartRow(full.image, full.geometry)
        val edge = edgeRing(full.image, full.geometry)
        val iconRoi: (Int, Int) -> Boolean = { x, y ->
            val gx = x / GUI_SCALE - (full.geometry.width - 22)
            val gy = y / GUI_SCALE - 4
            gx in 0 until 18 && gy in 0 until 18 &&
                (icon.getRGB(gx * icon.width / 18, gy * icon.height / 18) ushr 24) == 255
        }
        val frostPixel: (Int, Int) -> Int = { x, y ->
            frost.getRGB(((x + 0.5) * frost.width / full.image.width).toInt(), ((y + 0.5) * frost.height / full.image.height).toInt())
        }
        // At exact nearest-sampler texel boundaries GPU float rounding can choose either neighbor.
        // Only the source-mask ROI excludes these ambiguous samples; RGB tolerance stays +/-2.
        val sourceInterior: (Int, Int) -> Boolean = { x, y ->
            val u = (x + 0.5) * frost.width / full.image.width % 1.0
            val v = (y + 0.5) * frost.height / full.image.height % 1.0
            u in 0.0001..0.9999 && v in 0.0001..0.9999
        }
        val opaqueFrost: (Int, Int) -> Boolean = { x, y ->
            sourceInterior(x, y) && edge(x, y) && !(x >= (full.geometry.width - 25) * GUI_SCALE && y in 2 until 50) &&
                (frostPixel(x, y) ushr 24) == 255
        }
        val frozenHeart: (Int, Int) -> Boolean = { x, y ->
            heartRoi(x, y) && rgb(full.image, x, y).let { it.blue - it.red >= COOL_MARGIN }
        }
        compare("LIGHT_BLUE opaque frost", full.image, light.image, opaqueFrost)
        compare("LIGHT_BLUE opaque frozen hearts", full.image, light.image, frozenHeart)
        for (color in listOf(0xA8F7FF, 0x8DE4F4, 0xE1FCFF)) {
            val pale: (Int, Int) -> Boolean = { x, y ->
                (opaqueFrost(x, y) || frozenHeart(x, y)) && full.image.getRGB(x, y) and 0xFFFFFF == color
            }
            compare("LIGHT_BLUE pale #${color.toString(16)}", full.image, light.image, pale)
            verifyGray("blue-locked pale #${color.toString(16)}", capture("blue-locked").image, pale)
        }
        for (name in listOf("cyan-only", "blue-only")) {
            verifyGray("$name opaque frost", capture(name).image, opaqueFrost)
            verifyGray("$name frozen hearts", capture(name).image, frozenHeart)
        }
        for (name in MASKS.map { it.first }) {
            val frozen = capture(name)
            val normal = capture(name, false)
            compare("$name frost alpha=0 (outside frozen hearts)", normal.image, frozen.image) { x, y ->
                sourceInterior(x, y) && (frostPixel(x, y) ushr 24) == 0 && !heartRoi(x, y)
            }
            compare("$name overlapping opaque effect icon", normal.image, frozen.image, iconRoi)
            compare("$name CROSSHAIR", normal.image, frozen.image) { x, y ->
                x in full.image.width / 2 - 12..full.image.width / 2 + 12 &&
                    y in full.image.height / 2 - 12..full.image.height / 2 + 12
            }
        }
        val baseline = full.path.parent.resolve("freeze-baseline").resolve(full.path.fileName)
        if (Files.isRegularFile(baseline)) {
            compare("pre-fix all-unlocked entire frozen frame $baseline", readScreenshot(baseline), full.image) { _, _ -> true }
            for (name in MASKS.map { it.first }) {
                val normal = capture(name, false)
                val path = baseline.parent.resolve(normal.path.fileName)
                compare("pre-fix nonfrozen $name", readScreenshot(path), normal.image, heartRow(normal.image, normal.geometry))
            }
        } else {
            println("ColorProgress freeze pre-fix PNG unavailable in clean build: $baseline (same-run references still asserted)")
        }
        setShaderState(context, ALL_UNLOCKED, false)
        val off = readScreenshot(takeScreenshot(context, "freeze-shader-off-frozen"))
        compare("shader-OFF reference opaque frost", off, full.image, opaqueFrost)
        compare("shader-OFF reference opaque hearts", off, full.image, frozenHeart)
        setShaderState(context, 1 shl DyeColor.LIGHT_BLUE.ordinal)
    }

    private fun verifyBackground(context: ClientGameTestContext, world: TestSingleplayerContext) {
        // Night vision makes both concrete colors visibly dominant behind a genuinely translucent
        // (partly frozen) overlay. Fully frozen opaque texels cannot prove background isolation.
        world.server.runOnServer(
            FailableConsumer {
                world.connection.serverPlayer.addEffect(MobEffectInstance(MobEffects.NIGHT_VISION, 999999, 0, true, false, false))
            },
        )
        val images = mutableMapOf<String, BufferedImage>()
        try {
            for ((name, mask) in listOf(
                "all-unlocked" to ALL_UNLOCKED,
                "all-locked" to 0,
                "light-blue-only" to (1 shl DyeColor.LIGHT_BLUE.ordinal),
            )) {
                setShaderState(context, mask)
                world.server.runOnServer(FailableConsumer { world.connection.serverPlayer.ticksFrozen = 50 })
                context.waitTick()
                world.connection.waitForClientboundPackets()
                context.waitTicks(3)
                val state = clientFreezeState(context)
                check(state.percent > 0f && state.percent < 0.5f)
                val path = takeScreenshot(context, "freeze-background-$name-partial")
                println("ColorProgress freeze background PNG=$path state=$state")
                images[name] = readScreenshot(path)
            }
            val full = images.getValue("all-unlocked")
            val light = images.getValue("light-blue-only")
            val locked = images.getValue("all-locked")
            val frost = texture(context, "textures/misc/powder_snow_outline.png")
            for (red in listOf(true, false)) {
                val backdrop: (Int, Int) -> Boolean = { x, y ->
                    val u = (x + 0.5) * frost.width / full.width
                    val v = (y + 0.5) * frost.height / full.height
                    val alpha = frost.getRGB(u.toInt(), v.toInt()) ushr 24
                    val c = rgb(full, x, y)
                    val dominance = if (red) c.red - maxOf(c.green, c.blue) else c.green - maxOf(c.red, c.blue)
                    u % 1.0 in 0.0001..0.9999 && v % 1.0 in 0.0001..0.9999 &&
                        y < full.height * 0.65 && alpha > 0 && !(x > full.width - 50 && y < 50) && dominance > 12
                }
                verifyGray("locked reference behind translucent frost (" + (if (red) "red" else "green") + ")", locked, backdrop)
                var count = 0
                var maximum = Int.MIN_VALUE
                var example = ""
                forEachPixel(light, backdrop) { x, y ->
                    val c = rgb(light, x, y)
                    val dominance = if (red) c.red - maxOf(c.green, c.blue) else c.green - maxOf(c.red, c.blue)
                    if (dominance > maximum) {
                        maximum = dominance
                        example = "($x,$y) full=" + rgb(full, x, y) + " locked=" + rgb(locked, x, y) + " LIGHT_BLUE=$c"
                    }
                    count++
                }
                println(
                    "ColorProgress freeze background " + (if (red) "RED" else "GREEN") +
                        ": translucent reference pixels=$count maxLeakDominance=$maximum representative=$example",
                )
                check(count >= 50 && maximum <= 2) { "Background leaked through frost: $count pixels, dominance=$maximum $example" }
            }
        } finally {
            world.server.runOnServer(FailableConsumer { world.connection.serverPlayer.removeEffect(MobEffects.NIGHT_VISION) })
            context.waitTick()
            world.connection.waitForClientboundPackets()
        }
    }

    private fun verifyOtherHearts(context: ClientGameTestContext, world: TestSingleplayerContext) {
        setFrozen(context, world, false)
        world.server.runOnServer(
            FailableConsumer {
                world.connection.serverPlayer.addEffect(MobEffectInstance(MobEffects.ABSORPTION, 999999, 0, true, false, false))
            },
        )
        context.waitTick()
        world.connection.waitForClientboundPackets()
        context.waitTicks(3)
        val images = mutableMapOf<String, BufferedImage>()
        for ((name, mask) in listOf(
            "all" to ALL_UNLOCKED,
            "red" to (1 shl DyeColor.RED.ordinal),
            "gold" to ((1 shl DyeColor.ORANGE.ordinal) or (1 shl DyeColor.YELLOW.ordinal)),
            "light-blue" to (1 shl DyeColor.LIGHT_BLUE.ordinal),
        )) {
            setShaderState(context, mask)
            images[name] = readScreenshot(takeScreenshot(context, "freeze-nontarget-hearts-$name"))
        }
        val full = images.getValue("all")
        val gui = geometry(context)
        val hearts = heartRow(full, gui)
        val absorptionLeft = ((gui.width / 2.0 - HEART_LEFT_OFFSET) * GUI_SCALE).toInt()
        for (red in listOf(true, false)) {
            val selection: (Int, Int) -> Boolean = { x, y ->
                val c = rgb(full, x, y)
                if (red) {
                    hearts(x, y) && c.red - maxOf(c.green, c.blue) > 60
                } else {
                    x in absorptionLeft until absorptionLeft + 36 &&
                        y in (gui.height - 52) * GUI_SCALE until (gui.height - 40) * GUI_SCALE &&
                        minOf(c.red, c.green) - c.blue > 60
                }
            }
            verifyGray(
                "LIGHT_BLUE does not unlock ${if (red) "normal" else "absorption"} hearts",
                images.getValue("light-blue"),
                selection,
            )
            val restored = images.getValue(if (red) "red" else "gold")
            var count = 0
            var colored = 0
            var example = ""
            forEachPixel(full, selection) { x, y ->
                count++
                val c = rgb(restored, x, y)
                if (if (red) c.red - maxOf(c.green, c.blue) > 24 else minOf(c.red, c.green) - c.blue > 24) colored++
                if (example.isEmpty()) {
                    example = "($x,$y) full=${rgb(full, x, y)} ownMask=$c LIGHT_BLUE=${rgb(images.getValue("light-blue"), x, y)}"
                }
            }
            println(
                "ColorProgress freeze NON-TARGET ${if (red) "normal" else "absorption"} hearts " +
                    "ROI=heart-row colored=$colored/$count representative=$example",
            )
            check(count >= 8 && colored == count) { "Normal/absorption heart control changed: $colored/$count" }
        }
        world.server.runOnServer(FailableConsumer { world.connection.serverPlayer.removeEffect(MobEffects.ABSORPTION) })
    }

    private fun verifyPassCounts(context: ClientGameTestContext, world: TestSingleplayerContext) {
        setShaderState(context, 1 shl DyeColor.LIGHT_BLUE.ordinal)
        setFrozen(context, world, false)
        repeat(3) {
            context.waitTick()
            checkNoAddedWork(context, "no-frost-$it")
        }
        setFrozen(context, world, true)
        val full = stats(context)
        println("ColorProgress freeze frame FULL $full")
        check(full.boundaryFlushes() == 2 && full.segmentClassifications() == 3 && full.accumulationComposites() == 1)
        check(full.boundaryMetadataPasses() == 1)
        check(full.extraColorClears() == 5 && full.accumulationAllocations() == 0 && full.accumulationResizes() == 0)
        // Neither frozen-heart count nor overlay alpha may introduce additional boundaries.
        for ((ticks, health) in listOf(90 to 20f, FROZEN_TICKS to 4f, FROZEN_TICKS to 20f)) {
            world.server.runOnServer(
                FailableConsumer {
                    world.connection.serverPlayer.ticksFrozen = ticks
                    world.connection.serverPlayer.health = health
                },
            )
            context.waitTick()
            world.connection.waitForClientboundPackets()
            context.waitTicks(3)
            val sample = stats(context)
            println("ColorProgress freeze frame ticks=$ticks health=$health $sample")
            check(sample == full) { "Frost work depends on heart count/alpha: $full vs $sample" }
        }
        val window = context.computeOnClient(FailableFunction { it.window.width to it.window.height })
        context.input.resizeWindow(window.first + 40, window.second + 20)
        context.waitTicks(3)
        val size = context.computeOnClient(FailableFunction { it.window.width to it.window.height })
        val resized = stats(context)
        println("ColorProgress freeze frame RESIZED ${size.first}x${size.second} $resized")
        check(resized.accumulationBytes() == 4L * size.first * size.second)
        context.input.resizeWindow(window.first, window.second)
        context.waitTicks(3)
        setShaderState(context, ALL_UNLOCKED)
        checkNoAddedWork(context, "all-unlocked-frozen")
        setFrozen(context, world, false)
    }

    private fun verifyBlurBoundaries(context: ClientGameTestContext, world: TestSingleplayerContext) {
        setFrozen(context, world, true)
        setShaderState(context, 1 shl DyeColor.LIGHT_BLUE.ordinal)
        context.setScreen { InventoryScreen(checkNotNull(Minecraft.getInstance().player)) }
        context.waitForScreen(InventoryScreen::class.java)
        context.waitTicks(3)
        val inventory = readScreenshot(takeScreenshot(context, "freeze-inventory-blur"))
        val inventoryStats = stats(context)
        println("ColorProgress freeze INVENTORY blur stats=$inventoryStats")
        check(
            inventoryStats.boundaryFlushes() == 3 && inventoryStats.segmentClassifications() == 3 &&
                inventoryStats.accumulationComposites() == 1,
        )
        context.setScreen {
            val player = checkNotNull(Minecraft.getInstance().player)
            val menu = AltarMenu(2, player.inventory)
            menu.getSlot(0).set(ItemStack(Items.WOOL.pick(DyeColor.RED)))
            AltarScreen(menu, player.inventory, Component.literal("Altar"))
        }
        context.waitForScreen(AltarScreen::class.java)
        context.waitTicks(3)
        val altar = readScreenshot(takeScreenshot(context, "freeze-altar-blur-light-blue"))
        val altarStats = stats(context)
        println("ColorProgress freeze ALTAR effective BEFORE/color AFTER stats=$altarStats")
        check(altarStats.boundaryFlushes() == 2 && altarStats.segmentClassifications() == 3 && altarStats.accumulationComposites() == 1)
        setShaderState(context, 0)
        val locked = readScreenshot(takeScreenshot(context, "freeze-altar-blur-locked"))
        compare("Altar AFTER_BLUR color invariant", altar, locked) { x, y ->
            x in altar.width / 2 - 100..altar.width / 2 + 100 && y in altar.height / 2 - 70..altar.height / 2 + 70
        }
        check(inventory.width == altar.width)
        context.setScreen { null }
        context.waitForScreen(null)
        setFrozen(context, world, false)
    }

    private fun verifyBossBypass(context: ClientGameTestContext, world: TestSingleplayerContext) {
        setShaderState(context, 1 shl DyeColor.LIGHT_BLUE.ordinal)
        setFrozen(context, world, true)
        world.server.runOnServer(
            FailableConsumer { server ->
                val arena = checkNotNull(server.getLevel(ModBossDimension.KEY))
                world.connection.serverPlayer.teleportTo(arena, 0.5, 70.0, 0.5, emptySet(), 0f, 0f, false)
            },
        )
        context.waitTick()
        world.connection.waitForClientboundPackets()
        context.waitTicks(3)
        check(context.computeOnClient(FailableFunction { ClientBossState.inBossDim }))
        check(clientFreezeState(context).fullyFrozen)
        takeScreenshot(context, "freeze-boss-bypass")
        checkNoAddedWork(context, "boss-dimension-frozen")
        val retained = stats(context).accumulationBytes()
        context.setScreen { InventoryScreen(checkNotNull(Minecraft.getInstance().player)) }
        context.waitForScreen(InventoryScreen::class.java)
        context.waitTicks(3)
        takeScreenshot(context, "freeze-boss-inventory-bypass")
        checkNoAddedWork(context, "boss-dimension-inventory-frozen")
        check(stats(context).accumulationBytes() == retained)
        context.setScreen { null }
        context.waitForScreen(null)
    }

    private fun checkNoAddedWork(context: ClientGameTestContext, label: String) {
        val s = stats(context)
        println("ColorProgress freeze frame $label $s")
        check(
            s.boundaryFlushes() == 0 && s.segmentClassifications() == 0 && s.accumulationComposites() == 0 &&
                s.metadataExtractions() == 0 && s.metadataHolePasses() == 0 &&
                s.extraGuiDrawPasses() == 0 && s.boundaryMetadataPasses() == 0 && s.extraColorClears() == 0 &&
                s.accumulationAllocations() == 0 && s.accumulationResizes() == 0,
        ) { "Unexpected extra work on bypass/no-frost frame: $label $s" }
    }

    private fun stats(context: ClientGameTestContext): GuiGrayscalePass.FrameStats =
        context.computeOnClient(FailableFunction { GuiGrayscalePass.frameStats() })

    private fun geometry(context: ClientGameTestContext): Geometry =
        context.computeOnClient(FailableFunction { Geometry(it.window.guiScaledWidth, it.window.guiScaledHeight) })

    private fun texture(context: ClientGameTestContext, path: String): BufferedImage = context.computeOnClient(
        FailableFunction { client ->
            client.resourceManager.getResource(Identifier.withDefaultNamespace(path)).orElseThrow().open().use { ImageIO.read(it) }
        },
    )

    private fun rgb(image: BufferedImage, x: Int, y: Int): Rgb = Rgb.fromArgb(image.getRGB(x, y))

    private fun forEachPixel(image: BufferedImage, region: (Int, Int) -> Boolean, action: (Int, Int) -> Unit) {
        for (y in 0 until image.height) for (x in 0 until image.width) if (region(x, y)) action(x, y)
    }

    private fun compare(label: String, before: BufferedImage, after: BufferedImage, region: (Int, Int) -> Boolean) {
        check(before.width == after.width && before.height == after.height)
        var count = 0
        var maxDifference = 0
        var failures = 0
        var left = before.width
        var top = before.height
        var right = 0
        var bottom = 0
        val examples = mutableListOf<String>()
        forEachPixel(before, region) { x, y ->
            count++
            left = minOf(left, x)
            top = minOf(top, y)
            right = maxOf(right, x)
            bottom = maxOf(bottom, y)
            val a = rgb(before, x, y)
            val b = rgb(after, x, y)
            val diff = a.maxChannelDifference(b)
            if (count == 1 || (diff > maxDifference && examples.size < REPRESENTATIVE_COUNT)) examples += "($x,$y)=$a->$b"
            maxDifference = maxOf(maxDifference, diff)
            if (diff > 2) failures++
        }
        println(
            "ColorProgress freeze PIXELS $label ROI=[$left,$top..$right,$bottom] count=$count " +
                "maxDiff=$maxDifference outsideTolerance=$failures representative=$examples",
        )
        check(count > 0 && failures == 0) { "$label differs (tolerance +/-2): $failures/$count max=$maxDifference $examples" }
    }

    private fun verifyGray(label: String, image: BufferedImage, region: (Int, Int) -> Boolean) {
        var count = 0
        var maxSpread = 0
        var example = ""
        var left = image.width
        var top = image.height
        var right = 0
        var bottom = 0
        forEachPixel(image, region) { x, y ->
            left = minOf(left, x)
            top = minOf(top, y)
            right = maxOf(right, x)
            bottom = maxOf(bottom, y)
            val c = rgb(image, x, y)
            if (count == 0 || c.channelSpread > maxSpread) example = "($x,$y)=$c"
            count++
            maxSpread = maxOf(maxSpread, c.channelSpread)
        }
        println(
            "ColorProgress freeze GRAY $label ROI=[$left,$top..$right,$bottom] count=$count maxSpread=$maxSpread representative=$example",
        )
        check(count > 0 && maxSpread <= 2) { "$label not gray: $count pixels maxSpread=$maxSpread $example" }
    }

    private fun buildRoom(world: TestSingleplayerContext) {
        world.server.runOnServer(
            FailableConsumer { server ->
                val level = server.overworld()
                level.gameRules.set(GameRules.NATURAL_HEALTH_REGENERATION, false, server)
                for (x in -6..6) {
                    for (z in -6..6) {
                        for (y in 124..131) {
                            val boundary = x == -6 || x == 6 || z == -6 || z == 6 || y == 124 || y == 131
                            level.setBlockAndUpdate(
                                BlockPos(x, y, z),
                                when {
                                    !boundary -> Blocks.AIR.defaultBlockState()
                                    x < -2 -> Blocks.CONCRETE.red().defaultBlockState()
                                    x > 2 -> Blocks.CONCRETE.green().defaultBlockState()
                                    else -> Blocks.CONCRETE.white().defaultBlockState()
                                },
                            )
                        }
                    }
                }
                level.setBlockAndUpdate(BlockPos(0, 129, 0), Blocks.LIGHT.defaultBlockState())
                val player = world.connection.serverPlayer
                player.setGameMode(GameType.SURVIVAL)
                player.addEffect(MobEffectInstance(MobEffects.FIRE_RESISTANCE, 999999, 0, true, false, true))
                player.teleportTo(level, 0.5, 125.0, -3.5, emptySet(), 0f, 0f, false)
            },
        )
    }

    /** Keeps the player fully frozen (or thawed) on the server and waits until the client sees it. */
    private fun setFrozen(context: ClientGameTestContext, world: TestSingleplayerContext, frozen: Boolean) {
        world.server.runOnServer(
            FailableConsumer {
                val player = world.connection.serverPlayer
                // ticksFrozen decays 2/tick outside powder snow; a large value stays >= the 140 tick
                // threshold for the whole capture.
                player.ticksFrozen = if (frozen) FROZEN_TICKS else 0
                // Natural freeze damage (every 40 ticks) must not kill the player mid-test.
                player.health = PLAYER_HEALTH
            },
        )
        context.waitTick()
        world.connection.waitForClientboundPackets()
        context.waitTicks(SETTLE_TICKS)
    }

    private fun clientFreezeState(context: ClientGameTestContext): FreezeState = context.computeOnClient(
        FailableFunction { client ->
            val player = checkNotNull(client.player) { "Client player is null" }
            FreezeState(player.ticksFrozen, player.percentFrozen, player.isFullyFrozen, player.health)
        },
    )

    private fun edgeRing(image: BufferedImage, geometry: Geometry): (Int, Int) -> Boolean {
        val ringX = (image.width * RING_FRACTION).toInt()
        val ringY = (image.height * RING_FRACTION).toInt()
        val scale = image.width.toDouble() / geometry.width
        val hotbarLeft = ((geometry.width / 2.0 - HOTBAR_HALF_WIDTH) * scale).toInt()
        val hotbarRight = ((geometry.width / 2.0 + HOTBAR_HALF_WIDTH) * scale).toInt()
        return { x, y ->
            val inRing = x < ringX || x >= image.width - ringX || y < ringY || y >= image.height - ringY
            // The hotbar frame is HUD, not frost: leave its columns out of the bottom strip.
            val inHotbarStrip = y >= image.height - ringY && x in hotbarLeft until hotbarRight
            inRing && !inHotbarStrip
        }
    }

    private fun heartRow(image: BufferedImage, geometry: Geometry): (Int, Int) -> Boolean {
        val scale = image.width.toDouble() / geometry.width
        val left = ((geometry.width / 2.0 - HEART_LEFT_OFFSET) * scale).toInt()
        val right = left + (HEART_ROW_WIDTH * scale).toInt()
        val top = ((geometry.height - HEART_ROW_BOTTOM_OFFSET) * scale).toInt()
        val bottom = ((geometry.height - HEART_ROW_TOP_OFFSET) * scale).toInt()
        return { x, y -> x in left until right && y in top until bottom }
    }

    private fun measure(image: BufferedImage, inRegion: (Int, Int) -> Boolean): RegionStats {
        var total = 0
        var blue = 0
        var chromatic = 0
        var cool = 0
        var sumR = 0L
        var sumG = 0L
        var sumB = 0L
        val blueSamples = mutableListOf<Triple<Int, Int, Rgb>>()
        for (y in 0 until image.height) {
            for (x in 0 until image.width) {
                if (!inRegion(x, y)) continue
                total++
                val rgb = Rgb.fromArgb(image.getRGB(x, y))
                if (rgb.channelSpread > CHROMATIC_SPREAD) chromatic++
                if (rgb.blue - rgb.red >= COOL_MARGIN) cool++
                if (rgb.blue - maxOf(rgb.red, rgb.green) >= BLUE_DOMINANCE) {
                    blue++
                    sumR += rgb.red
                    sumG += rgb.green
                    sumB += rgb.blue
                    blueSamples += Triple(x, y, rgb)
                }
            }
        }
        val representative = blueSamples
            .sortedByDescending { it.third.blue - maxOf(it.third.red, it.third.green) }
            .take(REPRESENTATIVE_COUNT)
            .map { "(${it.first},${it.second})=${it.third.red},${it.third.green},${it.third.blue}" }
        val mean = if (blue == 0) "n/a" else "${sumR / blue},${sumG / blue},${sumB / blue}"
        return RegionStats(total, blue, chromatic, cool, mean, representative)
    }

    private data class Geometry(val width: Int, val height: Int)

    private data class FreezeState(val ticksFrozen: Int, val percent: Float, val fullyFrozen: Boolean, val health: Float)

    private data class RegionStats(
        val total: Int,
        val blueCount: Int,
        val chromaticCount: Int,
        val coolCount: Int,
        val meanBlueRgb: String,
        val representative: List<String>,
    ) {
        fun describe(): String =
            "pixels=$total blueDominant(B-max(R,G)>=$BLUE_DOMINANCE)=$blueCount chromatic(spread>$CHROMATIC_SPREAD)=$chromaticCount " +
                "cool(B-R>=$COOL_MARGIN)=$coolCount " +
                "meanBlueRGB=$meanBlueRgb representative=$representative"
    }

    private data class CaseResult(
        val maskName: String,
        val mask: Int,
        val frozen: Boolean,
        val edge: RegionStats,
        val hearts: RegionStats,
        val image: BufferedImage,
        val geometry: Geometry,
        val path: Path,
    )

    companion object {
        @JvmStatic
        @Volatile
        var stableLighting = false

        const val GUI_SCALE = 2
        const val FROZEN_TICKS = 5000
        const val PLAYER_HEALTH = 16.0f
        const val HURT_AMOUNT = 4.0f
        const val HURT_SETTLE_TICKS = 30
        const val SETTLE_TICKS = 3
        const val RING_FRACTION = 0.08
        const val HOTBAR_HALF_WIDTH = 100
        const val HEART_LEFT_OFFSET = 92
        const val HEART_ROW_WIDTH = 83
        const val HEART_ROW_TOP_OFFSET = 26
        const val HEART_ROW_BOTTOM_OFFSET = 42
        const val BLUE_DOMINANCE = 10
        const val CHROMATIC_SPREAD = 12

        // The lit concrete room is warm (R > B); frost/frozen-heart blue is cool (B >> R), including cyan where G ~ B.
        const val COOL_MARGIN = 24
        const val REPRESENTATIVE_COUNT = 6
        const val MAX_LEAK_RATIO = 0.0005
        const val REQUIRED_REFERENCE_EDGE_BLUE = 50
        const val REQUIRED_REFERENCE_HEART_BLUE = 8

        private const val ALL_UNLOCKED = 0xFFFF
        private val BLUE_DYES = (1 shl DyeColor.LIGHT_BLUE.ordinal) or (1 shl DyeColor.CYAN.ordinal) or (1 shl DyeColor.BLUE.ordinal)
        val LOCKED_CASES = setOf("all-locked", "blue-locked", "blue-and-gray-locked")
        val MASKS = listOf(
            "light-blue-only" to (1 shl DyeColor.LIGHT_BLUE.ordinal),
            "cyan-only" to (1 shl DyeColor.CYAN.ordinal),
            "blue-only" to (1 shl DyeColor.BLUE.ordinal),
            "all-unlocked" to ALL_UNLOCKED,
            "all-locked" to 0,
            "blue-locked" to (ALL_UNLOCKED and BLUE_DYES.inv()),
            // Diagnostic: the pale frost cyan (168,247,255; hue ~185 deg, sat ~0.34) sits closest to the GRAY dye
            // anchor (sat 0.134), so locking GRAY as well shows whether GRAY's unlock is what keeps the tint.
            "blue-and-gray-locked" to (ALL_UNLOCKED and (BLUE_DYES or (1 shl DyeColor.GRAY.ordinal)).inv()),
        )
    }
}
