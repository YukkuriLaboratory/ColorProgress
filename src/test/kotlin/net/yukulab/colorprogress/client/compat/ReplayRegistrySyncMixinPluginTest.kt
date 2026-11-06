package net.yukulab.colorprogress.client.compat

import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.objectweb.asm.Opcodes
import org.objectweb.asm.tree.ClassNode
import org.objectweb.asm.tree.MethodInsnNode
import org.objectweb.asm.tree.MethodNode

class ReplayRegistrySyncMixinPluginTest {
    @Test
    fun knownFabricHandlerIsSupported() {
        assertTrue(ReplayRegistrySyncMixinPlugin.supports(handler()))
    }

    @Test
    fun removedReceiveMethodDisablesCompatibility() {
        assertFalse(ReplayRegistrySyncMixinPlugin.supports(ClassNode()))
    }

    @Test
    fun changedDescriptorDisablesCompatibility() {
        val target = handler()
        target.methods.first().desc = "()V"
        assertFalse(ReplayRegistrySyncMixinPlugin.supports(target))
    }

    @Test
    fun removedExecuteHookDisablesCompatibility() {
        val target = handler()
        target.methods.first().instructions.clear()
        assertFalse(ReplayRegistrySyncMixinPlugin.supports(target))
    }

    @Test
    fun changedLambdaArgumentsDisableCompatibility() {
        val target = handler()
        target.methods.last().desc = "()V"
        assertFalse(ReplayRegistrySyncMixinPlugin.supports(target))
    }

    @Test
    fun renamedLambdaDisablesCompatibility() {
        val target = handler()
        target.methods.last().name = "lambda\$receivePacket\$1"
        assertFalse(ReplayRegistrySyncMixinPlugin.supports(target))
    }

    @Test
    fun nonStaticReceiveDisablesCompatibility() {
        val target = handler()
        target.methods.first().access = Opcodes.ACC_PUBLIC
        assertFalse(ReplayRegistrySyncMixinPlugin.supports(target))
    }

    private fun handler(): ClassNode {
        val target = ClassNode()
        val method = MethodNode(
            Opcodes.ACC_PUBLIC or Opcodes.ACC_STATIC,
            "receivePacket",
            "(Lnet/fabricmc/fabric/impl/registry/sync/packet/RegistrySyncPayload;" +
                "Lnet/fabricmc/fabric/api/client/networking/v1/ClientConfigurationNetworking\$Context;)V",
            null,
            null,
        )
        method.instructions.add(
            MethodInsnNode(
                Opcodes.INVOKEVIRTUAL,
                "net/minecraft/client/Minecraft",
                "execute",
                "(Ljava/lang/Runnable;)V",
                false,
            ),
        )
        target.methods.add(method)
        val apply = MethodNode(Opcodes.ACC_PRIVATE or Opcodes.ACC_STATIC, "lambda\$receivePacket\$0", method.desc, null, null)
        apply.instructions.add(
            MethodInsnNode(
                Opcodes.INVOKEINTERFACE,
                "net/fabricmc/fabric/api/networking/v1/PacketSender",
                "sendPacket",
                "(Lnet/minecraft/network/protocol/common/custom/CustomPacketPayload;)V",
                true,
            ),
        )
        target.methods.add(apply)
        return target
    }
}
