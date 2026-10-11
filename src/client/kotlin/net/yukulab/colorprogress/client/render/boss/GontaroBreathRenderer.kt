package net.yukulab.colorprogress.client.render.boss

import com.mojang.blaze3d.vertex.PoseStack
import com.mojang.blaze3d.vertex.VertexConsumer
import net.minecraft.client.renderer.SubmitNodeCollector
import net.minecraft.client.renderer.entity.EntityRenderer
import net.minecraft.client.renderer.entity.EntityRendererProvider
import net.minecraft.client.renderer.entity.state.EntityRenderState
import net.minecraft.client.renderer.rendertype.RenderTypes
import net.minecraft.client.renderer.state.level.CameraRenderState
import net.minecraft.client.renderer.texture.OverlayTexture
import net.minecraft.resources.Identifier
import net.minecraft.world.phys.AABB
import net.yukulab.colorprogress.boss.BossPhase
import net.yukulab.colorprogress.boss.GontaroBreathEntity
import org.joml.Vector3f

class GontaroBreathRenderState : EntityRenderState() {
    var phase: BossPhase = BossPhase.GREEN
}

/** Camera-facing fox-fire sprite for the incoming breath, colored per boss phase. */
class GontaroBreathRenderer(context: EntityRendererProvider.Context) :
    EntityRenderer<GontaroBreathEntity, GontaroBreathRenderState>(context) {
    override fun createRenderState(): GontaroBreathRenderState = GontaroBreathRenderState()

    override fun extractRenderState(entity: GontaroBreathEntity, state: GontaroBreathRenderState, partialTicks: Float) {
        super.extractRenderState(entity, state, partialTicks)
        state.phase = entity.phase
    }

    override fun getBoundingBoxForCulling(entity: GontaroBreathEntity, partialTicks: Float): AABB =
        entity.getInterpolatedBoundingBox(partialTicks).inflate(SPRITE_SIZE)

    override fun submit(state: GontaroBreathRenderState, poseStack: PoseStack, collector: SubmitNodeCollector, camera: CameraRenderState) {
        poseStack.pushPose()
        poseStack.rotate(camera.orientation)
        val half = (SPRITE_SIZE / 2.0).toFloat()
        poseStack.scale(half, half, half)
        collector.submitCustomGeometry(poseStack, RenderTypes.entityCutoutCull(textureFor(state.phase))) { pose, buffer ->
            // Quad layout mirrors the vanilla billboard quads (e.g. the fishing hook):
            // all setters must run in that same order to fill the entity vertex format.
            vertex(buffer, pose, state.lightCoords, -1f, -1f, 0f, 0f)
            vertex(buffer, pose, state.lightCoords, 1f, -1f, 1f, 0f)
            vertex(buffer, pose, state.lightCoords, 1f, 1f, 1f, 1f)
            vertex(buffer, pose, state.lightCoords, -1f, 1f, 0f, 1f)
        }
        poseStack.popPose()
        super.submit(state, poseStack, collector, camera)
    }

    private fun textureFor(phase: BossPhase): Identifier = Identifier.fromNamespaceAndPath(
        "colorprogress",
        "textures/gui/fox_fire_${phase.dye.getName()}.png",
    )

    companion object {
        // Sprite edge length in blocks; the server-side hitbox stays 0.25x0.25.
        const val SPRITE_SIZE = 2.0

        private fun vertex(buffer: VertexConsumer, pose: PoseStack.Pose, light: Int, x: Float, y: Float, u: Float, v: Float) {
            buffer.addVertex(pose, x, y, 0.0f).setColor(-1).setUv(u, v).setOverlay(OverlayTexture.NO_OVERLAY)
                .setLight(light).setNormal(pose, 0f, 0f, 1f)
        }
    }
}
