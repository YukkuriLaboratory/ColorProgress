package net.yukulab.colorprogress

import net.fabricmc.api.ClientModInitializer
import net.fabricmc.fabric.api.client.rendering.v1.EntityRendererRegistry
import net.fabricmc.fabric.api.client.rendering.v1.ModelLayerRegistry
import net.minecraft.client.gui.screens.MenuScreens
import net.minecraft.client.renderer.entity.NoopRenderer
import net.yukulab.colorprogress.boss.BossDimGrayscaleHook
import net.yukulab.colorprogress.client.colorname.ColorNameDisplay
import net.yukulab.colorprogress.client.render.ColorBrushEffectRenderer
import net.yukulab.colorprogress.client.render.boss.GontaroBreathRenderer
import net.yukulab.colorprogress.client.render.boss.GontaroFoxModel
import net.yukulab.colorprogress.client.render.boss.GontaroRenderer
import net.yukulab.colorprogress.client.screen.AltarScreen
import net.yukulab.colorprogress.network.ClientPayloadHandler
import net.yukulab.colorprogress.registry.ModEntities
import net.yukulab.colorprogress.registry.ModMenus

object ColorProgressClient : ClientModInitializer {
    override fun onInitializeClient() {
        // Deploys the bundled shader pack before Iris reads iris.properties at RenderSystem init.
        ShaderpackDeployer.deployIfEnabled()
        IrisReloader.register()
        BossDimGrayscaleHook.register()
        ClientPayloadHandler.registerAll()
        ClientUnlockState.addListener(GrayscaleHook::onUnlockStateChanged)
        ClientUnlockView.install()
        ColorNameDisplay.install()
        MenuScreens.register(ModMenus.ALTAR, ::AltarScreen)
        ModelLayerRegistry.registerModelLayer(GontaroFoxModel.LAYER_LOCATION, GontaroFoxModel<*>::createBodyLayer)
        ModelLayerRegistry.registerModelLayer(GontaroFoxModel.ARMOR_LAYER_LOCATION, GontaroFoxModel<*>::createArmorLayer)
        EntityRendererRegistry.register(ModEntities.GONTARO, ::GontaroRenderer)
        EntityRendererRegistry.register(ModEntities.GONTARO_BREATH, ::GontaroBreathRenderer)
        EntityRendererRegistry.register(ModEntities.GONTARO_BREATH_CLOUD, ::NoopRenderer)
        EntityRendererRegistry.register(ModEntities.COLOR_BRUSH_EFFECT, ::ColorBrushEffectRenderer)
    }
}
