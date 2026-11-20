package net.yukulab.colorprogress.mixin.client;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.block.BlockModelRenderState;
import net.minecraft.client.renderer.entity.ItemFrameRenderer;
import net.minecraft.client.renderer.entity.state.ItemFrameRenderState;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.yukulab.colorprogress.client.compat.IrisEntityColorCompat;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** The wooden frame takes the item frame item's color; the framed item and map keep their own. */
@Mixin(ItemFrameRenderer.class)
public abstract class ItemFrameBodyColorMixin {
	@WrapOperation(
		method = "submit(Lnet/minecraft/client/renderer/entity/state/ItemFrameRenderState;Lcom/mojang/blaze3d/vertex/PoseStack;"
			+ "Lnet/minecraft/client/renderer/SubmitNodeCollector;Lnet/minecraft/client/renderer/state/level/CameraRenderState;)V",
		at = @At(
			value = "INVOKE",
			target = "Lnet/minecraft/client/renderer/block/BlockModelRenderState;submitWithZOffset(Lcom/mojang/blaze3d/vertex/PoseStack;"
				+ "Lnet/minecraft/client/renderer/SubmitNodeCollector;III)V"
		)
	)
	private void colorprogress$colorFrameBody(BlockModelRenderState frameModel, PoseStack poseStack, SubmitNodeCollector collector,
		int lightCoords, int overlayCoords, int outlineColor, Operation<Void> original, @Local(argsOnly = true) ItemFrameRenderState state) {
		Item item = state.isGlowFrame ? Items.GLOW_ITEM_FRAME : Items.ITEM_FRAME;
		IrisEntityColorCompat.Saved saved = IrisEntityColorCompat.begin(item);
		try {
			original.call(frameModel, poseStack, collector, lightCoords, overlayCoords, outlineColor);
		} finally {
			IrisEntityColorCompat.end(saved);
		}
	}
}
