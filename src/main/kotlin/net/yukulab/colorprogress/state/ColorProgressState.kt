package net.yukulab.colorprogress.state

import com.mojang.serialization.Codec
import com.mojang.serialization.codecs.RecordCodecBuilder
import net.minecraft.resources.Identifier
import net.minecraft.server.MinecraftServer
import net.minecraft.util.datafix.DataFixTypes
import net.minecraft.world.item.DyeColor
import net.minecraft.world.level.saveddata.SavedData
import net.minecraft.world.level.saveddata.SavedDataType
import java.util.Collections
import java.util.EnumSet

class ColorProgressState private constructor(
    private val unlockedState: EnumSet<DyeColor>,
    private val offeredState: MutableMap<DyeColor, MutableSet<Identifier>>,
    private var altarPlacedState: Boolean,
) : SavedData() {
    constructor() : this(EnumSet.noneOf(DyeColor::class.java), mutableMapOf(), false)

    val unlocked: Set<DyeColor> = Collections.unmodifiableSet(unlockedState)
    val offered: Map<DyeColor, Set<Identifier>>
        get() = Collections.unmodifiableMap(
            offeredState.mapValues { (_, itemIds) -> Collections.unmodifiableSet(itemIds) },
        )

    val isAltarPlaced: Boolean
        get() = altarPlacedState

    fun markAltarPlaced() {
        if (!altarPlacedState) {
            altarPlacedState = true
            setDirty()
        }
    }

    fun clearAltarPlaced() {
        if (altarPlacedState) {
            altarPlacedState = false
            setDirty()
        }
    }

    fun unlock(color: DyeColor): Boolean {
        val changed = unlockedState.add(color)
        if (changed) {
            setDirty()
        }
        return changed
    }

    fun removeUnlocked(color: DyeColor): Boolean {
        val changed = unlockedState.remove(color)
        if (changed) {
            setDirty()
        }
        return changed
    }

    fun addOffered(color: DyeColor, itemId: Identifier): Boolean {
        val changed = offeredState.getOrPut(color) { mutableSetOf() }.add(itemId)
        if (changed) {
            setDirty()
        }
        return changed
    }

    fun removeOffered(color: DyeColor): Boolean {
        val changed = offeredState.remove(color) != null
        if (changed) {
            setDirty()
        }
        return changed
    }

    fun unlockedMask(): Int = unlockedState.fold(0) { mask, color -> mask or (1 shl color.ordinal) }

    fun counts(): List<Int> = DyeColor.entries.map { color -> offeredState[color]?.size ?: 0 }

    companion object {
        private data class OfferedItems(val color: DyeColor, val itemIds: List<Identifier>) {
            companion object {
                val CODEC: Codec<OfferedItems> = RecordCodecBuilder.create { instance ->
                    instance
                        .group(
                            DyeColor.CODEC.fieldOf("color").forGetter(OfferedItems::color),
                            Identifier.CODEC.listOf().fieldOf("item_ids").forGetter(OfferedItems::itemIds),
                        ).apply(instance, ::OfferedItems)
                }
            }
        }

        val CODEC: Codec<ColorProgressState> = RecordCodecBuilder.create { instance ->
            instance
                .group(
                    DyeColor.CODEC.listOf().fieldOf("unlocked").forGetter { it.unlockedState.toList() },
                    OfferedItems.CODEC.listOf().fieldOf("offered").forGetter { state ->
                        state.offeredState.map { (color, itemIds) -> OfferedItems(color, itemIds.toList()) }
                    },
                    Codec.BOOL.optionalFieldOf("altar_placed", false).forGetter { it.altarPlacedState },
                ).apply(instance, ::fromSerialized)
        }

        val TYPE: SavedDataType<ColorProgressState> =
            SavedDataType(
                Identifier.fromNamespaceAndPath("colorprogress", "progress"),
                ::ColorProgressState,
                CODEC,
                DataFixTypes.SAVED_DATA_COMMAND_STORAGE,
            )

        fun get(server: MinecraftServer): ColorProgressState = server.overworld().dataStorage.computeIfAbsent(TYPE)

        private fun fromSerialized(unlocked: List<DyeColor>, offered: List<OfferedItems>, altarPlaced: Boolean): ColorProgressState =
            ColorProgressState(
                EnumSet.copyOf(unlocked.ifEmpty { EnumSet.noneOf(DyeColor::class.java) }),
                offered.associateTo(mutableMapOf()) { entry -> entry.color to entry.itemIds.toMutableSet() },
                altarPlaced,
            )
    }
}
