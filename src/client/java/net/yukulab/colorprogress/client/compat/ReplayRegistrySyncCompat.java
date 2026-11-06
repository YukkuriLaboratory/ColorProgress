package net.yukulab.colorprogress.client.compat;

import io.netty.channel.Channel;
import io.netty.channel.embedded.EmbeddedChannel;
import java.time.Duration;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeoutException;
import java.util.stream.Stream;
import net.fabricmc.fabric.api.client.networking.v1.ClientConfigurationNetworking;
import net.minecraft.client.Minecraft;
import net.yukulab.colorprogress.mixin.client.ReplayClientCommonPacketListenerAccessor;
import net.yukulab.colorprogress.mixin.client.ReplayConnectionAccessor;

public final class ReplayRegistrySyncCompat {
	private static final Duration TIMEOUT = Duration.ofSeconds(5);

	private ReplayRegistrySyncCompat() {
	}

	public static Channel replayChannel(ClientConfigurationNetworking.Context context) {
		if (!(context.packetListener() instanceof ReplayClientCommonPacketListenerAccessor listener)
			|| !(listener.colorprogress$getConnection() instanceof ReplayConnectionAccessor connection)) {
			return null;
		}
		Channel channel = connection.colorprogress$getChannel();
		if (!(channel instanceof EmbeddedChannel)) {
			return null;
		}
		Stream<String> handlers = channel.pipeline().toMap().values().stream().flatMap(handler ->
			Stream.<Class<?>>iterate(handler.getClass(), type -> type != null, Class::getSuperclass).map(Class::getName));
		if (ReplayConnectionClassifier.isReplayChannel(true, handlers)) {
			return channel;
		}
		ReplayCompatLog.warnOnce("Unrecognized embedded connection; ReplayMod registry compatibility was not applied", null);
		return null;
	}

	public static void execute(Minecraft client, Runnable apply, ClientConfigurationNetworking.Context context) {
		Channel channel = replayChannel(context);
		if (channel == null) {
			client.execute(apply);
			return;
		}
		try {
			// ReplayMod#1180: its sender decodes the next packet before Fabric's queued remap.
			ReplayRegistrySyncBarrier.run(client, client.isSameThread(), apply, TIMEOUT);
		} catch (InterruptedException e) {
			Thread.currentThread().interrupt();
			throw abort(channel, e);
		} catch (ExecutionException | TimeoutException | RuntimeException e) {
			throw abort(channel, e);
		}
	}

	private static IllegalStateException abort(Channel channel, Exception cause) {
		// Fail closed: do not resume decoding with incomplete ID tables after a seek deadlock.
		channel.close();
		ReplayCompatLog.warnOnce("Replay registry synchronization failed or exceeded 5 seconds; stopping this replay connection", cause);
		return new IllegalStateException("Replay registry synchronization did not complete", cause);
	}
}
