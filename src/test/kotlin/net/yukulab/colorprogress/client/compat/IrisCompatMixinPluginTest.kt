package net.yukulab.colorprogress.client.compat

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.objectweb.asm.ClassReader
import org.objectweb.asm.Opcodes
import org.objectweb.asm.tree.ClassNode
import org.objectweb.asm.tree.MethodInsnNode
import org.objectweb.asm.tree.MethodNode
import org.objectweb.asm.tree.TypeInsnNode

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

    private val submitType = "net/fabricmc/fabric/api/client/renderer/v1/render/submit/ExtendedBlockModelSubmit"
    private val submitInit = "(Lcom/mojang/blaze3d/vertex/PoseStack\$Pose;Ljava/util/function/Function;Ljava/util/List;" +
        "Lnet/fabricmc/fabric/api/client/renderer/v1/mesh/Mesh;[IIIILcom/mojang/blaze3d/vertex/PoseStack\$Pose;)V"
    private val buildGroupDesc = "(Lnet/minecraft/client/renderer/feature/FeatureFrameContext;Ljava/util/List;)V"

    private fun renderer(
        name: String = "buildGroup",
        desc: String = buildGroupDesc,
        access: Int = Opcodes.ACC_PROTECTED,
        owner: String = cache,
        call: String = prepare,
        opcode: Int = Opcodes.INVOKEVIRTUAL,
        cast: String? = submitType,
    ): ClassNode {
        val node = ClassNode()
        val method = MethodNode(access, name, desc, null, null)
        if (cast != null) {
            method.instructions.add(TypeInsnNode(Opcodes.CHECKCAST, cast))
        }
        method.instructions.add(MethodInsnNode(opcode, owner, "prepare", call, false))
        node.methods.add(method)
        return node
    }

    private fun submitRecord(desc: String = submitInit, access: Int = Opcodes.ACC_FINAL or Opcodes.ACC_SUPER): ClassNode {
        val node = ClassNode()
        node.access = access
        node.methods.add(MethodNode(Opcodes.ACC_PUBLIC, "<init>", desc, null, null))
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
        assertFalse(IrisCompatMixinPlugin.supportsBuildGroup(renderer(desc = "()V"), cache))
        assertFalse(IrisCompatMixinPlugin.supportsBuildGroup(renderer(access = Opcodes.ACC_PROTECTED or Opcodes.ACC_STATIC), cache))
        assertFalse(IrisCompatMixinPlugin.supportsBuildGroup(renderer(cast = null), cache))
        assertFalse(IrisCompatMixinPlugin.supportsBuildGroup(renderer(cast = "other/Submit"), cache))
    }

    private fun mixins(submit: Boolean, indigo: Boolean, sodium: Boolean) = mapOf(
        "ExtendedBlockModelSubmitMixin" to submit,
        "IndigoBlockModelBuildMixin" to indigo,
        "SodiumBlockModelBuildMixin" to sodium,
    )

    @Test
    fun `the capture and the backends are only enabled together`() {
        assertEquals(mixins(true, true, true), IrisCompatMixinPlugin.blockModelMixins(true, true, true))
        assertEquals(mixins(true, true, false), IrisCompatMixinPlugin.blockModelMixins(true, true, false))
        assertEquals(mixins(true, false, true), IrisCompatMixinPlugin.blockModelMixins(true, false, true))
        // A backend without the capture, or the capture without any backend, enables nothing
        assertEquals(mixins(false, false, false), IrisCompatMixinPlugin.blockModelMixins(false, true, true))
        assertEquals(mixins(false, false, false), IrisCompatMixinPlugin.blockModelMixins(true, false, false))
        assertEquals(mixins(false, false, false), IrisCompatMixinPlugin.blockModelMixins(false, false, false))
    }

    @Test
    fun `the known submit record is supported and a changed one disables the capture`() {
        assertTrue(IrisCompatMixinPlugin.supportsSubmitCapture(submitRecord()))
        assertFalse(IrisCompatMixinPlugin.supportsSubmitCapture(ClassNode()))
        assertFalse(IrisCompatMixinPlugin.supportsSubmitCapture(submitRecord(desc = "()V")))
        assertFalse(IrisCompatMixinPlugin.supportsSubmitCapture(submitRecord(desc = submitInit.replace("[IIII", "[III"))))
        assertFalse(IrisCompatMixinPlugin.supportsSubmitCapture(submitRecord(access = Opcodes.ACC_INTERFACE or Opcodes.ACC_ABSTRACT)))
    }

    private val submit = "net/minecraft/client/renderer/feature/MovingBlockFeatureRenderer\$Submit"
    private val buildGroup = "(Lnet/minecraft/client/renderer/feature/FeatureFrameContext;Ljava/util/List;)V"
    private val movingBlockState = "()Lnet/minecraft/client/renderer/block/MovingBlockRenderState;"
    private val vertexBuilder = "(Lnet/minecraft/client/renderer/rendertype/RenderType;)Lcom/mojang/blaze3d/vertex/VertexConsumer;"

    private fun movingBlockRenderer(
        name: String = "buildGroup",
        desc: String = buildGroup,
        owner: String = submit,
        call: String = movingBlockState,
        opcode: Int = Opcodes.INVOKEVIRTUAL,
    ): ClassNode {
        val node = ClassNode()
        val method = MethodNode(Opcodes.ACC_PROTECTED, name, desc, null, null)
        method.instructions.add(MethodInsnNode(opcode, owner, "movingBlockRenderState", call, false))
        node.methods.add(method)
        return node
    }

    private fun vertexBuilderOwner(
        name: String = "getVertexBuilder",
        desc: String = vertexBuilder,
        access: Int = Opcodes.ACC_PROTECTED or
            Opcodes.ACC_FINAL,
    ): ClassNode {
        val node = ClassNode()
        node.methods.add(MethodNode(access, name, desc, null, null))
        return node
    }

    @Test
    fun `the known moving block renderer and vertex builder owner are supported`() {
        assertTrue(IrisCompatMixinPlugin.supportsMovingBlockRenderer(movingBlockRenderer()))
        assertTrue(IrisCompatMixinPlugin.supportsVertexBuilder(vertexBuilderOwner()))
    }

    @Test
    fun `a changed moving block renderer disables the moving block hooks`() {
        assertFalse(IrisCompatMixinPlugin.supportsMovingBlockRenderer(ClassNode()))
        assertFalse(IrisCompatMixinPlugin.supportsMovingBlockRenderer(movingBlockRenderer(name = "buildAll")))
        assertFalse(IrisCompatMixinPlugin.supportsMovingBlockRenderer(movingBlockRenderer(desc = "()V")))
        assertFalse(IrisCompatMixinPlugin.supportsMovingBlockRenderer(movingBlockRenderer(owner = "other/Submit")))
        assertFalse(IrisCompatMixinPlugin.supportsMovingBlockRenderer(movingBlockRenderer(call = "()V")))
        assertFalse(IrisCompatMixinPlugin.supportsMovingBlockRenderer(movingBlockRenderer(opcode = Opcodes.INVOKESTATIC)))
        assertFalse(IrisCompatMixinPlugin.supportsVertexBuilder(ClassNode()))
        assertFalse(IrisCompatMixinPlugin.supportsVertexBuilder(vertexBuilderOwner(name = "vertexBuilder")))
        assertFalse(IrisCompatMixinPlugin.supportsVertexBuilder(vertexBuilderOwner(desc = "()V")))
        assertFalse(IrisCompatMixinPlugin.supportsVertexBuilder(vertexBuilderOwner(access = Opcodes.ACC_PRIVATE)))
        assertFalse(IrisCompatMixinPlugin.supportsVertexBuilder(vertexBuilderOwner(access = Opcodes.ACC_PROTECTED or Opcodes.ACC_STATIC)))
    }

    @Test
    fun `the classes of the current Fabric API are supported by the block model hooks`() {
        // Read from the class resources: a changed Fabric API fails here instead of silently disabling the hooks.
        assertTrue(
            IrisCompatMixinPlugin.supportsSubmitCapture(
                readClass("net/fabricmc/fabric/api/client/renderer/v1/render/submit/ExtendedBlockModelSubmit"),
            ),
        )
        assertTrue(
            IrisCompatMixinPlugin.supportsBuildGroup(
                readClass("net/fabricmc/fabric/impl/client/indigo/renderer/render/ExtendedBlockModelFeatureRenderer"),
                "net/fabricmc/fabric/impl/client/indigo/renderer/render/ExtendedBlockModelFeatureRenderer\$BufferCache",
            ),
        )
    }

    @Test
    fun `the vanilla classes of the current Minecraft are supported by the moving block hooks`() {
        // Read from the class resources: a changed Minecraft fails here instead of silently disabling the hooks.
        assertTrue(
            IrisCompatMixinPlugin.supportsMovingBlockRenderer(
                readClass("net/minecraft/client/renderer/feature/MovingBlockFeatureRenderer"),
            ),
        )
        assertTrue(
            IrisCompatMixinPlugin.supportsVertexBuilder(
                readClass("net/minecraft/client/renderer/feature/RenderTypeFeatureRenderer"),
            ),
        )
    }

    private val phase = "net/minecraft/client/renderer/feature/phase/FeatureRenderPhase"
    private val submitNode = "(Lnet/minecraft/client/renderer/feature/submit/SubmitNode;)V"

    private fun submitNodeCollection(
        name: String = "submitItem",
        owner: String = phase,
        call: String = submitNode,
        opcode: Int = Opcodes.INVOKEINTERFACE,
        access: Int = Opcodes.ACC_PUBLIC,
    ): ClassNode {
        val node = ClassNode()
        val method = MethodNode(access, name, "()V", null, null)
        method.instructions.add(MethodInsnNode(opcode, owner, "submit", call, true))
        node.methods.add(method)
        return node
    }

    private fun modelStorage(
        name: String = "iris\$capture",
        desc: String = "()V",
        access: Int = Opcodes.ACC_PUBLIC or Opcodes.ACC_ABSTRACT,
        classAccess: Int = Opcodes.ACC_PUBLIC or Opcodes.ACC_INTERFACE or Opcodes.ACC_ABSTRACT,
    ): ClassNode {
        val node = ClassNode()
        node.access = classAccess
        node.methods.add(MethodNode(access, name, desc, null, null))
        return node
    }

    @Test
    fun `the known item submit and Iris model storage are supported`() {
        assertTrue(IrisCompatMixinPlugin.supportsTranslucentItemSubmit(submitNodeCollection()))
        assertTrue(IrisCompatMixinPlugin.supportsModelStorage(modelStorage()))
    }

    @Test
    fun `a changed item submit or model storage disables the translucent item capture`() {
        assertFalse(IrisCompatMixinPlugin.supportsTranslucentItemSubmit(ClassNode()))
        assertFalse(IrisCompatMixinPlugin.supportsTranslucentItemSubmit(submitNodeCollection(name = "submitModel")))
        assertFalse(IrisCompatMixinPlugin.supportsTranslucentItemSubmit(submitNodeCollection(owner = "other/Phase")))
        assertFalse(IrisCompatMixinPlugin.supportsTranslucentItemSubmit(submitNodeCollection(call = "()V")))
        // A concrete phase class is the call Iris already hooks, not the interface one it misses
        assertFalse(IrisCompatMixinPlugin.supportsTranslucentItemSubmit(submitNodeCollection(opcode = Opcodes.INVOKEVIRTUAL)))
        assertFalse(IrisCompatMixinPlugin.supportsTranslucentItemSubmit(submitNodeCollection(access = Opcodes.ACC_STATIC)))
        assertFalse(IrisCompatMixinPlugin.supportsModelStorage(ClassNode()))
        assertFalse(IrisCompatMixinPlugin.supportsModelStorage(modelStorage(name = "iris\$set")))
        assertFalse(IrisCompatMixinPlugin.supportsModelStorage(modelStorage(desc = "(I)V")))
        assertFalse(IrisCompatMixinPlugin.supportsModelStorage(modelStorage(access = Opcodes.ACC_PUBLIC or Opcodes.ACC_STATIC)))
        assertFalse(IrisCompatMixinPlugin.supportsModelStorage(modelStorage(classAccess = Opcodes.ACC_PUBLIC)))
    }

    @Test
    fun `the submit collection of the current Minecraft is supported by the translucent item capture`() {
        // Read from the class resources: a changed Minecraft fails here instead of silently disabling the hook.
        assertTrue(
            IrisCompatMixinPlugin.supportsTranslucentItemSubmit(readClass("net/minecraft/client/renderer/SubmitNodeCollection")),
        )
    }

    private fun readClass(name: String): ClassNode = javaClass.classLoader.getResourceAsStream("$name.class")?.use { input ->
        ClassNode().also { ClassReader(input).accept(it, 0) }
    } ?: error("Missing Minecraft class $name")
}
