package net.yukulab.colorprogress

import net.fabricmc.fabric.api.datagen.v1.DataGeneratorEntrypoint
import net.fabricmc.fabric.api.datagen.v1.FabricDataGenerator
import net.yukulab.colorprogress.datagen.ShaderPropertiesProvider

object ColorProgressDataGenerator : DataGeneratorEntrypoint {
    override fun onInitializeDataGenerator(fabricDataGenerator: FabricDataGenerator) {
        fabricDataGenerator.createPack().addProvider(::ShaderPropertiesProvider)
    }
}
