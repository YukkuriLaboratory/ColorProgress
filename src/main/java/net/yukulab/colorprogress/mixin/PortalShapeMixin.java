package net.yukulab.colorprogress.mixin;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.portal.PortalShape;
import net.yukulab.colorprogress.restriction.RestrictionHooks;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Nether portal creation has a single choke point (fire ignition, dispensers, fire spread and
 * lava all end up here), so gating the blocks instead of the ignition item covers every source.
 */
@Mixin(PortalShape.class)
public abstract class PortalShapeMixin {
	@Shadow
	@Final
	private BlockPos bottomLeft;

	@Inject(method = "createPortalBlocks", at = @At("HEAD"), cancellable = true)
	private void colorprogress$keepLockedNetherPortalClosed(LevelAccessor level, CallbackInfo ci) {
		if (RestrictionHooks.denyNetherPortalCreation(level, bottomLeft)) {
			ci.cancel();
		}
	}
}
