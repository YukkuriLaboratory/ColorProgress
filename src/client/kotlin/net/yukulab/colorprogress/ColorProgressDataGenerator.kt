package net.yukulab.colorprogress

import net.fabricmc.fabric.api.datagen.v1.DataGeneratorEntrypoint
import net.fabricmc.fabric.api.datagen.v1.FabricDataGenerator
import net.yukulab.colorprogress.datagen.BossTextureGenerator
import net.yukulab.colorprogress.datagen.EnglishLanguageProvider
import net.yukulab.colorprogress.datagen.JapaneseLanguageProvider
import net.yukulab.colorprogress.datagen.ShaderPropertiesProvider

object ColorProgressDataGenerator : DataGeneratorEntrypoint {
    override fun onInitializeDataGenerator(fabricDataGenerator: FabricDataGenerator) {
        val pack = fabricDataGenerator.createPack()
        pack.addProvider(::BossTextureGenerator)
        pack.addProvider(::ShaderPropertiesProvider)
        pack.addProvider(::EnglishLanguageProvider)
        pack.addProvider(::JapaneseLanguageProvider)
    }
}
