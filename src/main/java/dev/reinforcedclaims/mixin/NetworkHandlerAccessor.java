package dev.reinforcedclaims.mixin;

import net.minecraft.network.ClientConnection;
import net.minecraft.server.network.ServerCommonNetworkHandler;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/**
 * Reaches a player's connection, which vanilla keeps protected. The {@code /clm view} overlay needs
 * it to ask whether the client is keeping up before queueing another redraw's worth of packets.
 */
@Mixin(ServerCommonNetworkHandler.class)
public interface NetworkHandlerAccessor {

    @Accessor("connection")
    ClientConnection reinforcedclaims$connection();
}
