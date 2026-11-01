package net.yukulab.colorprogress.mixin;

import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerInput;
import net.yukulab.colorprogress.restriction.FunctionalBlockRestrictions;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(AbstractContainerMenu.class)
public abstract class AbstractContainerMenuMixin {
	@Inject(method = {"broadcastChanges", "broadcastFullState", "sendAllDataToRemote"}, at = @At("HEAD"))
	private void colorprogress$guardProcessingResultSync(CallbackInfo ci) {
		FunctionalBlockRestrictions.clearLockedResult((AbstractContainerMenu)(Object)this);
	}

	@Inject(method = "clicked", at = @At("HEAD"))
	private void colorprogress$recheckProcessingInputs(
		int slotIndex,
		int buttonNum,
		ContainerInput input,
		Player player,
		CallbackInfo ci
	) {
		FunctionalBlockRestrictions.clearLockedResult((AbstractContainerMenu)(Object)this);
	}
}
