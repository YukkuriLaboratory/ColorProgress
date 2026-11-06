package net.yukulab.colorprogress.mixin.client;

import net.fabricmc.fabric.api.client.networking.v1.ClientConfigurationNetworking;
import net.fabricmc.fabric.api.networking.v1.PacketSender;
import net.minecraft.client.Minecraft;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.yukulab.colorprogress.client.compat.ReplayRegistrySyncCompat;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;
import org.spongepowered.asm.mixin.injection.Redirect;

@Pseudo
@Mixin(targets = "net.fabricmc.fabric.impl.client.registry.sync.ClientRegistrySyncHandler", remap = false)
public abstract class ReplayClientRegistrySyncMixin {
	@Redirect(
		method = "receivePacket",
		at = @At(value = "INVOKE", target = "Lnet/minecraft/client/Minecraft;execute(Ljava/lang/Runnable;)V"),
		require = 0
	)
	private static void colorprogress$awaitRegistrySync(Minecraft client, Runnable apply,
		@Coerce Object payload, ClientConfigurationNetworking.Context context) {
		ReplayRegistrySyncCompat.execute(client, apply, context);
	}

	@Redirect(
		method = {"receivePacket", "lambda$receivePacket$0"},
		at = @At(value = "INVOKE", target = "Lnet/fabricmc/fabric/api/networking/v1/PacketSender;sendPacket(Lnet/minecraft/network/protocol/common/custom/CustomPacketPayload;)V"),
		require = 0
	)
	private static void colorprogress$omitReplayReply(PacketSender sender, CustomPacketPayload reply,
		@Coerce Object payload, ClientConfigurationNetworking.Context context) {
		// Playback has no server awaiting this reply; encoding it after configuration can fail.
		if (ReplayRegistrySyncCompat.replayChannel(context) == null) {
			sender.sendPacket(reply);
		}
	}
}
