package net.yukulab.colorprogress.restriction;

import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.AnvilMenu;
import net.minecraft.world.inventory.CartographyTableMenu;
import net.minecraft.world.inventory.EnchantmentMenu;
import net.minecraft.world.inventory.GrindstoneMenu;
import net.minecraft.world.inventory.LoomMenu;
import net.minecraft.world.inventory.SmithingMenu;
import net.minecraft.world.inventory.StonecutterMenu;
import net.minecraft.world.inventory.Slot;

public final class FunctionalBlockRestrictions {
	private FunctionalBlockRestrictions() {
	}

	public static boolean inputsUsable(AbstractContainerMenu menu) {
		int inputCount = inputCount(menu);
		if (menu.slots.size() < inputCount) {
			return true;
		}

		String category = menu instanceof AnvilMenu || menu instanceof EnchantmentMenu ? "ENCHANT" : "CRAFTING";
		for (int index = 0; index < inputCount; index++) {
			if (!RestrictionHooks.isUsable(menu.getSlot(index).getItem(), category)) {
				return false;
			}
		}
		return true;
	}

	public static void clearLockedResult(AbstractContainerMenu menu) {
		int resultIndex = menu instanceof EnchantmentMenu ? -1 : inputCount(menu);
		if (resultIndex <= 0 || menu.slots.size() <= resultIndex || inputsUsable(menu)) {
			return;
		}

		Slot result = menu.getSlot(resultIndex);
		// Result-container notifications can regenerate the result recursively (notably cartography).
		result.container.removeItemNoUpdate(result.getContainerSlot());
		if (menu instanceof StonecutterMenu) {
			// The selected recipe is the stonecutter's sole data slot; allow reselecting it after unlock.
			menu.setData(0, -1);
		}
	}

	private static int inputCount(AbstractContainerMenu menu) {
		if (menu instanceof StonecutterMenu) {
			return 1;
		}
		if (menu instanceof AnvilMenu || menu instanceof GrindstoneMenu
			|| menu instanceof CartographyTableMenu || menu instanceof EnchantmentMenu) {
			return 2;
		}
		if (menu instanceof SmithingMenu || menu instanceof LoomMenu) {
			return 3;
		}
		return 0;
	}
}
