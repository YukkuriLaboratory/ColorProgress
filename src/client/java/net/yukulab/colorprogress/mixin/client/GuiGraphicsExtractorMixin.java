package net.yukulab.colorprogress.mixin.client;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.state.gui.GuiItemRenderState;
import net.minecraft.client.renderer.state.gui.GuiRenderState;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.yukulab.colorprogress.client.gui.GuiItemCategoryHolder;
import net.yukulab.colorprogress.color.ColorLookup;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(GuiGraphicsExtractor.class)
public abstract class GuiGraphicsExtractorMixin {
	@Redirect(
		method = "item(Lnet/minecraft/world/entity/LivingEntity;Lnet/minecraft/world/level/Level;Lnet/minecraft/world/item/ItemStack;III)V",
		at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/state/gui/GuiRenderState;addItem(Lnet/minecraft/client/renderer/state/gui/GuiItemRenderState;)V")
	)
	private void colorprogress$tagCategory(GuiRenderState state, GuiItemRenderState item,
		LivingEntity owner, Level level, ItemStack stack, int x, int y, int seed) {
		((GuiItemCategoryHolder) (Object) item).colorprogress$setCategory(ColorLookup.INSTANCE.colorOf(stack).ordinal());
		state.addItem(item);
	}
}
