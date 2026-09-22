package net.yukulab.colorprogress.client.render.boss

import net.minecraft.client.renderer.entity.EntityRendererProvider
import net.minecraft.client.renderer.entity.layers.EnergySwirlLayer
import net.minecraft.resources.Identifier
import kotlin.math.cos

/** Vanilla Wither energy swirl, shown only while the encounter's damage gate is closed. */
class GontaroBarrierLayer(renderer: GontaroRenderer, context: EntityRendererProvider.Context) :
    EnergySwirlLayer<GontaroRenderState, GontaroFoxModel<GontaroRenderState>>(renderer) {
    private val armorModel = GontaroFoxModel<GontaroRenderState>(context.bakeLayer(GontaroFoxModel.ARMOR_LAYER_LOCATION))

    override fun isPowered(state: GontaroRenderState): Boolean = state.barrierActive

    override fun xOffset(time: Float): Float = cos(time * 0.02f) * 3f

    override fun getTextureLocation(): Identifier = TEXTURE

    override fun model(): GontaroFoxModel<GontaroRenderState> = armorModel

    companion object {
        private val TEXTURE = Identifier.withDefaultNamespace("textures/entity/wither/wither_armor.png")
    }
}
