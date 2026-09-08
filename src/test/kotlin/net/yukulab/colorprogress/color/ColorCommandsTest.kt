package net.yukulab.colorprogress.color

import com.mojang.brigadier.CommandDispatcher
import net.minecraft.SharedConstants
import net.minecraft.commands.CommandBuildContext
import net.minecraft.commands.CommandSourceStack
import net.minecraft.commands.Commands
import net.minecraft.core.HolderLookup
import net.minecraft.core.registries.BuiltInRegistries
import net.minecraft.server.Bootstrap
import net.minecraft.world.flag.FeatureFlags
import net.minecraft.world.item.DyeColor
import net.yukulab.colorprogress.command.AltarCommands
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Test
import java.util.stream.Stream

class ColorCommandsTest {
    companion object {
        @BeforeAll
        @JvmStatic
        fun beforeAll() {
            SharedConstants.tryDetectVersion()
            Bootstrap.bootStrap()
        }
    }

    private fun dispatcher(): CommandDispatcher<CommandSourceStack> {
        val provider = HolderLookup.Provider.create(Stream.of(BuiltInRegistries.ITEM))
        val context = CommandBuildContext.simple(provider, FeatureFlags.VANILLA_SET)
        return CommandDispatcher<CommandSourceStack>().apply {
            register(Commands.literal("colorprogress").then(AltarCommands.colorCommands(context)))
        }
    }

    @Test
    fun `registry argument accepts namespaced items rejects unknown items and completes namespace`() {
        val dispatcher = dispatcher()
        val valid = dispatcher.parse("colorprogress color query minecraft:diamond_sword", null)
        assertTrue(valid.exceptions.isEmpty())
        assertFalse(valid.reader.canRead())
        val invalid = dispatcher.parse("colorprogress color query minecraft:not_a_real_item", null)
        assertFalse(invalid.exceptions.isEmpty())
        val suggestions = dispatcher.getCompletionSuggestions(
            dispatcher.parse("colorprogress color query minecraft:diamond", null),
        ).join().list.map { it.text }
        assertTrue("minecraft:diamond_sword" in suggestions)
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
