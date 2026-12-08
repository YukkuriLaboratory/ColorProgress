package net.yukulab.colorprogress

import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.screens.TitleScreen
import net.minecraft.client.renderer.extract.TransientBlock
import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.core.registries.BuiltInRegistries
import net.minecraft.resources.Identifier
import net.minecraft.server.MinecraftServer
import net.minecraft.server.level.ServerLevel
import net.minecraft.util.Util
import net.minecraft.world.entity.EntitySpawnReason
import net.minecraft.world.entity.EntityTypes
import net.minecraft.world.entity.item.FallingBlockEntity
import net.minecraft.world.item.DyeColor
import net.minecraft.world.level.GameType
import net.minecraft.world.level.block.BedBlock
import net.minecraft.world.level.block.Block
import net.minecraft.world.level.block.Blocks
import net.minecraft.world.level.block.piston.MovingPistonBlock
import net.minecraft.world.level.block.state.BlockState
import net.minecraft.world.level.block.state.properties.BedPart
import net.yukulab.colorprogress.client.compat.IrisMovingBlockCompat
import net.yukulab.colorprogress.color.ColorLookup
import net.yukulab.colorprogress.color.ColorOverrides
import net.yukulab.colorprogress.color.ColorSource
import net.yukulab.colorprogress.color.CuratedStateColors
import net.yukulab.colorprogress.iris.ALTAR_ID
import net.yukulab.colorprogress.iris.blockPropertyEntries
import net.yukulab.colorprogress.iris.blockStatePropertyEntries
import net.yukulab.colorprogress.iris.colorId
import net.yukulab.colorprogress.iris.endSurfaceId
import net.yukulab.colorprogress.iris.endSurfacePropertyEntries
import net.yukulab.colorprogress.network.ColorAssignmentSync
import net.yukulab.colorprogress.support.ClientShaderTestSupport.Rgb
import net.yukulab.colorprogress.support.ClientShaderTestSupport.SHADER_STATE_TIMEOUT_TICKS
import net.yukulab.colorprogress.support.ClientShaderTestSupport.applyMask
import net.yukulab.colorprogress.support.ClientShaderTestSupport.readScreenshot
import net.yukulab.colorprogress.support.ClientShaderTestSupport.setShaderState
import net.yukulab.colorprogress.support.ClientShaderTestSupport.takeScreenshot
import net.yukulab.colorprogress.support.ClientShaderTestSupport.waitForSceneCompiledAndVisible
import org.apache.commons.lang3.function.FailableConsumer
import org.apache.commons.lang3.function.FailableFunction
import java.awt.image.BufferedImage
import java.util.Optional
import java.util.function.Predicate

/**
 * Report: blocks drawn by something other than the terrain (carried by an enderman, in a minecart, primed TNT,
 * block displays, the snow golem's head, falling blocks, pistons, the level renderer's temporary blocks) ignored
 * the color of their block and followed the texture's HSV guess. Every fixture shows blocks whose id color
 * differs from the color of their texture (sand is YELLOW by id and ORANGE by texture; overrides separate the
 * rest), so the id path and the HSV path can be told apart: with the whole object locked it is gray, with only
 * its own color unlocked it keeps its colors, and with every color but its own unlocked it is gray again.
 *
 * The pixels of an object are the pixels that are colored with every color unlocked (the scene is white), per
 * object when a scene shows several. A part with `dye == null` has no id color (the shader keeps judging it by
 * HSV) and must behave exactly as it does alone.
 *
 * The block entities and the special-model minecart are not moving blocks and are not changed by the fix; they
 * follow the id of their block today (measured before the fix too), and are judged here so that stays so.
 */
class EntityBlockColorClientGameTest : FabricClientGameTest {
    private class Part(val label: String, val dye: DyeColor?)

    private class Spec(
        val name: String,
        val parts: List<Part>,
        val lookAt: BlockPos = BlockPos(0, 65, 0),
        val frozen: Boolean = false,
        val observeOnly: Boolean = false,
        val dark: Boolean = false,
        val chromaThreshold: Int = COLORED,
        val warmOnly: Boolean = true,
        val minPixels: Int = MIN_PIXELS,
        val hsvReference: String? = null,
        val maskDyes: List<DyeColor> = parts.mapNotNull { it.dye }.distinct(),
        val keep: (List<IntArray>) -> List<IntArray> = { it },
        val clientSetup: ((Minecraft) -> Unit)? = null,
        val repeatClientSetup: Boolean = false,
        val setup: (MinecraftServer, ServerLevel) -> Unit,
    ) {
        val masks: List<Int> = listOf(0) + maskDyes.flatMap { listOf(bit(it), ALL_UNLOCKED xor bit(it)) }
    }

    private class Phase(val name: String, val overrides: Map<Identifier, DyeColor>, val specs: List<Spec>)

    private val soloReference = mutableMapOf<String, Map<Int, Double>>()
    private val observations = mutableListOf<String>()

    override fun runTest(context: ClientGameTestContext) {
        val failures = mutableListOf<String>()
        val installed = ColorOverrides.entries()
        val original = context.computeOnClient(FailableFunction { client -> ClientSettings.capture(client) })
        context.worldBuilder().create().use { world ->
            world.server.runOnServer(
                FailableConsumer { server ->
                    val level = server.overworld()
                    cmd(server, "time set noon")
                    cmd(server, "gamerule minecraft:advance_time false")
                    cmd(server, "weather clear")
                    world.connection.serverPlayer.setGameMode(GameType.SPECTATOR)
                    val white = Blocks.CONCRETE.white().defaultBlockState()
                    for (x in -9..9) {
                        for (z in -9..9) {
                            level.setBlockAndUpdate(BlockPos(x, 64, z), white)
                            for (y in 65..75) {
                                level.setBlockAndUpdate(BlockPos(x, y, z), if (z == 4 && x in -8..8 && y <= 71) white else AIR)
                            }
                        }
                    }
                    world.connection.serverPlayer.teleportTo(level, 0.5, 65.0, -3.0, emptySet(), 0f, 0f, false)
                },
            )
            try {
                context.runOnClient(
                    FailableConsumer { client ->
                        client.options.fov().set(60)
                        client.options.bobView().set(false)
                        client.options.renderDistance().set(4)
                        client.options.entityShadows().set(false)
                        if (!client.gui.hud.isHidden) client.gui.hud.toggle()
                    },
                )
                context.waitTick()
                world.connection.waitForClientboundPackets()
                context.input.lookAt(BlockPos(0, 65, 0))
                world.connection.waitForChunksRender()
                setShaderState(context, ALL_UNLOCKED)
                waitForSceneCompiledAndVisible(context, BlockPos(0, 65, 0))
                probeTranslucentWithoutId(context)
                for (phase in PHASES) {
                    println("EntityBlockColor: ===== phase ${phase.name} =====")
                    setOverrides(context, world, phase.overrides, installed)
                    failures += verifyIdTable(context, "after ${phase.name} overrides")
                    for (spec in phase.specs) {
                        try {
                            failures += runSpec(context, world, spec)
                        } catch (e: Throwable) {
                            println("EntityBlockColor: ${spec.name} ERROR $e")
                            failures += "${spec.name}: ERROR $e"
                        } finally {
                            cleanup(context, world)
                        }
                    }
                }
            } finally {
                // Everything the test changed goes back to what it was before; one failing step never skips the rest.
                failures += restore("unlock mask") { applyMask(context, original.mask) }
                failures += restore("color overrides") { setOverrides(context, world, emptyMap(), installed) }
                failures += restore("client options") {
                    context.runOnClient(FailableConsumer { client -> original.restoreOptions(client) })
                }
                failures += restore("block id table") { context.runOnClient(FailableConsumer { restoreIds() }) }
                failures += restore("scene entities and blocks") { cleanup(context, world) }
            }
        }
        println("EntityBlockColor: ===== OBSERVATIONS (measured, not judged) =====")
        observations.forEach { println("EntityBlockColor: $it") }
        println("EntityBlockColor: failures=${failures.size}")
        failures.forEach { println("EntityBlockColor: FAIL $it") }
        check(failures.isEmpty()) { "Entity block color failures (${failures.size}):\n${failures.joinToString("\n")}" }
        context.waitForScreen(TitleScreen::class.java)
    }

    /** Lists the blocks that render translucent as moving blocks and have no id in Iris's table (fixtures for the HSV fallback). */
    private fun probeTranslucentWithoutId(context: ClientGameTestContext) {
        val found = context.computeOnClient(
            FailableFunction<Minecraft, List<String>, RuntimeException> { client ->
                val ids = IrisMovingBlockCompat.adapt(checkNotNull(irisIdTable()) { "Iris has no block id table" })
                val models = client.modelManager.blockStateModelSet
                BuiltInRegistries.BLOCK.filter { block ->
                    val state = block.defaultBlockState()
                    models.get(state).hasMaterialFlag(1) && IrisMovingBlockCompat.normalize(ids.rawId(state)) == IrisMovingBlockCompat.NO_ID
                }.map { BuiltInRegistries.BLOCK.getKey(it).toString() }
            },
        )
        println("EntityBlockColor: TRANSLUCENT-WITHOUT-ID $found")
    }

    private fun restore(step: String, action: () -> Unit): List<String> = try {
        action()
        emptyList()
    } catch (e: Throwable) {
        println("EntityBlockColor: restoring $step failed: $e")
        listOf("restoring $step failed: $e")
    }

    /** The client settings the test changes (everything it writes to Options, the HUD and the unlock mask). */
    private class ClientSettings(
        val mask: Int,
        val fov: Int,
        val bobView: Boolean,
        val renderDistance: Int,
        val entityShadows: Boolean,
        val hudHidden: Boolean,
    ) {
        /** Each option is set on its own: a failing one does not keep the others from being restored. */
        fun restoreOptions(client: Minecraft) {
            val failures = mutableListOf<Throwable>()
            fun attempt(set: () -> Unit) = try {
                set()
            } catch (e: Throwable) {
                failures += e
            }
            attempt { client.options.fov().set(fov) }
            attempt { client.options.bobView().set(bobView) }
            attempt { client.options.renderDistance().set(renderDistance) }
            attempt { client.options.entityShadows().set(entityShadows) }
            attempt { if (client.gui.hud.isHidden != hudHidden) client.gui.hud.toggle() }
            if (failures.isNotEmpty()) {
                throw IllegalStateException("client options not restored: $failures", failures.first())
            }
        }

        companion object {
            fun capture(client: Minecraft) = ClientSettings(
                mask = ClientUnlockState.unlockedMask,
                fov = client.options.fov().get(),
                bobView = client.options.bobView().get(),
                renderDistance = client.options.renderDistance().get(),
                entityShadows = client.options.entityShadows().get(),
                hudHidden = client.gui.hud.isHidden,
            )
        }
    }

    private fun runSpec(context: ClientGameTestContext, world: TestSingleplayerContext, spec: Spec): List<String> {
        val failures = mutableListOf<String>()
        // Setup and freeze share one server task: nothing ticks between them, so moving pistons and fuses stay put.
        world.server.runOnServer(
            FailableConsumer { server ->
                spec.setup(server, server.overworld())
                if (spec.frozen) server.tickRateManager().setFrozen(true)
            },
        )
        if (spec.frozen) context.waitFor(Predicate<Minecraft> { it.level?.tickRateManager()?.runsNormally() == false })
        // A section rebuild that starts after a transient block was queued would drop it, so settle the chunks first.
        world.connection.waitForChunksRender()
        spec.clientSetup?.let { setup -> context.runOnClient(FailableConsumer { client -> setup(client) }) }
        context.waitTick()
        world.connection.waitForClientboundPackets()
        context.input.lookAt(spec.lookAt)
        world.connection.waitForChunksRender()
        context.waitTicks(if (spec.dark) 20 else 10)
        try {
            applyMask(context, ALL_UNLOCKED)
            refresh(context, world, spec)
            val baseline = readScreenshot(takeScreenshot(context, "bc-${spec.name}-baseline"))
            val accepted = mutableListOf<IntArray>()
            for (y in 0 until baseline.height) {
                for (x in 0 until baseline.width) {
                    val c = Rgb.fromArgb(baseline.getRGB(x, y))
                    val colored = c.channelSpread >= spec.chromaThreshold && (!spec.warmOnly || c.red > c.blue + spec.chromaThreshold)
                    if (colored) accepted += intArrayOf(x, y)
                }
            }
            val kept = spec.keep(accepted)
            val groups = cluster(kept, spec.parts.size)
            println("EntityBlockColor: ${spec.name} baseline colored pixels=${kept.size} groups=${groups.map { it.size }}")
            if (groups.size != spec.parts.size || groups.any { it.size < spec.minPixels }) {
                failures +=
                    "${spec.name}: NOT VISIBLE expected ${spec.parts.size} parts of >=${spec.minPixels}px, got ${groups.map {
                        it.size
                    }} (total ${kept.size})"
                return failures
            }
            val results = linkedMapOf<Int, List<Double>>()
            val evidence = mutableListOf<String>()
            for (mask in spec.masks) {
                applyMask(context, mask)
                refresh(context, world, spec)
                context.waitTicks(2)
                val frame = readScreenshot(takeScreenshot(context, "bc-${spec.name}-${label(mask)}"))
                val fractions = groups.map { pixels -> pixels.count { (x, y) -> retained(baseline, frame, x, y) }.toDouble() / pixels.size }
                results[mask] = fractions
                groups.forEachIndexed { i, pixels ->
                    val (sx, sy) = pixels[pixels.size / 2].let { it[0] to it[1] }
                    evidence +=
                        "${spec.name}/${spec.parts[i].label} ${label(mask)} kept=${(fractions[i] * pixels.size).toInt()}/${pixels.size} " +
                        "(${"%.2f".format(
                            fractions[i],
                        )}) sample($sx,$sy)=${Rgb.fromArgb(baseline.getRGB(sx, sy))}->${Rgb.fromArgb(frame.getRGB(sx, sy))}"
                }
            }
            evidence.forEach { println("EntityBlockColor: $it") }
            if (spec.parts.size == 1 && spec.hsvReference == null && spec.parts[0].dye == null) {
                soloReference[spec.name] = results.mapValues { it.value[0] }
            }
            if (spec.hsvReference == null && spec.parts.size == 1 && spec.parts[0].dye == null) return failures
            val reference = spec.hsvReference?.let { soloReference[it] ?: error("missing HSV reference $it") }
            val mine = mutableListOf<String>()
            for ((mask, fractions) in results) {
                spec.parts.forEachIndexed { i, part ->
                    val fraction = fractions[i]
                    val problem = if (part.dye == null) {
                        val expected = reference?.get(mask)
                        if (expected != null && kotlin.math.abs(fraction - expected) > HSV_TOLERANCE) {
                            "HSV part drifted from its solo behavior ($expected) under ${label(mask)}"
                        } else {
                            null
                        }
                    } else if (mask and bit(part.dye) != 0) {
                        if (fraction < KEEP_RATIO) "lost its color although ${part.dye} is unlocked (${label(mask)})" else null
                    } else {
                        if (fraction > GRAY_RATIO) "kept its color although ${part.dye} is locked (${label(mask)})" else null
                    }
                    if (problem != null) mine += "${spec.name}/${part.label}: $problem keptFraction=${"%.2f".format(fraction)}"
                }
            }
            val verdict = if (mine.isEmpty()) "ID-REFLECTED" else "NOT REFLECTED"
            println("EntityBlockColor: ${spec.name} VERDICT $verdict")
            if (spec.observeOnly) {
                observations += "${spec.name}: $verdict" + mine.joinToString(prefix = " [", postfix = "]", separator = "; ")
            } else {
                failures += mine
            }
        } finally {
            if (spec.frozen) world.server.runOnServer(FailableConsumer { it.tickRateManager().setFrozen(false) })
        }
        return failures
    }

    /**
     * A shader reload rebuilds the chunk sections, and a section rebuild that starts after a transient block was
     * queued drops that block, so it is queued again once the rebuild is done.
     */
    private fun refresh(context: ClientGameTestContext, world: TestSingleplayerContext, spec: Spec) {
        val setup = spec.clientSetup ?: return
        if (!spec.repeatClientSetup) return
        world.connection.waitForChunksRender()
        context.runOnClient(FailableConsumer { client -> setup(client) })
        context.waitTicks(2)
    }

    /** Splits pixels into [count] groups by gaps in their columns, ordered left to right. */
    private fun cluster(pixels: List<IntArray>, count: Int): List<List<IntArray>> {
        if (pixels.isEmpty()) return emptyList()
        if (count == 1) return listOf(pixels)
        val sorted = pixels.sortedBy { it[0] }
        val groups = mutableListOf(mutableListOf(sorted.first()))
        for (p in sorted.drop(1)) {
            if (p[0] - groups.last().last()[0] > CLUSTER_GAP) groups += mutableListOf(p) else groups.last() += p
        }
        return groups.filter { it.size >= CLUSTER_NOISE }
    }

    private fun retained(baseline: BufferedImage, frame: BufferedImage, x: Int, y: Int): Boolean {
        val before = Rgb.fromArgb(baseline.getRGB(x, y))
        val after = Rgb.fromArgb(frame.getRGB(x, y))
        return after.channelSpread >= before.channelSpread * 0.5
    }

    private fun label(mask: Int): String = when {
        mask == 0 -> "locked"
        mask == ALL_UNLOCKED -> "all"
        Integer.bitCount(mask) == 1 -> "id-${DyeColor.entries[Integer.numberOfTrailingZeros(mask)].getName()}"
        else -> "notid-${DyeColor.entries[Integer.numberOfTrailingZeros(ALL_UNLOCKED xor mask)].getName()}"
    }

    /** The table Iris draws placed blocks with must hold the id of the generated block.properties for every state. */
    private fun verifyIdTable(context: ClientGameTestContext, when_: String): List<String> {
        val entries = blockPropertyEntries()
        val stateSplit = blockStatePropertyEntries().keys
        val endSurfaces = endSurfacePropertyEntries()
        val report = context.computeOnClient(
            FailableFunction<Minecraft, String, RuntimeException> {
                val table = irisIdTable() ?: return@FailableFunction "NO TABLE"
                val ids = IrisMovingBlockCompat.adapt(table)
                var states = 0
                var colored = 0
                val mismatches = mutableListOf<String>()
                for (block in BuiltInRegistries.BLOCK) {
                    val key = BuiltInRegistries.BLOCK.getKey(block)
                    val expected = when {
                        key == Identifier.parse("colorprogress:altar") -> ALTAR_ID
                        entries.containsKey(key) -> colorId(entries.getValue(key))
                        else -> IrisMovingBlockCompat.NO_ID
                    }
                    for (state in block.stateDefinition.possibleStates) {
                        states++
                        val endSurface = endSurfaces[key]
                        val expectedForState = when {
                            endSurface != null -> endSurfaceId(key, endSurface)
                            key in stateSplit -> colorId(CuratedStateColors[key, state]!!)
                            else -> expected
                        }
                        // The end portal and gateway ids are not moving block ids: compare the raw table value.
                        val actual = if (endSurface != null) ids.rawId(state) else IrisMovingBlockCompat.normalize(ids.rawId(state))
                        if (actual != IrisMovingBlockCompat.NO_ID) colored++
                        if (actual != expectedForState && mismatches.size < 10) {
                            mismatches += "$state expected=$expectedForState actual=$actual"
                        }
                    }
                }
                "states=$states withId=$colored mismatches=${mismatches.size} $mismatches"
            },
        )
        println("EntityBlockColor: Iris block id table vs block.properties $when_: $report")
        return if (report.contains(
                "mismatches=0 ",
            )
        ) {
            emptyList()
        } else {
            listOf("Iris block id table differs from block.properties $when_: $report")
        }
    }

    private fun cleanup(context: ClientGameTestContext, world: TestSingleplayerContext) {
        world.server.runOnServer(
            FailableConsumer { server ->
                if (server.tickRateManager().isFrozen) server.tickRateManager().setFrozen(false)
                val level = server.overworld()
                level.allEntities.filter { it !is net.minecraft.world.entity.player.Player }.forEach { it.discard() }
                for (x in -8..8) {
                    for (z in -8..7) {
                        for (y in 65..72) {
                            val pos = BlockPos(x, y, z)
                            val keepWall = z == 4 && x in -8..8 && y <= 71
                            if (!keepWall && !level.getBlockState(pos).isAir) level.setBlockAndUpdate(pos, AIR)
                        }
                    }
                }
            },
        )
        context.waitFor(Predicate<Minecraft> { it.level?.tickRateManager()?.runsNormally() == true })
        context.runOnClient(
            FailableConsumer { client ->
                val level = client.level ?: return@FailableConsumer
                for (x in -4..4) {
                    for (z in -2..3) {
                        val pos = BlockPos(x, 65, z)
                        if (!level.getBlockState(pos).isAir) level.setBlock(pos, AIR, 2)
                    }
                }
                clearTransientBlocks(client)
                restoreIds()
            },
        )
        context.waitTicks(2)
    }

    private fun clearTransientBlocks(client: Minecraft) {
        try {
            val field = net.minecraft.client.renderer.LevelRenderer::class.java.getDeclaredField("transientBlocks")
            field.isAccessible = true
            (field.get(client.levelRenderer) as it.unimi.dsi.fastutil.longs.Long2ObjectMap<*>).clear()
        } catch (e: ReflectiveOperationException) {
            println("EntityBlockColor: transient blocks not cleared: $e")
        }
    }

    private fun setOverrides(
        context: ClientGameTestContext,
        world: TestSingleplayerContext,
        assignments: Map<Identifier, DyeColor>,
        installed: Map<Identifier, DyeColor>,
    ) {
        val current = ColorOverrides.entries()
        val wanted = installed + assignments
        val removed = current.keys.filter { it !in wanted }
        val changed = wanted.filter { (id, dye) -> current[id] != dye }
        if (removed.isEmpty() && changed.isEmpty()) return
        val before = context.computeOnClient(FailableFunction { IrisReloader.reloadCount })
        world.server.runOnServer(
            FailableConsumer { server ->
                removed.forEach { ColorOverrides.remove(it) }
                changed.forEach { (id, dye) -> ColorOverrides.set(id, dye) }
                ColorAssignmentSync.broadcast(server)
            },
        )
        context.waitTick()
        try {
            context.waitFor(Predicate<Minecraft> { IrisReloader.reloadCount > before && IrisReloader.isIdle }, SHADER_STATE_TIMEOUT_TICKS)
        } catch (cause: AssertionError) {
            throw AssertionError("Override reload did not happen for $changed (removed=$removed)", cause)
        }
        context.waitTicks(3)
    }

    private fun cmd(server: MinecraftServer, command: String) {
        server.commands.performPrefixedCommand(server.createCommandSourceStack(), command)
    }

    private companion object {
        const val ALL_UNLOCKED = 65535
        const val COLORED = 24
        const val MIN_PIXELS = 150
        const val KEEP_RATIO = 0.9
        const val GRAY_RATIO = 0.1
        const val HSV_TOLERANCE = 0.15
        const val CLUSTER_GAP = 6
        const val CLUSTER_NOISE = 20
        val AIR: BlockState = Blocks.AIR.defaultBlockState()

        fun bit(dye: DyeColor) = 1 shl dye.ordinal

        /** The block state id table Iris draws placed blocks with ({@code null} before a pack is loaded). */
        @Suppress("UNCHECKED_CAST")
        fun irisIdTable(): it.unimi.dsi.fastutil.objects.Object2IntMap<BlockState>? {
            val settings = Class.forName("net.irisshaders.iris.shaderpack.materialmap.WorldRenderingSettings")
            val instance = settings.getField("INSTANCE").get(null)
            return settings.getMethod("getBlockStateIds").invoke(instance) as it.unimi.dsi.fastutil.objects.Object2IntMap<BlockState>?
        }

        /** The ids this test took out of the table, to hand back. */
        val removedIds = mutableMapOf<BlockState, Int>()

        /**
         * Takes every state of [block] out of the real table, so that block has no id in what Iris itself holds
         * while its textures are untouched (no vanilla translucent block is without an id and has a color). The
         * product's classification and its properties are not changed; a shader reload brings the table back.
         */
        fun removeIds(block: Block) {
            val table = checkNotNull(irisIdTable()) { "Iris has no block id table" }
            for (state in block.stateDefinition.possibleStates) {
                if (table.containsKey(state)) removedIds.putIfAbsent(state, table.getInt(state))
                table.removeInt(state)
            }
            val remaining = IrisMovingBlockCompat.normalize(IrisMovingBlockCompat.adapt(table).rawId(block.defaultBlockState()))
            check(remaining == IrisMovingBlockCompat.NO_ID) { "$block still has the id $remaining" }
        }

        fun restoreIds() {
            val table = irisIdTable() ?: return
            removedIds.forEach { (state, raw) -> table.put(state, raw) }
            removedIds.clear()
        }

        fun orangeGlass() = Blocks.STAINED_GLASS.orange().defaultBlockState()

        fun id(path: String): Identifier = Identifier.parse("minecraft:$path")

        /** Block x of part [index] of [count] in a row, first on the left of the screen (+x is the left). */
        fun slotX(index: Int, count: Int): Int = (count - 1) - index * 2

        /**
         * A falling block frozen in the air. The summon command ignores the block state of a falling block, so
         * the entity is made the way the game makes it, then kept from landing (and so from becoming a block).
         */
        fun falling(level: ServerLevel, state: BlockState, x: Int = 0) {
            val entity = FallingBlockEntity.fall(level, BlockPos(x, 65, 0), state)
            entity.setNoGravity(true)
            entity.time = 1
            entity.dropItem = false
        }

        fun place(level: ServerLevel, block: Block, x: Int = 0) {
            level.setBlockAndUpdate(BlockPos(x, 65, 0), block.defaultBlockState())
        }

        fun <T : net.minecraft.world.entity.Entity> spawn(
            level: ServerLevel,
            type: net.minecraft.world.entity.EntityType<T>,
            x: Double,
            y: Double = 65.0,
            z: Double = 0.5,
        ): T {
            val entity = checkNotNull(type.create(level, EntitySpawnReason.COMMAND))
            entity.setPos(x, y, z)
            entity.setNoGravity(true)
            return entity
        }

        fun sand() = Blocks.SAND.defaultBlockState()

        fun piston() = Blocks.PISTON.defaultBlockState()

        fun glass() = Blocks.STAINED_GLASS.red().defaultBlockState()

        fun movingPiston(client: Minecraft) {
            // Vanilla pistons build their moving block entity on the client from the block event, so the test does too.
            // This exercises the render path of a moving piston block, not the piston's server logic.
            val level = client.level!!
            val pos = BlockPos(1, 65, 0)
            val facing = Direction.EAST
            val actual = Blocks.MOVING_PISTON.defaultBlockState().setValue(MovingPistonBlock.FACING, facing)
            level.setBlock(pos, actual, 2)
            level.setBlockEntity(MovingPistonBlock.newMovingBlockEntity(pos, actual, sand(), facing, true, false))
        }

        fun transientBlock(client: Minecraft, state: BlockState) {
            // Queued like the packet handler does; the level extractor registers it and the level renderer submits it.
            client.levelExtractor.queueTransientBlock(TransientBlock(BlockPos(0, 65, 0), state, 600.0, Util.getNanos()))
        }

        fun headBand(pixels: List<IntArray>): List<IntArray> {
            if (pixels.isEmpty()) return pixels
            val top = pixels.minOf { it[1] }
            val bottom = pixels.maxOf { it[1] }
            val limit = top + (bottom - top) * 45 / 100
            return pixels.filter { it[1] <= limit }
        }

        val BLUE = DyeColor.BLUE
        val PURPLE = DyeColor.PURPLE
        val SAND_DYE: DyeColor get() = ColorLookup.colorOf(Blocks.SAND.defaultBlockState())

        val MOVING_SAND_SPECS: () -> List<Spec> = {
            val yellow = SAND_DYE
            listOf(
                Spec("terrain_sand_control", listOf(Part("sand", yellow))) { _, level -> place(level, Blocks.SAND) },
                Spec("falling_block", listOf(Part("sand", yellow))) { _, level -> falling(level, sand()) },
                Spec(
                    "moving_piston_block",
                    listOf(Part("sand", yellow)),
                    frozen = true,
                    clientSetup = ::movingPiston,
                ) { _, _ -> },
                Spec(
                    "level_transient_block",
                    listOf(Part("sand", yellow)),
                    clientSetup = { transientBlock(it, sand()) },
                    repeatClientSetup = true,
                ) { _, _ -> },
                Spec("enderman_carried", listOf(Part("sand", yellow)), lookAt = BlockPos(0, 66, 0)) { _, level ->
                    val e = spawn(level, EntityTypes.ENDERMAN, 0.5)
                    e.setYRot(180f)
                    e.setYHeadRot(180f)
                    e.setNoAi(true)
                    e.setSilent(true)
                    e.setCarriedBlock(sand())
                    level.addFreshEntity(e)
                },
                Spec("minecart_display_block", listOf(Part("sand", yellow))) { _, level ->
                    val e = spawn(level, EntityTypes.MINECART, 0.5, 65.1)
                    e.setCustomDisplayBlockState(Optional.of(sand()))
                    level.addFreshEntity(e)
                },
                Spec("tnt_minecart_display_block", listOf(Part("sand", yellow))) { _, level ->
                    val e = spawn(level, EntityTypes.TNT_MINECART, 0.5, 65.1)
                    e.setCustomDisplayBlockState(Optional.of(sand()))
                    level.addFreshEntity(e)
                },
                Spec("primed_tnt_block_state", listOf(Part("sand", yellow)), frozen = true) { _, level ->
                    // Frozen ticks keep the fuse constant so the white flash overlay stays off.
                    val e = spawn(level, EntityTypes.TNT, 0.5)
                    e.setFuse(32767)
                    e.setBlockState(sand())
                    level.addFreshEntity(e)
                },
                Spec("block_display", listOf(Part("sand", yellow))) { _, level ->
                    val e = checkNotNull(EntityTypes.BLOCK_DISPLAY.create(level, EntitySpawnReason.COMMAND))
                    e.setPos(0.0, 65.0, 0.0)
                    e.setBlockState(sand())
                    level.addFreshEntity(e)
                },
                Spec(
                    "enderman_carried_dark",
                    listOf(Part("sand", yellow)),
                    lookAt = BlockPos(0, 66, 0),
                    dark = true,
                    chromaThreshold = 4,
                ) { _, level ->
                    // A sealed room with one faint light: the lightmap is dim but not black.
                    val stone = Blocks.STONE.defaultBlockState()
                    for (x in -7..7) {
                        for (z in -8..7) {
                            for (y in 65..72) {
                                val boundary = x == -7 || x == 7 || z == -8 || z == 7 || y == 72
                                if (boundary && !(z == 4 && x in -8..8 && y <= 71)) level.setBlockAndUpdate(BlockPos(x, y, z), stone)
                            }
                        }
                    }
                    level.setBlockAndUpdate(
                        BlockPos(0, 69, -1),
                        Blocks.LIGHT.defaultBlockState().setValue(net.minecraft.world.level.block.LightBlock.LEVEL, 5),
                    )
                    val e = spawn(level, EntityTypes.ENDERMAN, 0.5)
                    e.setYRot(180f)
                    e.setYHeadRot(180f)
                    e.setNoAi(true)
                    e.setSilent(true)
                    e.setCarriedBlock(sand())
                    level.addFreshEntity(e)
                },
                Spec(
                    "piston_solo_hsv",
                    listOf(Part("piston", null)),
                    maskDyes = listOf(yellow, DyeColor.RED),
                ) { _, level -> falling(level, piston()) },
                Spec(
                    "multi_falling_classified_and_unclassified",
                    listOf(Part("sand", yellow), Part("piston", null), Part("red_concrete_powder", DyeColor.RED)),
                    hsvReference = "piston_solo_hsv",
                ) { _, level ->
                    falling(level, sand(), slotX(0, 3))
                    falling(level, piston(), slotX(1, 3))
                    falling(level, Blocks.CONCRETE_POWDER.red().defaultBlockState(), slotX(2, 3))
                },
            )
        }

        val OVERRIDES_BLUE_PURPLE: Map<Identifier, DyeColor> = mapOf(
            id("tnt") to BLUE,
            id("carved_pumpkin") to BLUE,
            id("red_stained_glass") to BLUE,
            id("oak_trapdoor") to BLUE,
            id("chest") to PURPLE,
            id("red_bed") to PURPLE,
            id("red_shulker_box") to PURPLE,
            id("red_banner") to PURPLE,
            id("oak_sign") to PURPLE,
        )

        fun tntMinecart(dye: DyeColor, name: String) = Spec(name, listOf(Part("tnt", dye))) { _, level ->
            level.addFreshEntity(spawn(level, EntityTypes.TNT_MINECART, 0.5, 65.1))
        }

        fun primedTnt(dye: DyeColor, name: String) = Spec(name, listOf(Part("tnt", dye)), frozen = true) { _, level ->
            val e = spawn(level, EntityTypes.TNT, 0.5)
            e.setFuse(32767)
            level.addFreshEntity(e)
        }

        fun snowGolem(dye: DyeColor, name: String) = Spec(
            name,
            listOf(Part("carved_pumpkin", dye)),
            lookAt = BlockPos(0, 66, 0),
            keep = ::headBand,
        ) { _, level ->
            val e = spawn(level, EntityTypes.SNOW_GOLEM, 0.5)
            e.setYRot(180f)
            e.setYHeadRot(180f)
            e.setNoAi(true)
            e.setSilent(true)
            level.addFreshEntity(e)
        }

        val PHASES: List<Phase> by lazy {
            val classified = ColorLookup.colorOf(Blocks.TNT.defaultBlockState())
            val pumpkin = ColorLookup.colorOf(Blocks.CARVED_PUMPKIN.defaultBlockState())
            check(ColorLookup.resolveSource(id("piston")).kind == ColorSource.Kind.DEFAULT) { "piston is expected to have no id color" }
            listOf(
                Phase("classified", emptyMap(), MOVING_SAND_SPECS()),
                Phase(
                    "overridden",
                    OVERRIDES_BLUE_PURPLE,
                    listOf(
                        tntMinecart(BLUE, "tnt_minecart_overridden"),
                        primedTnt(BLUE, "primed_tnt_overridden"),
                        snowGolem(BLUE, "snow_golem_head_overridden"),
                        Spec(
                            "falling_translucent_glass",
                            listOf(Part("red_stained_glass", BLUE)),
                            chromaThreshold = 14,
                            minPixels = 100,
                        ) { _, level -> falling(level, glass()) },
                        Spec("falling_cutout_trapdoor", listOf(Part("oak_trapdoor", BLUE))) { _, level ->
                            falling(level, Blocks.OAK_TRAPDOOR.defaultBlockState())
                        },
                        Spec(
                            "piston_solo_hsv_blue_purple",
                            listOf(Part("piston", null)),
                            chromaThreshold = 14,
                            maskDyes = listOf(BLUE, PURPLE),
                        ) { _, level -> falling(level, piston()) },
                        Spec(
                            "multi_translucent_unclassified_and_chest",
                            listOf(Part("red_stained_glass", BLUE), Part("piston", null), Part("chest", PURPLE)),
                            chromaThreshold = 14,
                            minPixels = 100,
                            hsvReference = "piston_solo_hsv_blue_purple",
                        ) { _, level ->
                            falling(level, glass(), slotX(0, 3))
                            falling(level, piston(), slotX(1, 3))
                            place(level, Blocks.CHEST, slotX(2, 3))
                        },
                        Spec(
                            "translucent_without_id_solo_hsv",
                            listOf(Part("orange_stained_glass_without_id", null)),
                            chromaThreshold = 14,
                            minPixels = 100,
                            maskDyes = listOf(DyeColor.ORANGE, BLUE, PURPLE),
                            clientSetup = { removeIds(Blocks.STAINED_GLASS.orange()) },
                            repeatClientSetup = true,
                        ) { _, level -> falling(level, orangeGlass()) },
                        Spec(
                            "multi_translucent_with_and_without_id_and_chest",
                            listOf(Part("orange_stained_glass_without_id", null), Part("red_stained_glass", BLUE), Part("chest", PURPLE)),
                            chromaThreshold = 14,
                            minPixels = 100,
                            hsvReference = "translucent_without_id_solo_hsv",
                            clientSetup = { removeIds(Blocks.STAINED_GLASS.orange()) },
                            repeatClientSetup = true,
                        ) { _, level ->
                            falling(level, orangeGlass(), slotX(0, 3))
                            falling(level, glass(), slotX(1, 3))
                            place(level, Blocks.CHEST, slotX(2, 3))
                        },
                        Spec(
                            "chest_block_entity",
                            listOf(Part("chest", PURPLE)),
                        ) { _, level -> place(level, Blocks.CHEST) },
                        Spec("bed_block_entity", listOf(Part("red_bed", PURPLE))) { _, level ->
                            val foot = Blocks.BED.red().defaultBlockState().setValue(BedBlock.FACING, Direction.SOUTH)
                            level.setBlockAndUpdate(BlockPos(0, 65, 0), foot.setValue(BedBlock.PART, BedPart.FOOT))
                            level.setBlockAndUpdate(BlockPos(0, 65, 1), foot.setValue(BedBlock.PART, BedPart.HEAD))
                        },
                        Spec("shulker_box_block_entity", listOf(Part("red_shulker_box", PURPLE))) { _, level ->
                            place(level, Blocks.DYED_SHULKER_BOX.red())
                        },
                        Spec("banner_block_entity", listOf(Part("red_banner", PURPLE))) { _, level ->
                            place(level, Blocks.BANNER.red())
                        },
                        Spec("sign_block_entity", listOf(Part("oak_sign", PURPLE))) { _, level ->
                            place(level, Blocks.OAK_SIGN)
                        },
                        Spec("chest_minecart_special_model", listOf(Part("chest", PURPLE))) { _, level ->
                            level.addFreshEntity(spawn(level, EntityTypes.CHEST_MINECART, 0.5, 65.1))
                        },
                    ),
                ),
                Phase(
                    "override removed",
                    emptyMap(),
                    listOf(
                        tntMinecart(classified, "tnt_minecart_default"),
                        primedTnt(classified, "primed_tnt_default"),
                        snowGolem(pumpkin, "snow_golem_head_default"),
                    ),
                ),
            )
        }
    }
}
