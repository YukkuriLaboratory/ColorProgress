package net.yukulab.colorprogress.mixin.client;

import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.yukulab.colorprogress.client.compat.IrisItemColorCompat;
import net.yukulab.colorprogress.client.render.ItemColorIdHolder;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ItemStackRenderState.LayerRenderState.class)
public abstract class ItemStackLayerRenderStateColorIdMixin implements ItemColorIdHolder {
	@Unique
	private int colorprogress$itemColorId = NONE;

	@Override
	public int colorprogress$itemColorId() {
		return colorprogress$itemColorId;
	}

	@Override
	public void colorprogress$setItemColorId(int id) {
		colorprogress$itemColorId = id;
	}

	@Inject(method = "clear", at = @At("HEAD"))
	private void colorprogress$clearItemColorId(CallbackInfo ci) {
		colorprogress$itemColorId = NONE;
	}

	// Iris assigns its id at submit HEAD; the first pushPose call runs after it and before any node is submitted.
	@Inject(method = "submit", at = @At(value = "INVOKE", target = "Lcom/mojang/blaze3d/vertex/PoseStack;pushPose()V", ordinal = 0))
	private void colorprogress$applyItemColorId(CallbackInfo ci) {
		IrisItemColorCompat.applyCurrentRenderedItem(colorprogress$itemColorId);
	}
}
