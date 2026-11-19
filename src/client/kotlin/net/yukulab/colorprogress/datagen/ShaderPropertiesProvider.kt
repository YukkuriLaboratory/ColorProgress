package net.yukulab.colorprogress.datagen

import com.google.common.hash.Hashing
import net.fabricmc.fabric.api.datagen.v1.FabricPackOutput
import net.minecraft.data.CachedOutput
import net.minecraft.data.DataProvider
import net.yukulab.colorprogress.iris.renderBlockPropertiesFile
import net.yukulab.colorprogress.iris.renderEntityPropertiesFile
import net.yukulab.colorprogress.iris.renderItemPropertiesFile
import java.nio.file.Path
import java.util.concurrent.CompletableFuture

class ShaderPropertiesProvider(output: FabricPackOutput) : DataProvider {
    private val shadersDirectory = System.getProperty("colorprogress.shaderpackShadersDir")?.let(Path::of)
        ?: output.outputFolder.resolve("assets/colorprogress/shaderpack/shaders")

    override fun run(output: CachedOutput): CompletableFuture<*> = CompletableFuture.runAsync {
        val files = mapOf(
            "block.properties" to renderBlockPropertiesFile(),
            "item.properties" to renderItemPropertiesFile(),
            "entity.properties" to renderEntityPropertiesFile(),
        )
        for ((name, content) in files) {
            val bytes = content.toByteArray(Charsets.UTF_8)
            output.writeIfNeeded(shadersDirectory.resolve(name), bytes, Hashing.sha256().hashBytes(bytes))
        }
    }

    override fun getName(): String = "ColorProgress Iris shader properties"
}
