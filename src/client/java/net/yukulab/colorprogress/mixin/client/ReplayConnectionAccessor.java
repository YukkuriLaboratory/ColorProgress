package net.yukulab.colorprogress.mixin.client;

import io.netty.channel.Channel;
import net.minecraft.network.Connection;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(Connection.class)
public interface ReplayConnectionAccessor {
	@Accessor("channel")
	Channel colorprogress$getChannel();
}
