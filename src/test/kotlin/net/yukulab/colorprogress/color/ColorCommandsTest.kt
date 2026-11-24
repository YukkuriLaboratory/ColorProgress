package net.yukulab.colorprogress.color

import com.mojang.brigadier.CommandDispatcher
import com.mojang.brigadier.exceptions.CommandSyntaxException
import net.minecraft.SharedConstants
import net.minecraft.commands.CommandSourceStack
import net.minecraft.commands.Commands
import net.minecraft.resources.Identifier
import net.minecraft.server.Bootstrap
import net.minecraft.world.item.DyeColor
import net.yukulab.colorprogress.command.AltarCommands
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Test

class ColorCommandsTest {
    companion object {
        @BeforeAll
        @JvmStatic
        fun beforeAll() {
            SharedConstants.tryDetectVersion()
            Bootstrap.bootStrap()
        }
    }

    private fun dispatcher(): CommandDispatcher<CommandSourceStack> = CommandDispatcher<CommandSourceStack>().apply {
        register(Commands.literal("colorprogress").then(AltarCommands.colorCommands()))
    }

    @Test
    fun `target argument accepts item and block-only ids rejects unknown ids and completes both registries`() {
        val dispatcher = dispatcher()
        for (id in listOf("minecraft:diamond_sword", "minecraft:tall_seagrass", "minecraft:cave_vines_plant")) {
            val valid = dispatcher.parse("colorprogress color query $id", null)
            assertTrue(valid.exceptions.isEmpty(), id)
            assertFalse(valid.reader.canRead(), id)
            assertEquals(Identifier.parse(id), AltarCommands.requireKnownTarget(Identifier.parse(id)))
        }
        assertThrows(CommandSyntaxException::class.java) {
            AltarCommands.requireKnownTarget(Identifier.parse("minecraft:not_a_real_item"))
        }
        val items = dispatcher.getCompletionSuggestions(
            dispatcher.parse("colorprogress color query minecraft:diamond", null),
        ).join().list.map { it.text }
        assertTrue("minecraft:diamond_sword" in items)
        val blocks = dispatcher.getCompletionSuggestions(
            dispatcher.parse("colorprogress color remove minecraft:tall_sea", null),
        ).join().list.map { it.text }
        assertTrue("minecraft:tall_seagrass" in blocks)
    }

    @Test
    fun `override suggests exactly the sixteen dye names`() {
        val dispatcher = dispatcher()
        val suggestions = dispatcher.getCompletionSuggestions(
            dispatcher.parse("colorprogress color override minecraft:diamond_sword ", null),
        ).join().list.map { it.text }.toSet()
        assertEquals(DyeColor.VALUES.map(DyeColor::getName).toSet(), suggestions)
    }
}
