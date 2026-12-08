package net.yukulab.colorprogress.client.compat

import it.unimi.dsi.fastutil.objects.Object2IntOpenHashMap
import net.minecraft.SharedConstants
import net.minecraft.server.Bootstrap
import net.minecraft.world.level.block.Blocks
import net.minecraft.world.level.block.state.BlockState
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

class IrisMovingBlockCompatTest {
    private class Builder(var id: Int = -1)

    /** Stand-in for Iris: a table of raw ids and builders that hold the id they were marked with. */
    private class FakeIris(var table: IrisMovingBlockCompat.BlockIds? = null) : IrisMovingBlockCompat.Access {
        var failBegin = false
        var failEnd = false
        var tableReads = 0
        val calls = mutableListOf<String>()

        override fun blockIds(): IrisMovingBlockCompat.BlockIds? {
            tableReads++
            return table
        }

        override fun isMarkable(builder: Any?) = builder is Builder

        override fun begin(builder: Any?, id: Int) {
            calls += "begin $id"
            (builder as Builder).id = id
            if (failBegin) error("begin failed")
        }

        override fun end(builder: Any?) {
            calls += "end"
            if (failEnd) error("end failed")
            (builder as Builder).id = -1
        }
    }

    private val sand = Blocks.SAND.defaultBlockState()
    private val red = Blocks.RED_SAND.defaultBlockState()
    private val piston = Blocks.PISTON.defaultBlockState()
    private val owner = Any()
    private val raw = mutableMapOf<BlockState, Int>()
    private var packChecks = 0
    private var packActive = true
    private var rawReads = 0
    private lateinit var iris: FakeIris

    @BeforeEach
    fun install() {
        raw.clear()
        raw[sand] = 20007
        raw[red] = 20014
        packChecks = 0
        rawReads = 0
        packActive = true
        iris = FakeIris { state ->
            rawReads++
            raw[state] ?: -1
        }
        IrisMovingBlockCompat.useAccess(iris)
        IrisPackCompat.useProbe {
            packChecks++
            packActive
        }
    }

    @AfterEach
    fun remove() {
        IrisMovingBlockCompat.useAccess(null)
        IrisPackCompat.useProbe(null)
    }

    private fun group() = IrisMovingBlockCompat.beginGroup(owner)

    private fun quad(builder: Builder, state: BlockState, outline: Boolean = false) {
        IrisMovingBlockCompat.select(state)
        IrisMovingBlockCompat.stamp(owner, builder, outline)
    }

    @Test
    fun `only the altar and color ids are block ids of a moving block`() {
        for ((rawId, expected) in listOf(
            10001 to 10001,
            20000 to 20000,
            20015 to 20015,
            19999 to -1,
            20016 to -1,
            65535 to -1,
            0 to -1,
            1 to -1,
            -1 to -1,
            40007 to -1,
            // The end portal and gateway ids are read from the block entity id only; mc_Entity cannot carry them.
            50000 to -1,
            50015 to -1,
            50100 to -1,
            50115 to -1,
        )) {
            assertEquals(expected, IrisMovingBlockCompat.normalize(rawId), "raw id $rawId")
        }
    }

    @Test
    fun `the table adapter reads the blocks of the table it was given and follows a replaced table`() {
        val first = Object2IntOpenHashMap<BlockState>().also { it[sand] = 20007 }
        val second = Object2IntOpenHashMap<BlockState>().also { it[sand] = 20001 }
        assertEquals(20007, IrisMovingBlockCompat.adapt(first).rawId(sand))
        assertEquals(-1, IrisMovingBlockCompat.adapt(first).rawId(red))
        assertEquals(20001, IrisMovingBlockCompat.adapt(second).rawId(sand))
    }

    @Test
    fun `the builder carries the id of the block whose quad was just written and none afterwards`() {
        // Given
        val builder = Builder()
        val group = group()
        assertNotNull(group)
        // When
        quad(builder, sand)
        // Then
        assertEquals(20007, builder.id)
        IrisMovingBlockCompat.endGroup(group)
        assertEquals(-1, builder.id)
    }

    @Test
    fun `a classified block, an unclassified one and another classified one never share an id`() {
        val builder = Builder()
        val group = group()
        val seen = mutableListOf<Int>()
        for (state in listOf(sand, piston, red, red, piston, sand)) {
            quad(builder, state)
            seen += builder.id
        }
        IrisMovingBlockCompat.endGroup(group)
        assertEquals(listOf(20007, -1, 20014, 20014, -1, 20007), seen)
        assertEquals(-1, builder.id)
    }

    @Test
    fun `a new builder ends the mark of the previous one`() {
        val first = Builder()
        val second = Builder()
        val group = group()
        quad(first, sand)
        quad(second, sand)
        assertEquals(-1, first.id)
        assertEquals(20007, second.id)
        quad(first, red)
        assertEquals(-1, second.id)
        assertEquals(20014, first.id)
        IrisMovingBlockCompat.endGroup(group)
        assertEquals(-1, first.id)
    }

    @Test
    fun `a consumer Iris cannot mark is left alone`() {
        val group = group()
        IrisMovingBlockCompat.select(sand)
        IrisMovingBlockCompat.stamp(owner, Any(), false)
        IrisMovingBlockCompat.endGroup(group)
        assertEquals(emptyList<String>(), iris.calls)
    }

    @Test
    fun `an outline builder is never marked`() {
        val builder = Builder()
        val group = group()
        quad(builder, sand, outline = true)
        IrisMovingBlockCompat.endGroup(group)
        assertEquals(-1, builder.id)
        assertEquals(emptyList<String>(), iris.calls)
    }

    @Test
    fun `another renderer's builders are not marked`() {
        val builder = Builder()
        val group = group()
        IrisMovingBlockCompat.select(sand)
        IrisMovingBlockCompat.stamp(Any(), builder, false)
        IrisMovingBlockCompat.endGroup(group)
        assertEquals(emptyList<String>(), iris.calls)
    }

    @Test
    fun `outside a group nothing is marked`() {
        val builder = Builder()
        IrisMovingBlockCompat.select(sand)
        IrisMovingBlockCompat.stamp(owner, builder, false)
        assertEquals(-1, builder.id)
        assertEquals(emptyList<String>(), iris.calls)
    }

    @Test
    fun `an empty group leaves nothing behind`() {
        val group = group()
        IrisMovingBlockCompat.endGroup(group)
        assertEquals(emptyList<String>(), iris.calls)
    }

    @Test
    fun `consecutive groups start clean and an exception in a group still clears the mark`() {
        val builder = Builder()
        val first = group()
        quad(builder, sand)
        try {
            error("the build failed")
        } catch (_: IllegalStateException) {
            // The wrapping mixin ends the group in a finally block.
        } finally {
            IrisMovingBlockCompat.endGroup(first)
        }
        assertEquals(-1, builder.id)
        val second = group()
        quad(builder, piston)
        assertEquals(-1, builder.id)
        IrisMovingBlockCompat.endGroup(second)
        assertEquals(listOf("begin 20007", "end"), iris.calls)
    }

    @Test
    fun `nested groups give the outer group its marks back`() {
        val builder = Builder()
        val outer = group()
        quad(builder, sand)
        val inner = group()
        quad(builder, red)
        IrisMovingBlockCompat.endGroup(inner)
        assertEquals(-1, builder.id)
        quad(builder, sand)
        assertEquals(20007, builder.id)
        IrisMovingBlockCompat.endGroup(outer)
        assertEquals(-1, builder.id)
    }

    @Test
    fun `no group opens for another pack or before Iris has a table`() {
        packActive = false
        assertNull(group())
        assertEquals(0, iris.tableReads)
        packActive = true
        iris.table = null
        assertNull(group())
        iris.table = IrisMovingBlockCompat.BlockIds { 20007 }
        assertNotNull(group())
    }

    @Test
    fun `the pack and the table are read once per group however many quads follow`() {
        val builder = Builder()
        val group = group()
        repeat(500) { quad(builder, if (it % 2 == 0) sand else red) }
        IrisMovingBlockCompat.endGroup(group)
        assertEquals(1, packChecks)
        assertEquals(1, iris.tableReads)
        assertEquals(500, rawReads)
    }

    @Test
    fun `the table is read again for each group so a reloaded pack is followed`() {
        val builder = Builder()
        var group = group()
        quad(builder, sand)
        assertEquals(20007, builder.id)
        IrisMovingBlockCompat.endGroup(group)
        raw[sand] = 20001
        group = group()
        quad(builder, sand)
        assertEquals(20001, builder.id)
        IrisMovingBlockCompat.endGroup(group)
    }

    @Test
    fun `a block without a color id in the table is not marked`() {
        raw[sand] = 40007
        val builder = Builder()
        val group = group()
        quad(builder, sand)
        IrisMovingBlockCompat.endGroup(group)
        assertEquals(emptyList<String>(), iris.calls)
    }

    @Test
    fun `a failing mark stops the compat, the group is still cleared and no later group starts`() {
        // Given
        val builder = Builder()
        val group = group()
        iris.failBegin = true
        // When
        quad(builder, sand)
        iris.failBegin = false
        quad(builder, red)
        IrisMovingBlockCompat.endGroup(group)
        // Then
        assertEquals(-1, builder.id)
        assertEquals(listOf("begin 20007", "end"), iris.calls)
        assertNull(group())
    }

    @Test
    fun `a failing clear still ends the group and stops the compat`() {
        val builder = Builder()
        val group = group()
        quad(builder, sand)
        iris.failEnd = true
        IrisMovingBlockCompat.endGroup(group)
        assertNull(group())
    }

    @Test
    fun `a clear that fails midway keeps the builder, and the end of the group clears it although the compat stopped`() {
        // Given
        val first = Builder()
        val second = Builder()
        val group = group()
        quad(first, sand)
        iris.failEnd = true
        // When: the next quad's builder differs, so the first builder's mark has to go and cannot
        quad(second, red)
        assertEquals(20007, first.id)
        iris.failEnd = false
        IrisMovingBlockCompat.endGroup(group)
        // Then
        assertEquals(-1, first.id)
        assertEquals(-1, second.id)
        assertNull(group())
    }

    @Test
    fun `one continuing failure to clear logs one warning although every cleanup attempt fails again`() {
        // Given
        val first = Builder()
        val second = Builder()
        val group = group()
        quad(first, sand)
        iris.failEnd = true
        // When: the next builder ends the first mark (fails), the cleanup right after (fails), the end of the group (fails)
        quad(second, red)
        IrisMovingBlockCompat.endGroup(group)
        // Then
        assertEquals(1, IrisMovingBlockCompat.warnings())
        assertEquals(listOf("begin 20007", "end", "end", "end"), iris.calls)
    }

    @Test
    fun `a block without a color id takes the mark of the previous block off at its selection`() {
        // Given
        val builder = Builder()
        val group = group()
        quad(builder, sand)
        assertEquals(20007, builder.id)
        // When
        IrisMovingBlockCompat.select(piston)
        // Then: before any quad of the unclassified block is written
        assertEquals(-1, builder.id)
        IrisMovingBlockCompat.stamp(owner, builder, false)
        assertEquals(-1, builder.id)
        IrisMovingBlockCompat.endGroup(group)
    }

    @Test
    fun `a failing table read stops the compat`() {
        iris.table = IrisMovingBlockCompat.BlockIds { error("no table") }
        val group = group()
        assertNotNull(group)
        IrisMovingBlockCompat.select(sand)
        assertNull(group())
        IrisMovingBlockCompat.endGroup(group)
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
