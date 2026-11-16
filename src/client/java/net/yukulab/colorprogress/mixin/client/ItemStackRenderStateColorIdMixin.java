package net.yukulab.colorprogress.mixin.client;

import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.yukulab.colorprogress.client.render.ItemColorIdHolder;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(ItemStackRenderState.class)
public abstract class ItemStackRenderStateColorIdMixin implements ItemColorIdHolder {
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

	@Inject(method = "newLayer", at = @At("RETURN"))
	private void colorprogress$tagNewLayer(CallbackInfoReturnable<ItemStackRenderState.LayerRenderState> cir) {
		((ItemColorIdHolder) cir.getReturnValue()).colorprogress$setItemColorId(colorprogress$itemColorId);
	}
}
