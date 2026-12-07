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
import org.objectweb.asm.tree.TypeInsnNode;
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
	private static final String BLOCK_MODEL_SUBMIT = "net/fabricmc/fabric/api/client/renderer/v1/render/submit/ExtendedBlockModelSubmit";
	private static final String BLOCK_MODEL_SUBMIT_INIT = "(Lcom/mojang/blaze3d/vertex/PoseStack$Pose;Ljava/util/function/Function;"
		+ "Ljava/util/List;Lnet/fabricmc/fabric/api/client/renderer/v1/mesh/Mesh;[IIIILcom/mojang/blaze3d/vertex/PoseStack$Pose;)V";
	private static final String MOVING_BLOCK_SUBMIT = "net/minecraft/client/renderer/feature/MovingBlockFeatureRenderer$Submit";
	private static final String BUILD_GROUP = "(Lnet/minecraft/client/renderer/feature/FeatureFrameContext;Ljava/util/List;)V";
	private static final String MOVING_BLOCK_STATE = "()Lnet/minecraft/client/renderer/block/MovingBlockRenderState;";
	private static final String GET_VERTEX_BUILDER = "(Lnet/minecraft/client/renderer/rendertype/RenderType;)Lcom/mojang/blaze3d/vertex/VertexConsumer;";
	private static final String FEATURE_RENDER_PHASE = "net/minecraft/client/renderer/feature/phase/FeatureRenderPhase";
	private static final String SUBMIT_NODE = "(Lnet/minecraft/client/renderer/feature/submit/SubmitNode;)V";
	private final Map<String, Boolean> enabled = new HashMap<>();

	@Override
	public void onLoad(String mixinPackage) {
		if (!FabricLoader.getInstance().isModLoaded("iris")) {
			return;
		}
		enabled.put("ShaderCreatorLeashMixin", check("net.irisshaders.iris.pipeline.programs.ShaderCreator",
			IrisCompatMixinPlugin::supportsLeash, "the leash keeps the HSV guess"));
		enabled.put("ShaderCreatorMovingBlockMixin", check("net.irisshaders.iris.pipeline.programs.ShaderCreator",
			IrisCompatMixinPlugin::supportsLeash, "translucent moving blocks keep the HSV guess"));
		boolean movingBlocks = check("net.minecraft.client.renderer.feature.MovingBlockFeatureRenderer",
			IrisCompatMixinPlugin::supportsMovingBlockRenderer, "moving blocks keep the HSV guess")
			&& check("net.minecraft.client.renderer.feature.RenderTypeFeatureRenderer",
			IrisCompatMixinPlugin::supportsVertexBuilder, "moving blocks keep the HSV guess");
		enabled.put("MovingBlockColorIdMixin", movingBlocks);
		enabled.put("RenderTypeFeatureRendererIdMixin", movingBlocks);
		// The capture at submit and the set at build only work as a pair: neither is applied without the other.
		boolean capture = check("net.fabricmc.fabric.api.client.renderer.v1.render.submit.ExtendedBlockModelSubmit",
			IrisCompatMixinPlugin::supportsSubmitCapture, "block models keep the HSV guess");
		boolean indigo = capture && check("net.fabricmc.fabric.impl.client.indigo.renderer.render.ExtendedBlockModelFeatureRenderer",
			IrisCompatMixinPlugin::supportsBuildGroup, "block models keep the HSV guess", INDIGO_CACHE);
		boolean sodium = capture && check("net.caffeinemc.mods.sodium.client.render.frapi.render.ExtendedBlockModelFeatureRenderer",
			IrisCompatMixinPlugin::supportsBuildGroup, "block models keep the HSV guess", SODIUM_CACHE);
		enabled.putAll(blockModelMixins(capture, indigo, sodium));
		enabled.put("TranslucentItemSubmitCaptureMixin", check("net.irisshaders.iris.mixinterface.ModelStorage",
			IrisCompatMixinPlugin::supportsModelStorage, "translucent held items keep the HSV guess")
			&& check("net.minecraft.client.renderer.SubmitNodeCollection",
			IrisCompatMixinPlugin::supportsTranslucentItemSubmit, "translucent held items keep the HSV guess"));
	}

	/**
	 * The block model hooks are a pair: the capture mixin needs a backend that sets the ids, and a backend mixin
	 * needs the capture. Whatever a backend's own shape result, nothing is enabled without the capture.
	 */
	static Map<String, Boolean> blockModelMixins(boolean capture, boolean indigoBackend, boolean sodiumBackend) {
		boolean indigo = capture && indigoBackend;
		boolean sodium = capture && sodiumBackend;
		return Map.of(
			"ExtendedBlockModelSubmitMixin", indigo || sodium,
			"IndigoBlockModelBuildMixin", indigo,
			"SodiumBlockModelBuildMixin", sodium
		);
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

	/** The submit record whose constructor the ids are captured in, and the descriptor that constructor has. */
	public static boolean supportsSubmitCapture(ClassNode target) {
		if ((target.access & Opcodes.ACC_INTERFACE) != 0) {
			return false;
		}
		for (MethodNode method : target.methods) {
			if (method.name.equals("<init>") && method.desc.equals(BLOCK_MODEL_SUBMIT_INIT)) {
				return true;
			}
		}
		return false;
	}

	/**
	 * A backend's {@code buildGroup} that iterates the submits (the {@code @Local} the apply hook reads is cast
	 * to the submit type) and prepares the buffers of each one, the point the captured ids are set at.
	 */
	public static boolean supportsBuildGroup(ClassNode target, String cache) {
		for (MethodNode method : target.methods) {
			if (method.name.equals("buildGroup") && method.desc.equals(BUILD_GROUP) && (method.access & Opcodes.ACC_STATIC) == 0
				&& hasCast(method, BLOCK_MODEL_SUBMIT)
				&& hasCall(method, Opcodes.INVOKEVIRTUAL, cache, "prepare", PREPARE)) {
				return true;
			}
		}
		return false;
	}

	/** The Iris interface the capture is called through. */
	public static boolean supportsModelStorage(ClassNode target) {
		if ((target.access & Opcodes.ACC_INTERFACE) == 0) {
			return false;
		}
		for (MethodNode method : target.methods) {
			if (method.name.equals("iris$capture") && method.desc.equals("()V") && (method.access & Opcodes.ACC_STATIC) == 0) {
				return true;
			}
		}
		return false;
	}

	/** A {@code submitItem} that queues its translucent submit through the phase interface, where Iris has no capture. */
	public static boolean supportsTranslucentItemSubmit(ClassNode target) {
		for (MethodNode method : target.methods) {
			if (method.name.equals("submitItem") && (method.access & Opcodes.ACC_STATIC) == 0
				&& hasCall(method, Opcodes.INVOKEINTERFACE, FEATURE_RENDER_PHASE, "submit", SUBMIT_NODE)) {
				return true;
			}
		}
		return false;
	}

	public static boolean supportsMovingBlockRenderer(ClassNode target) {
		for (MethodNode method : target.methods) {
			if (method.name.equals("buildGroup") && method.desc.equals(BUILD_GROUP)
				&& hasCall(method, Opcodes.INVOKEVIRTUAL, MOVING_BLOCK_SUBMIT, "movingBlockRenderState", MOVING_BLOCK_STATE)) {
				return true;
			}
		}
		return false;
	}

	public static boolean supportsVertexBuilder(ClassNode target) {
		for (MethodNode method : target.methods) {
			if (method.name.equals("getVertexBuilder") && method.desc.equals(GET_VERTEX_BUILDER)
				&& (method.access & (Opcodes.ACC_STATIC | Opcodes.ACC_PRIVATE)) == 0) {
				return true;
			}
		}
		return false;
	}

	private static boolean hasCast(MethodNode method, String type) {
		for (var instruction : method.instructions) {
			if (instruction instanceof TypeInsnNode cast && cast.getOpcode() == Opcodes.CHECKCAST && cast.desc.equals(type)) {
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
