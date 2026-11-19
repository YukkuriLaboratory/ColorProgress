package net.yukulab.colorprogress

import net.fabricmc.loader.api.FabricLoader
import net.yukulab.colorprogress.iris.renderBlockPropertiesFile
import net.yukulab.colorprogress.iris.renderEntityPropertiesFile
import net.yukulab.colorprogress.iris.renderItemPropertiesFile
import net.yukulab.colorprogress.iris.writeIfChanged
import org.slf4j.LoggerFactory
import java.io.IOException
import java.nio.file.Files

object ShaderPropertiesHook {
    private val logger = LoggerFactory.getLogger(ShaderPropertiesHook::class.java)

    fun regenerate() {
        if (!FabricLoader.getInstance().isModLoaded("iris")) return
        val shaders = ShaderpackDeployer.packDirectory().resolve("shaders")
        if (!Files.isDirectory(shaders)) return
        try {
            val blocksChanged = writeIfChanged(shaders.resolve("block.properties"), renderBlockPropertiesFile())
            val itemsChanged = writeIfChanged(shaders.resolve("item.properties"), renderItemPropertiesFile())
            val entitiesChanged = writeIfChanged(shaders.resolve("entity.properties"), renderEntityPropertiesFile())
            if (blocksChanged || itemsChanged || entitiesChanged) IrisReloader.requestReload()
        } catch (exception: IOException) {
            logger.warn("Unable to regenerate the ColorProgress shader properties", exception)
        }
    }
}
