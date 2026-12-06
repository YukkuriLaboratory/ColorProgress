package net.yukulab.colorprogress.state

import com.mojang.serialization.Codec
import com.mojang.serialization.codecs.RecordCodecBuilder
import net.minecraft.core.BlockPos
import net.minecraft.network.chat.Component
import net.minecraft.network.chat.ComponentSerialization
import net.minecraft.resources.Identifier
import net.minecraft.server.MinecraftServer
import net.minecraft.util.datafix.DataFixTypes
import net.minecraft.world.item.DyeColor
import net.minecraft.world.level.saveddata.SavedData
import net.minecraft.world.level.saveddata.SavedDataType
import java.util.Collections
import java.util.EnumSet
import java.util.Optional

class ColorProgressState private constructor(
    private val unlockedState: EnumSet<DyeColor>,
    private val offeredState: MutableMap<DyeColor, MutableList<Identifier>>,
    private val offeredNamesState: MutableMap<DyeColor, MutableMap<Identifier, Component>>,
    private val offeredTintsState: MutableMap<DyeColor, MutableMap<Identifier, Int>>,
    private var altarPosition: BlockPos?,
    private var grayscaleForcedState: Boolean = false,
    private var starterAltarGrantedState: Boolean = false,
) : SavedData() {
    constructor() : this(EnumSet.noneOf(DyeColor::class.java), mutableMapOf(), mutableMapOf(), mutableMapOf(), null)

    val altarPos: BlockPos?
        get() = altarPosition

    @set:JvmName("setGrayscaleForcedValue")
    var grayscaleForced: Boolean
        get() = grayscaleForcedState
        private set(value) {
            grayscaleForcedState = value
        }

    fun setGrayscaleForced(forced: Boolean) {
        if (grayscaleForced == forced) return
        grayscaleForced = forced
        setDirty()
    }

    /** Whether the world already decided who owns its single starter altar item (see `StarterAltar`). */
    val starterAltarGranted: Boolean
        get() = starterAltarGrantedState

    fun markStarterAltarGranted() {
        if (starterAltarGrantedState) return
        starterAltarGrantedState = true
        setDirty()
    }

    fun setAltarPos(pos: BlockPos?) {
        altarPosition = pos?.immutable()
        setDirty()
    }

    val unlocked: Set<DyeColor> = Collections.unmodifiableSet(unlockedState)
    val offered: Map<DyeColor, List<Identifier>>
        get() = Collections.unmodifiableMap(
            offeredState.mapValues { (_, itemIds) -> Collections.unmodifiableList(itemIds) },
        )

    /** Display names captured at offering time, e.g. the concrete potion of a `minecraft:potion` entry. */
    val offeredNames: Map<DyeColor, Map<Identifier, Component>>
        get() = Collections.unmodifiableMap(
            offeredNamesState.mapValues { (_, names) -> Collections.unmodifiableMap(names) },
        )

    /** Potion liquid colors (RGB) captured at offering time, for tinting the overlay bottle icon. */
    val offeredTints: Map<DyeColor, Map<Identifier, Int>>
        get() = Collections.unmodifiableMap(
            offeredTintsState.mapValues { (_, tints) -> Collections.unmodifiableMap(tints) },
        )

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

    fun addOffered(color: DyeColor, itemId: Identifier, name: Component? = null, tint: Int? = null): Boolean {
        val itemIds = offeredState.getOrPut(color) { mutableListOf() }
        if (itemId in itemIds) return false
        itemIds.add(itemId)
        if (name != null) offeredNamesState.getOrPut(color) { mutableMapOf() }[itemId] = name
        if (tint != null) offeredTintsState.getOrPut(color) { mutableMapOf() }[itemId] = tint
        setDirty()
        return true
    }

    fun removeOffered(color: DyeColor): Boolean {
        offeredNamesState.remove(color)
        offeredTintsState.remove(color)
        val changed = offeredState.remove(color) != null
        if (changed) {
            setDirty()
        }
        return changed
    }

    fun unlockedMask(): Int = unlockedState.fold(0) { mask, color -> mask or (1 shl color.ordinal) }

    fun allColorsUnlocked(): Boolean = unlocked.size == DyeColor.entries.size

    fun counts(): List<Int> = DyeColor.entries.map { color -> offeredState[color]?.size ?: 0 }

    companion object {
        private data class OfferedItems(
            val color: DyeColor,
            val itemIds: List<Identifier>,
            val names: Map<String, Component> = emptyMap(),
            val tints: Map<String, Int> = emptyMap(),
        ) {
            companion object {
                val CODEC: Codec<OfferedItems> = RecordCodecBuilder.create { instance ->
                    instance
                        .group(
                            DyeColor.CODEC.fieldOf("color").forGetter(OfferedItems::color),
                            Identifier.CODEC.listOf().fieldOf("item_ids").forGetter(OfferedItems::itemIds),
                            Codec.unboundedMap(Codec.STRING, ComponentSerialization.CODEC)
                                .optionalFieldOf("names", emptyMap()).forGetter(OfferedItems::names),
                            Codec.unboundedMap(Codec.STRING, Codec.INT)
                                .optionalFieldOf("tints", emptyMap()).forGetter(OfferedItems::tints),
                        ).apply(instance, ::OfferedItems)
                }
            }
        }

        val CODEC: Codec<ColorProgressState> = RecordCodecBuilder.create { instance ->
            instance
                .group(
                    DyeColor.CODEC.listOf().fieldOf("unlocked").forGetter { it.unlockedState.toList() },
                    OfferedItems.CODEC.listOf().fieldOf("offered").forGetter { state ->
                        state.offeredState.map { (color, itemIds) ->
                            OfferedItems(
                                color,
                                itemIds.toList(),
                                state.offeredNamesState[color]?.entries?.associate { (id, name) -> id.toString() to name } ?: emptyMap(),
                                state.offeredTintsState[color]?.entries?.associate { (id, tint) -> id.toString() to tint } ?: emptyMap(),
                            )
                        }
                    },
                    BlockPos.CODEC.optionalFieldOf("altar_pos").forGetter { Optional.ofNullable(it.altarPosition) },
                    Codec.BOOL.optionalFieldOf("grayscale_forced", false).forGetter(ColorProgressState::grayscaleForced),
                    Codec.BOOL.optionalFieldOf("starter_altar_granted", false).forGetter(ColorProgressState::starterAltarGranted),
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

        private fun fromSerialized(
            unlocked: List<DyeColor>,
            offered: List<OfferedItems>,
            altarPos: Optional<BlockPos>,
            grayscaleForced: Boolean,
            starterAltarGranted: Boolean,
        ): ColorProgressState = ColorProgressState(
            EnumSet.copyOf(unlocked.ifEmpty { EnumSet.noneOf(DyeColor::class.java) }),
            offered.associateTo(mutableMapOf()) { entry -> entry.color to entry.itemIds.toMutableList() },
            offered.associateTo(mutableMapOf()) { entry ->
                val names = mutableMapOf<Identifier, Component>()
                entry.names.forEach { (id, name) -> Identifier.tryParse(id)?.let { names[it] = name } }
                entry.color to names
            },
            offered.associateTo(mutableMapOf()) { entry ->
                val tints = mutableMapOf<Identifier, Int>()
                entry.tints.forEach { (id, tint) -> Identifier.tryParse(id)?.let { tints[it] = tint } }
                entry.color to tints
            },
            altarPos.orElse(null),
            grayscaleForced,
            starterAltarGranted,
        )
    }
}
