package net.yukulab.colorprogress.mixin;

import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.MerchantContainer;
import net.minecraft.world.inventory.MerchantResultSlot;
import net.minecraft.world.item.ItemStack;
import net.yukulab.colorprogress.restriction.RestrictionHooks;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(MerchantResultSlot.class)
public abstract class MerchantResultSlotMixin {
	@Shadow
	private MerchantContainer slots;

	// Slot 2 is the result stack inside MerchantContainer; denying mayPickup blocks every take path before items move.
	@Inject(method = "mayPickup", at = @At("HEAD"), cancellable = true)
	private void colorprogress$guardTradePickup(Player player, CallbackInfoReturnable<Boolean> cir) {
		if (!RestrictionHooks.isUsable(this.slots.getItem(0), "TRADE")
			|| !RestrictionHooks.isUsable(this.slots.getItem(1), "TRADE")
			|| !RestrictionHooks.isUsable(this.slots.getItem(2), "TRADE")) {
			cir.setReturnValue(false);
		}
	}

	@Inject(method = "onTake", at = @At("HEAD"), cancellable = true)
	private void colorprogress$guardTrade(Player player, ItemStack carried, CallbackInfo ci) {
		if (!RestrictionHooks.isUsable(this.slots.getItem(0), "TRADE")
			|| !RestrictionHooks.isUsable(this.slots.getItem(1), "TRADE")
			|| !RestrictionHooks.isUsable(carried, "TRADE")) {
			System.out.println("[trade-debug] onTake CANCELLED");
			ci.cancel();
		}
	}
}
