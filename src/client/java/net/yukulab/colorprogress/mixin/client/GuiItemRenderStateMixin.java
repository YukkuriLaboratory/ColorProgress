package net.yukulab.colorprogress.mixin.client;

import net.minecraft.client.renderer.state.gui.GuiItemRenderState;
import net.yukulab.colorprogress.client.gui.GuiItemCategoryHolder;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

@Mixin(GuiItemRenderState.class)
public abstract class GuiItemRenderStateMixin implements GuiItemCategoryHolder {
	@Unique
	private int colorprogress$category = -1;

	@Override
	public int colorprogress$category() {
		return colorprogress$category;
	}

	@Override
	public void colorprogress$setCategory(int ordinal) {
		colorprogress$category = ordinal;
	}
}
