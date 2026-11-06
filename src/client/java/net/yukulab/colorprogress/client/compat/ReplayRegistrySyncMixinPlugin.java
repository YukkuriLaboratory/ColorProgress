package net.yukulab.colorprogress.client.compat;

import java.util.List;
import java.util.Set;
import net.fabricmc.loader.api.FabricLoader;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.spongepowered.asm.mixin.extensibility.IMixinConfigPlugin;
import org.spongepowered.asm.mixin.extensibility.IMixinInfo;
import org.spongepowered.asm.service.MixinService;

/** Optional hooks into Fabric internals: changed/removed targets must not prevent startup. */
public final class ReplayRegistrySyncMixinPlugin implements IMixinConfigPlugin {
	private boolean enabled;

	@Override
	public void onLoad(String mixinPackage) {
		if (!FabricLoader.getInstance().isModLoaded("replaymod")) {
			return;
		}
		try {
			ClassNode target = MixinService.getService().getBytecodeProvider().getClassNode(
				"net.fabricmc.fabric.impl.client.registry.sync.ClientRegistrySyncHandler");
			enabled = supports(target);
			if (!enabled) {
				ReplayCompatLog.warnOnce("Fabric registry sync changed; ReplayMod registry compatibility is disabled", null);
			}
		} catch (Exception | LinkageError e) {
			ReplayCompatLog.warnOnce("Fabric registry sync is unavailable; ReplayMod registry compatibility is disabled", e);
		}
	}

	public static boolean supports(ClassNode target) {
		String descriptor = "(Lnet/fabricmc/fabric/impl/registry/sync/packet/RegistrySyncPayload;"
			+ "Lnet/fabricmc/fabric/api/client/networking/v1/ClientConfigurationNetworking$Context;)V";
		boolean receive = false;
		boolean apply = false;
		for (MethodNode method : target.methods) {
			if (!method.desc.equals(descriptor) || (method.access & Opcodes.ACC_STATIC) == 0) {
				continue;
			}
			if (method.name.equals("receivePacket")) {
				receive = hasCall(method, "net/minecraft/client/Minecraft", "execute", "(Ljava/lang/Runnable;)V");
			} else if (method.name.equals("lambda$receivePacket$0")) {
				apply = hasCall(method, "net/fabricmc/fabric/api/networking/v1/PacketSender", "sendPacket",
					"(Lnet/minecraft/network/protocol/common/custom/CustomPacketPayload;)V");
			}
		}
		return receive && apply;
	}

	private static boolean hasCall(MethodNode method, String owner, String name, String descriptor) {
		for (var instruction : method.instructions) {
			if (instruction instanceof MethodInsnNode call
				&& call.owner.equals(owner) && call.name.equals(name) && call.desc.equals(descriptor)) {
				return true;
			}
		}
		return false;
	}

	@Override
	public boolean shouldApplyMixin(String targetClassName, String mixinClassName) {
		return !mixinClassName.substring(mixinClassName.lastIndexOf('.') + 1).startsWith("Replay") || enabled;
	}

	@Override public String getRefMapperConfig() { return null; }
	@Override public void acceptTargets(Set<String> myTargets, Set<String> otherTargets) { }
	@Override public List<String> getMixins() { return null; }
	@Override public void preApply(String targetClassName, ClassNode targetClass, String mixinClassName, IMixinInfo mixinInfo) { }
	@Override public void postApply(String targetClassName, ClassNode targetClass, String mixinClassName, IMixinInfo mixinInfo) { }
}
