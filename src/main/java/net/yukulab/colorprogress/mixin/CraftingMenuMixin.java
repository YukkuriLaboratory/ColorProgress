package net.yukulab.colorprogress.mixin;

import me.shedaniel.autoconfig.AutoConfig;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.CraftingContainer;
import net.minecraft.world.inventory.CraftingMenu;
import net.minecraft.world.inventory.ResultContainer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.CraftingRecipe;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.yukulab.colorprogress.ModConfig;
import net.yukulab.colorprogress.restriction.RestrictionHooks;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(CraftingMenu.class)
public abstract class CraftingMenuMixin {
	@Inject(method = "slotChangedCraftingGrid", at = @At("TAIL"))
	private static void colorprogress$guardCraftingResult(
		AbstractContainerMenu menu,
		ServerLevel level,
		Player player,
		CraftingContainer container,
		ResultContainer resultSlots,
		@Nullable RecipeHolder<CraftingRecipe> recipeHint,
		CallbackInfo ci
	) {
		RecipeHolder<?> recipe = resultSlots.getRecipeUsed();
		if (recipe != null
			&& AutoConfig.getConfigHolder(ModConfig.class).getConfig().getCraftingExemptRecipes().contains(recipe.id().identifier().toString())) {
			return;
		}

		for (int slot = 0; slot < container.getContainerSize(); slot++) {
			if (!RestrictionHooks.isUsable(level, container.getItem(slot), "CRAFTING")) {
				resultSlots.setItem(0, ItemStack.EMPTY);
				return;
			}
		}
	}
}
