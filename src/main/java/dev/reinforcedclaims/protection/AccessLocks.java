package dev.reinforcedclaims.protection;

import net.minecraft.registry.RegistryKey;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;

import java.util.Iterator;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Who currently has a reinforcement's or claim's permissions open for editing, so two players can't
 * revoke each other from stale views of the same grant list. Transient, like {@link ProtectionModes}.
 */
public final class AccessLocks {

    /** Identifies one editable target. The flag separates a reinforcement from a claim at the same position. */
    public record Key(RegistryKey<World> world, BlockPos pos, boolean reinforcement) {
        public Key {
            pos = pos.toImmutable();
        }
    }

    private static final Map<Key, UUID> EDITING = new ConcurrentHashMap<>();

    private AccessLocks() {
    }

    /** Takes the lock, or keeps it if {@code id} already holds it; false when somebody else does. */
    public static boolean acquire(Key key, UUID id) {
        UUID holder = EDITING.putIfAbsent(key, id);
        return holder == null || holder.equals(id);
    }

    /** Drops the lock, but only if {@code id} is the one holding it. */
    public static void release(Key key, UUID id) {
        EDITING.remove(key, id);
    }

    /** The player editing this target, or null when it's free. */
    public static UUID holder(Key key) {
        return EDITING.get(key);
    }

    /** Drops every lock held by a player, on disconnect. */
    public static void clear(UUID id) {
        Iterator<Map.Entry<Key, UUID>> it = EDITING.entrySet().iterator();
        while (it.hasNext()) {
            if (it.next().getValue().equals(id)) {
                it.remove();
            }
        }
    }

    public static void clear() {
        EDITING.clear();
    }
}
