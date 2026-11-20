package net.yukulab.colorprogress.mixin.client;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.gui.render.pip.GuiEntityRenderer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.state.gui.pip.GuiEntityRenderState;
import net.yukulab.colorprogress.client.gui.GuiEntityEquipmentTag;
import org.spongepowered.asm.mixin.Mixin;

@Mixin(GuiEntityRenderer.class)
public abstract class GuiEntityRendererMixin {
	@WrapMethod(method = "renderToTexture(Lnet/minecraft/client/renderer/state/gui/pip/GuiEntityRenderState;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;)V")
	private void colorprogress$tagEquipment(GuiEntityRenderState state, PoseStack poseStack,
		SubmitNodeCollector collector, Operation<Void> original) {
		GuiEntityEquipmentTag.begin();
		try {
			original.call(state, poseStack, collector);
		} finally {
			GuiEntityEquipmentTag.end();
		}
	}
}
