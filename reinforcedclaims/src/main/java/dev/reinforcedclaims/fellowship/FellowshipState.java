package dev.reinforcedclaims.fellowship;

import com.mojang.serialization.Codec;
import dev.reinforcedclaims.protection.ProtectionManager;
import net.minecraft.world.PersistentState;
import net.minecraft.world.PersistentStateType;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;

/**
 * Server-wide store of fellowships, kept in the overworld's PersistentStateManager (see
 * {@link ProtectionManager#fellowships}). Keyed by {@link Fellowship#id()}, never by display name,
 * since names aren't unique (see {@link #named}). Mutate only through {@link #put} and
 * {@link #remove} so the member index stays correct.
 */
public class FellowshipState extends PersistentState {

    /** Insertion-ordered so the save file doesn't reshuffle between writes. */
    private final Map<String, Fellowship> fellowships = new LinkedHashMap<>();

    /** Player → the ids of every fellowship they're in, owner included. Not serialized. */
    private final Map<UUID, Set<String>> byMember = new HashMap<>();

    public FellowshipState() {
    }

    // --- accessors ------------------------------------------------------------------------------

    /** The fellowship with this id, or null. */
    public Fellowship get(String id) {
        return id == null ? null : fellowships.get(id);
    }

    /** Read-only view; mutate with {@link #put} / {@link #remove} so the member index stays in step. */
    public Collection<Fellowship> all() {
        return Collections.unmodifiableCollection(fellowships.values());
    }

    /** Every fellowship this player belongs to, through the index rather than a full scan. */
    public List<Fellowship> forMember(UUID player) {
        Set<String> ids = byMember.get(player);
        if (ids == null) {
            return List.of();
        }
        List<Fellowship> found = new ArrayList<>(ids.size());
        for (String id : ids) {
            Fellowship fellowship = fellowships.get(id);
            if (fellowship != null) {
                found.add(fellowship);
            }
        }
        return found;
    }

    /**
     * Fellowships with this display name, server-wide. Only for callers already cleared to see every
     * fellowship (the op-gated {@code /fs faction}): letting a normal player look one up by name
     * would be a way to enumerate other people's fellowships.
     */
    public List<Fellowship> named(String name) {
        List<Fellowship> found = new ArrayList<>(1);
        for (Fellowship fellowship : fellowships.values()) {
            if (fellowship.name().equalsIgnoreCase(name)) {
                found.add(fellowship);
            }
        }
        return found;
    }

    /** An id for a new fellowship called {@code name}, retried in the vanishing case of a collision. */
    public String freshId(String name) {
        String id;
        do {
            id = Fellowship.freshId(name);
        } while (fellowships.containsKey(id));
        return id;
    }

    // --- mutators -------------------------------------------------------------------------------

    /** Adds or replaces a fellowship, reindexing its membership. */
    public void put(Fellowship fellowship) {
        Fellowship old = fellowships.put(fellowship.id(), fellowship);
        if (old != null) {
            unindex(old);
        }
        index(fellowship);
    }

    public Fellowship remove(String id) {
        Fellowship old = fellowships.remove(id);
        if (old != null) {
            unindex(old);
        }
        return old;
    }

    // --- member index ---------------------------------------------------------------------------

    private void index(Fellowship fellowship) {
        forEachMember(fellowship, member ->
                byMember.computeIfAbsent(member, k -> new HashSet<>()).add(fellowship.id()));
    }

    private void unindex(Fellowship fellowship) {
        forEachMember(fellowship, member -> {
            Set<String> ids = byMember.get(member);
            if (ids != null && ids.remove(fellowship.id()) && ids.isEmpty()) {
                byMember.remove(member);
            }
        });
    }

    private static void forEachMember(Fellowship fellowship, Consumer<UUID> action) {
        action.accept(fellowship.owner());
        for (Fellowship.Member member : fellowship.members()) {
            action.accept(member.id());
        }
    }

    // --- persistence ----------------------------------------------------------------------------

    public static final Codec<FellowshipState> CODEC = Fellowship.CODEC.listOf().xmap(
            list -> {
                FellowshipState state = new FellowshipState();
                for (Fellowship fellowship : list) {
                    state.put(fellowship);
                }
                return state;
            },
            state -> List.copyOf(state.fellowships.values())
    );

    public static final PersistentStateType<FellowshipState> TYPE = new PersistentStateType<>(
            "reinforcedclaims_fellowships",
            FellowshipState::new,
            CODEC,
            null
    );
}
