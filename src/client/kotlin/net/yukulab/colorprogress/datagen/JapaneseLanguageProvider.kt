package net.yukulab.colorprogress.datagen

import net.fabricmc.fabric.api.datagen.v1.FabricPackOutput
import net.fabricmc.fabric.api.datagen.v1.provider.FabricLanguageProvider
import net.minecraft.core.HolderLookup
import java.util.concurrent.CompletableFuture

class JapaneseLanguageProvider(output: FabricPackOutput, registries: CompletableFuture<HolderLookup.Provider>) :
    FabricLanguageProvider(output, "ja_jp", registries) {
    override fun generateTranslations(registries: HolderLookup.Provider, translationBuilder: TranslationBuilder) {
        langEntries.forEach { translationBuilder.add(it.key, it.japanese) }
    }
}
