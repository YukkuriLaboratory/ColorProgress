package net.yukulab.colorprogress

import net.fabricmc.api.ClientModInitializer
import net.yukulab.colorprogress.network.ClientPayloadHandler

object ColorProgressClient : ClientModInitializer {
    override fun onInitializeClient() {
        ClientPayloadHandler.registerAll()
        ClientUnlockState.addListener(GrayscaleHook::onUnlockStateChanged)
        ClientUnlockView.install()
    }
}
