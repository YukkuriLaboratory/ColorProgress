package net.yukulab.colorprogress

import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.screens.TitleScreen
import net.minecraft.client.renderer.item.ItemStackRenderState
import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.world.InteractionHand
import net.minecraft.world.item.DyeColor
import net.minecraft.world.item.ItemDisplayContext
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items
import net.minecraft.world.level.GameType
import net.minecraft.world.level.Level
import net.minecraft.world.level.block.Blocks
import net.minecraft.world.phys.BlockHitResult
import net.minecraft.world.phys.Vec3
import net.yukulab.colorprogress.altar.AltarBlockEntity
import net.yukulab.colorprogress.altar.AltarMenu
import net.yukulab.colorprogress.boss.BossFightState
import net.yukulab.colorprogress.client.screen.AltarLayout
import net.yukulab.colorprogress.client.screen.AltarScreen
import net.yukulab.colorprogress.network.UnlockSync
import net.yukulab.colorprogress.portal.ToriiStructure
import net.yukulab.colorprogress.registry.ModBlocks
import net.yukulab.colorprogress.registry.ModItems
import net.yukulab.colorprogress.state.ColorProgressState
import net.yukulab.colorprogress.support.ClientShaderTestSupport.Rgb
import net.yukulab.colorprogress.support.ClientShaderTestSupport.readScreenshot
import net.yukulab.colorprogress.support.ClientShaderTestSupport.setIrisShadersEnabled
import net.yukulab.colorprogress.support.ClientShaderTestSupport.takeScreenshot
import net.yukulab.colorprogress.support.ClientShaderTestSupport.waitForShaderState
import org.apache.commons.lang3.function.FailableConsumer
import org.apache.commons.lang3.function.FailableFunction
import java.awt.image.BufferedImage

/**
 * The normal course of a world seen from the client, with the real handout, placement, menu and brush paths:
 * the starter altar is drawn in the hotbar and in the hand (not as a missing model), a refused placement gives the
 * item and the block back on the client, the last offering shows the chase button in the menu that is already open
 * and the button builds the gate, and the brush turns the world from forced grayscale back to color.
 */
class PublicReleaseFlowClientGameTest : FabricClientGameTest {
    private val failures = mutableListOf<String>()

    override fun runTest(context: ClientGameTestContext) {
        failures.clear()
        GameTestBaseline.handOutStarterAltar = true
        context.worldBuilder().create().use { world ->
            try {
                prepare(context, world)
                starterAltarIsDrawn(context, world)
                placementAndRefusals(context, world)
                lastOfferingAndChase(context, world)
                brushRestoresColor(context, world)
            } finally {
                context.setScreen { null }
                context.waitForScreen(null)
            }
        }
        context.waitForScreen(TitleScreen::class.java)
        check(failures.isEmpty()) { "Public release flow failures:\n${failures.joinToString("\n")}" }
    }

    private fun prepare(context: ClientGameTestContext, world: TestSingleplayerContext) {
        world.server.runOnServer(
            FailableConsumer { server ->
                val source = server.createCommandSourceStack()
                server.commands.performPrefixedCommand(source, "time set noon")
                server.commands.performPrefixedCommand(source, "gamerule minecraft:advance_time false")
                server.commands.performPrefixedCommand(source, "weather clear")
                val level = server.overworld()
                for (x in -6..6) {
                    for (y in 63..72) {
                        for (z in -6..6) {
                            val boundary = y == 63 || x == -6 || x == 6 || z == -6 || z == 6
                            level.setBlockAndUpdate(
                                BlockPos(x, y, z),
                                if (boundary) Blocks.CONCRETE.white().defaultBlockState() else Blocks.AIR.defaultBlockState(),
                            )
                        }
                    }
                }
                val player = world.connection.serverPlayer
                player.setGameMode(GameType.SURVIVAL)
                player.teleportTo(level, 0.5, 64.0, 0.5, emptySet(), 180f, 0f, false)
            },
        )
        context.runOnClient(
            FailableConsumer { client ->
                client.options.fov().set(70)
                client.options.bobView().set(false)
                client.options.guiScale().set(1)
                client.resizeGui()
            },
        )
        context.waitTick()
        world.connection.waitForClientboundPackets()
        world.connection.waitForChunksRender()
        context.waitTicks(20)
    }

    private fun altarCount(stack: ItemStack) = if (stack.`is`(ModBlocks.ALTAR_ITEM)) stack.count else 0

    private fun starterAltarIsDrawn(context: ClientGameTestContext, world: TestSingleplayerContext) {
        // The real JOIN handed over exactly one altar, in the first hotbar slot.
        val server = world.server.computeOnServer(
            FailableFunction { server ->
                val player = world.connection.serverPlayer
                val inventory = (0 until player.inventory.containerSize).map { player.inventory.getItem(it) }
                "altars=${inventory.sumOf(
                    ::altarCount,
                )} slot0=${altarCount(inventory[0])} granted=${ColorProgressState.get(server).starterAltarGranted}"
            },
        )
        println("ColorProgress starter altar evidence: server $server")
        if (server != "altars=1 slot0=1 granted=true") failures += "starter handout: $server"
        val client = context.computeOnClient(FailableFunction { mc -> altarCount(checkNotNull(mc.player).inventory.getItem(0)) })
        if (client != 1) failures += "client hotbar slot 0 holds $client altars"

        // The item model is the real altar model, not the missing one, for the GUI and the hand.
        val models = context.computeOnClient(
            FailableFunction { mc ->
                val player = checkNotNull(mc.player)
                val layersField = ItemStackRenderState::class.java.getDeclaredField("layers").apply { isAccessible = true }
                val state = ItemStackRenderState()
                listOf(ItemDisplayContext.GUI, ItemDisplayContext.FIRST_PERSON_RIGHT_HAND).joinToString("; ") { display ->
                    state.clear()
                    mc.itemModelResolver.updateForLiving(state, ItemStack(ModBlocks.ALTAR_ITEM), display, player)
                    @Suppress("UNCHECKED_CAST")
                    val layers = layersField.get(state) as Array<Any?>
                    val quadState = layers.firstOrNull { it != null }
                    val quads = runCatching {
                        quadState!!::class.java.getDeclaredField("quads").apply { isAccessible = true }.get(quadState)
                    }.getOrNull() as? net.minecraft.client.resources.model.geometry.ItemQuads
                    val sprites = quads?.all()?.map { it.materialInfo().sprite().contents().name().toString() }?.toSet().orEmpty()
                    "${display.name}: empty=${state.isEmpty()} quads=${quads?.all()?.size} sprites=$sprites"
                }
            },
        )
        println("ColorProgress starter altar evidence: model $models")
        if (models.contains("empty=true") || models.contains("missingno") || models.contains("quads=null")) {
            failures += "altar item model: $models"
        }

        // Pixels: the hotbar icon and the first-person hand change when the altar is in the hand.
        val withAltar = readScreenshot(takeScreenshot(context, "public-flow-altar-held"))
        giveAltars(context, world, 0)
        val without = readScreenshot(takeScreenshot(context, "public-flow-altar-empty"))
        val iconLeft = withAltar.width / 2 - 91 + 3
        val iconTop = withAltar.height - 19
        var iconChanged = 0
        var iconMissing = 0
        var firstChanged: String? = null
        for (y in iconTop until iconTop + 16) {
            for (x in iconLeft until iconLeft + 16) {
                val a = Rgb.fromArgb(withAltar.getRGB(x, y))
                if (a.maxChannelDifference(Rgb.fromArgb(without.getRGB(x, y))) > 12) {
                    iconChanged++
                    if (firstChanged == null) firstChanged = "($x,$y):${Rgb.fromArgb(without.getRGB(x, y))}->$a"
                }
                if (a.red > 200 && a.blue > 200 && a.green < 60) iconMissing++
            }
        }
        var handChanged = 0
        var handMissing = 0
        for (y in withAltar.height / 2 until withAltar.height) {
            for (x in withAltar.width / 2 until withAltar.width) {
                val a = Rgb.fromArgb(withAltar.getRGB(x, y))
                if (a.maxChannelDifference(Rgb.fromArgb(without.getRGB(x, y))) > 12) handChanged++
                if (a.red > 200 && a.blue > 200 && a.green < 60) handMissing++
            }
        }
        val evidence = "hotbar icon changed=$iconChanged/256 missingColor=$iconMissing first=$firstChanged; " +
            "hand changed=$handChanged missingColor=$handMissing (window ${withAltar.width}x${withAltar.height})"
        println("ColorProgress starter altar evidence: $evidence")
        if (iconChanged < 50 || iconMissing > 0 || handChanged < 2000 || handMissing > 0) failures += "starter altar pixels: $evidence"
    }

    private fun giveAltars(context: ClientGameTestContext, world: TestSingleplayerContext, count: Int) {
        world.server.runOnServer(
            FailableConsumer {
                val player = world.connection.serverPlayer
                player.inventory.clearContent()
                if (count > 0) player.inventory.setItem(0, ItemStack(ModBlocks.ALTAR_ITEM, count))
                player.inventory.setSelectedSlot(0)
                player.inventoryMenu.broadcastChanges()
            },
        )
        context.waitTick()
        world.connection.waitForClientboundPackets()
        context.waitTicks(5)
    }

    private class Observed(val hand: Int, val block: String, val server: String)

    /** Uses the held item on [target] the way a click does, and reports the client and the server side once settled. */
    private fun place(
        context: ClientGameTestContext,
        world: TestSingleplayerContext,
        target: BlockPos,
        level: net.minecraft.resources.ResourceKey<Level> = Level.OVERWORLD,
    ): Observed {
        context.runOnClient(
            FailableConsumer { client ->
                val hit = BlockHitResult(Vec3.atCenterOf(target).add(0.0, 0.5, 0.0), Direction.UP, target, false)
                client.gameMode!!.useItemOn(checkNotNull(client.player), InteractionHand.MAIN_HAND, hit)
            },
        )
        context.waitTick()
        world.connection.waitForClientboundPackets()
        context.waitTicks(10)
        world.connection.waitForClientboundPackets()
        val placed = target.above()
        val client = context.computeOnClient(
            FailableFunction { mc: Minecraft ->
                altarCount(checkNotNull(mc.player).mainHandItem) to checkNotNull(mc.level).getBlockState(placed).block.toString()
            },
        )
        val server = world.server.computeOnServer(
            FailableFunction { server ->
                val player = world.connection.serverPlayer
                val serverLevel = server.getLevel(level)!!
                "hand=${altarCount(player.mainHandItem)} block=${serverLevel.getBlockState(placed).block} " +
                    "altarPos=${ColorProgressState.get(server).altarPos}"
            },
        )
        return Observed(client.first, client.second, server)
    }

    private fun placementAndRefusals(context: ClientGameTestContext, world: TestSingleplayerContext) {
        val altarBlock = ModBlocks.ALTAR.toString()
        // 1. The first altar is placed, registered and used up on both sides.
        giveAltars(context, world, 2)
        val first = place(context, world, BlockPos(2, 63, 3).let { BlockPos(2, 63, 3) })
        println("ColorProgress altar placement evidence: placed hand=${first.hand} clientBlock=${first.block} server=${first.server}")
        if (first.hand != 1 || first.block != altarBlock || !first.server.contains("altarPos=BlockPos{x=2, y=64, z=3}")) {
            failures += "placement: client hand=${first.hand} block=${first.block} server=${first.server}"
        }

        // 2. A second altar is refused: the client gets the item back and the predicted block disappears.
        val second = place(context, world, BlockPos(-2, 63, 3))
        println(
            "ColorProgress altar placement evidence: second altar hand=${second.hand} clientBlock=${second.block} server=${second.server}",
        )
        if (second.hand != 1 || second.block == altarBlock || !second.server.contains("hand=1")) {
            failures += "second altar: client hand=${second.hand} block=${second.block} server=${second.server}"
        }

        // 3. Where the torii would not fit (above the build limit) the altar is refused as well.
        world.server.runOnServer(
            FailableConsumer { server ->
                val level = server.overworld()
                ColorProgressState.get(server).setAltarPos(null)
                level.setBlockAndUpdate(BlockPos(0, 317, 0), Blocks.STONE.defaultBlockState())
                level.setBlockAndUpdate(BlockPos(1, 317, 0), Blocks.STONE.defaultBlockState())
                val player = world.connection.serverPlayer
                player.teleportTo(level, 0.5, 318.0, 0.5, emptySet(), 180f, 0f, false)
            },
        )
        context.waitTick()
        world.connection.waitForClientboundPackets()
        context.waitTicks(20)
        val high = place(context, world, BlockPos(1, 317, 0))
        println("ColorProgress altar placement evidence: no room hand=${high.hand} clientBlock=${high.block} server=${high.server}")
        if (high.hand != 1 || high.block == altarBlock || !high.server.contains("hand=1") || !high.server.contains("altarPos=null")) {
            failures += "no room: client hand=${high.hand} block=${high.block} server=${high.server}"
        }
        world.server.runOnServer(
            FailableConsumer { server ->
                val level = server.overworld()
                level.setBlockAndUpdate(BlockPos(0, 317, 0), Blocks.AIR.defaultBlockState())
                level.setBlockAndUpdate(BlockPos(1, 317, 0), Blocks.AIR.defaultBlockState())
            },
        )

        // 4. Another dimension.
        world.server.runOnServer(
            FailableConsumer { server ->
                val nether = server.getLevel(Level.NETHER)!!
                nether.setBlockAndUpdate(BlockPos(0, 79, 0), Blocks.STONE.defaultBlockState())
                nether.setBlockAndUpdate(BlockPos(1, 79, 0), Blocks.STONE.defaultBlockState())
                world.connection.serverPlayer.teleportTo(nether, 0.5, 80.0, 0.5, emptySet(), 180f, 0f, false)
            },
        )
        context.waitFor { it.level?.dimension() == Level.NETHER }
        world.connection.waitForClientboundPackets()
        context.waitTicks(40)
        val nether = place(context, world, BlockPos(1, 79, 0), Level.NETHER)
        println("ColorProgress altar placement evidence: nether hand=${nether.hand} clientBlock=${nether.block} server=${nether.server}")
        if (nether.hand != 1 || nether.block == altarBlock || !nether.server.contains("hand=1")) {
            failures += "nether: client hand=${nether.hand} block=${nether.block} server=${nether.server}"
        }
        world.server.runOnServer(
            FailableConsumer { server ->
                val level = server.overworld()
                world.connection.serverPlayer.teleportTo(level, 0.5, 64.0, 0.5, emptySet(), 180f, 0f, false)
                // The altar of the first step is the registered one again.
                ColorProgressState.get(server).setAltarPos(BlockPos(2, 64, 3))
            },
        )
        context.waitFor { it.level?.dimension() == Level.OVERWORLD }
        world.connection.waitForClientboundPackets()
        world.connection.waitForChunksRender()
        context.waitTicks(20)
        giveAltars(context, world, 0)
    }

    private fun lastOfferingAndChase(context: ClientGameTestContext, world: TestSingleplayerContext) {
        val altarPos = BlockPos(2, 64, 3)
        world.server.runOnServer(
            FailableConsumer { server ->
                val progress = ColorProgressState.get(server)
                DyeColor.entries.dropLast(1).forEach(progress::unlock)
                val config = me.shedaniel.autoconfig.AutoConfig.getConfigHolder(ModConfig::class.java).config
                config.requiredTypesPerColor.set(DyeColor.entries.last(), 1)
                UnlockSync.broadcast(server, progress.unlockedMask(), progress.counts())
            },
        )
        context.waitTick()
        world.connection.waitForClientboundPackets()
        // Open the real menu of the placed altar with an empty hand, as a player without any unlocked color would.
        context.runOnClient(
            FailableConsumer { client ->
                val hit = BlockHitResult(Vec3.atCenterOf(altarPos), Direction.NORTH, altarPos, false)
                client.gameMode!!.useItemOn(checkNotNull(client.player), InteractionHand.MAIN_HAND, hit)
            },
        )
        context.waitForScreen(AltarScreen::class.java)
        context.waitTicks(5)
        val rect = chaseRect(context)
        val before = readScreenshot(takeScreenshot(context, "public-flow-altar-before-last"))

        // The last color is offered through the open menu's server side; the same screen then shows the button.
        world.server.runOnServer(
            FailableConsumer {
                val player = world.connection.serverPlayer
                val menu = player.containerMenu as AltarMenu
                val altar = player.level().getBlockEntity(altarPos) as AltarBlockEntity
                altar.container.setItem(0, ItemStack(Items.WOOL.pick(DyeColor.entries.last())))
                check(menu.clickMenuButton(player, 0))
            },
        )
        context.waitTick()
        world.connection.waitForClientboundPackets()
        context.waitTicks(5)
        val after = readScreenshot(takeScreenshot(context, "public-flow-altar-after-last"))
        var changed = 0
        var sample: String? = null
        for (y in rect[1] until rect[1] + rect[3]) {
            for (x in rect[0] until rect[0] + rect[2]) {
                if (Rgb.fromArgb(before.getRGB(x, y)).maxChannelDifference(Rgb.fromArgb(after.getRGB(x, y))) > 12) {
                    changed++
                    if (sample == null) sample = "($x,$y):${Rgb.fromArgb(before.getRGB(x, y))}->${Rgb.fromArgb(after.getRGB(x, y))}"
                }
            }
        }
        val state = world.server.computeOnServer(
            FailableFunction { server ->
                val progress = ColorProgressState.get(server)
                "allUnlocked=${progress.allColorsUnlocked()} forced=${progress.grayscaleForced} " +
                    "boss=${BossFightState.get(server).bossContentUnlocked} " +
                    "fox=${server.overworld().getBlockState(altarPos).getValue(net.yukulab.colorprogress.altar.AltarBlock.FOX)}"
            },
        )
        println(
            "ColorProgress last offering evidence: chase button rect=${rect.toList()} changedPixels=$changed first=$sample server[$state]",
        )
        if (changed < 300 ||
            state != "allUnlocked=true forced=true boss=true fox=false"
        ) {
            failures += "last offering: changed=$changed $state"
        }

        // The button builds the gate and the altar is gone.
        // Aim at the part of the button that no pedestal hitbox covers (the pedestals take clicks first).
        val button = AltarLayout.CHASE_BUTTON
        val free = (0 until button.width).flatMap { dx -> (0 until button.height).map { dy -> dx to dy } }.filter { (dx, dy) ->
            AltarLayout.pedestalIndexAt(button.x + dx, button.y + dy) == null
        }
        val aim = free.minBy { (dx, dy) ->
            (dx - button.width / 2) * (dx - button.width / 2) +
                (dy - button.height / 2) * (dy - button.height / 2)
        }
        println(
            "ColorProgress chase button evidence: ${free.size}/${button.width * button.height} pixels are free of pedestal hitboxes, clicking offset=$aim",
        )
        context.input.setCursorPos((rect[0] + aim.first).toDouble(), (rect[1] + aim.second).toDouble())
        context.waitTicks(3)
        // 26.3 の AbstractWidget.isValidClickButton は MouseButtonInfo.button()==1 だけを受理する（javap で確認）。
        context.input.pressMouse(1)
        context.waitTicks(10)
        world.connection.waitForClientboundPackets()
        val gate = world.server.computeOnServer(
            FailableFunction { server ->
                val boss = BossFightState.get(server)
                val progress = ColorProgressState.get(server)
                "entry=${boss.entryPortalPos} altarPos=${progress.altarPos} " +
                    "portal=${boss.entryPortalPos?.let { ToriiStructure.findFacing(server.overworld(), it) != null }}"
            },
        )
        println("ColorProgress chase evidence: $gate")
        if (gate != "entry=BlockPos{x=2, y=64, z=3} altarPos=null portal=true") failures += "chase: $gate"
        context.setScreen { null }
        context.waitForScreen(null)
    }

    private fun chaseRect(context: ClientGameTestContext): IntArray = context.computeOnClient(
        FailableFunction { client ->
            val screen = client.gui.screen() as AltarScreen
            val superClass = screen.javaClass.superclass
            val left = superClass.getDeclaredField("leftPos").apply { isAccessible = true }.getInt(screen)
            val top = superClass.getDeclaredField("topPos").apply { isAccessible = true }.getInt(screen)
            val r = AltarLayout.CHASE_BUTTON
            intArrayOf(left + r.x, top + r.y, r.width, r.height)
        },
    )

    private fun brushRestoresColor(context: ClientGameTestContext, world: TestSingleplayerContext) {
        // A red wool block in front of the player, judged by the real forced grayscale of the world.
        setIrisShadersEnabled(context, true)
        waitForShaderState(context, expectedMask = 0)
        val wool = listOf(BlockPos(0, 65, -5), BlockPos(1, 65, -5), BlockPos(0, 66, -5), BlockPos(1, 66, -5))
        world.server.runOnServer(
            FailableConsumer { server ->
                world.connection.serverPlayer.teleportTo(server.overworld(), 0.5, 64.0, 0.5, emptySet(), 180f, 0f, false)
            },
        )
        context.waitTicks(10)
        context.waitTicks(30)
        val bare = readScreenshot(takeScreenshot(context, "public-flow-brush-bare"))
        world.server.runOnServer(
            FailableConsumer { server ->
                wool.forEach { server.overworld().setBlockAndUpdate(it, Blocks.WOOL.pick(DyeColor.RED).defaultBlockState()) }
            },
        )
        context.waitTick()
        world.connection.waitForClientboundPackets()
        context.waitTicks(20)
        val forced = readScreenshot(takeScreenshot(context, "public-flow-brush-forced-gray"))
        val region = buildList {
            for (y in 0 until forced.height) {
                for (x in 0 until forced.width) {
                    if (Rgb.fromArgb(forced.getRGB(x, y)).maxChannelDifference(Rgb.fromArgb(bare.getRGB(x, y))) > 60) add(x to y)
                }
            }
        }
        val grayBefore = region.count { (x, y) -> Rgb.fromArgb(forced.getRGB(x, y)).channelSpread <= 2 }

        // The brush, used by the player through the real client path, turns the forced grayscale off for the world.
        world.server.runOnServer(
            FailableConsumer {
                val player = world.connection.serverPlayer
                player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack(ModItems.COLOR_BRUSH))
                player.inventoryMenu.broadcastChanges()
            },
        )
        context.waitTick()
        world.connection.waitForClientboundPackets()
        context.waitTicks(5)
        context.runOnClient(
            FailableConsumer { client -> client.gameMode!!.useItem(checkNotNull(client.player), InteractionHand.MAIN_HAND) },
        )
        waitForShaderState(context, expectedMask = 0xFFFF)
        context.waitTicks(20)
        val restored = readScreenshot(takeScreenshot(context, "public-flow-brush-restored"))
        val coloredAfter = region.count { (x, y) -> Rgb.fromArgb(restored.getRGB(x, y)).channelSpread >= 40 }
        val (px, py) = region[region.size / 2]
        val state = world.server.computeOnServer(
            FailableFunction { server ->
                val progress = ColorProgressState.get(server)
                "forced=${progress.grayscaleForced} mask=${progress.unlockedMask()} " +
                    "brushLeft=${world.connection.serverPlayer.mainHandItem.count}"
            },
        )
        val evidence = "wool region=${region.size} gray before=$grayBefore colored after=$coloredAfter " +
            "sample($px,$py)=${Rgb.fromArgb(forced.getRGB(px, py))}->${Rgb.fromArgb(restored.getRGB(px, py))} server[$state]"
        println("ColorProgress brush restores color evidence: $evidence")
        if (region.size < 2000 || grayBefore < region.size * 0.95 || coloredAfter < region.size * 0.85 ||
            !state.startsWith("forced=false mask=65535")
        ) {
            failures += "brush: $evidence"
        }
    }
}
