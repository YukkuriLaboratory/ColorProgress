package net.yukulab.colorprogress.mixin.client;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.model.Model;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.state.ArmorStandRenderState;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.texture.UvMapping;
import net.minecraft.world.item.Items;
import net.yukulab.colorprogress.client.compat.IrisEntityColorCompat;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** The armor stand body takes the armor stand item's color; its equipment and held items keep their own. */
@Mixin(LivingEntityRenderer.class)
public abstract class ArmorStandBodyColorMixin {
	@WrapOperation(
		method = "submit",
		at = @At(
			value = "INVOKE",
			target = "Lnet/minecraft/client/renderer/SubmitNodeCollector;submitModel(Lnet/minecraft/client/model/Model;Ljava/lang/Object;"
				+ "Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/rendertype/RenderType;IIILnet/minecraft/client/renderer/texture/UvMapping;I)V"
		)
	)
	private void colorprogress$colorArmorStandBody(SubmitNodeCollector collector, Model<?> model, Object state, PoseStack poseStack,
		RenderType renderType, int lightCoords, int overlayCoords, int tintedColor, @Nullable UvMapping uvMapping, int outlineColor,
		Operation<Void> original) {
		IrisEntityColorCompat.Saved saved = state instanceof ArmorStandRenderState ? IrisEntityColorCompat.begin(Items.ARMOR_STAND) : null;
		try {
			original.call(collector, model, state, poseStack, renderType, lightCoords, overlayCoords, tintedColor, uvMapping, outlineColor);
		} finally {
			IrisEntityColorCompat.end(saved);
		}
	}
}
