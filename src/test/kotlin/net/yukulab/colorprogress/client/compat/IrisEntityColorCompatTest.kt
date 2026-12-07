package net.yukulab.colorprogress.client.compat

import net.minecraft.SharedConstants
import net.minecraft.server.Bootstrap
import net.minecraft.world.item.Items
import net.yukulab.colorprogress.color.ColorLookup
import net.yukulab.colorprogress.iris.entityColorId
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

class IrisEntityColorCompatTest {
    /** Stand-in for Iris's rendering state, which is the real thing's contract: ids in, ids out. */
    private class FakeIris(var packActive: Boolean = true, var entityId: Int = -1, var blockEntityId: Int = 3, var itemId: Int = 5) :
        IrisEntityColorCompat.IrisAccess {
        var failOnSet: Set<String> = emptySet()
        var failAfterSet: Set<String> = emptySet()
        var failOnGet: Boolean = false
        val writes = mutableListOf<String>()

        private fun write(name: String, id: Int, store: (Int) -> Unit) {
            writes += "$name=$id"
            if (name in failOnSet) error("$name failed")
            store(id)
            if (name in failAfterSet) error("$name failed after writing")
        }

        override fun isColorProgressPackActive() = packActive

        override fun entity() = if (failOnGet) error("get failed") else entityId

        override fun blockEntity() = blockEntityId

        override fun item() = itemId

        override fun setEntity(id: Int) = write("entity", id) { entityId = it }

        override fun setBlockEntity(id: Int) = write("blockEntity", id) { blockEntityId = it }

        override fun setItem(id: Int) = write("item", id) { itemId = it }

        val ids get() = Triple(entityId, blockEntityId, itemId)
    }

    private lateinit var iris: FakeIris

    @BeforeEach
    fun installIris() {
        iris = FakeIris()
        IrisEntityColorCompat.useAccess(iris)
    }

    @AfterEach
    fun removeIris() {
        IrisEntityColorCompat.useAccess(null)
    }

    private fun snapshot(entity: Int, blockEntity: Int, item: Int) = IrisEntityColorCompat.IdSnapshot(entity, blockEntity, item)

    @Test
    fun `the body ids are set for the pack and handed back afterwards`() {
        // When
        val saved = IrisEntityColorCompat.begin(Items.ARMOR_STAND)
        // Then
        assertNotNull(saved)
        assertEquals(Triple(entityColorId(ColorLookup.colorOf(Items.ARMOR_STAND)), 3, 0), iris.ids)
        IrisEntityColorCompat.end(saved)
        assertEquals(Triple(-1, 3, 5), iris.ids)
    }

    @Test
    fun `another shader pack keeps its own ids in every entry point`() {
        // Given
        iris.packActive = false
        iris.entityId = 40003
        iris.itemId = 20011
        // When
        val body = IrisEntityColorCompat.begin(Items.ITEM_FRAME)
        val captured = IrisEntityColorCompat.captureIds()
        val scope = IrisEntityColorCompat.beginBuild()
        IrisEntityColorCompat.applyForBuild(snapshot(40009, 0, 0))
        IrisEntityColorCompat.applyForBuild(null)
        IrisEntityColorCompat.endBuild(scope)
        IrisEntityColorCompat.end(body)
        // Then
        assertNull(body)
        assertNull(captured)
        assertNull(scope)
        assertEquals(Triple(40003, 3, 20011), iris.ids)
        assertEquals(emptyList<String>(), iris.writes)
    }

    @Test
    fun `all three ids are captured as they are, including ones that are not colors`() {
        for (ids in listOf(Triple(40000, 0, 0), Triple(-1, 1, 20007), Triple(0, 0, 0), Triple(65535, 65535, 65535))) {
            iris.entityId = ids.first
            iris.blockEntityId = ids.second
            iris.itemId = ids.third
            assertEquals(snapshot(ids.first, ids.second, ids.third), IrisEntityColorCompat.captureIds())
        }
    }

    @Test
    fun `nothing is captured when the ids cannot be read`() {
        iris.failOnGet = true
        assertNull(IrisEntityColorCompat.captureIds())
        iris.failOnGet = false
        assertNull(IrisEntityColorCompat.captureIds())
    }

    @Test
    fun `a build group sets the captured ids per submit and hands the previous ids back`() {
        // When
        val scope = IrisEntityColorCompat.beginBuild()
        IrisEntityColorCompat.applyForBuild(snapshot(-1, 1, 20007))
        // Then
        assertNotNull(scope)
        assertEquals(Triple(-1, 1, 20007), iris.ids)
        IrisEntityColorCompat.applyForBuild(snapshot(-1, 1, 20001))
        assertEquals(Triple(-1, 1, 20001), iris.ids)
        IrisEntityColorCompat.applyForBuild(snapshot(40010, 9, 9))
        assertEquals(Triple(40010, 0, 0), iris.ids)
        IrisEntityColorCompat.applyForBuild(snapshot(-1, 1, 20007))
        assertEquals(Triple(-1, 1, 20007), iris.ids)
        IrisEntityColorCompat.endBuild(scope)
        assertEquals(Triple(-1, 3, 5), iris.ids)
        IrisEntityColorCompat.applyForBuild(snapshot(40011, 0, 0))
        assertEquals(Triple(-1, 3, 5), iris.ids)
    }

    @Test
    fun `a captured id that is not a color is applied and does not keep the previous block's id`() {
        val scope = IrisEntityColorCompat.beginBuild()
        IrisEntityColorCompat.applyForBuild(snapshot(-1, 1, 20007))
        IrisEntityColorCompat.applyForBuild(snapshot(-1, 1, 0))
        assertEquals(Triple(-1, 1, 0), iris.ids)
        IrisEntityColorCompat.endBuild(scope)
    }

    @Test
    fun `a submit without a capture hands the group's ids back after one that changed them`() {
        val scope = IrisEntityColorCompat.beginBuild()
        IrisEntityColorCompat.applyForBuild(snapshot(40009, 0, 0))
        IrisEntityColorCompat.applyForBuild(null)
        assertEquals(Triple(-1, 3, 5), iris.ids)
        IrisEntityColorCompat.endBuild(scope)
        assertEquals(Triple(-1, 3, 5), iris.ids)
    }

    @Test
    fun `a build group that never applied an id does not touch the ids`() {
        // Given
        val scope = IrisEntityColorCompat.beginBuild()
        iris.entityId = 77
        iris.itemId = 88
        // When
        IrisEntityColorCompat.applyForBuild(null)
        IrisEntityColorCompat.endBuild(scope)
        // Then
        assertEquals(Triple(77, 3, 88), iris.ids)
        assertEquals(emptyList<String>(), iris.writes)
    }

    @Test
    fun `nested build groups hand each outer group its own ids back`() {
        val outer = IrisEntityColorCompat.beginBuild()
        IrisEntityColorCompat.applyForBuild(snapshot(-1, 1, 20007))
        val inner = IrisEntityColorCompat.beginBuild()
        IrisEntityColorCompat.applyForBuild(snapshot(-1, 1, 20001))
        IrisEntityColorCompat.endBuild(inner)
        assertEquals(Triple(-1, 1, 20007), iris.ids)
        IrisEntityColorCompat.applyForBuild(snapshot(-1, 1, 20003))
        IrisEntityColorCompat.endBuild(outer)
        assertEquals(Triple(-1, 3, 5), iris.ids)
    }

    @Test
    fun `a setter that fails after writing still gets the ids handed back, and no new id is applied`() {
        // Given
        iris.failAfterSet = setOf("item")
        val scope = IrisEntityColorCompat.beginBuild()
        // When
        IrisEntityColorCompat.applyForBuild(snapshot(-1, 1, 20007))
        iris.failAfterSet = emptySet()
        IrisEntityColorCompat.applyForBuild(snapshot(-1, 1, 20001))
        IrisEntityColorCompat.endBuild(scope)
        // Then
        assertEquals(Triple(-1, 3, 5), iris.ids)
        assertEquals(listOf("entity=-1", "blockEntity=1", "item=20007", "entity=-1", "blockEntity=3", "item=5"), iris.writes)
    }

    @Test
    fun `a restore setter that fails does not stop the other ids from being handed back`() {
        // Given
        val scope = IrisEntityColorCompat.beginBuild()
        IrisEntityColorCompat.applyForBuild(snapshot(41, 1, 20007))
        iris.failOnSet = setOf("entity")
        // When
        IrisEntityColorCompat.endBuild(scope)
        // Then
        assertEquals(Triple(41, 3, 5), iris.ids)
    }

    @Test
    fun `a restore that fails midway is tried again at the end of the scope, although the compat stopped`() {
        // Given
        val scope = IrisEntityColorCompat.beginBuild()
        IrisEntityColorCompat.applyForBuild(snapshot(41, 1, 20007))
        iris.failOnSet = setOf("entity")
        // When: the restore of a submit without capture fails, which stops the compat
        IrisEntityColorCompat.applyForBuild(null)
        assertEquals(Triple(41, 3, 5), iris.ids)
        iris.failOnSet = emptySet()
        IrisEntityColorCompat.endBuild(scope)
        // Then
        assertEquals(Triple(-1, 3, 5), iris.ids)
        assertNull(IrisEntityColorCompat.captureIds())
    }

    @Test
    fun `one continuing failure logs one warning although every restore attempt fails again`() {
        // Given: the entity id cannot be written at all
        iris.failOnSet = setOf("entity")
        val scope = IrisEntityColorCompat.beginBuild()
        // When: the apply fails, then the end of the scope tries to hand the ids back
        IrisEntityColorCompat.applyForBuild(snapshot(41, 1, 20007))
        IrisEntityColorCompat.endBuild(scope)
        // Then: the restore still tried every id (the failing one included), and the fault was reported once
        assertEquals(listOf("entity=41", "entity=-1", "blockEntity=3", "item=5"), iris.writes)
        assertEquals(Triple(-1, 3, 5), iris.ids)
        assertEquals(1, IrisEntityColorCompat.warnings())
    }

    @Test
    fun `the ids that were saved are handed back through the access that saved them`() {
        val scope = IrisEntityColorCompat.beginBuild()
        IrisEntityColorCompat.applyForBuild(snapshot(-1, 1, 20007))
        val other = FakeIris()
        IrisEntityColorCompat.useAccess(other)
        IrisEntityColorCompat.endBuild(scope)
        assertEquals(Triple(-1, 3, 5), iris.ids)
        assertEquals(emptyList<String>(), other.writes)
    }

    @Test
    fun `the body scope hands all ids back when a setter fails midway`() {
        iris.failAfterSet = setOf("entity")
        val saved = IrisEntityColorCompat.begin(Items.ARMOR_STAND)
        assertNull(saved)
        assertEquals(Triple(-1, 3, 5), iris.ids)
    }

    @Test
    fun `a block inside an entity of a fixed dye is judged without the entity id and the ids come back`() {
        iris.entityId = 40004
        val saved = IrisEntityColorCompat.beginStandaloneBlock()
        assertNotNull(saved)
        assertEquals(Triple(0, 3, 5), iris.ids)
        IrisEntityColorCompat.end(saved)
        assertEquals(Triple(40004, 3, 5), iris.ids)
    }

    @Test
    fun `the standalone block scope leaves other packs and a failing Iris alone`() {
        iris.packActive = false
        assertNull(IrisEntityColorCompat.beginStandaloneBlock())
        assertEquals(emptyList<String>(), iris.writes)

        iris.packActive = true
        iris.entityId = 40004
        iris.failAfterSet = setOf("entity")
        assertNull(IrisEntityColorCompat.beginStandaloneBlock())
        assertEquals(Triple(40004, 3, 5), iris.ids)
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
