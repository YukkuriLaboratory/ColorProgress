package net.yukulab.colorprogress.mixin;

import java.util.Optional;
import me.shedaniel.autoconfig.AutoConfig;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.CraftingRecipe;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.level.block.CrafterBlock;
import net.yukulab.colorprogress.ModConfig;
import net.yukulab.colorprogress.restriction.RestrictionHooks;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(CrafterBlock.class)
public abstract class CrafterBlockMixin {
	@Inject(method = "getPotentialResults", at = @At("RETURN"), cancellable = true)
	private static void colorprogress$guardAutomaticCrafting(ServerLevel level, CraftingInput input,
		CallbackInfoReturnable<Optional<RecipeHolder<CraftingRecipe>>> cir) {
		Optional<RecipeHolder<CraftingRecipe>> recipe = cir.getReturnValue();
		if (recipe.isEmpty()
			|| AutoConfig.getConfigHolder(ModConfig.class).getConfig().getCraftingExemptRecipes()
				.contains(recipe.get().id().identifier().toString())) {
			return;
		}
		for (ItemStack ingredient : input.items()) {
			if (!RestrictionHooks.isUsable(level, ingredient, "CRAFTING")) {
				cir.setReturnValue(Optional.empty());
				return;
			}
		}
	}
}
