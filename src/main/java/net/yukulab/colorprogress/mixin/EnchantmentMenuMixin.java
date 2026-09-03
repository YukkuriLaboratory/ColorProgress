package net.yukulab.colorprogress.mixin;

import java.util.Arrays;
import net.minecraft.world.Container;
import net.minecraft.world.inventory.EnchantmentMenu;
import net.yukulab.colorprogress.restriction.RestrictionHooks;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(EnchantmentMenu.class)
public abstract class EnchantmentMenuMixin {
	@Inject(method = "slotsChanged", at = @At("TAIL"))
	private void colorprogress$guardEnchantments(Container container, CallbackInfo ci) {
		EnchantmentMenu menu = (EnchantmentMenu)(Object)this;
		if (!RestrictionHooks.isUsable(menu.getSlot(0).getItem(), "ENCHANT")) {
			Arrays.fill(menu.costs, 0);
			Arrays.fill(menu.enchantClue, 0);
			Arrays.fill(menu.levelClue, 0);
		}
	}
}
