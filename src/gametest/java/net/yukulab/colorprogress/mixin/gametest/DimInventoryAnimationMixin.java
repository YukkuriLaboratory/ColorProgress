package net.yukulab.colorprogress.mixin.gametest;

import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.world.entity.LivingEntity;
import net.yukulab.colorprogress.GuiDimMetadataFixture;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Freeze the avatar's idle arm motion, not its pixels/geometry, for full-frame PNG comparisons. */
@Mixin(InventoryScreen.class)
public abstract class DimInventoryAnimationMixin {
	@Inject(method = "extractRenderState(Lnet/minecraft/world/entity/LivingEntity;)Lnet/minecraft/client/renderer/entity/state/EntityRenderState;",
		at = @At("RETURN"))
	private static void colorprogress$stableAvatar(LivingEntity entity, CallbackInfoReturnable<EntityRenderState> cir) {
		if (!GuiDimMetadataFixture.active) return;
		EntityRenderState state = cir.getReturnValue();
		state.ageInTicks = 0;
		if (state instanceof LivingEntityRenderState living) {
			living.walkAnimationPos = 0;
			living.walkAnimationSpeed = 0;
		}
	}
}
