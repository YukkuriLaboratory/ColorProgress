package net.yukulab.colorprogress.client.render

import com.mojang.blaze3d.vertex.PoseStack
import net.minecraft.client.renderer.SubmitNodeCollector
import net.minecraft.client.renderer.entity.EntityRenderer
import net.minecraft.client.renderer.entity.EntityRendererProvider
import net.minecraft.client.renderer.entity.state.EntityRenderState
import net.minecraft.client.renderer.rendertype.RenderTypes
import net.minecraft.client.renderer.state.level.CameraRenderState
import net.minecraft.util.ARGB
import net.minecraft.util.RandomSource
import net.minecraft.world.phys.AABB
import net.yukulab.colorprogress.entity.ColorBrushEffectEntity
import org.joml.Quaternionf
import org.joml.Vector3f
import kotlin.math.PI
import kotlin.math.sqrt

class ColorBrushEffectRenderState : EntityRenderState() {
    var effectAge: Float = 0f
    var raySeed: Long = 0L
}

/** The reference burst uses three triangles per ray and the vanilla dragon's additive render type. */
class ColorBrushEffectRenderer(context: EntityRendererProvider.Context) :
    EntityRenderer<ColorBrushEffectEntity, ColorBrushEffectRenderState>(context) {
    override fun createRenderState(): ColorBrushEffectRenderState = ColorBrushEffectRenderState()

    override fun extractRenderState(entity: ColorBrushEffectEntity, state: ColorBrushEffectRenderState, partialTicks: Float) {
        super.extractRenderState(entity, state, partialTicks)
        state.effectAge = entity.getEffectAge() + partialTicks
        state.raySeed = entity.id * 432L
    }

    override fun getBoundingBoxForCulling(entity: ColorBrushEffectEntity, partialTicks: Float): AABB =
        entity.getInterpolatedBoundingBox(partialTicks).inflate(40.0)

    override fun submit(
        state: ColorBrushEffectRenderState,
        poseStack: PoseStack,
        collector: SubmitNodeCollector,
        camera: CameraRenderState,
    ) {
        val progress = (state.effectAge / ColorBrushEffectEntity.MAX_AGE).coerceIn(0f, 1f)
        val intensity = (1f - ((progress - 0.8f) / 0.2f).coerceAtLeast(0f)).coerceAtLeast(0f)
        poseStack.pushPose()
        poseStack.translate(0.0, 1.0, 0.0)
        collector.submitCustomGeometry(poseStack, RenderTypes.dragonRays()) { pose, buffer ->
            val random = RandomSource.createThreadLocalInstance(state.raySeed)
            val centerColor = ARGB.colorFromFloat(intensity, 1f, 1f, 1f)
            val tipColor = 0x00FF00FF
            val center = Vector3f()
            val left = Vector3f()
            val right = Vector3f()
            val bottom = Vector3f()
            val rotation = Quaternionf()
            val rays = ((progress + progress * progress) / 2f * 60f).toInt()
            val fullTurn = (PI * 2).toFloat()
            val halfSqrtThree = sqrt(3f) / 2f
            repeat(rays) {
                rotation.rotationXYZ(random.nextFloat() * fullTurn, random.nextFloat() * fullTurn, random.nextFloat() * fullTurn)
                    .rotateXYZ(
                        random.nextFloat() * fullTurn,
                        random.nextFloat() * fullTurn,
                        random.nextFloat() * fullTurn + progress * (PI / 2).toFloat(),
                    )
                pose.rotate(rotation)
                // The requested reference starts large and contracts during the final fade.
                val length = random.nextFloat() * 20f + 5f + intensity * 10f
                val width = random.nextFloat() * 2f + 1f + intensity * 2f
                left.set(-halfSqrtThree * width, length, -0.5f * width)
                right.set(halfSqrtThree * width, length, -0.5f * width)
                bottom.set(0f, length, width)
                buffer.addVertex(pose, center).setColor(centerColor)
                buffer.addVertex(pose, left).setColor(tipColor)
                buffer.addVertex(pose, right).setColor(tipColor)
                buffer.addVertex(pose, center).setColor(centerColor)
                buffer.addVertex(pose, right).setColor(tipColor)
                buffer.addVertex(pose, bottom).setColor(tipColor)
                buffer.addVertex(pose, center).setColor(centerColor)
                buffer.addVertex(pose, bottom).setColor(tipColor)
                buffer.addVertex(pose, left).setColor(tipColor)
            }
        }
        poseStack.popPose()
        super.submit(state, poseStack, collector, camera)
    }
}
