package net.yukulab.colorprogress

import net.minecraft.SharedConstants
import net.minecraft.core.component.DataComponentMap
import net.minecraft.server.Bootstrap
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Test

class ExampleTest {
    companion object {
        @BeforeAll
        @JvmStatic
        fun beforeAll() {
            SharedConstants.tryDetectVersion()
            Bootstrap.bootStrap()
            // 26.2: components stay unbound after bootStrap() until server resource load;
            // ItemStack construction requires this manual bind (else NPE "Components not bound yet").
            Items.DIAMOND.builtInRegistryHolder().bindComponents(DataComponentMap.EMPTY)
        }
    }

    @Test
    fun testDiamondItemStack() {
        val diamondStack = ItemStack(Items.DIAMOND, 64)

        assertTrue(diamondStack.`is`(Items.DIAMOND))
        assertEquals(64, diamondStack.count)
    }
}
