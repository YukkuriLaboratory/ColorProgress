package net.yukulab.colorprogress

import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.screens.TitleScreen
import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.resources.Identifier
import net.minecraft.server.MinecraftServer
import net.minecraft.server.level.ServerLevel
import net.minecraft.world.effect.MobEffectInstance
import net.minecraft.world.effect.MobEffects
import net.minecraft.world.entity.Mob
import net.minecraft.world.entity.boss.enderdragon.EndCrystal
import net.minecraft.world.entity.decoration.ArmorStand
import net.minecraft.world.entity.decoration.GlowItemFrame
import net.minecraft.world.entity.decoration.ItemFrame
import net.minecraft.world.entity.decoration.LeashFenceKnotEntity
import net.minecraft.world.item.DyeColor
import net.minecraft.world.item.ItemStack
import net.minecraft.world.level.GameType
import net.minecraft.world.level.block.Blocks
import net.yukulab.colorprogress.color.ColorLookup
import net.yukulab.colorprogress.color.ColorOverrides
import net.yukulab.colorprogress.network.ColorAssignmentSync
import net.yukulab.colorprogress.support.ClientShaderTestSupport.Rgb
import net.yukulab.colorprogress.support.ClientShaderTestSupport.SHADER_STATE_TIMEOUT_TICKS
import net.yukulab.colorprogress.support.ClientShaderTestSupport.applyMask
import net.yukulab.colorprogress.support.ClientShaderTestSupport.readScreenshot
import net.yukulab.colorprogress.support.ClientShaderTestSupport.setShaderState
import net.yukulab.colorprogress.support.ClientShaderTestSupport.setTicksFrozen
import net.yukulab.colorprogress.support.ClientShaderTestSupport.takeScreenshot
import net.yukulab.colorprogress.support.ClientShaderTestSupport.waitForSceneCompiledAndVisible
import org.apache.commons.lang3.function.FailableConsumer
import org.apache.commons.lang3.function.FailableFunction
import java.awt.image.BufferedImage
import java.util.function.Predicate

/**
 * Report: entities and placed heads ignored color assignments (overrides) on their item because the shader
 * judged them by HSV. Each target follows the color of its item: with only that color unlocked it keeps its
 * colors and with every other color unlocked it is gray, before and after the assignment changes. Parts that
 * keep their own color (equipment, framed items, neighbours) must not follow it.
 *
 * Every target is first captured alone with everything unlocked: the pixels it introduces become its pixel
 * set, per part (stage). The combined scene then runs through the masks and is compared with those sets, so
 * a leak between neighbours shows as a part that is colored for the wrong mask.
 *
 * Targets without chromatic pixels (the end crystal beam, the skeleton and dragon heads) cannot show a color
 * transition, so their ids are covered by EntityColorBindingTest instead.
 */
class EntityColorBindingClientGameTest : FabricClientGameTest {
    private class Env(val level: ServerLevel, val server: MinecraftServer, val cx: Int)

    private enum class Role { HELPER, FOLLOWS, INDEPENDENT }

    private class Stage(
        val name: String,
        val role: Role,
        val minPixels: Int = MIN_PART_PIXELS,
        val client: (Minecraft) -> Unit = {},
        val settleTicks: Int = 0,
        val accept: (Int) -> Boolean = { true },
        val spawn: (Env) -> Unit,
    )

    private class Target(val key: String, val item: String, val dyeA: DyeColor, val dyeB: DyeColor, val stages: List<Stage>) {
        val itemId: Identifier = Identifier.parse(item)
    }

    private class View(val name: String, val cx: Int, val targets: List<Target>, val cleanup: (Env) -> Unit = {})

    private class Part(val target: Target, val stage: Stage, val xs: IntArray, val ys: IntArray, val baseline: IntArray) {
        val label = "${target.key}/${stage.name}"
    }

    override fun runTest(context: ClientGameTestContext) {
        val selected = System.getenv("COLORPROGRESS_ENTITY_VIEWS")?.split(',')?.map(String::trim)?.filter(String::isNotEmpty)
        val views = VIEWS.filter { selected == null || it.name in selected }
        val failures = mutableListOf<String>()
        context.worldBuilder().create().use { world ->
            context.runOnClient(
                FailableConsumer { client ->
                    client.options.fov().set(55)
                    client.options.bobView().set(false)
                    client.options.renderDistance().set(4)
                    client.options.entityShadows().set(false)
                    if (!client.gui.hud.isHidden) client.gui.hud.toggle()
                },
            )
            world.server.runOnServer(
                FailableConsumer { server ->
                    val source = server.createCommandSourceStack()
                    server.commands.performPrefixedCommand(source, "time set noon")
                    server.commands.performPrefixedCommand(source, "gamerule minecraft:advance_time false")
                    server.commands.performPrefixedCommand(source, "weather clear")
                    server.commands.performPrefixedCommand(source, "forceload add -16 -16 ${VIEWS.maxOf { it.cx } + 16} 16")
                    val level = server.overworld()
                    for (view in VIEWS) buildBooth(level, view.cx)
                    val player = world.connection.serverPlayer
                    player.setGameMode(GameType.CREATIVE)
                    player.abilities.flying = true
                    player.onUpdateAbilities()
                    player.addEffect(MobEffectInstance(MobEffects.NIGHT_VISION, -1, 0, false, false))
                },
            )
            context.waitTick()
            world.connection.waitForClientboundPackets()
            setShaderState(context, ALL_UNLOCKED)
            try {
                for (view in views) failures += runView(context, world, view)
            } finally {
                applyMask(context, 0)
                context.runOnClient(
                    FailableConsumer { client ->
                        if (client.gui.hud.isHidden) client.gui.hud.toggle()
                        client.options.fov().set(70)
                        client.options.entityShadows().set(true)
                    },
                )
            }
        }
        check(failures.isEmpty()) { "Entity color binding failures (${failures.size}):\n${failures.joinToString("\n")}" }
        context.waitForScreen(TitleScreen::class.java)
    }

    private fun runView(context: ClientGameTestContext, world: TestSingleplayerContext, view: View): List<String> {
        val env = { server: MinecraftServer -> Env(server.overworld(), server, view.cx) }
        val anchor = BlockPos(view.cx, 65, 2)
        world.server.runOnServer(
            FailableConsumer { server ->
                world.connection.serverPlayer.teleportTo(server.overworld(), view.cx + 0.5, 65.0, -2.0, emptySet(), 0f, 0f, false)
            },
        )
        context.waitTick()
        world.connection.waitForClientboundPackets()
        context.input.lookAt(BlockPos(view.cx, 66, 4))
        context.waitTicks(5)
        world.connection.waitForChunksRender()
        applyMask(context, ALL_UNLOCKED)
        waitForSceneCompiledAndVisible(context, anchor)
        val failures = mutableListOf<String>()
        val setFrozen: (
            Boolean,
        ) -> Unit = { frozen -> world.server.runOnServer(FailableConsumer { it.tickRateManager().setFrozen(frozen) }) }
        setTicksFrozen(context, true, setFrozen)
        try {
            val shot = { name: String -> capture(context, world, anchor, "${view.name}-$name") }
            val run = { block: (Env) -> Unit ->
                world.server.runOnServer(FailableConsumer { server -> block(env(server)) })
                context.waitTick()
                world.connection.waitForClientboundPackets()
                context.waitTicks(3)
            }
            val spawn = { stage: Stage ->
                run(stage.spawn)
                context.runOnClient(FailableConsumer { stage.client(it) })
                context.waitTicks(2 + stage.settleTicks)
            }
            val clear = {
                run { e ->
                    // Killed mobs would linger for their death animation, which never advances while ticks are frozen.
                    e.level.allEntities.filter { it !is net.minecraft.world.entity.player.Player }.forEach { it.discard() }
                    view.cleanup(e)
                }
            }
            clear()
            val empty = shot("empty")
            val collected = mutableListOf<Part>()
            for (target in view.targets) {
                var previous = empty
                for (stage in target.stages) {
                    spawn(stage)
                    val current = shot("${target.key}-${stage.name}")
                    if (stage.role != Role.HELPER) {
                        val part = pixelSet(target, stage, previous, current)
                        println("ColorProgress entity color evidence: ${part.label} pixels=${part.xs.size} sample=${sample(part, current)}")
                        if (part.xs.size <
                            stage.minPixels
                        ) {
                            failures += "${part.label}: too few colored pixels ${part.xs.size} < ${stage.minPixels}"
                        }
                        collected += part
                    }
                    previous = current
                }
                clear()
            }
            for (target in view.targets) for (stage in target.stages) spawn(stage)
            val parts = separate(collected)
            for (part in parts) {
                println("ColorProgress entity color evidence: ${part.label} owned pixels=${part.xs.size}")
                if (part.xs.size <
                    part.stage.minPixels
                ) {
                    failures += "${part.label}: too few owned pixels ${part.xs.size} < ${part.stage.minPixels}"
                }
            }

            // Defaults: every bound item resolves to its own curated color (no assignment is in place yet).
            val defaults = view.targets.associateWith { ColorLookup.resolveSource(it.itemId).color }
            // The assignments must differ from the default, or nothing would change and no reload would follow.
            val dyeA = view.targets.associateWith { t -> listOf(t.dyeA, t.dyeB, DyeColor.PURPLE).first { it != defaults.getValue(t) } }
            val dyeB = view.targets.associateWith { t ->
                listOf(t.dyeB, t.dyeA, DyeColor.PURPLE, DyeColor.PINK).first { it != defaults.getValue(t) && it != dyeA.getValue(t) }
            }
            for (target in view.targets) {
                val own = defaults.getValue(target)
                for (mask in listOf(bit(own), ALL_UNLOCKED and bit(own).inv())) {
                    failures += evaluate(context, view, "default", mask, parts, defaults, shot)
                }
            }

            // Assignment A.
            val assignmentA = dyeA
            setOverrides(context, world, assignmentA.mapKeys { it.key.itemId }, setFrozen)
            for (target in view.targets) {
                for (mask in listOf(bit(dyeA.getValue(target)), ALL_UNLOCKED and bit(dyeA.getValue(target)).inv())) {
                    failures += evaluate(context, view, "A", mask, parts, assignmentA, shot)
                }
            }

            // Assignment B replaces A: the old color must no longer restore the target.
            val assignmentB = dyeB
            setOverrides(context, world, assignmentB.mapKeys { it.key.itemId }, setFrozen)
            for (target in view.targets) {
                for (mask in listOf(bit(dyeB.getValue(target)), bit(dyeA.getValue(target)))) {
                    failures += evaluate(context, view, "B", mask, parts, assignmentB, shot)
                }
            }

            // Removing the assignments hands the targets back to their own default color.
            setOverrides(context, world, emptyMap(), setFrozen, view.targets.map { it.itemId })
            for (target in view.targets) {
                val own = defaults.getValue(target)
                for (mask in listOf(bit(own), ALL_UNLOCKED and bit(own).inv())) {
                    failures += evaluate(context, view, "removed", mask, parts, defaults, shot)
                }
            }
        } finally {
            setOverrides(context, world, emptyMap(), setFrozen, view.targets.map { it.itemId })
            setTicksFrozen(context, false, setFrozen)
            world.server.runOnServer(
                FailableConsumer { server ->
                    server.overworld().allEntities.filter { it !is net.minecraft.world.entity.player.Player }.forEach { it.discard() }
                    view.cleanup(env(server))
                },
            )
        }
        return failures
    }

    private fun evaluate(
        context: ClientGameTestContext,
        view: View,
        phase: String,
        mask: Int,
        parts: List<Part>,
        dyes: Map<Target, DyeColor>,
        shot: (String) -> BufferedImage,
    ): List<String> {
        applyMask(context, mask)
        val frame = shot("$phase-mask-${mask.toString(16)}")
        val problems = mutableListOf<String>()
        for (part in parts) {
            val dye = dyes.getValue(part.target)
            val kept = part.xs.indices.count { retained(part.baseline[it], frame.getRGB(part.xs[it], part.ys[it])) }
            val total = part.xs.size
            val unlocked = mask and bit(dye) != 0
            val singleBit = Integer.bitCount(mask) == 1
            val allButOne = Integer.bitCount(mask) == 15
            val expectation = when (part.stage.role) {
                Role.FOLLOWS -> if (unlocked) "colored" else "gray"

                Role.INDEPENDENT -> if (singleBit) {
                    "gray"
                } else if (allButOne && !unlocked) {
                    "colored-own"
                } else {
                    null
                }

                Role.HELPER -> null
            }
            println(
                "ColorProgress entity color evidence: $phase ${view.name} ${part.label} dye=${dye.getName()} " +
                    "mask=0x${mask.toString(16)} kept=$kept/$total expect=$expectation sample=${sample(part, frame)}",
            )
            when (expectation) {
                "colored" ->
                    if (kept <
                        total * KEEP_RATIO
                    ) {
                        problems +=
                            "$phase ${part.label} lost color (dye ${dye.getName()}, mask 0x${mask.toString(16)}): $kept/$total"
                    }

                "gray" -> if (kept >
                    total * GRAY_RATIO
                ) {
                    problems +=
                        "$phase ${part.label} not gray (dye ${dye.getName()}, mask 0x${mask.toString(16)}): $kept/$total"
                }

                "colored-own" ->
                    if (kept <
                        total * OWN_KEEP_RATIO
                    ) {
                        problems +=
                            "$phase ${part.label} lost its own color (mask 0x${mask.toString(16)}): $kept/$total"
                    }
            }
        }
        return problems
    }

    private fun capture(context: ClientGameTestContext, world: TestSingleplayerContext, anchor: BlockPos, name: String): BufferedImage {
        waitForSceneCompiledAndVisible(context, anchor)
        context.runOnClient(FailableConsumer { it.particleEngine.clearParticles() })
        context.waitTicks(2)
        return readScreenshot(takeScreenshot(context, "ecolor-$name"))
    }

    private fun pixelSet(target: Target, stage: Stage, previous: BufferedImage, current: BufferedImage): Part {
        val xs = mutableListOf<Int>()
        val ys = mutableListOf<Int>()
        val baseline = mutableListOf<Int>()
        for (y in 0 until current.height) {
            for (x in 0 until current.width) {
                val after = Rgb.fromArgb(current.getRGB(x, y))
                if (after.channelSpread < COLORED) continue
                if (Rgb.fromArgb(previous.getRGB(x, y)).maxChannelDifference(after) < CHANGED) continue
                if (!stage.accept(current.getRGB(x, y))) continue
                xs += x
                ys += y
                baseline += current.getRGB(x, y)
            }
        }
        return Part(target, stage, xs.toIntArray(), ys.toIntArray(), baseline.toIntArray())
    }

/**
     * Gives every pixel to one part. Within a target the later stage wins, because it is drawn over (or is the
     * item inside) the earlier one; a pixel shared by different targets is ambiguous and dropped from both.
     */
    private fun separate(parts: List<Part>): List<Part> {
        fun key(part: Part, i: Int) = part.ys[i] * 100_000 + part.xs[i]
        val owned = parts.map { part ->
            val later = parts.dropWhile { it !== part }.drop(1).filter { it.target === part.target }
            val covered = later.flatMapTo(HashSet()) { other -> other.xs.indices.map { key(other, it) } }
            part to part.xs.indices.filter { key(part, it) !in covered }
        }
        val claims = HashMap<Int, Int>()
        for ((part, keep) in owned) for (i in keep) claims.merge(key(part, i), 1, Int::plus)
        return owned.map { (part, keep) ->
            val unique = keep.filter { claims.getValue(key(part, it)) == 1 }
            Part(
                part.target,
                part.stage,
                unique.map { part.xs[it] }.toIntArray(),
                unique.map { part.ys[it] }.toIntArray(),
                unique.map { part.baseline[it] }.toIntArray(),
            )
        }
    }

    private fun retained(baseline: Int, frame: Int): Boolean =
        Rgb.fromArgb(frame).channelSpread >= Rgb.fromArgb(baseline).channelSpread * 0.5

    private fun sample(part: Part, frame: BufferedImage): String {
        if (part.xs.isEmpty()) return "none"
        val i = part.xs.size / 2
        return "(${part.xs[i]},${part.ys[i]}):${Rgb.fromArgb(part.baseline[i])}->${Rgb.fromArgb(frame.getRGB(part.xs[i], part.ys[i]))}"
    }

    private fun setOverrides(
        context: ClientGameTestContext,
        world: TestSingleplayerContext,
        assignments: Map<Identifier, DyeColor>,
        setFrozen: (Boolean) -> Unit,
        removed: List<Identifier> = emptyList(),
    ) {
        val expectReload = removed.any { ColorOverrides.colorFor(it) != null } ||
            assignments.any { (item, dye) -> ColorOverrides.colorFor(item) != dye }
        val before = context.computeOnClient(FailableFunction { IrisReloader.reloadCount })
        world.server.runOnServer(
            FailableConsumer { server ->
                removed.forEach { ColorOverrides.remove(it) }
                assignments.forEach { (item, dye) -> ColorOverrides.set(item, dye) }
                ColorAssignmentSync.broadcast(server)
            },
        )
        context.waitTick()
        if (!expectReload) return
        try {
            context.waitFor(
                Predicate<Minecraft> { IrisReloader.reloadCount > before && IrisReloader.isIdle },
                SHADER_STATE_TIMEOUT_TICKS,
            )
        } catch (cause: AssertionError) {
            throw AssertionError("Override reload did not happen for $assignments (removed=$removed)", cause)
        }
        context.waitTicks(3)
    }

    private fun buildBooth(level: ServerLevel, cx: Int) {
        val white = Blocks.CONCRETE.white().defaultBlockState()
        val air = Blocks.AIR.defaultBlockState()
        for (x in cx - 8..cx + 8) {
            for (z in -6..6) {
                for (y in 60..64) level.setBlockAndUpdate(BlockPos(x, y, z), white)
                for (y in 65..75) {
                    val wall = (z == 4 && x in cx - 7..cx + 7) || ((x == cx - 7 || x == cx + 7) && z in -6..4)
                    level.setBlockAndUpdate(BlockPos(x, y, z), if (wall && y <= 71) white else air)
                }
            }
        }
    }

    private companion object {
        const val ALL_UNLOCKED = 65535
        const val COLORED = 20
        const val CHANGED = 20
        const val MIN_PART_PIXELS = 60
        const val KEEP_RATIO = 0.9
        const val GRAY_RATIO = 0.1
        const val OWN_KEEP_RATIO = 0.7

        // Packed map color of COLOR_RED at normal brightness.
        val MAP_COLOR = net.minecraft.world.level.material.MapColor.COLOR_RED
            .getPackedId(net.minecraft.world.level.material.MapColor.Brightness.NORMAL)

        fun bit(dye: DyeColor) = 1 shl dye.ordinal

        fun command(e: Env, text: String) {
            e.server.commands.performPrefixedCommand(e.server.createCommandSourceStack(), text)
        }

        fun summon(entity: String, x: Double, y: Double, z: Double, nbt: String): (Env) -> Unit = { e ->
            command(e, "summon $entity ${e.cx + x} $y $z $nbt")
        }

        fun follows(name: String, spawn: (Env) -> Unit) = Stage(name, Role.FOLLOWS, spawn = spawn)

        fun target(key: String, item: String, a: DyeColor, b: DyeColor, vararg stages: Stage) = Target(key, item, a, b, stages.toList())

        const val MOB_NBT = "{NoAI:1b,NoGravity:1b,Silent:1b,PersistenceRequired:1b,Invulnerable:1b,Rotation:[90f,0f]"

        const val ARMOR = "equipment:{head:{id:\"minecraft:golden_helmet\",count:1},chest:{id:\"minecraft:golden_chestplate\",count:1}" +
            ",legs:{id:\"minecraft:golden_leggings\",count:1}"

        // Equipment changes of a living entity are only sent while it ticks, so each stage replaces the stand.
        fun armorStand(equipment: String): (Env) -> Unit = { e ->
            e.level.allEntities.filterIsInstance<ArmorStand>().forEach { it.discard() }
            val extra = if (equipment.isEmpty()) "" else ",$equipment}"
            command(
                e,
                "summon minecraft:armor_stand ${e.cx - 1.5} 65.0 2.0 {NoGravity:1b,Invulnerable:1b,ShowArms:1b,Rotation:[180f,0f]$extra}",
            )
        }

        fun skull(block: net.minecraft.world.level.block.Block, dx: Int, dy: Int, rotation: Int = 8): (Env) -> Unit = { e ->
            e.level.setBlockAndUpdate(
                BlockPos(e.cx + dx, dy, 2),
                block.defaultBlockState().setValue(net.minecraft.world.level.block.SkullBlock.ROTATION, rotation),
            )
        }

        fun wallSkull(block: net.minecraft.world.level.block.Block, dx: Int, dy: Int): (Env) -> Unit = { e ->
            e.level.setBlockAndUpdate(
                BlockPos(e.cx + dx, dy, 3),
                block.defaultBlockState().setValue(net.minecraft.world.level.block.WallSkullBlock.FACING, Direction.NORTH),
            )
        }

        fun headTarget(
            key: String,
            item: String,
            a: DyeColor,
            b: DyeColor,
            floor: net.minecraft.world.level.block.Block,
            wall: net.minecraft.world.level.block.Block,
            dx: Int,
            vararg extra: Stage,
        ) = target(
            key,
            item,
            a,
            b,
            follows("floor", skull(floor, dx, 65)),
            follows("wall", wallSkull(wall, dx, 67)),
            *extra,
        )

        fun painting(variant: String, dx: Int, y: Int): (Env) -> Unit = { e ->
            val holder = e.level.registryAccess().lookupOrThrow(net.minecraft.core.registries.Registries.PAINTING_VARIANT)
                .getOrThrow(
                    net.minecraft.resources.ResourceKey.create(
                        net.minecraft.core.registries.Registries.PAINTING_VARIANT,
                        Identifier.withDefaultNamespace(variant),
                    ),
                )
            e.level.addFreshEntity(
                net.minecraft.world.entity.decoration.painting.Painting(e.level, BlockPos(e.cx + dx, y, 3), Direction.NORTH, holder),
            )
        }

        fun fishingBobber(dx: Double, y: Double): (Env) -> Unit = { e ->
            val hook = net.minecraft.world.entity.projectile.FishingHook(e.server.playerList.players.first(), e.level, 0, 0)
            hook.setPos(e.cx + dx, y, 1.5)
            hook.setDeltaMovement(0.0, 0.0, 0.0)
            e.level.addFreshEntity(hook)
        }

        val VIEWS: List<View> = listOf(
            View(
                "projectiles",
                0,
                listOf(
                    target(
                        "trident",
                        "minecraft:trident",
                        DyeColor.ORANGE,
                        DyeColor.PINK,
                        follows("body", summon("minecraft:trident", -2.6, 65.8, 1.5, "{NoGravity:1b,Rotation:[90f,-35f]}")),
                    ),
                    target(
                        "spectral_arrow",
                        "minecraft:spectral_arrow",
                        DyeColor.YELLOW,
                        DyeColor.LIGHT_BLUE,
                        follows("body", summon("minecraft:spectral_arrow", -0.9, 65.8, 1.5, "{NoGravity:1b,Rotation:[90f,-35f]}")),
                    ),
                    target(
                        "wind_charge",
                        "minecraft:wind_charge",
                        DyeColor.RED,
                        DyeColor.GREEN,
                        follows("wind", summon("minecraft:wind_charge", 0.9, 65.8, 1.5, "{NoGravity:1b}")),
                        follows("breeze", summon("minecraft:breeze_wind_charge", 2.6, 65.8, 1.5, "{NoGravity:1b}")),
                    ),
                ),
            ),
            View(
                "fish",
                16,
                listOf(
                    target(
                        "cod",
                        "minecraft:cod",
                        DyeColor.LIME,
                        DyeColor.RED,
                        follows("body", summon("minecraft:cod", -1.8, 65.6, 1.8, "$MOB_NBT}")),
                    ),
                    target(
                        "salmon",
                        "minecraft:salmon",
                        DyeColor.GREEN,
                        DyeColor.ORANGE,
                        follows("body", summon("minecraft:salmon", 1.8, 65.6, 1.8, "$MOB_NBT,type:\"medium\"}")),
                    ),
                ),
            ),
            View(
                "crystal",
                32,
                listOf(
                    target(
                        "end_crystal",
                        "minecraft:end_crystal",
                        DyeColor.MAGENTA,
                        DyeColor.YELLOW,
                        Stage(
                            "body",
                            Role.FOLLOWS,
                            // The client copy picks its own random start time for the spin and bobbing: pin it.
                            client = { client ->
                                client.level?.entitiesForRendering()?.filterIsInstance<EndCrystal>()?.forEach { it.time = 0 }
                            },
                        ) { e ->
                            val crystal = EndCrystal(e.level, e.cx - 0.5, 65.5, 2.5)
                            crystal.setShowBottom(false)
                            e.level.addFreshEntity(crystal)
                        },
                    ),
                ),
            ),
            View(
                "frames",
                48,
                listOf(
                    target(
                        "armor_stand",
                        "minecraft:armor_stand",
                        DyeColor.BLUE,
                        DyeColor.LIGHT_GRAY,
                        follows("body", armorStand("")),
                        Stage("armor", Role.INDEPENDENT, spawn = armorStand(ARMOR)),
                        Stage("held", Role.INDEPENDENT, spawn = armorStand("$ARMOR,mainhand:{id:\"minecraft:golden_apple\",count:1}")),
                    ),
                    target(
                        "item_frame",
                        "minecraft:item_frame",
                        DyeColor.CYAN,
                        DyeColor.GRAY,
                        follows("empty") { e -> e.level.addFreshEntity(ItemFrame(e.level, BlockPos(e.cx - 0, 66, 3), Direction.NORTH)) },
                        Stage("item", Role.INDEPENDENT) { e ->
                            val frame = e.level.getEntitiesOfClass(
                                ItemFrame::class.java,
                                net.minecraft.world.phys.AABB(BlockPos(e.cx, 66, 3)).inflate(1.0),
                            ).first()
                            frame.setItem(ItemStack(net.minecraft.world.item.Items.APPLE), false)
                        },
                    ),
                    target(
                        "glow_item_frame",
                        "minecraft:glow_item_frame",
                        DyeColor.PURPLE,
                        DyeColor.BLUE,
                        follows("empty") { e ->
                            e.level.addFreshEntity(GlowItemFrame(e.level, BlockPos(e.cx + 3, 66, 3), Direction.NORTH))
                        },
                        Stage(
                            "map",
                            Role.INDEPENDENT,
                            // A framed map hides the frame behind it, so it sits in a frame of its own and only its red pixels count.
                            accept = { argb -> Rgb.fromArgb(argb).let { it.red > it.green + 70 && it.red > it.blue + 70 } },
                            // The client may not have received the map yet; give it the same chromatic colors.
                            client = { client ->
                                val level = client.level
                                val id = level?.entitiesForRendering()?.filterIsInstance<GlowItemFrame>()
                                    ?.firstNotNullOfOrNull { it.item.get(net.minecraft.core.component.DataComponents.MAP_ID) }
                                if (level != null && id != null) {
                                    val data = net.minecraft.world.level.saveddata.maps.MapItemSavedData.createForClient(
                                        0,
                                        false,
                                        level.dimension(),
                                    )
                                    data.colors.fill(MAP_COLOR)
                                    level.overrideMapData(id, data)
                                    client.mapTextureManager.update(id, data)
                                }
                            },
                        ) { e ->
                            val map = net.minecraft.world.item.MapItem.create(e.level, e.cx, 0, 0, false, false)
                            net.minecraft.world.item.MapItem.getSavedData(map, e.level)?.colors?.fill(MAP_COLOR)
                            val frame = GlowItemFrame(e.level, BlockPos(e.cx + 2, 66, 3), Direction.NORTH)
                            frame.setItem(map, false)
                            e.level.addFreshEntity(frame)
                        },
                    ),
                ),
            ),
            View(
                "lead",
                64,
                listOf(
                    Target(
                        "lead",
                        "minecraft:lead",
                        DyeColor.BROWN,
                        DyeColor.LIME,
                        listOf(
                            Stage("fence", Role.HELPER) { e -> command(e, "setblock ${e.cx - 2} 65 2 minecraft:oak_fence") },
                            // The animal the leash is tied to keeps its own wool color.
                            Stage("sheep", Role.INDEPENDENT) { e ->
                                command(e, "summon minecraft:sheep ${e.cx + 2.5} 65.6 1.5 $MOB_NBT,Color:14b}")
                            },
                            follows("knot") { e -> LeashFenceKnotEntity.getOrCreateKnot(e.level, BlockPos(e.cx - 2, 65, 2)) },
                            follows("string") { e ->
                                val knot = e.level.getEntitiesOfClass(
                                    LeashFenceKnotEntity::class.java,
                                    net.minecraft.world.phys.AABB(BlockPos(e.cx, 65, 2)).inflate(6.0),
                                ).first()
                                val sheep = e.level.getEntitiesOfClass(
                                    Mob::class.java,
                                    net.minecraft.world.phys.AABB(BlockPos(e.cx, 65, 2)).inflate(6.0),
                                ).first()
                                (sheep as net.minecraft.world.entity.Leashable).setLeashedTo(knot, true)
                            },
                        ),
                    ),
                ),
                cleanup = { e -> e.level.setBlockAndUpdate(BlockPos(e.cx - 2, 65, 2), Blocks.AIR.defaultBlockState()) },
            ),
            View(
                "heads",
                80,
                listOf(
                    headTarget(
                        "zombie_head",
                        "minecraft:zombie_head",
                        DyeColor.PINK,
                        DyeColor.CYAN,
                        Blocks.ZOMBIE_HEAD,
                        Blocks.ZOMBIE_WALL_HEAD,
                        -3,
                    ),
                    headTarget(
                        "creeper_head",
                        "minecraft:creeper_head",
                        DyeColor.WHITE,
                        DyeColor.PURPLE,
                        Blocks.CREEPER_HEAD,
                        Blocks.CREEPER_WALL_HEAD,
                        -1,
                    ),
                    headTarget(
                        "piglin_head",
                        "minecraft:piglin_head",
                        DyeColor.BLACK,
                        DyeColor.WHITE,
                        Blocks.PIGLIN_HEAD,
                        Blocks.PIGLIN_WALL_HEAD,
                        1,
                    ),
                    headTarget(
                        "player_head",
                        "minecraft:player_head",
                        DyeColor.LIGHT_BLUE,
                        DyeColor.BROWN,
                        Blocks.PLAYER_HEAD,
                        Blocks.PLAYER_WALL_HEAD,
                        3,
                        // A head with a profile renders through the translucent skin program.
                        // A profile id that no account owns keeps its default skin and never needs the network; wait for the lookup to give up first.
                        Stage("profile", Role.FOLLOWS, settleTicks = 100) { e ->
                            command(
                                e,
                                "setblock ${e.cx} 65 2 minecraft:player_head[rotation=8]{profile:{id:[I;123456,654321,111111,222222]}}",
                            )
                        },
                    ),
                ),
                cleanup = { e ->
                    for (dx in -3..3) {
                        for (y in listOf(65, 67)) {
                            e.level.setBlockAndUpdate(BlockPos(e.cx + dx, y, 2), Blocks.AIR.defaultBlockState())
                            e.level.setBlockAndUpdate(BlockPos(e.cx + dx, y, 3), Blocks.AIR.defaultBlockState())
                        }
                    }
                },
            ),
            View(
                "unchanged",
                96,
                listOf(
                    target(
                        "painting",
                        "minecraft:painting",
                        DyeColor.CYAN,
                        DyeColor.PURPLE,
                        Stage("kebab", Role.INDEPENDENT, spawn = painting("kebab", 0, 67)),
                    ),
                    target(
                        "fishing_bobber",
                        "minecraft:fishing_rod",
                        DyeColor.GREEN,
                        DyeColor.LIGHT_BLUE,
                        Stage("bobber", Role.INDEPENDENT, spawn = fishingBobber(2.0, 65.4)),
                    ),
                ),
            ),
        )
    }
}
