package dev.reinforcedclaims.protection;

import dev.reinforcedclaims.fellowship.FellowshipState;
import dev.reinforcedclaims.fellowship.InviteState;
import dev.reinforcedclaims.reinforcement.ReinforcementState;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.world.World;

/** Accessors for the persistent stores. Access and area logic lives in {@code ClaimManager}. */
public final class ProtectionManager {

    private ProtectionManager() {
    }

    /** The reinforcement store for a specific dimension. */
    public static ReinforcementState reinforcements(ServerWorld world) {
        return world.getPersistentStateManager().getOrCreate(ReinforcementState.TYPE);
    }

    /** The single, server-wide fellowship store (kept in the overworld save). */
    public static FellowshipState fellowships(MinecraftServer server) {
        ServerWorld overworld = server.getWorld(World.OVERWORLD);
        return overworld.getPersistentStateManager().getOrCreate(FellowshipState.TYPE);
    }

    /** The single, server-wide store of unanswered fellowship invites (kept in the overworld save). */
    public static InviteState invites(MinecraftServer server) {
        ServerWorld overworld = server.getWorld(World.OVERWORLD);
        return overworld.getPersistentStateManager().getOrCreate(InviteState.TYPE);
    }
}
