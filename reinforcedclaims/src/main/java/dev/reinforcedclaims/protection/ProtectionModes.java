package dev.reinforcedclaims.protection;

import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Transient per-player state: the op bypass toggle ({@code /clm bypass}) and the individual
 * block reinforcement toggle ({@code /clm reinforce}). Not persisted.
 */
public final class ProtectionModes {

    private static final Set<UUID> BYPASS = ConcurrentHashMap.newKeySet();
    private static final Set<UUID> REINFORCE_MODE = ConcurrentHashMap.newKeySet();

    private ProtectionModes() {
    }

    public static boolean isBypassing(UUID player) {
        return BYPASS.contains(player);
    }

    public static boolean toggleBypass(UUID player) {
        return toggle(BYPASS, player);
    }

    public static boolean isReinforcing(UUID player) {
        return REINFORCE_MODE.contains(player);
    }

    public static boolean toggleReinforceMode(UUID player) {
        return toggle(REINFORCE_MODE, player);
    }

    /** Flips membership; returns the state it left the player in. */
    private static boolean toggle(Set<UUID> mode, UUID player) {
        return !mode.remove(player) && mode.add(player);
    }

    public static void clear(UUID player) {
        BYPASS.remove(player);
        REINFORCE_MODE.remove(player);
    }

    /** Clears every player's transient mode state, e.g. on server stop. */
    public static void clear() {
        BYPASS.clear();
        REINFORCE_MODE.clear();
    }
}
