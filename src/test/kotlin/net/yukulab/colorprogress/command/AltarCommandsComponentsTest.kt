package net.yukulab.colorprogress.command

import com.mojang.brigadier.CommandDispatcher
import com.mojang.brigadier.exceptions.CommandSyntaxException
import net.minecraft.SharedConstants
import net.minecraft.commands.CommandSource
import net.minecraft.commands.CommandSourceStack
import net.minecraft.commands.Commands
import net.minecraft.core.registries.BuiltInRegistries
import net.minecraft.network.chat.Component
import net.minecraft.network.chat.contents.TranslatableContents
import net.minecraft.resources.Identifier
import net.minecraft.server.Bootstrap
import net.minecraft.server.permissions.PermissionSet
import net.minecraft.world.item.DyeColor
import net.minecraft.world.phys.Vec2
import net.minecraft.world.phys.Vec3
import net.yukulab.colorprogress.color.ColorOverrides
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Test

class AltarCommandsComponentsTest {
    private val messages = mutableListOf<Component>()

    @AfterEach
    fun clearOverrides() {
        ColorOverrides.applySynced(emptyMap())
    }

    @Test
    fun `query message uses encodable translatable arguments`() {
        execute("colorprogress color query minecraft:diamond_sword")

        assertAllowedArguments()
    }

    @Test
    fun `override success message uses encodable translatable arguments`() {
        execute("colorprogress color override minecraft:diamond_sword red")

        assertAllowedArguments()
    }

    @Test
    fun `remove messages use encodable translatable arguments`() {
        ColorOverrides.set(BuiltInRegistries.ITEM.getKey(net.minecraft.world.item.Items.DIAMOND_SWORD), DyeColor.RED)
        execute("colorprogress color remove minecraft:diamond_sword")
        execute("colorprogress color remove minecraft:stone")

        assertAllowedArguments()
    }

    @Test
    fun `list messages use encodable translatable arguments`() {
        ColorOverrides.applySynced(mapOf(BuiltInRegistries.ITEM.getKey(net.minecraft.world.item.Items.DIAMOND_SWORD) to DyeColor.RED))
        execute("colorprogress color list")

        assertAllowedArguments()
    }

    @Test
    fun `block-only ids can be overridden and queried`() {
        val tallSeagrass = Identifier.withDefaultNamespace("tall_seagrass")
        execute("colorprogress color override minecraft:tall_seagrass red")
        assertEquals(DyeColor.RED, ColorOverrides.colorFor(tallSeagrass))
        execute("colorprogress color remove minecraft:tall_seagrass")
        assertNull(ColorOverrides.colorFor(tallSeagrass))
        messages.clear()

        execute("colorprogress color query minecraft:cave_vines")

        val queries = messages.flatMap(::translatableContents)
        assertEquals(
            listOf(listOf("minecraft:cave_vines", "orange")),
            queries.filter { it.key == "commands.colorprogress.color.query" }.map { contents -> contents.args.take(2).map(Any::toString) },
        )
        assertEquals(0, queries.count { it.key == "commands.colorprogress.color.query.state" }, "no berries split any more")
        assertAllowedArguments()
    }

    @Test
    fun `unknown ids are rejected as a command error`() {
        assertThrows(CommandSyntaxException::class.java) {
            dispatcher().execute("colorprogress color override minecraft:not_a_real_block red", commandSource())
        }
    }

    private fun execute(command: String) {
        try {
            dispatcher().execute(command, commandSource())
        } catch (_: NullPointerException) {
        }
    }

    private fun assertAllowedArguments() {
        val translatables = messages.flatMap(::translatableContents)
        assertTrue(translatables.isNotEmpty(), "No translatable message was captured")
        translatables.flatMap { it.args.asList() }.forEach { argument ->
            assertTrue(
                argument is Component || TranslatableContents.isAllowedPrimitiveArgument(argument),
                "Disallowed translatable argument type: ${argument.javaClass.name}",
            )
        }
    }

    private fun translatableContents(component: Component): List<TranslatableContents> = buildList {
        (component.contents as? TranslatableContents)?.let(::add)
        component.siblings.flatMapTo(this, ::translatableContents)
    }

    private fun dispatcher(): CommandDispatcher<CommandSourceStack> = CommandDispatcher<CommandSourceStack>().apply {
        register(Commands.literal("colorprogress").then(AltarCommands.colorCommands()))
    }

    private fun commandSource(): CommandSourceStack = CommandSourceStack(
        object : CommandSource {
            override fun sendSystemMessage(message: Component) {
                messages += message
            }

            override fun acceptsSuccess() = true

            override fun acceptsFailure() = true

            override fun shouldInformAdmins() = false
        },
        Vec3.ZERO,
        Vec2.ZERO,
        nullValue(),
        PermissionSet.ALL_PERMISSIONS,
        Component.literal("test"),
        nullValue(),
    )

    @Suppress("UNCHECKED_CAST")
    private fun <T> nullValue(): T = null as T

    companion object {
        @BeforeAll
        @JvmStatic
        fun beforeAll() {
            SharedConstants.tryDetectVersion()
            Bootstrap.bootStrap()
        }
    }
}
