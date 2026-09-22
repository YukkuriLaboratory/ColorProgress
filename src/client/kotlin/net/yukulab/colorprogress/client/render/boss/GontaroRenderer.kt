package net.yukulab.colorprogress.client.render.boss

import com.mojang.blaze3d.vertex.PoseStack
import net.minecraft.client.renderer.entity.EntityRendererProvider
import net.minecraft.client.renderer.entity.MobRenderer
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState
import net.minecraft.resources.Identifier
import net.yukulab.colorprogress.boss.GontaroEntity

class GontaroRenderState : LivingEntityRenderState() {
    var phase: Int = 1
    var barrierActive: Boolean = false
}

class GontaroRenderer(context: EntityRendererProvider.Context) :
    MobRenderer<GontaroEntity, GontaroRenderState, GontaroFoxModel<GontaroRenderState>>(
        context,
        GontaroFoxModel(context.bakeLayer(GontaroFoxModel.LAYER_LOCATION)),
        1.5f,
    ) {
    init {
        addLayer(GontaroBarrierLayer(this, context))
    }

    override fun createRenderState(): GontaroRenderState = GontaroRenderState()

    override fun extractRenderState(entity: GontaroEntity, state: GontaroRenderState, partialTicks: Float) {
        super.extractRenderState(entity, state, partialTicks)
        state.phase = entity.getSyncedPhase()
        state.barrierActive = entity.isBarrierActive()
    }

    override fun getTextureLocation(state: GontaroRenderState): Identifier = GontaroEntity.textureForPhase(state.phase)

    override fun scale(state: GontaroRenderState, poseStack: PoseStack) {
        // This upright export is ~18.55 model pixels tall, not the vanilla 0.7-block fox.
        // 18.55 / 16 * 10.35 = ~12 blocks. Visual verification is deferred to integration.
        poseStack.scale(10.35f, 10.35f, 10.35f)
    }
}
