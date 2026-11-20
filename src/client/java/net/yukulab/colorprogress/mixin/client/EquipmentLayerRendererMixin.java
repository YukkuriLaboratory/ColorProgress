package net.yukulab.colorprogress.mixin.client;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.model.Model;
import net.minecraft.client.renderer.OrderedSubmitNodeCollector;
import net.minecraft.client.renderer.entity.layers.EquipmentLayerRenderer;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.texture.UvMapping;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;
import net.yukulab.colorprogress.client.gui.GuiEntityEquipmentTag;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(EquipmentLayerRenderer.class)
public abstract class EquipmentLayerRendererMixin {
	private static final String RENDER_LAYERS = "renderLayers(Lnet/minecraft/client/resources/model/EquipmentClientInfo$LayerType;Lnet/minecraft/resources/ResourceKey;Lnet/minecraft/client/model/Model;Ljava/lang/Object;Lnet/minecraft/world/item/ItemStack;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;ILnet/minecraft/resources/Identifier;II)V";
	private static final String RENDER_TYPES = "Lnet/minecraft/client/renderer/rendertype/RenderTypes;";
	private static final String RENDER_TYPE = "Lnet/minecraft/client/renderer/rendertype/RenderType;";
	private static final String SUBMIT_MODEL = "Lnet/minecraft/client/renderer/OrderedSubmitNodeCollector;submitModel(Lnet/minecraft/client/model/Model;Ljava/lang/Object;Lcom/mojang/blaze3d/vertex/PoseStack;" + RENDER_TYPE + "IIILnet/minecraft/client/renderer/texture/UvMapping;I)V";

	@WrapOperation(method = RENDER_LAYERS, at = @At(value = "INVOKE", target = RENDER_TYPES + "armorCutoutNoCull(Lnet/minecraft/resources/Identifier;)" + RENDER_TYPE))
	private RenderType colorprogress$rememberLayer(Identifier texture, Operation<RenderType> original) {
		RenderType renderType = original.call(texture);
		GuiEntityEquipmentTag.remember(renderType, texture);
		return renderType;
	}

	@WrapOperation(method = RENDER_LAYERS, at = @At(value = "INVOKE", target = RENDER_TYPES + "armorCutoutNoCullGlint(Lnet/minecraft/resources/Identifier;)" + RENDER_TYPE))
	private RenderType colorprogress$rememberGlintLayer(Identifier texture, Operation<RenderType> original) {
		RenderType renderType = original.call(texture);
		GuiEntityEquipmentTag.remember(renderType, texture);
		return renderType;
	}

	@WrapOperation(method = RENDER_LAYERS, at = @At(value = "INVOKE", target = RENDER_TYPES + "armorTrim(Lnet/minecraft/resources/Identifier;Z)" + RENDER_TYPE))
	private RenderType colorprogress$rememberTrim(Identifier texture, boolean decal, Operation<RenderType> original) {
		RenderType renderType = original.call(texture, decal);
		GuiEntityEquipmentTag.remember(renderType, texture);
		return renderType;
	}

	@SuppressWarnings({"rawtypes", "unchecked"})
	@WrapOperation(method = RENDER_LAYERS, at = @At(value = "INVOKE", target = SUBMIT_MODEL, ordinal = 0))
	private void colorprogress$maskLayer(OrderedSubmitNodeCollector collector, Model model, Object state, PoseStack poseStack,
		RenderType renderType, int light, int overlay, int tint, UvMapping uvMapping, int outline,
		Operation<Void> original, @Local(argsOnly = true) ItemStack stack) {
		original.call(collector, model, state, poseStack, renderType, light, overlay, tint, uvMapping, outline);
		GuiEntityEquipmentTag.submitMask(model, state, poseStack, renderType, light, overlay, uvMapping, stack);
	}

	@SuppressWarnings({"rawtypes", "unchecked"})
	@WrapOperation(method = RENDER_LAYERS, at = @At(value = "INVOKE", target = SUBMIT_MODEL, ordinal = 1))
	private void colorprogress$maskTrim(OrderedSubmitNodeCollector collector, Model model, Object state, PoseStack poseStack,
		RenderType renderType, int light, int overlay, int tint, UvMapping uvMapping, int outline,
		Operation<Void> original, @Local(argsOnly = true) ItemStack stack) {
		original.call(collector, model, state, poseStack, renderType, light, overlay, tint, uvMapping, outline);
		GuiEntityEquipmentTag.submitMask(model, state, poseStack, renderType, light, overlay, uvMapping, stack);
	}
}
