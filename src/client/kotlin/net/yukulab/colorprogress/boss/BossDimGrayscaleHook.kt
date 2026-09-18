package net.yukulab.colorprogress.boss

import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents
import net.fabricmc.loader.api.FabricLoader
import net.yukulab.colorprogress.IrisReloader
import net.yukulab.colorprogress.ShaderpackDeployer
import org.slf4j.LoggerFactory
import java.io.IOException
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption

object BossDimGrayscaleHook {
    private val logger = LoggerFactory.getLogger(BossDimGrayscaleHook::class.java)
    private var lastDisabled: Boolean? = null

    fun register() {
        ClientTickEvents.START_CLIENT_TICK.register { update(ClientBossState.inBossDim) }
        ClientPlayConnectionEvents.JOIN.register { _, _, _ -> update(ClientBossState.inBossDim) }
        ClientPlayConnectionEvents.DISCONNECT.register { _, _ -> update(false) }
    }

    private fun update(disabled: Boolean) {
        if (disabled == lastDisabled) return
        lastDisabled = disabled
        if (!FabricLoader.getInstance().isModLoaded("iris")) return
        try {
            val include = ShaderpackDeployer.packDirectory().resolve("shaders/lib/colorprogress_disabled.glsl")
            if (!Files.isRegularFile(include)) return
            val content = "#define COLORPROGRESS_GRAYSCALE_DISABLED ${if (disabled) 1 else 0}\n"
            if (Files.readString(include) == content) return
            val temporary = include.resolveSibling("${include.fileName}.tmp")
            Files.writeString(temporary, content)
            try {
                Files.move(temporary, include, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
            } catch (_: AtomicMoveNotSupportedException) {
                Files.move(temporary, include, StandardCopyOption.REPLACE_EXISTING)
            }
            IrisReloader.requestReload()
        } catch (exception: IOException) {
            lastDisabled = null
            logger.warn("Unable to update boss dimension grayscale exemption", exception)
        }
    }
}
