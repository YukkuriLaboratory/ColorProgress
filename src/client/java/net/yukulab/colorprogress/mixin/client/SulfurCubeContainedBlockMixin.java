package net.yukulab.colorprogress.mixin.client;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.block.BlockModelRenderState;
import net.minecraft.client.renderer.entity.layers.SulfurCubeInnerLayer;
import net.yukulab.colorprogress.client.compat.IrisEntityColorCompat;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * The sulfur cube body is drawn in YELLOW, but the block it swallowed is not part of the body: it is judged like the
 * same block placed alone, so a block without a color id of its own does not follow the cube.
 */
@Mixin(SulfurCubeInnerLayer.class)
public abstract class SulfurCubeContainedBlockMixin {
	@WrapOperation(
		method = "submit",
		at = @At(
			value = "INVOKE",
			target = "Lnet/minecraft/client/renderer/block/BlockModelRenderState;submit(Lcom/mojang/blaze3d/vertex/PoseStack;"
				+ "Lnet/minecraft/client/renderer/SubmitNodeCollector;III)V"
		)
	)
	private void colorprogress$judgeContainedBlockAlone(BlockModelRenderState block, PoseStack poseStack, SubmitNodeCollector collector,
		int lightCoords, int overlayCoords, int outlineColor, Operation<Void> original) {
		IrisEntityColorCompat.Saved saved = IrisEntityColorCompat.beginStandaloneBlock();
		try {
			original.call(block, poseStack, collector, lightCoords, overlayCoords, outlineColor);
		} finally {
			IrisEntityColorCompat.end(saved);
		}
	}
}
