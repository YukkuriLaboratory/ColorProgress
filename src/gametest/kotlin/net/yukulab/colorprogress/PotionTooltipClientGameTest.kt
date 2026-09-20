package net.yukulab.colorprogress

import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext
import net.fabricmc.fabric.api.client.item.v1.ItemTooltipCallback
import net.minecraft.core.component.DataComponents
import net.minecraft.network.chat.Component
import net.minecraft.network.chat.contents.TranslatableContents
import net.minecraft.world.item.Item
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items
import net.minecraft.world.item.TooltipFlag
import net.minecraft.world.item.alchemy.PotionContents
import org.apache.commons.lang3.function.FailableConsumer
import java.util.Optional

class PotionTooltipClientGameTest : FabricClientGameTest {
    override fun runTest(context: ClientGameTestContext) {
        context.worldBuilder().create().use { singleplayer ->
            context.waitTick()
            singleplayer.connection.waitForClientboundPackets()
            verifyTooltips(context)
        }
    }

    private fun verifyTooltips(context: ClientGameTestContext) {
        context.runOnClient(
            FailableConsumer { client ->
                val originalLanguage = client.languageManager.selected
                val originalOption = client.options.languageCode
                try {
                    for (language in listOf("en_us", "ja_jp")) {
                        client.languageManager.selected = language
                        client.options.languageCode = language
                        client.languageManager.onResourceManagerReload(client.resourceManager)
                        val stack = ItemStack(Items.POTION)
                        for ((rgb, name) in listOf(0xB02E26 to "red", 0x3C44AA to "blue", 0xB02E26 to "red")) {
                            stack.set(
                                DataComponents.POTION_CONTENTS,
                                PotionContents(Optional.empty(), Optional.of(rgb), emptyList(), Optional.empty()),
                            )
                            val lines = mutableListOf<Component>()
                            ItemTooltipCallback.EVENT.invoker().getTooltip(stack, Item.TooltipContext.EMPTY, TooltipFlag.NORMAL, lines)
                            val color = lines.last()
                            check((color.contents as? TranslatableContents)?.key == "color.minecraft.$name") {
                                "Potion tooltip must follow contents: $language rgb=$rgb lines=$lines"
                            }
                            val expected = when {
                                language == "en_us" && name == "red" -> "Red"
                                language == "en_us" -> "Blue"
                                name == "red" -> "赤色"
                                else -> "青色"
                            }
                            check(color.string == expected) { "Expected $expected, got ${color.string}" }
                            println(
                                "Potion tooltip evidence: language=$language rgb=${rgb.toString(16)} " +
                                    "key=color.minecraft.$name text=${color.string}",
                            )
                        }
                    }
                } finally {
                    client.languageManager.selected = originalLanguage
                    client.options.languageCode = originalOption
                    client.languageManager.onResourceManagerReload(client.resourceManager)
                }
            },
        )
    }
}
