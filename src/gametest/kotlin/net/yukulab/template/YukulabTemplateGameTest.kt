package net.yukulab.template

import net.fabricmc.fabric.api.gametest.v1.GameTest
import net.minecraft.gametest.framework.GameTestHelper
import net.minecraft.world.level.block.Blocks

class YukulabTemplateGameTest {
    @GameTest
    fun testAirBlockPresent(helper: GameTestHelper) {
        helper.assertBlockPresent(Blocks.AIR, 0, 1, 0)
        helper.succeed()
    }
}
