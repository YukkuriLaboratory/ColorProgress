package net.yukulab.colorprogress.mixin;

import java.util.Arrays;
import net.minecraft.world.Container;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.EnchantmentMenu;
import net.yukulab.colorprogress.restriction.FunctionalBlockRestrictions;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(EnchantmentMenu.class)
public abstract class EnchantmentMenuMixin {
	@Inject(method = "slotsChanged", at = @At("HEAD"), cancellable = true)
	private void colorprogress$guardEnchantments(Container container, CallbackInfo ci) {
		EnchantmentMenu menu = (EnchantmentMenu)(Object)this;
		if (!FunctionalBlockRestrictions.inputsUsable(menu)) {
			colorprogress$clearEnchantmentOffers(menu);
			ci.cancel();
		}
	}

	@Inject(method = "clickMenuButton", at = @At("HEAD"), cancellable = true)
	private void colorprogress$guardEnchantmentPurchase(Player player, int buttonId, CallbackInfoReturnable<Boolean> cir) {
		EnchantmentMenu menu = (EnchantmentMenu)(Object)this;
		if (!FunctionalBlockRestrictions.inputsUsable(menu)) {
			colorprogress$clearEnchantmentOffers(menu);
			cir.setReturnValue(false);
		}
	}

	@Unique
	private static void colorprogress$clearEnchantmentOffers(EnchantmentMenu menu) {
		Arrays.fill(menu.costs, 0);
		Arrays.fill(menu.enchantClue, -1);
		Arrays.fill(menu.levelClue, -1);
		menu.broadcastChanges();
	}
}
