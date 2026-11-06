package net.yukulab.colorprogress.client.compat

import io.netty.channel.Channel
import io.netty.channel.ChannelHandlerContext
import io.netty.channel.ChannelInboundHandlerAdapter
import io.netty.channel.embedded.EmbeddedChannel
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.objectweb.asm.ClassReader
import org.objectweb.asm.Type
import org.objectweb.asm.tree.AnnotationNode
import org.objectweb.asm.tree.ClassNode
import org.objectweb.asm.tree.MethodInsnNode
import java.time.Duration
import java.util.concurrent.TimeoutException
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference

class ReplayRegistrySyncContractTest {
    @Test
    fun redirectsMatchActualFabricDependencyBytecode() {
        val fabric = readClass("net/fabricmc/fabric/impl/client/registry/sync/ClientRegistrySyncHandler")
        val mixin = readClass("net/yukulab/colorprogress/mixin/client/ReplayClientRegistrySyncMixin")
        assertTrue(ReplayRegistrySyncMixinPlugin.supports(fabric))
        val target = (mixin.visibleAnnotations.orEmpty() + mixin.invisibleAnnotations.orEmpty())
            .single { it.desc == "Lorg/spongepowered/asm/mixin/Mixin;" }
        assertEquals(listOf(fabric.name.replace('/', '.')), values(target)["targets"])

        var redirects = 0
        for (handler in mixin.methods) {
            val redirect = (handler.visibleAnnotations.orEmpty() + handler.invisibleAnnotations.orEmpty())
                .singleOrNull { it.desc == "Lorg/spongepowered/asm/mixin/injection/Redirect;" } ?: continue
            redirects++
            val declaration = values(redirect)
            assertEquals(0, declaration["require"])
            val selectors = declaration["method"] as List<*>
            val at = when (val annotation = declaration["at"]) {
                is AnnotationNode -> annotation
                is List<*> -> annotation.single() as AnnotationNode
                else -> error("Missing redirect injection point")
            }
            val invocation = values(at)["target"]
            var matches = 0
            for (method in fabric.methods.filter { it.name in selectors }) {
                for (call in method.instructions.filterIsInstance<MethodInsnNode>()) {
                    if ("L${call.owner};${call.name}${call.desc}" != invocation) continue
                    matches++
                    val prefix = listOf(Type.getObjectType(call.owner)) + Type.getArgumentTypes(call.desc)
                    val arguments = Type.getArgumentTypes(handler.desc).toList()
                    assertEquals(prefix, arguments.take(prefix.size))
                    assertEquals(2, arguments.size - prefix.size)
                    assertEquals(Type.getType(Any::class.java), arguments[prefix.size])
                    assertEquals(Type.getArgumentTypes(method.desc).last(), arguments.last())
                    assertEquals(Type.getReturnType(call.desc), Type.getReturnType(handler.desc))
                    val coercions = handler.visibleParameterAnnotations?.getOrNull(prefix.size).orEmpty() +
                        handler.invisibleParameterAnnotations?.getOrNull(prefix.size).orEmpty()
                    assertTrue(coercions.any { it.desc == "Lorg/spongepowered/asm/mixin/injection/Coerce;" })
                }
            }
            assertTrue(matches > 0, "No real Fabric call site for $invocation")
        }
        assertEquals(2, redirects)
    }

    @Test
    fun timeoutAbortClosesChannelAndDoesNotRunCancelledRemap() {
        val task = AtomicReference<Runnable>()
        val applied = AtomicBoolean()
        val timeout = assertThrows(TimeoutException::class.java) {
            ReplayRegistrySyncBarrier.run(task::set, false, { applied.set(true) }, Duration.ofMillis(20))
        }
        val decoded = AtomicInteger()
        val decoder = object : ChannelInboundHandlerAdapter() {
            override fun channelRead(context: ChannelHandlerContext, packet: Any) {
                decoded.incrementAndGet()
            }
        }
        val channel = EmbeddedChannel(decoder)
        try {
            assertTrue(channel.isOpen)
            channel.pipeline().fireChannelRead(Any())
            assertEquals(1, decoded.get())
            // Exercise the production failure path without constructing Minecraft or a Context.
            val abort = ReplayRegistrySyncCompat::class.java.getDeclaredMethod("abort", Channel::class.java, Exception::class.java)
            abort.isAccessible = true
            val failure = abort.invoke(null, channel, timeout) as IllegalStateException
            assertSame(timeout, failure.cause)
            assertFalse(channel.isOpen)
            assertFalse(channel.isActive)
            channel.pipeline().fireChannelRead(Any())
            assertEquals(1, decoded.get(), "Closed replay pipeline must not decode the next packet")
            task.get().run()
            assertFalse(applied.get())
        } finally {
            channel.finishAndReleaseAll()
        }
    }

    private fun readClass(name: String): ClassNode = javaClass.classLoader.getResourceAsStream("$name.class")?.use { input ->
        ClassNode().also { ClassReader(input).accept(it, 0) }
    } ?: error("Missing dependency class $name")

    private fun values(annotation: AnnotationNode): Map<String, Any> =
        annotation.values.orEmpty().chunked(2).associate { (key, value) -> key as String to value }
}
