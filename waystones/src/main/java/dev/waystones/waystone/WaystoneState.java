package dev.waystones.waystone;

import com.mojang.serialization.Codec;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.PersistentState;
import net.minecraft.world.PersistentStateType;
import net.minecraft.world.World;

import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Consumer;

/**
 * Server-wide store of every waystone, kept in the overworld's {@code PersistentStateManager} (a
 * waystone's name must be unique across the whole server, and the config connection graph spans
 * dimensions freely, so there's no reason to split this per-dimension). Keyed by lowercased name.
 * Mutate only through {@link #put} and {@link #remove} so the position index stays correct.
 */
public class WaystoneState extends PersistentState {

    private final Map<String, Waystone> byName = new LinkedHashMap<>();

    /**
     * (dimension, pos) -> lowercased name, for every position a waystone's structure occupies rather
     * than just its base, so a click on any of its three stacked barriers resolves in one lookup.
     * Not serialized, rebuilt on load.
     */
    private final Map<PosKey, String> byPos = new HashMap<>();

    public WaystoneState() {
    }

    private record PosKey(Identifier dimension, BlockPos pos) {
    }

    /** The three stacked barrier positions a waystone based at {@code pos} occupies. */
    private static void forEachOccupied(Waystone waystone, Consumer<PosKey> action) {
        BlockPos base = waystone.pos();
        for (int y = 0; y < WaystoneStructure.HEIGHT; y++) {
            action.accept(new PosKey(waystone.dimension(), base.up(y)));
        }
    }

    /** The single, server-wide waystone store, kept in the overworld save. */
    public static WaystoneState get(MinecraftServer server) {
        return server.getWorld(World.OVERWORLD).getPersistentStateManager().getOrCreate(TYPE);
    }

    // --- accessors ------------------------------------------------------------------------------

    public Waystone get(String name) {
        return name == null ? null : byName.get(name.toLowerCase(Locale.ROOT));
    }

    public boolean exists(String name) {
        return get(name) != null;
    }

    public boolean isEmpty() {
        return byName.isEmpty();
    }

    /** The waystone whose structure occupies this position — any of its blocks, not just its base. */
    public Waystone at(Identifier dimension, BlockPos pos) {
        if (byPos.isEmpty()) {
            // Every right-click on every block reaches here; skip building a key for nothing.
            return null;
        }
        String name = byPos.get(new PosKey(dimension, pos.toImmutable()));
        return name == null ? null : byName.get(name);
    }

    /** Read-only view; mutate with {@link #put} / {@link #remove} so the position index stays in step. */
    public Collection<Waystone> all() {
        return Collections.unmodifiableCollection(byName.values());
    }

    // --- mutators -------------------------------------------------------------------------------

    /** Adds or replaces a waystone by name, reindexing its position. Call after any state change (rename, ...). */
    public void put(Waystone waystone) {
        String key = waystone.name().toLowerCase(Locale.ROOT);
        Waystone old = byName.put(key, waystone);
        if (old != null) {
            forEachOccupied(old, byPos::remove);
        }
        forEachOccupied(waystone, occupied -> byPos.put(occupied, key));
        markDirty();
    }

    public Waystone remove(String name) {
        if (name == null) {
            return null;
        }
        Waystone old = byName.remove(name.toLowerCase(Locale.ROOT));
        if (old != null) {
            forEachOccupied(old, byPos::remove);
            markDirty();
        }
        return old;
    }

    // --- persistence ----------------------------------------------------------------------------

    public static final Codec<WaystoneState> CODEC = Waystone.CODEC.listOf().xmap(
            list -> {
                WaystoneState state = new WaystoneState();
                for (Waystone waystone : list) {
                    state.putLoaded(waystone);
                }
                return state;
            },
            state -> List.copyOf(state.byName.values())
    );

    private void putLoaded(Waystone waystone) {
        String key = waystone.name().toLowerCase(Locale.ROOT);
        byName.put(key, waystone);
        forEachOccupied(waystone, occupied -> byPos.put(occupied, key));
    }

    public static final PersistentStateType<WaystoneState> TYPE = new PersistentStateType<>(
            "waystones",
            WaystoneState::new,
            CODEC,
            null
    );
}
