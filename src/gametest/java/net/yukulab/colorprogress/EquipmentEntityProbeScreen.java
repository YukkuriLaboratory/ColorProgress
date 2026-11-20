package net.yukulab.colorprogress;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.LivingEntity;

/** Draws one client-side entity like the inventory player model, at a fixed rectangle on a black panel. */
public final class EquipmentEntityProbeScreen extends Screen {
	public static final int WIDTH = 49;
	public static final int HEIGHT = 70;
	private final LivingEntity entity;

	public EquipmentEntityProbeScreen(LivingEntity entity) {
		super(Component.literal("Equipment entity probe"));
		this.entity = entity;
	}

	public static int left(int screenWidth) { return (screenWidth - WIDTH) / 2; }

	public static int top(int screenHeight) { return (screenHeight - HEIGHT) / 2; }

	@Override
	public boolean isInGameUi() { return true; }

	@Override
	public boolean isPauseScreen() { return false; }

	@Override
	public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta) {
		int x0 = left(width);
		int y0 = top(height);
		graphics.fill(x0, y0, x0 + WIDTH, y0 + HEIGHT, 0xFF000000);
		InventoryScreen.extractEntityInInventoryFollowsMouse(graphics, x0, y0, x0 + WIDTH, y0 + HEIGHT, 30, 0.0625F, x0, y0, entity);
	}
}
