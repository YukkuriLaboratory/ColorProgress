package net.yukulab.colorprogress.color

import com.google.gson.JsonParser
import net.minecraft.SharedConstants
import net.minecraft.core.registries.BuiltInRegistries
import net.minecraft.resources.Identifier
import net.minecraft.server.Bootstrap
import net.minecraft.world.item.DyeColor
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Test

/**
 * A block inside a sulfur cube is judged as that block alone. Blocks without a color id (the gray default) are not
 * written to `block.properties`, so they would follow the cube's yellow unless the render path clears the entity id
 * (`SulfurCubeContainedBlockMixin`); this test records that such blocks exist, which is why `MobColorClientGameTest`
 * compares one of them against its standalone rendering.
 */
class SulfurCubeSwallowableTest {
    @Test
    fun `swallowable blocks without a color id exist and are rendered standalone`() {
        val swallowable = swallowable("sulfur_cube_swallowable", mutableSetOf())
        assertTrue(swallowable.size > 300, "swallowable items: ${swallowable.size}")
        val withoutColorId = swallowable.filter {
            ColorLookup.resolveSource(Identifier.withDefaultNamespace(it)).kind ==
                ColorSource.Kind.DEFAULT
        }
        assertTrue(withoutColorId.containsAll(listOf("clay", "tuff", "basalt", "observer")), "without color id: $withoutColorId")
        assertEquals(DyeColor.GRAY, ColorLookup.colorOf(BuiltInRegistries.ITEM.getValue(Identifier.withDefaultNamespace("clay"))))
    }

    private fun swallowable(tag: String, seen: MutableSet<String>): Set<String> {
        val result = mutableSetOf<String>()
        val stream = javaClass.classLoader.getResourceAsStream("data/minecraft/tags/item/$tag.json") ?: error("missing tag $tag")
        val values = JsonParser.parseReader(stream.reader()).asJsonObject.getAsJsonArray("values")
        for (element in values) {
            val text = if (element.isJsonObject) element.asJsonObject["id"].asString else element.asString
            if (text.startsWith("#")) {
                val nested = text.removePrefix("#minecraft:")
                if (seen.add(nested)) result += swallowable(nested, seen)
            } else {
                result += text.removePrefix("minecraft:")
            }
        }
        return result
    }

    companion object {
        @BeforeAll
        @JvmStatic
        fun beforeAll() {
            SharedConstants.tryDetectVersion()
            Bootstrap.bootStrap()
        }
    }
}
