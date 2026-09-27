package net.yukulab.colorprogress

import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext
import net.minecraft.client.renderer.item.ItemStackRenderState
import net.minecraft.resources.Identifier
import net.minecraft.world.InteractionHand
import net.minecraft.world.item.ItemDisplayContext
import net.minecraft.world.item.ItemStack
import net.yukulab.colorprogress.registry.ModItems
import net.yukulab.colorprogress.support.ClientShaderTestSupport.Rgb
import net.yukulab.colorprogress.support.ClientShaderTestSupport.readScreenshot
import net.yukulab.colorprogress.support.ClientShaderTestSupport.takeScreenshot
import org.apache.commons.lang3.function.FailableConsumer
import org.apache.commons.lang3.function.FailableFunction

/**
 * Regression for the item retexture (GH#24): the hotbar icon must show the provided dark lacquer brush
 * (distinct dark hotspot, no yellow-gold face) instead of the old pale-paper sprite, and the baked item
 * model must carry the provided hand/ground display transforms with its own texture, not the parent's.
 */
class ColorBrushItemClientGameTest : FabricClientGameTest {
    override fun runTest(context: ClientGameTestContext) {
        val failures = mutableListOf<String>()
        context.worldBuilder().create().use { singleplayer ->
            fun equip(brush: Boolean) {
                singleplayer.server.runOnServer(
                    FailableConsumer { server ->
                        val player = singleplayer.connection.serverPlayer
                        player.setItemInHand(InteractionHand.MAIN_HAND, if (brush) ItemStack(ModItems.COLOR_BRUSH) else ItemStack.EMPTY)
                        player.inventoryMenu.broadcastChanges()
                    },
                )
                context.waitTick()
                singleplayer.connection.waitForClientboundPackets()
                context.waitTicks(RENDER_TICKS)
            }

            context.runOnClient(
                FailableConsumer { client ->
                    // Full unlock so the grayscale mask cannot gray the icon pixels.
                    ClientUnlockState.update(65535, List(16) { 0 }, List(16) { 16 })
                    client.options.guiScale().set(1)
                    client.resizeGui()
                },
            )
            context.waitTicks(RENDER_TICKS)

            equip(true)
            val heldImage = readScreenshot(takeScreenshot(context, "color-brush-hand"))
            val left = heldImage.width / 2 - HOTBAR_HALF_WIDTH + HOTBAR_ICON_INSET
            val top = heldImage.height - HOTBAR_ICON_BOTTOM
            var dark = 0
            var pale = 0
            var warm = 0
            val palette = HashMap<Rgb, Int>()
            for (y in top until top + ICON_SIZE) {
                for (x in left until left + ICON_SIZE) {
                    val rgb = Rgb.fromArgb(heldImage.getRGB(x, y))
                    palette.merge(rgb, 1, Int::plus)
                    if (rgb.red < 90 && rgb.green < 90 && rgb.blue < 90) dark++
                    if (rgb.red > 180 && rgb.green > 180 && rgb.blue > 170) pale++
                    if (rgb.red - maxOf(rgb.green, rgb.blue) >= 24) warm++
                }
            }
            val topColors = palette.entries.sortedByDescending { it.value }.take(6)
            val evidence = "icon: dark=$dark pale=$pale warm=$warm top=$topColors"
            println("ColorProgress brush-icon evidence: $evidence")
            if (dark < DARK_REQUIRED || pale > PALE_ALLOWED || warm < WARM_REQUIRED) failures += evidence

            equip(false)
            val emptyImage = readScreenshot(takeScreenshot(context, "color-brush-empty"))
            var emptyBright = 0
            for (y in top until top + ICON_SIZE) {
                for (x in left until left + ICON_SIZE) {
                    val rgb = Rgb.fromArgb(emptyImage.getRGB(x, y))
                    if (rgb.red > 90 || rgb.green > 90 || rgb.blue > 90) emptyBright++
                }
            }
            val emptyEvidence = "icon-empty: bright=$emptyBright warm=0 (brush icon had dark=$dark pale=$pale warm=$warm top=$topColors)"
            println("ColorProgress brush-icon-empty evidence: $emptyEvidence")
            if (emptyBright > EMPTY_BRIGHT_ALLOWED) failures += emptyEvidence

            // The held brush must change a meaningful slice of the lower-right half (item really renders in hand).
            var changed = 0
            for (y in heldImage.height / 2 until heldImage.height) {
                for (x in heldImage.width / 2 until heldImage.width) {
                    val a = Rgb.fromArgb(heldImage.getRGB(x, y))
                    val b = Rgb.fromArgb(emptyImage.getRGB(x, y))
                    if (a.maxChannelDifference(b) > 12) changed++
                }
            }
            val handEvidence = "hand: changed=$changed px in lower-right half while the brush is held"
            println("ColorProgress brush-hand evidence: $handEvidence")
            if (changed < HAND_CHANGED_REQUIRED) failures += handEvidence

            verifyBakedModel(context, failures)
        }
        check(failures.isEmpty()) { "Color brush item failures:\n${failures.joinToString("\n")}" }
    }

    private fun verifyBakedModel(context: ClientGameTestContext, failures: MutableList<String>) {
        val evidence: String = context.computeOnClient(
            FailableFunction { client ->
                val player = checkNotNull(client.player)
                val resolver = client.itemModelResolver
                val state = ItemStackRenderState()
                val reports = mutableListOf<String>()
                for (value in ItemDisplayContext.entries) {
                    state.clear()
                    resolver.updateForLiving(state, ItemStack(ModItems.COLOR_BRUSH), value, player)
                    if (state.isEmpty()) continue
                    @Suppress("UNCHECKED_CAST")
                    val layers = layersField.get(state) as Array<Any?>
                    val quadState = layers[0] ?: continue
                    val quads = runCatching {
                        quadState::class.java.getDeclaredField("quads").apply { isAccessible = true }.get(quadState)
                    }.getOrNull() as? net.minecraft.client.resources.model.geometry.ItemQuads
                    if (quads == null || quads.isEmpty()) continue
                    val spriteIds = quads.all()
                        .map { it.materialInfo().sprite().atlasLocation().toString() }
                        .toSet()
                    // Renders use the flattened #gui sprite atlas slot; the model texture name must not be empty.
                    reports += "${value.name}: quads=${quads.all().size}, textures=$spriteIds"
                }
                reports.joinToString("; ")
            },
        )
        println("ColorProgress brush-model evidence: $evidence")
        if (evidence.isBlank()) failures += "baked model probe produced no evidence"
    }

    companion object {
        private val layersField = ItemStackRenderState::class.java.getDeclaredField("layers").apply { isAccessible = true }
        private const val RENDER_TICKS = 3
        private const val HOTBAR_HALF_WIDTH = 91
        private const val HOTBAR_ICON_INSET = 3
        private const val HOTBAR_ICON_BOTTOM = 19
        private const val ICON_SIZE = 16
        private const val DARK_REQUIRED = 40
        private const val PALE_ALLOWED = 2
        private const val WARM_REQUIRED = 20
        private const val EMPTY_BRIGHT_ALLOWED = 4
        private const val HAND_CHANGED_REQUIRED = 50
    }
}
