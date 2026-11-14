package net.yukulab.colorprogress.mixin.gametest;

import net.minecraft.client.renderer.state.gui.GuiRenderState.TraverseRange;
import net.yukulab.colorprogress.GuiDimMetadataFixture;
import net.yukulab.colorprogress.client.postprocess.GuiBoundaryPlan;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Only suppress the new cut: legacy pixels still use production frost/item paths. */
@Mixin(GuiBoundaryPlan.class)
public abstract class DimMetadataLegacyMixin {
	@Inject(method = "addDimmer", at = @At("HEAD"), cancellable = true, remap = false)
	private void colorprogress$legacyDimmer(TraverseRange range, int index, CallbackInfo ci) {
		if (GuiDimMetadataFixture.legacy) ci.cancel();
	}
}
