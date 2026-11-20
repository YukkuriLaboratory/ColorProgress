package net.yukulab.colorprogress.client.compat

import net.minecraft.SharedConstants
import net.minecraft.server.Bootstrap
import net.minecraft.world.item.Items
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

class IrisEntityColorCompatTest {
    /** Stand-in for Iris's rendering state, which is the real thing's contract: ids in, ids out. */
    private class FakeIris(var packActive: Boolean = true, var entityId: Int = -1, var itemId: Int = 5) :
        IrisEntityColorCompat.IrisAccess {
        override fun isColorProgressPackActive() = packActive

        override fun entity() = entityId

        override fun item() = itemId

        override fun setEntity(id: Int) {
            entityId = id
        }

        override fun setItem(id: Int) {
            itemId = id
        }

        val ids get() = entityId to itemId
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

    @Test
    fun `the body ids are set for the pack and handed back afterwards`() {
        // When
        val saved = IrisEntityColorCompat.begin(Items.ARMOR_STAND)
        // Then
        assertNotNull(saved)
        assertEquals(40007 to 0, iris.ids)
        IrisEntityColorCompat.end(saved)
        assertEquals(-1 to 5, iris.ids)
    }

    @Test
    fun `another shader pack keeps its own entity and item ids in every entry point`() {
        // Given
        iris.packActive = false
        iris.entityId = 40003
        iris.itemId = 20011
        // When
        val body = IrisEntityColorCompat.begin(Items.ITEM_FRAME)
        val captured = IrisEntityColorCompat.currentDyeEntityId()
        val scope = IrisEntityColorCompat.beginBuild()
        IrisEntityColorCompat.applyForBuild(40009)
        IrisEntityColorCompat.applyForBuild(0)
        IrisEntityColorCompat.endBuild(scope)
        IrisEntityColorCompat.end(body)
        // Then
        assertNull(body)
        assertEquals(0, captured)
        assertNull(scope)
        assertEquals(40003 to 20011, iris.ids)
    }

    @Test
    fun `only dye-owned entity ids are captured`() {
        for ((entity, expected) in listOf(
            40000 to 40000,
            40015 to 40015,
            39999 to 0,
            40016 to 0,
            30001 to 0,
            65535 to 0,
            -1 to 0,
            0 to 0,
        )) {
            iris.entityId = entity
            assertEquals(expected, IrisEntityColorCompat.currentDyeEntityId(), "entity id $entity")
        }
    }

    @Test
    fun `a build group sets the id per submit and hands the previous ids back`() {
        // When
        val scope = IrisEntityColorCompat.beginBuild()
        IrisEntityColorCompat.applyForBuild(40009)
        // Then
        assertNotNull(scope)
        assertEquals(40009 to 0, iris.ids)
        IrisEntityColorCompat.applyForBuild(0)
        assertEquals(-1 to 5, iris.ids)
        IrisEntityColorCompat.applyForBuild(40010)
        assertEquals(40010 to 0, iris.ids)
        IrisEntityColorCompat.endBuild(scope)
        assertEquals(-1 to 5, iris.ids)
        IrisEntityColorCompat.applyForBuild(40011)
        assertEquals(-1 to 5, iris.ids)
    }

    @Test
    fun `a build group that never applied an id does not touch the ids`() {
        // Given
        val scope = IrisEntityColorCompat.beginBuild()
        iris.entityId = 77
        iris.itemId = 88
        // When
        IrisEntityColorCompat.applyForBuild(0)
        IrisEntityColorCompat.endBuild(scope)
        // Then
        assertEquals(77 to 88, iris.ids)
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
