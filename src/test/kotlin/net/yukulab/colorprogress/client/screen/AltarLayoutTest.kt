package net.yukulab.colorprogress.client.screen

import net.minecraft.SharedConstants
import net.minecraft.server.Bootstrap
import net.minecraft.world.entity.EntityEquipment
import net.minecraft.world.entity.player.Inventory
import net.minecraft.world.entity.player.Player
import net.yukulab.colorprogress.altar.AltarMenu
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class AltarLayoutTest {
    @Test
    fun `menu slot coordinates match client layout`() {
        SharedConstants.tryDetectVersion()
        Bootstrap.bootStrap()
        val inventory = Inventory::class.java.getConstructor(Player::class.java, EntityEquipment::class.java)
            .newInstance(null, EntityEquipment())
        val menu = AltarMenu(1, inventory)
        val expected = listOf(AltarLayout.INPUT_SLOT) + (AltarLayout.INVENTORY_ROWS + AltarLayout.HOTBAR_Y).flatMap { y ->
            (0 until 9).map { AltarLayout.inventorySlot(it, y) }
        }
        assertEquals(expected.map { it.x to it.y }, menu.slots.map { it.x to it.y })
    }

    @Test
    fun `sixteen pedestal rectangles are disjoint with half open hit boundaries`() {
        assertEquals(16, AltarLayout.PEDESTALS.size)
        for (index in AltarLayout.PEDESTALS.indices) {
            val rect = AltarLayout.pedestalRect(index)
            assertEquals(index, AltarLayout.pedestalIndexAt(rect.x, rect.y))
            assertEquals(index, AltarLayout.pedestalIndexAt(rect.right - 1, rect.bottom - 1))
            assertFalse(rect.contains(rect.right, rect.y))
            assertFalse(rect.contains(rect.x, rect.bottom))
            assertEquals(AltarLayout.Point(rect.x + 4, rect.y - 16), AltarLayout.fireAnchor(index))
            for (other in index + 1 until AltarLayout.PEDESTALS.size) {
                val next = AltarLayout.pedestalRect(other)
                assertFalse(rect.x < next.right && next.x < rect.right && rect.y < next.bottom && next.y < rect.bottom)
            }
        }
        assertNull(AltarLayout.pedestalIndexAt(-1, -1))
        assertNull(AltarLayout.pedestalIndexAt(AltarLayout.INPUT_SLOT.x, AltarLayout.INPUT_SLOT.y))
        assertNull(AltarLayout.pedestalIndexAt(AltarLayout.PANEL_WIDTH, AltarLayout.PANEL_HEIGHT))
    }

    @Test
    fun `slot and sanpou are centered on torii opening and inventory fits panel`() {
        assertEquals(320, AltarLayout.PANEL_WIDTH)
        assertTrue(AltarLayout.PANEL_HEIGHT <= 240)
        assertEquals(160, AltarLayout.TORII.x + AltarLayout.TORII.width / 2)
        assertEquals(160, AltarLayout.INPUT_SLOT.x + AltarLayout.INPUT_SLOT.width / 2)
        assertEquals(160, AltarLayout.SANPOU.x + AltarLayout.SANPOU.width / 2)
        assertEquals(AltarLayout.INPUT_SLOT.x - 1, AltarLayout.INPUT_BACKING.x)
        assertEquals(AltarLayout.INPUT_SLOT.y - 1, AltarLayout.INPUT_BACKING.y)
        assertTrue(AltarLayout.INVENTORY_ROWS.first() >= AltarLayout.INVENTORY_LABEL_Y)
        assertTrue(AltarLayout.HOTBAR_Y >= AltarLayout.INVENTORY_ROWS.last() + AltarLayout.SLOT_PITCH)
        for (y in AltarLayout.INVENTORY_ROWS + AltarLayout.HOTBAR_Y) {
            for (column in 0 until 9) withinPanel(AltarLayout.inventorySlot(column, y))
        }
    }

    @Test
    fun `fires and label never contaminate neighboring decorations`() {
        val label = AltarLayout.Rect(AltarLayout.INVENTORY_X, AltarLayout.INVENTORY_LABEL_Y - 9, 80, 9)
        val decorations = listOf(AltarLayout.TORII, AltarLayout.COLOR_NAME_ZONE, AltarLayout.OFFER_BUTTON, AltarLayout.CHASE_BUTTON)
        for (rect in decorations + listOf(AltarLayout.SANPOU, AltarLayout.INPUT_BACKING, AltarLayout.OVERLAY)) withinPanel(rect)
        for (index in AltarLayout.PEDESTALS.indices) {
            val pedestal = AltarLayout.pedestalRect(index)
            val fire = AltarLayout.fireRect(index)
            withinPanel(pedestal)
            withinPanel(fire)
            disjoint(label, pedestal)
            disjoint(label, fire)
            for (other in AltarLayout.PEDESTALS.indices.filter { it != index }) disjoint(fire, AltarLayout.pedestalRect(other))
            for (rect in decorations) disjoint(fire, rect)
        }
    }

    private fun withinPanel(rect: AltarLayout.Rect) {
        assertTrue(
            rect.x >= 0 && rect.y >= 0 && rect.right <= AltarLayout.PANEL_WIDTH && rect.bottom <= AltarLayout.PANEL_HEIGHT,
            "$rect outside panel",
        )
    }

    private fun disjoint(a: AltarLayout.Rect, b: AltarLayout.Rect) {
        assertFalse(a.x < b.right && b.x < a.right && a.y < b.bottom && b.y < a.bottom, "$a overlaps $b")
    }
}
