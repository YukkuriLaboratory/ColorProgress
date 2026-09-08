package net.yukulab.colorprogress

import net.fabricmc.api.ClientModInitializer
import net.minecraft.client.gui.screens.MenuScreens
import net.yukulab.colorprogress.client.colorname.ColorNameDisplay
import net.yukulab.colorprogress.client.screen.AltarScreen
import net.yukulab.colorprogress.network.ClientPayloadHandler
import net.yukulab.colorprogress.registry.ModMenus

object ColorProgressClient : ClientModInitializer {
    override fun onInitializeClient() {
        // Deploys the bundled shader pack before Iris reads iris.properties at RenderSystem init.
        ShaderpackDeployer.deployIfEnabled()
        IrisReloader.register()
        ClientPayloadHandler.registerAll()
        ClientUnlockState.addListener(GrayscaleHook::onUnlockStateChanged)
        ClientUnlockView.install()
        ColorNameDisplay.install()
        MenuScreens.register(ModMenus.ALTAR, ::AltarScreen)
    }
}
