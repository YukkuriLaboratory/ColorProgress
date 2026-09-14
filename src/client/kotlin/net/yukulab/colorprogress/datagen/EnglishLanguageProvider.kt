package net.yukulab.colorprogress.datagen

import net.fabricmc.fabric.api.datagen.v1.FabricPackOutput
import net.fabricmc.fabric.api.datagen.v1.provider.FabricLanguageProvider
import net.minecraft.core.HolderLookup
import java.util.concurrent.CompletableFuture

class EnglishLanguageProvider(output: FabricPackOutput, registries: CompletableFuture<HolderLookup.Provider>) :
    FabricLanguageProvider(output, "en_us", registries) {
    override fun generateTranslations(registries: HolderLookup.Provider, translationBuilder: TranslationBuilder) {
        langEntries.forEach { translationBuilder.add(it.key, it.english) }
    }
}
