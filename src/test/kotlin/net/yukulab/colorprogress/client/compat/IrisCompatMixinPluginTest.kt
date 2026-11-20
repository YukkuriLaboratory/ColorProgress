package net.yukulab.colorprogress.client.compat

import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.objectweb.asm.Opcodes
import org.objectweb.asm.tree.ClassNode
import org.objectweb.asm.tree.MethodInsnNode
import org.objectweb.asm.tree.MethodNode

class IrisCompatMixinPluginTest {
    private val patchVanilla = "(Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;" +
        "Ljava/lang/String;Lnet/irisshaders/iris/gl/blending/AlphaTest;ZZZLnet/irisshaders/iris/gl/state/ShaderAttributeInputs;" +
        "Lit/unimi/dsi/fastutil/objects/Object2ObjectMap;Ljava/util/Set;)Ljava/util/Map;"
    private val prepare = "(Ljava/util/function/Function;Lcom/mojang/blaze3d/vertex/PoseStack\$Pose;)V"
    private val cache = "net/caffeinemc/mods/sodium/client/render/frapi/render/ExtendedBlockModelFeatureRenderer\$BufferCache"

    private fun shaderCreator(
        name: String = "create",
        desc: String = "(Lnet/irisshaders/iris/pipeline/WorldRenderingPipeline;Ljava/lang/String;)V",
        access: Int = Opcodes.ACC_PUBLIC or Opcodes.ACC_STATIC,
        owner: String = "net/irisshaders/iris/pipeline/transform/TransformPatcher",
        call: String = patchVanilla,
    ): ClassNode {
        val node = ClassNode()
        val method = MethodNode(access, name, desc, null, null)
        method.instructions.add(MethodInsnNode(Opcodes.INVOKESTATIC, owner, "patchVanilla", call, false))
        node.methods.add(method)
        return node
    }

    private fun renderer(
        name: String = "buildGroup",
        owner: String = cache,
        call: String = prepare,
        opcode: Int = Opcodes.INVOKEVIRTUAL,
    ): ClassNode {
        val node = ClassNode()
        val method = MethodNode(Opcodes.ACC_PROTECTED, name, "()V", null, null)
        method.instructions.add(MethodInsnNode(opcode, owner, "prepare", call, false))
        node.methods.add(method)
        return node
    }

    @Test
    fun `the known Iris shader creator is supported`() {
        assertTrue(IrisCompatMixinPlugin.supportsLeash(shaderCreator()))
    }

    @Test
    fun `a changed Iris shader creator disables the leash hook`() {
        assertFalse(IrisCompatMixinPlugin.supportsLeash(ClassNode()))
        assertFalse(IrisCompatMixinPlugin.supportsLeash(shaderCreator(name = "createShadow")))
        assertFalse(IrisCompatMixinPlugin.supportsLeash(shaderCreator(desc = "()V")))
        assertFalse(IrisCompatMixinPlugin.supportsLeash(shaderCreator(access = Opcodes.ACC_PUBLIC)))
        assertFalse(IrisCompatMixinPlugin.supportsLeash(shaderCreator(owner = "net/irisshaders/iris/pipeline/transform/Other")))
        assertFalse(IrisCompatMixinPlugin.supportsLeash(shaderCreator(call = "()V")))
    }

    @Test
    fun `the known block model renderers are supported`() {
        assertTrue(IrisCompatMixinPlugin.supportsBuildGroup(renderer(), cache))
    }

    @Test
    fun `a changed block model renderer disables the frame hook`() {
        assertFalse(IrisCompatMixinPlugin.supportsBuildGroup(ClassNode(), cache))
        assertFalse(IrisCompatMixinPlugin.supportsBuildGroup(renderer(name = "buildAll"), cache))
        assertFalse(IrisCompatMixinPlugin.supportsBuildGroup(renderer(owner = "other/Cache"), cache))
        assertFalse(IrisCompatMixinPlugin.supportsBuildGroup(renderer(call = "()V"), cache))
        assertFalse(IrisCompatMixinPlugin.supportsBuildGroup(renderer(opcode = Opcodes.INVOKESTATIC), cache))
    }
}
