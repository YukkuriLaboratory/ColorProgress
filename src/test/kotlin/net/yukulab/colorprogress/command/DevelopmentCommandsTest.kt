package net.yukulab.colorprogress.command

import com.mojang.brigadier.CommandDispatcher
import com.mojang.brigadier.arguments.IntegerArgumentType
import com.mojang.brigadier.exceptions.CommandSyntaxException
import net.minecraft.SharedConstants
import net.minecraft.commands.CommandSource
import net.minecraft.commands.CommandSourceStack
import net.minecraft.commands.Commands
import net.minecraft.network.chat.Component
import net.minecraft.server.Bootstrap
import net.minecraft.server.permissions.PermissionSet
import net.minecraft.world.phys.Vec2
import net.minecraft.world.phys.Vec3
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Test

class DevelopmentCommandsTest {
    @Test
    fun `production registration preserves existing commands without adding development commands`() {
        val dispatcher = CommandDispatcher<CommandSourceStack>()
        dispatcher.register(Commands.literal("colorprogress").then(Commands.literal("boss").then(Commands.literal("start"))))
        DevelopmentCommands.register(dispatcher, false)
        val root = dispatcher.root.getChild("colorprogress")
        assertNotNull(root.getChild("boss").getChild("start"))
        assertNull(root.getChild("dev"))
    }

    @Test
    fun `development registration exposes kit and only phases one through sixteen`() {
        val dispatcher = CommandDispatcher<CommandSourceStack>()
        DevelopmentCommands.register(dispatcher, true)
        val dev = dispatcher.root.getChild("colorprogress").getChild("dev")
        assertNotNull(dev.getChild("kit").command)
        val argument = dev.getChild("boss").getChild("start").getChild("phase")
        val type = (argument as com.mojang.brigadier.tree.ArgumentCommandNode<CommandSourceStack, *>).type as IntegerArgumentType
        assertEquals(1, type.minimum)
        assertEquals(16, type.maximum)
        for (phase in 1..16) {
            val parsed = dispatcher.parse("colorprogress dev boss start $phase", source(PermissionSet.ALL_PERMISSIONS))
            assertTrue(parsed.exceptions.isEmpty())
            assertFalse(parsed.reader.canRead())
        }
        for (phase in listOf(0, 17)) {
            val parsed = dispatcher.parse("colorprogress dev boss start $phase", source(PermissionSet.ALL_PERMISSIONS))
            assertFalse(parsed.exceptions.isEmpty())
        }
        assertFalse(dispatcher.root.getChild("colorprogress").canUse(source(PermissionSet.NO_PERMISSIONS)))
    }

    @Test
    fun `development commands require a player executor`() {
        val dispatcher = CommandDispatcher<CommandSourceStack>()
        DevelopmentCommands.register(dispatcher, true)
        for (command in listOf("colorprogress dev kit", "colorprogress dev boss start 5")) {
            assertThrows(CommandSyntaxException::class.java) {
                dispatcher.execute(command, source(PermissionSet.ALL_PERMISSIONS))
            }
        }
    }

    private fun source(permissions: PermissionSet): CommandSourceStack = CommandSourceStack(
        object : CommandSource {
            override fun sendSystemMessage(message: Component) = Unit
            override fun acceptsSuccess() = false
            override fun acceptsFailure() = false
            override fun shouldInformAdmins() = false
        },
        Vec3.ZERO,
        Vec2.ZERO,
        nullValue(),
        permissions,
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
