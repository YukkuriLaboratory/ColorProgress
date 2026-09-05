package net.yukulab.colorprogress.datagen

import net.fabricmc.fabric.api.datagen.v1.FabricPackOutput
import net.fabricmc.fabric.api.datagen.v1.provider.FabricTagsProvider
import net.minecraft.core.HolderLookup
import net.minecraft.core.registries.BuiltInRegistries
import net.minecraft.core.registries.Registries
import net.minecraft.resources.Identifier
import net.minecraft.world.item.Item
import net.yukulab.colorprogress.color.ColorClassifier
import net.yukulab.colorprogress.color.ColorTags
import java.util.concurrent.CompletableFuture

/**
 * Emits one `colorprogress:color/<dye>` item tag per [net.minecraft.world.item.DyeColor].
 * Every minecraft-namespace item is added to exactly one tag (partition invariant),
 * checked at generation time.
 */
class ColorItemTagProvider(fabricPackOutput: FabricPackOutput, registriesFuture: CompletableFuture<HolderLookup.Provider>) :
    FabricTagsProvider<Item>(fabricPackOutput, Registries.ITEM, registriesFuture) {
    override fun addTags(provider: HolderLookup.Provider) {
        val emitted = HashSet<Identifier>()
        for ((key, _) in BuiltInRegistries.ITEM.entrySet()) {
            val id = key.identifier()
            if (id.namespace != MINECRAFT_NAMESPACE) continue
            val color = ColorClassifier.classify(id)
            builder(ColorTags.itemTags.getValue(color)).add(key)
            check(emitted.add(id)) { "Item id $id emitted into multiple color tags" }
        }
        val expected = BuiltInRegistries.ITEM.keySet().count { it.namespace == MINECRAFT_NAMESPACE }
        check(emitted.size == expected) {
            "Emitted ${emitted.size} item ids but registry holds $expected minecraft-namespace items"
        }
    }

    private companion object {
        const val MINECRAFT_NAMESPACE = "minecraft"
    }
}
