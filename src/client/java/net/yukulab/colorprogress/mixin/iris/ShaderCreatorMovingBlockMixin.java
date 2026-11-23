package net.yukulab.colorprogress.mixin.iris;

import net.yukulab.colorprogress.client.compat.MovingBlockShaderMarker;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArgs;
import org.spongepowered.asm.mixin.injection.invoke.arg.Args;

/**
 * Marks the moving block program's vertex source while Iris patches it, like {@link ShaderCreatorLeashMixin}
 * does for the leash: only that variant has an {@code mc_Entity} attribute that carries block ids.
 */
@Mixin(targets = "net.irisshaders.iris.pipeline.programs.ShaderCreator")
public abstract class ShaderCreatorMovingBlockMixin {
	private static final int NAME = 0;
	private static final int VERTEX = 1;

	@ModifyArgs(
		method = "create",
		at = @At(
			value = "INVOKE",
			target = "Lnet/irisshaders/iris/pipeline/transform/TransformPatcher;patchVanilla(Ljava/lang/String;Ljava/lang/String;"
				+ "Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;Lnet/irisshaders/iris/gl/blending/AlphaTest;ZZZ"
				+ "Lnet/irisshaders/iris/gl/state/ShaderAttributeInputs;Lit/unimi/dsi/fastutil/objects/Object2ObjectMap;Ljava/util/Set;)Ljava/util/Map;"
		),
		require = 0
	)
	private static void colorprogress$markMovingBlock(Args args) {
		String vertex = args.get(VERTEX);
		String marked = MovingBlockShaderMarker.mark(args.get(NAME), vertex);
		if (marked != vertex) {
			args.set(VERTEX, marked);
		}
	}
}
