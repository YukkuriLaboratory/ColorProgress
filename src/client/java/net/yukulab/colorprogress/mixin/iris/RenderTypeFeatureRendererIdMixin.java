package net.yukulab.colorprogress.mixin.iris;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.feature.RenderTypeFeatureRenderer;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.yukulab.colorprogress.client.compat.IrisMovingBlockCompat;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Marks the vertex builder handed out while a moving block group is built with that block's Iris block id. Outside
 * such a group, and for other feature renderers, this only reads the compat's current group.
 */
@Mixin(RenderTypeFeatureRenderer.class)
public abstract class RenderTypeFeatureRendererIdMixin {
	@ModifyReturnValue(method = "getVertexBuilder", at = @At("RETURN"), require = 0)
	private VertexConsumer colorprogress$markBuilder(VertexConsumer builder, RenderType renderType) {
		IrisMovingBlockCompat.stamp(this, builder, renderType.isOutline());
		return builder;
	}
}
