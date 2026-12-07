package net.yukulab.colorprogress.color

import net.minecraft.SharedConstants
import net.minecraft.resources.Identifier
import net.minecraft.server.Bootstrap
import net.minecraft.world.item.DyeColor
import org.junit.jupiter.api.Assertions.assertAll
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.function.Executable

class IssueOneColorAssignmentsTest {
    @Test
    fun `issue one assigns expected colors`() {
        assertAll(
            assignments.flatMap { assignment ->
                buildList<Executable> {
                    add(
                        Executable {
                            val source = ColorLookup.resolveSource(Identifier.withDefaultNamespace(assignment.id))
                            assertEquals(assignment.color, source.color, "${assignment.id} color")
                        },
                    )
                    if (assignment.curated) {
                        add(
                            Executable {
                                val source = ColorLookup.resolveSource(Identifier.withDefaultNamespace(assignment.id))
                                assertEquals(ColorSource.Kind.CURATED, source.kind, "${assignment.id} source kind")
                            },
                        )
                    }
                }
            },
        )
    }

    private data class Assignment(val id: String, val color: DyeColor, val curated: Boolean)

    companion object {
        private val assignments = buildList {
            fun signs(prefix: String, color: DyeColor, curated: Boolean = true) {
                add(Assignment("${prefix}_sign", color, curated))
                add(Assignment("${prefix}_wall_sign", color, curated))
                add(Assignment("${prefix}_hanging_sign", color, curated))
                add(Assignment("${prefix}_wall_hanging_sign", color, curated))
            }

            signs("pale_oak", DyeColor.WHITE)
            signs("acacia", DyeColor.ORANGE)
            signs("crimson", DyeColor.MAGENTA)
            signs("birch", DyeColor.YELLOW)
            signs("bamboo", DyeColor.YELLOW)
            signs("cherry", DyeColor.PINK)
            signs("warped", DyeColor.CYAN)
            signs("mangrove", DyeColor.RED)
            signs("oak", DyeColor.BROWN, curated = false)
            signs("spruce", DyeColor.BROWN, curated = false)
            signs("jungle", DyeColor.BROWN, curated = false)
            signs("dark_oak", DyeColor.BROWN, curated = false)

            add(Assignment("torch", DyeColor.BROWN, curated = true))
            add(Assignment("wall_torch", DyeColor.BROWN, curated = true))
            add(Assignment("soul_torch", DyeColor.LIGHT_BLUE, curated = true))
            add(Assignment("soul_wall_torch", DyeColor.LIGHT_BLUE, curated = true))
            add(Assignment("soul_fire", DyeColor.LIGHT_BLUE, curated = true))
            add(Assignment("copper_torch", DyeColor.LIME, curated = true))
            add(Assignment("copper_wall_torch", DyeColor.LIME, curated = true))
            add(Assignment("redstone_torch", DyeColor.RED, curated = true))
            add(Assignment("redstone_wall_torch", DyeColor.RED, curated = true))

            fun plant(id: String, color: DyeColor) {
                add(Assignment(id, color, curated = true))
                add(Assignment("${id}_plant", color, curated = true))
            }

            plant("kelp", DyeColor.LIME)
            plant("cave_vines", DyeColor.ORANGE)
            plant("weeping_vines", DyeColor.RED)
            plant("twisting_vines", DyeColor.CYAN)
            add(Assignment("seagrass", DyeColor.LIME, curated = true))
            add(Assignment("tall_seagrass", DyeColor.LIME, curated = true))
            add(Assignment("big_dripleaf", DyeColor.LIME, curated = true))
            add(Assignment("big_dripleaf_stem", DyeColor.LIME, curated = true))
            add(Assignment("small_dripleaf", DyeColor.LIME, curated = true))
        }

        @BeforeAll
        @JvmStatic
        fun beforeAll() {
            SharedConstants.tryDetectVersion()
            Bootstrap.bootStrap()
        }
    }
}
