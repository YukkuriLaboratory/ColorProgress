package net.yukulab.colorprogress

import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.screens.TitleScreen
import net.minecraft.client.gui.screens.inventory.InventoryScreen
import net.minecraft.core.component.DataComponents
import net.minecraft.world.entity.EntitySpawnReason
import net.minecraft.world.entity.EntityTypes
import net.minecraft.world.entity.EquipmentSlot
import net.minecraft.world.entity.LivingEntity
import net.minecraft.world.item.DyeColor
import net.minecraft.world.item.Item
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items
import net.minecraft.world.level.GameType
import net.yukulab.colorprogress.support.ClientShaderTestSupport.PixelEvidence
import net.yukulab.colorprogress.support.ClientShaderTestSupport.Rgb
import net.yukulab.colorprogress.support.ClientShaderTestSupport.readScreenshot
import net.yukulab.colorprogress.support.ClientShaderTestSupport.takeScreenshot
import org.apache.commons.lang3.function.FailableConsumer
import org.apache.commons.lang3.function.FailableFunction
import java.awt.image.BufferedImage

/**
 * Regression for the inventory-screen player model: worn armor must follow the color of the armor item
 * (diamond armor -> LIGHT_BLUE) instead of the per-pixel HSV guess used for the rest of the GUI.
 * Covers plain armor, enchanted armor at 100% glint strength, and armor on a translucent body (invisible zombie seen by a spectator).
 */
class GuiPlayerEquipmentColorClientGameTest : FabricClientGameTest {
    override fun runTest(context: ClientGameTestContext) {
        val failures = mutableListOf<String>()
        context.worldBuilder().create().use { singleplayer ->
            var probeEntity: LivingEntity? = null

            fun setup(scenario: Scenario, armored: Boolean) {
                fun stack(item: Item): ItemStack {
                    if (!armored) return ItemStack.EMPTY
                    return ItemStack(item).also {
                        if (scenario.enchanted) it.set(DataComponents.ENCHANTMENT_GLINT_OVERRIDE, true)
                    }
                }
                if (scenario.translucent) {
                    context.runOnClient(
                        FailableConsumer {
                            val entity = checkNotNull(probeEntity)
                            for ((slot, item) in ARMOR) entity.setItemSlot(slot, stack(item))
                        },
                    )
                } else {
                    singleplayer.server.runOnServer(
                        FailableConsumer {
                            val player = singleplayer.connection.serverPlayer
                            for ((slot, item) in ARMOR) player.setItemSlot(slot, stack(item))
                            player.inventoryMenu.broadcastChanges()
                        },
                    )
                    context.waitTick()
                    singleplayer.connection.waitForClientboundPackets()
                }
                context.waitTicks(RENDER_TICKS)
            }

            fun capture(name: String, mask: Int): BufferedImage {
                context.runOnClient(
                    FailableConsumer {
                        ClientUnlockState.update(mask, List(DYE_COUNT) { 0 }, List(DYE_COUNT) { DYE_COUNT })
                    },
                )
                context.waitTicks(RENDER_TICKS)
                return readScreenshot(takeScreenshot(context, "gui-player-equipment-$name"))
            }

            context.runOnClient(
                FailableConsumer { client ->
                    client.options.guiScale().set(1)
                    client.options.glintStrength().set(1.0)
                    client.resizeGui()
                },
            )
            val lightBlueMask = 1 shl DyeColor.LIGHT_BLUE.ordinal
            for (scenario in SCENARIOS) {
                val prefix = scenario.name
                if (scenario.translucent) {
                    // Spectators see invisible entities as translucent bodies: natural partial-alpha texels next to opaque armor.
                    singleplayer.server.runOnServer(
                        FailableConsumer { singleplayer.connection.serverPlayer.setGameMode(GameType.SPECTATOR) },
                    )
                    context.waitTick()
                    singleplayer.connection.waitForClientboundPackets()
                    probeEntity = context.computeOnClient(
                        FailableFunction {
                            val zombie = checkNotNull(EntityTypes.ZOMBIE.create(checkNotNull(it.level), EntitySpawnReason.COMMAND))
                            zombie.setId(PROBE_ENTITY_ID)
                            zombie.setInvisible(true)
                            zombie
                        },
                    )
                    context.setScreen { EquipmentEntityProbeScreen(checkNotNull(probeEntity)) }
                    context.waitForScreen(EquipmentEntityProbeScreen::class.java)
                } else {
                    context.setScreen { InventoryScreen(checkNotNull(Minecraft.getInstance().player)) }
                    context.waitForScreen(InventoryScreen::class.java)
                }
                setup(scenario, armored = false)
                val bare = capture("$prefix-bare-original", ALL_COLORS)
                val bareLightBlue = capture("$prefix-bare-light-blue", lightBlueMask)
                val bareAfter = capture("$prefix-bare-original-after", ALL_COLORS)
                setup(scenario, armored = true)
                val original = capture("$prefix-armor-original", ALL_COLORS)
                val locked = capture("$prefix-armor-locked", 0)
                val lightBlue = capture("$prefix-armor-light-blue", lightBlueMask)
                val red = capture("$prefix-armor-red", 1 shl DyeColor.RED.ordinal)
                val originalAfter = capture("$prefix-armor-original-after", ALL_COLORS)

                val region = if (scenario.translucent) probeRegion(original) else playerRegion(original)
                val armor = armorPixels(bare, original, region)
                val grayLocked = armor.count { Rgb.fromArgb(locked.getRGB(it.x, it.y)).channelSpread <= GRAYSCALE_TOLERANCE }
                val restored = armor.count {
                    val after = Rgb.fromArgb(lightBlue.getRGB(it.x, it.y))
                    after.channelSpread >= it.before.channelSpread * RESTORED_RATIO
                }
                val leaked = armor.count { Rgb.fromArgb(red.getRGB(it.x, it.y)).channelSpread > GRAYSCALE_TOLERANCE }
                // Texels the armor does not cover (skin, translucent body) must classify exactly as without armor.
                val body = bodyPixels(listOf(bare, bareAfter, original, originalAfter), region, scenario.minBodyChroma)
                val bodyChanged = body.count {
                    val withArmor = Rgb.fromArgb(lightBlue.getRGB(it.x, it.y))
                    withArmor.maxChannelDifference(Rgb.fromArgb(bareLightBlue.getRGB(it.x, it.y))) > BODY_TOLERANCE
                }
                // A translucent body in front of the armor blends into its texels; those fall back to the HSV guess.
                val openArmor = armor.filter { maxOf(it.after.red, it.after.green, it.after.blue) < MIN_BODY_VALUE }
                val openRestored = openArmor.count {
                    Rgb.fromArgb(lightBlue.getRGB(it.x, it.y)).channelSpread >= it.before.channelSpread * RESTORED_RATIO
                }
                val evidence = "$prefix inventory player armor: samples=${armor.size}, grayWhenLocked=$grayLocked, " +
                    "restoredWithLightBlue=$restored, openArmor=${openArmor.size}, openRestored=$openRestored, leakedWithRed=$leaked, " +
                    "bodySamples=${body.size}, bodyChanged=$bodyChanged, " +
                    "RGB(original)=${armor.take(8).map { it.before }}, " +
                    "RGB(lightBlue)=${armor.take(8).map { Rgb.fromArgb(lightBlue.getRGB(it.x, it.y)) }}"
                println("ColorProgress $evidence")
                if (armor.size < REQUIRED_ARMOR_PIXELS) failures += "too few armor pixels: $evidence"
                if (grayLocked != armor.size) failures += "armor not gray while locked: $evidence"
                if (scenario.translucent) {
                    if (openArmor.size < REQUIRED_OPEN_ARMOR_PIXELS) failures += "too few armor pixels without body behind: $evidence"
                    if (openRestored < openArmor.size * REQUIRED_RESTORED_FRACTION) failures += "open armor not restored: $evidence"
                    if (restored < armor.size * MIN_TRANSLUCENT_RESTORED_FRACTION) failures += "armor mostly not restored: $evidence"
                } else if (restored < armor.size * REQUIRED_RESTORED_FRACTION) {
                    failures += "armor not restored with LIGHT_BLUE: $evidence"
                }
                if (leaked != 0) failures += "armor colored while only RED unlocked: $evidence"
                if (body.size < REQUIRED_BODY_PIXELS) failures += "too few body pixels: $evidence"
                if (bodyChanged > body.size * MAX_BODY_CHANGED_FRACTION) failures += "non-armor pixels changed by armor: $evidence"
            }

            context.setScreen { null }
            context.waitForScreen(null)
        }
        context.waitForScreen(TitleScreen::class.java)
        check(failures.isEmpty()) { failures.joinToString("; ") }
    }

    private fun probeRegion(image: BufferedImage) = PixelRegion(
        EquipmentEntityProbeScreen.left(image.width),
        EquipmentEntityProbeScreen.top(image.height),
        EquipmentEntityProbeScreen.WIDTH,
        EquipmentEntityProbeScreen.HEIGHT,
    )

    private fun playerRegion(image: BufferedImage): PixelRegion {
        val left = (image.width - INVENTORY_WIDTH) / 2
        val top = (image.height - INVENTORY_HEIGHT) / 2
        return PixelRegion(left + PLAYER_X, top + PLAYER_Y, PLAYER_WIDTH, PLAYER_HEIGHT)
    }

    /** Chromatic pixels that exist only with the armor on: the diamond armor texels. */
    private fun armorPixels(bare: BufferedImage, original: BufferedImage, region: PixelRegion): List<PixelEvidence> = buildList {
        for (y in region.top until region.top + region.height) {
            for (x in region.left until region.left + region.width) {
                val without = Rgb.fromArgb(bare.getRGB(x, y))
                val with = Rgb.fromArgb(original.getRGB(x, y))
                if (with.channelSpread >= MIN_CHROMA && with.maxChannelDifference(without) >= MIN_ARMOR_DIFFERENCE) {
                    add(PixelEvidence(x, y, with, without))
                }
            }
        }
    }

    /** Player pixels with identical scene color in every unfiltered capture: body texels not covered by equipment. */
    private fun bodyPixels(stableCaptures: List<BufferedImage>, region: PixelRegion, minChroma: Int): List<PixelEvidence> = buildList {
        for (y in region.top until region.top + region.height) {
            for (x in region.left until region.left + region.width) {
                val colors = stableCaptures.map { Rgb.fromArgb(it.getRGB(x, y)) }
                val first = colors.first()
                val visible = first.channelSpread >= minChroma && maxOf(first.red, first.green, first.blue) >= MIN_BODY_VALUE
                val stable = colors.all { it.maxChannelDifference(first) <= BODY_TOLERANCE }
                if (visible && stable) add(PixelEvidence(x, y, first, first))
            }
        }
    }

    private data class PixelRegion(val left: Int, val top: Int, val width: Int, val height: Int)

    private data class Scenario(val name: String, val enchanted: Boolean, val translucent: Boolean, val minBodyChroma: Int)

    companion object {
        private const val PROBE_ENTITY_ID = 1_000_000
        private const val DYE_COUNT = 16
        private const val ALL_COLORS = 65535
        private const val RENDER_TICKS = 3
        private const val INVENTORY_WIDTH = 176
        private const val INVENTORY_HEIGHT = 166
        private const val PLAYER_X = 26
        private const val PLAYER_Y = 8
        private const val PLAYER_WIDTH = 49
        private const val PLAYER_HEIGHT = 70
        private const val GRAYSCALE_TOLERANCE = 8
        private const val MIN_CHROMA = 30
        private const val MIN_BODY_VALUE = 3
        private const val MIN_ARMOR_DIFFERENCE = 40
        private const val BODY_TOLERANCE = 2
        private const val RESTORED_RATIO = 0.8
        private const val REQUIRED_RESTORED_FRACTION = 0.95
        private const val REQUIRED_ARMOR_PIXELS = 100
        private const val REQUIRED_BODY_PIXELS = 4
        private const val REQUIRED_OPEN_ARMOR_PIXELS = 50
        private const val MIN_TRANSLUCENT_RESTORED_FRACTION = 0.7
        private const val MAX_BODY_CHANGED_FRACTION = 0.02
        private val SCENARIOS = listOf(
            Scenario("plain", enchanted = false, translucent = false, minBodyChroma = 5),
            Scenario("glint", enchanted = true, translucent = false, minBodyChroma = 5),
            Scenario("translucent", enchanted = false, translucent = true, minBodyChroma = 0),
        )
        private val ARMOR = listOf(
            EquipmentSlot.HEAD to Items.DIAMOND_HELMET,
            EquipmentSlot.CHEST to Items.DIAMOND_CHESTPLATE,
            EquipmentSlot.LEGS to Items.DIAMOND_LEGGINGS,
            EquipmentSlot.FEET to Items.DIAMOND_BOOTS,
        )
    }
}
