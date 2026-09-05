package net.yukulab.colorprogress

import net.minecraft.world.item.DyeColor
import kotlin.concurrent.Volatile

object ClientUnlockState {
    @Volatile
    var unlockedMask: Int = 0
        private set

    @Volatile
    var counts: IntArray = IntArray(16)
        private set

    @Volatile
    var required: IntArray = IntArray(16)
        private set

    private val listeners = mutableListOf<(Int) -> Unit>()

    fun addListener(listener: (Int) -> Unit) {
        listeners += listener
    }

    fun isUnlocked(color: DyeColor): Boolean = unlockedMask and (1 shl color.ordinal) != 0

    fun update(mask: Int, counts: List<Int>, required: List<Int>) {
        unlockedMask = mask
        this.counts = counts.toIntArray()
        this.required = required.toIntArray()
    }

    fun notify(mask: Int) {
        listeners.forEach { it(mask) }
    }
}
