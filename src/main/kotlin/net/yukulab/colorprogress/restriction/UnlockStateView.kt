package net.yukulab.colorprogress.restriction

import net.minecraft.world.item.DyeColor

fun interface UnlockStateView {
    fun isUnlocked(color: DyeColor): Boolean
}

object SidedUnlockView {
    @Volatile
    var clientView: UnlockStateView? = null
}
