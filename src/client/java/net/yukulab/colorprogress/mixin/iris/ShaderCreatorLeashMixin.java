package net.yukulab.colorprogress.mixin.iris;

import net.yukulab.colorprogress.client.compat.LeashShaderMarker;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArgs;
import org.spongepowered.asm.mixin.injection.invoke.arg.Args;

/**
 * Marks the leash program's fragment source while Iris patches it. Iris types are not on the compile classpath,
 * so the arguments of the hooked call are read through {@link Args}; {@code require = 0} and the plugin's shape
 * check keep a changed Iris from affecting startup.
 */
@Mixin(targets = "net.irisshaders.iris.pipeline.programs.ShaderCreator")
public abstract class ShaderCreatorLeashMixin {
	private static final int NAME = 0;
	private static final int FRAGMENT = 5;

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
	private static void colorprogress$markLeash(Args args) {
		String fragment = args.get(FRAGMENT);
		String marked = LeashShaderMarker.mark(args.get(NAME), fragment);
		if (marked != fragment) {
			args.set(FRAGMENT, marked);
		}
	}
}
