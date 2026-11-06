package net.yukulab.colorprogress

import net.minecraft.network.chat.Component
import net.minecraft.resources.Identifier
import net.minecraft.world.item.DyeColor
import kotlin.concurrent.Volatile

object ClientUnlockState {
    @Volatile
    var unlockedMask: Int = 0
        private set

    @Volatile
    var grayscaleForced: Boolean = false
        private set

    val effectiveMask: Int
        get() = if (grayscaleForced) 0 else unlockedMask

    @Volatile
    var counts: IntArray = IntArray(16)
        private set

    @Volatile
    var required: IntArray = IntArray(16)
        private set

    private val listeners = mutableListOf<(Int) -> Unit>()

    @Volatile
    var bossUnlocked: Boolean = false
        private set

    @Volatile
    var offered: List<List<Identifier>> = List(16) { emptyList() }
        private set

    @Volatile
    var offeredNames: List<Map<String, Component>> = List(16) { emptyMap() }
        private set

    @Volatile
    var offeredTints: List<Map<String, Int>> = List(16) { emptyMap() }
        private set

    fun addListener(listener: (Int) -> Unit) {
        listeners += listener
    }

    fun isUnlocked(color: DyeColor): Boolean = unlockedMask and (1 shl color.ordinal) != 0

    fun update(
        mask: Int,
        counts: List<Int>,
        required: List<Int>,
        offered: List<List<Identifier>> = List(16) { emptyList() },
        bossUnlocked: Boolean = false,
        grayscaleForced: Boolean = false,
        offeredNames: List<Map<String, Component>> = List(16) { emptyMap() },
        offeredTints: List<Map<String, Int>> = List(16) { emptyMap() },
    ) {
        require(offered.size == 16) { "Unlock state must contain exactly 16 offered lists" }
        require(offeredNames.size == 16) { "Unlock state must contain exactly 16 offered name maps" }
        require(offeredTints.size == 16) { "Unlock state must contain exactly 16 offered tint maps" }
        unlockedMask = mask
        this.counts = counts.toIntArray()
        this.required = required.toIntArray()
        this.offered = offered.map { it.toList() }
        this.offeredNames = offeredNames.map { it.toMap() }
        this.offeredTints = offeredTints.map { it.toMap() }
        this.bossUnlocked = bossUnlocked
        this.grayscaleForced = grayscaleForced
    }

    fun notify(mask: Int) {
        listeners.forEach { it(mask) }
    }
}
