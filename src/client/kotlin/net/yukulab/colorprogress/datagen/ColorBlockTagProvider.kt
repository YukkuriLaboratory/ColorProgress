package net.yukulab.colorprogress.datagen

import net.fabricmc.fabric.api.datagen.v1.FabricPackOutput
import net.fabricmc.fabric.api.datagen.v1.provider.FabricTagsProvider
import net.minecraft.core.HolderLookup
import net.minecraft.core.registries.BuiltInRegistries
import net.minecraft.core.registries.Registries
import net.minecraft.resources.Identifier
import net.minecraft.world.level.block.Block
import net.yukulab.colorprogress.color.ColorClassifier
import net.yukulab.colorprogress.color.ColorTags
import java.util.concurrent.CompletableFuture

/**
 * Emits one `colorprogress:color/<dye>` block tag per [net.minecraft.world.item.DyeColor].
 * Every minecraft-namespace block (including blocks without an item form, e.g. water/lava)
 * is added to exactly one tag (partition invariant), checked at generation time.
 */
class ColorBlockTagProvider(fabricPackOutput: FabricPackOutput, registriesFuture: CompletableFuture<HolderLookup.Provider>) :
    FabricTagsProvider<Block>(fabricPackOutput, Registries.BLOCK, registriesFuture) {
    override fun addTags(provider: HolderLookup.Provider) {
        val emitted = HashSet<Identifier>()
        for ((key, _) in BuiltInRegistries.BLOCK.entrySet()) {
            val id = key.identifier()
            if (id.namespace != MINECRAFT_NAMESPACE) continue
            val color = ColorClassifier.classify(id)
            builder(ColorTags.blockTags.getValue(color)).add(key)
            check(emitted.add(id)) { "Block id $id emitted into multiple color tags" }
        }
        val expected = BuiltInRegistries.BLOCK.keySet().count { it.namespace == MINECRAFT_NAMESPACE }
        check(emitted.size == expected) {
            "Emitted ${emitted.size} block ids but registry holds $expected minecraft-namespace blocks"
        }
    }

    private companion object {
        const val MINECRAFT_NAMESPACE = "minecraft"
    }
}
