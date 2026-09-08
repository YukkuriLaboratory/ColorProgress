package net.yukulab.colorprogress

import me.shedaniel.autoconfig.AutoConfig
import net.fabricmc.loader.api.FabricLoader
import net.yukulab.colorprogress.iris.IrisShaderPackConfig
import org.slf4j.LoggerFactory
import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption

/**
 * Deploys the bundled B1 prototype shader pack next to Iris on startup.
 *
 * Iris reads `iris.properties` when the RenderSystem initializes, which happens after
 * every mod initializer has run, so deploying from the client initializer is early
 * enough for the pack to be picked up on the very first launch.
 */
object ShaderpackDeployer {
    private val logger = LoggerFactory.getLogger(ShaderpackDeployer::class.java)

    // Hardcoded because MOD_ID is internal to the shared source set and this object
    // lives in the client source set, which compiles against the shared one as a library.
    private const val MOD_CONTAINER_ID = "colorprogress"
    private const val BUNDLED_PACK_ROOT = "assets/colorprogress/shaderpack"
    private const val IRIS_PROPERTIES = "config/iris.properties"

    fun packDirectory(): Path = FabricLoader.getInstance().gameDir.resolve("shaderpacks").resolve(IrisShaderPackConfig.PACK_NAME)

    fun deployIfEnabled() {
        val loader = FabricLoader.getInstance()
        if (!loader.isModLoaded("iris")) {
            return
        }
        if (!AutoConfig.getConfigHolder(ModConfig::class.java).config.autoDeployShaderpack) {
            logger.info("Bundled shader pack auto-deploy is disabled in the ColorProgress config")
            return
        }

        val gameDirectory = loader.gameDir
        try {
            copyBundledPack(loader)
            selectPackInIrisConfig(gameDirectory)
        } catch (exception: IOException) {
            logger.warn("Unable to deploy the bundled shader pack", exception)
        }
    }

    /**
     * Copies the pack shipped inside this mod's jar into `shaderpacks/ColorProgress-B1`.
     * The target directory is wiped first so that files dropped from the bundled pack
     * (e.g. shaders removed between mod versions) disappear from the deployed copy too —
     * a stale shader file left behind makes Iris fail the whole pack at compile time.
     */
    private fun copyBundledPack(loader: FabricLoader) {
        // The pack is a classpath resource, not a java.io.File. Fabric Loader exposes each
        // mod root as a java.nio Path that is either a classes directory (dev) or a zip
        // filesystem path inside the jar (production), so walking it works in both.
        val source = loader.getModContainer(MOD_CONTAINER_ID).orElseThrow()
            .rootPaths
            .asSequence()
            .map { it.resolve(BUNDLED_PACK_ROOT) }
            .firstOrNull { Files.isDirectory(it) }
        if (source == null) {
            logger.warn("Bundled shader pack not found at {} in the ColorProgress jar", BUNDLED_PACK_ROOT)
            return
        }

        val target = packDirectory()
        target.toFile().deleteRecursively()
        Files.walk(source).use { paths ->
            paths.forEach { path ->
                val destination = target.resolve(source.relativize(path).toString())
                if (Files.isDirectory(path)) {
                    Files.createDirectories(destination)
                } else {
                    Files.createDirectories(destination.parent)
                    Files.copy(path, destination, StandardCopyOption.REPLACE_EXISTING)
                }
            }
        }
        logger.info("Deployed the bundled shader pack to {}", target)
    }

    private fun selectPackInIrisConfig(gameDirectory: Path) {
        val propertiesPath = gameDirectory.resolve(IRIS_PROPERTIES)
        val existing = propertiesPath.takeIf { Files.isRegularFile(it) }?.let { Files.readString(it) }
        val result = IrisShaderPackConfig.merge(existing)
        if (result.content == null) {
            logger.info(
                "Iris is already configured for the '{}' shader pack; leaving that selection untouched",
                IrisShaderPackConfig.currentPack(existing),
            )
            return
        }
        if (result.content != existing) {
            Files.createDirectories(propertiesPath.parent)
            Files.writeString(propertiesPath, result.content)
            logger.info("Enabled the bundled shader pack '{}' in Iris", IrisShaderPackConfig.PACK_NAME)
        }
    }
}
