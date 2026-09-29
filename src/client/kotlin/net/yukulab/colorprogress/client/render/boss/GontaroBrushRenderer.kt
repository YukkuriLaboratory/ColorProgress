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
import net.yukulab.colorprogress.boss.GontaroBrushEntity
import org.joml.Vector3f

class GontaroBrushRenderState : EntityRenderState() {
    var brushColor: Int = 0
}

/** Giant billboard sprite brush orbiting the boss; camera-facing like the fishing hook. */
class GontaroBrushRenderer(context: EntityRendererProvider.Context) :
    EntityRenderer<GontaroBrushEntity, GontaroBrushRenderState>(context) {
    override fun createRenderState(): GontaroBrushRenderState = GontaroBrushRenderState()

    override fun extractRenderState(entity: GontaroBrushEntity, state: GontaroBrushRenderState, partialTicks: Float) {
        super.extractRenderState(entity, state, partialTicks)
        state.brushColor = entity.getColorState()
    }

    override fun getBoundingBoxForCulling(entity: GontaroBrushEntity, partialTicks: Float): AABB =
        entity.getInterpolatedBoundingBox(partialTicks).inflate(3.0)

    override fun submit(state: GontaroBrushRenderState, poseStack: PoseStack, collector: SubmitNodeCollector, camera: CameraRenderState) {
        if (state.brushColor !in 0..BossPhase.entries.size) return
        val texture = textureForColor(state.brushColor)
        poseStack.pushPose()
        // Use the same vertical offset as the server-side projectile hitbox.
        poseStack.translate(0.0, GontaroBrushEntity.SPRITE_VERTICAL_OFFSET, 0.0)
        poseStack.rotate(camera.orientation)
        val half = (GontaroBrushEntity.SPRITE_SIZE / 2.0).toFloat()
        poseStack.scale(half, half, half)
        collector.submitCustomGeometry(poseStack, RenderTypes.entityCutoutCull(texture)) { pose, buffer ->
            // Quad layout mirrors the vanilla billboard quads (e.g. the fishing hook):
            // all setters must run in that same order to fill the entity vertex format.
            // Flip V so the supplied brush tip points down without replacing the original textures.
            vertex(buffer, pose, state.lightCoords, -1f, -1f, 0f, 0f)
            vertex(buffer, pose, state.lightCoords, 1f, -1f, 1f, 0f)
            vertex(buffer, pose, state.lightCoords, 1f, 1f, 1f, 1f)
            vertex(buffer, pose, state.lightCoords, -1f, 1f, 0f, 1f)
        }
        poseStack.popPose()
        super.submit(state, poseStack, collector, camera)
    }

    private fun textureForColor(color: Int): Identifier = when (color) {
        0 -> Identifier.fromNamespaceAndPath("colorprogress", "textures/entity/boss/brush/color_brush.png")

        else -> Identifier.fromNamespaceAndPath(
            "colorprogress",
            "textures/entity/boss/brush/color_brush_${BossPhase.entries[color - 1].dye.getName()}.png",
        )
    }

    companion object {
        private fun vertex(buffer: VertexConsumer, pose: PoseStack.Pose, light: Int, x: Float, y: Float, u: Float, v: Float) {
            buffer.addVertex(pose, x, y, 0.0f).setColor(-1).setUv(u, v).setOverlay(OverlayTexture.NO_OVERLAY)
                .setLight(light).setNormal(pose, 0f, 0f, 1f)
        }
    }
}
