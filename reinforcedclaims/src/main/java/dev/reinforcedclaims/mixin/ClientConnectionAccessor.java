package dev.reinforcedclaims.mixin;

import io.netty.channel.Channel;
import net.minecraft.network.ClientConnection;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/**
 * Reaches the Netty channel behind a connection. Vanilla exposes {@code isOpen()} but not how much
 * is queued and unsent, which is what decides whether to send more of the {@code /clm view} overlay.
 */
@Mixin(ClientConnection.class)
public interface ClientConnectionAccessor {

    @Accessor("channel")
    Channel reinforcedclaims$channel();
}
