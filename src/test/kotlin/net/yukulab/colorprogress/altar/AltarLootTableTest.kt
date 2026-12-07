package net.yukulab.colorprogress.altar

import com.google.gson.JsonParser
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Test

/**
 * The altar's loot table must stay a plain, unconditional self-drop: any condition (such as survives_explosion) or
 * function (such as explosion_decay) would let a blast or a tool change how many altars drop.
 */
class AltarLootTableTest {
    @Test
    fun `altar loot table is one unconditional single altar item`() {
        val stream = javaClass.getResourceAsStream("/data/colorprogress/loot_table/blocks/altar.json")
        assertNotNull(stream, "altar loot table is missing")
        val root = stream!!.reader().use { JsonParser.parseReader(it).asJsonObject }
        assertEquals("minecraft:block", root.get("type").asString)
        assertFalse(root.has("functions"), "table-level functions")
        val pools = root.getAsJsonArray("pools")
        assertEquals(1, pools.size())
        val pool = pools[0].asJsonObject
        assertEquals(1, pool.get("rolls").asInt)
        assertFalse(pool.has("bonus_rolls") || pool.has("conditions") || pool.has("functions"), "pool conditions or functions")
        val entries = pool.getAsJsonArray("entries")
        assertEquals(1, entries.size())
        val entry = entries[0].asJsonObject
        assertEquals("minecraft:item", entry.get("type").asString)
        assertEquals("colorprogress:altar", entry.get("name").asString)
        assertEquals(setOf("type", "name"), entry.keySet(), "entry has extra keys")
    }
}
