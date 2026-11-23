package net.yukulab.colorprogress.mixin.iris;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import java.util.List;
import net.minecraft.client.renderer.block.MovingBlockRenderState;
import net.minecraft.client.renderer.feature.FeatureFrameContext;
import net.minecraft.client.renderer.feature.MovingBlockFeatureRenderer;
import net.yukulab.colorprogress.client.compat.IrisMovingBlockCompat;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Falling blocks, piston-moved blocks and the level renderer's temporary blocks are built by this renderer one
 * submit at a time. The whole group is scoped so no block id outlives it; each submit selects the block whose
 * quads follow, and {@link RenderTypeFeatureRendererIdMixin} marks the builders those quads are written to.
 */
@Mixin(MovingBlockFeatureRenderer.class)
public abstract class MovingBlockColorIdMixin {
	@WrapMethod(method = "buildGroup", require = 0)
	private void colorprogress$scopeBlockIds(
		FeatureFrameContext context,
		List<MovingBlockFeatureRenderer.Submit> submits,
		Operation<Void> original
	) {
		IrisMovingBlockCompat.Group group = IrisMovingBlockCompat.beginGroup(this);
		try {
			original.call(context, submits);
		} finally {
			IrisMovingBlockCompat.endGroup(group);
		}
	}

	@WrapOperation(
		method = "buildGroup",
		at = @At(
			value = "INVOKE",
			target = "Lnet/minecraft/client/renderer/feature/MovingBlockFeatureRenderer$Submit;movingBlockRenderState()"
				+ "Lnet/minecraft/client/renderer/block/MovingBlockRenderState;"
		),
		require = 0
	)
	private MovingBlockRenderState colorprogress$selectBlock(
		MovingBlockFeatureRenderer.Submit submit,
		Operation<MovingBlockRenderState> original
	) {
		MovingBlockRenderState state = original.call(submit);
		IrisMovingBlockCompat.select(state.blockState);
		return state;
	}
}
