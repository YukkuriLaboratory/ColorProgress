package net.yukulab.colorprogress.client.compat;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.fabricmc.loader.api.FabricLoader;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.spongepowered.asm.mixin.extensibility.IMixinConfigPlugin;
import org.spongepowered.asm.mixin.extensibility.IMixinInfo;
import org.spongepowered.asm.service.MixinService;

/**
 * Optional hooks into Iris and Fabric's Indigo renderer: a missing mod or a changed target shape disables only
 * the affected mixins and must not prevent startup.
 */
public final class IrisCompatMixinPlugin implements IMixinConfigPlugin {
	private static final Logger LOGGER = LoggerFactory.getLogger(IrisCompatMixinPlugin.class);
	private static final String PATCHER = "net/irisshaders/iris/pipeline/transform/TransformPatcher";
	private static final String PATCH_VANILLA = "(Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;"
		+ "Ljava/lang/String;Lnet/irisshaders/iris/gl/blending/AlphaTest;ZZZLnet/irisshaders/iris/gl/state/ShaderAttributeInputs;"
		+ "Lit/unimi/dsi/fastutil/objects/Object2ObjectMap;Ljava/util/Set;)Ljava/util/Map;";
	private static final String INDIGO_CACHE = "net/fabricmc/fabric/impl/client/indigo/renderer/render/ExtendedBlockModelFeatureRenderer$BufferCache";
	private static final String SODIUM_CACHE = "net/caffeinemc/mods/sodium/client/render/frapi/render/ExtendedBlockModelFeatureRenderer$BufferCache";
	private static final String PREPARE = "(Ljava/util/function/Function;Lcom/mojang/blaze3d/vertex/PoseStack$Pose;)V";
	private final Map<String, Boolean> enabled = new HashMap<>();

	@Override
	public void onLoad(String mixinPackage) {
		if (!FabricLoader.getInstance().isModLoaded("iris")) {
			return;
		}
		enabled.put("ShaderCreatorLeashMixin", check("net.irisshaders.iris.pipeline.programs.ShaderCreator",
			IrisCompatMixinPlugin::supportsLeash, "the leash keeps the HSV guess"));
		boolean indigo = check("net.fabricmc.fabric.impl.client.indigo.renderer.render.ExtendedBlockModelFeatureRenderer",
			IrisCompatMixinPlugin::supportsBuildGroup, "item frames keep the HSV guess", INDIGO_CACHE);
		boolean sodium = check("net.caffeinemc.mods.sodium.client.render.frapi.render.ExtendedBlockModelFeatureRenderer",
			IrisCompatMixinPlugin::supportsBuildGroup, "item frames keep the HSV guess", SODIUM_CACHE);
		enabled.put("ExtendedBlockModelSubmitMixin", indigo || sodium);
		enabled.put("IndigoBlockModelBuildMixin", indigo);
		enabled.put("SodiumBlockModelBuildMixin", sodium);
	}

	private static boolean check(String className, java.util.function.BiPredicate<ClassNode, String> shape, String fallback, String cache) {
		try {
			ClassNode target = MixinService.getService().getBytecodeProvider().getClassNode(className);
			boolean supported = shape.test(target, cache);
			if (!supported) {
				LOGGER.warn("{} changed; {}", className, fallback);
			}
			return supported;
		} catch (ClassNotFoundException e) {
			return false;
		} catch (Exception | LinkageError e) {
			LOGGER.warn("{} is unavailable; {}", className, fallback, e);
			return false;
		}
	}

	private static boolean check(String className, java.util.function.Predicate<ClassNode> shape, String fallback) {
		return check(className, (node, ignored) -> shape.test(node), fallback, "");
	}

	public static boolean supportsLeash(ClassNode target) {
		for (MethodNode method : target.methods) {
			if (!method.name.equals("create") || (method.access & Opcodes.ACC_STATIC) == 0
				|| !method.desc.startsWith("(Lnet/irisshaders/iris/pipeline/WorldRenderingPipeline;Ljava/lang/String;")) {
				continue;
			}
			if (hasCall(method, Opcodes.INVOKESTATIC, PATCHER, "patchVanilla", PATCH_VANILLA)) {
				return true;
			}
		}
		return false;
	}

	public static boolean supportsBuildGroup(ClassNode target, String cache) {
		for (MethodNode method : target.methods) {
			if (method.name.equals("buildGroup") && hasCall(method, Opcodes.INVOKEVIRTUAL, cache, "prepare", PREPARE)) {
				return true;
			}
		}
		return false;
	}

	private static boolean hasCall(MethodNode method, int opcode, String owner, String name, String descriptor) {
		for (var instruction : method.instructions) {
			if (instruction instanceof MethodInsnNode call && call.getOpcode() == opcode
				&& call.owner.equals(owner) && call.name.equals(name) && call.desc.equals(descriptor)) {
				return true;
			}
		}
		return false;
	}

	@Override
	public boolean shouldApplyMixin(String targetClassName, String mixinClassName) {
		return enabled.getOrDefault(mixinClassName.substring(mixinClassName.lastIndexOf('.') + 1), false);
	}

	@Override public String getRefMapperConfig() { return null; }
	@Override public void acceptTargets(Set<String> myTargets, Set<String> otherTargets) { }
	@Override public List<String> getMixins() { return null; }
	@Override public void preApply(String targetClassName, ClassNode targetClass, String mixinClassName, IMixinInfo mixinInfo) { }
	@Override public void postApply(String targetClassName, ClassNode targetClass, String mixinClassName, IMixinInfo mixinInfo) { }
}
