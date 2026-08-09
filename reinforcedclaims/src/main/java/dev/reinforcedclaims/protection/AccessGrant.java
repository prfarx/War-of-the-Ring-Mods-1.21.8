package dev.reinforcedclaims.protection;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.reinforcedclaims.ReinforcedClaims;
import dev.reinforcedclaims.fellowship.Role;
import dev.reinforcedclaims.util.Enums;
import net.minecraft.util.Uuids;

import java.util.ArrayList;
import java.util.Collection;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * Per-grantee category access, shared by {@code Reinforcement} and {@code ClaimState.Claim}: a
 * fellowship or a player, each with the set of {@link InteractionType} categories they're allowed.
 * {@code /clm assign} adds a grantee with no categories; {@code /clm manage} turns them on.
 */
public final class AccessGrant {

    private AccessGrant() {
    }

    private static final InteractionType[] TYPES = InteractionType.values();

    /** Lenient: an unrecognised category name is dropped rather than failing the whole store's decode. */
    private static final Codec<Set<InteractionType>> ALLOWED_CODEC = Codec.STRING.listOf().xmap(
            AccessGrant::parseCategories, AccessGrant::categoryNames);

    private static EnumSet<InteractionType> parseCategories(List<String> names) {
        EnumSet<InteractionType> allowed = EnumSet.noneOf(InteractionType.class);
        for (String name : names) {
            InteractionType type = Enums.byName(TYPES, name, null);
            if (type != null) {
                allowed.add(type);
            } else {
                ReinforcedClaims.LOGGER.warn("Dropping unknown interaction category '{}' from a saved grant", name);
            }
        }
        return allowed;
    }

    private static List<String> categoryNames(Set<InteractionType> allowed) {
        List<String> names = new ArrayList<>(allowed.size());
        for (InteractionType type : allowed) {
            names.add(type.name());
        }
        return names;
    }


    /**
     * Access for one fellowship, optionally narrowed to a rank within it.
     *
     * @param fellowship the fellowship's id
     * @param minRole    the least senior rank this grant reaches; {@link Role#GUEST} (default) means
     *                   every member. Higher ranks are included too. A fellowship can hold several
     *                   grants at different ranks on the same target; a member matching more than one
     *                   gets the union of them.
     */
    public record FellowshipGrant(String fellowship, Role minRole, Set<InteractionType> allowed) {
        public static final Codec<FellowshipGrant> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                Codec.STRING.fieldOf("fellowship").forGetter(FellowshipGrant::fellowship),
                Role.CODEC.optionalFieldOf("minRole", Role.GUEST).forGetter(FellowshipGrant::minRole),
                ALLOWED_CODEC.optionalFieldOf("allowed", Set.of()).forGetter(FellowshipGrant::allowed)
        ).apply(instance, FellowshipGrant::new));

        public FellowshipGrant withAllowed(Set<InteractionType> allowed) {
            return new FellowshipGrant(fellowship, minRole, allowed);
        }

        /** Whether this grant names the same fellowship, scoped to the same rank. */
        public boolean sameScope(String fellowshipId, Role scope) {
            return fellowship.equals(fellowshipId) && minRole == scope;
        }

        /** Whether a member holding {@code held} is reached by this grant. */
        public boolean covers(Role held) {
            return held != null && held.atLeast(minRole);
        }

        /** e.g. "Knights" for a whole-fellowship grant, "Knights (Guide+)" for a narrowed one. */
        public String scopeLabel(String displayName, boolean faction) {
            return AccessGrant.scopeLabel(displayName, minRole, faction);
        }
    }

    /** How a rank scope reads, for a grant that exists or one only being offered. */
    public static String scopeLabel(String displayName, Role minRole, boolean faction) {
        return displayName + ": " + minRole.label(faction) + "+";
    }

    public record PlayerGrant(UUID player, Set<InteractionType> allowed) {
        public static final Codec<PlayerGrant> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                Uuids.CODEC.fieldOf("player").forGetter(PlayerGrant::player),
                ALLOWED_CODEC.optionalFieldOf("allowed", Set.of()).forGetter(PlayerGrant::allowed)
        ).apply(instance, PlayerGrant::new));

        public PlayerGrant withAllowed(Set<InteractionType> allowed) {
            return new PlayerGrant(player, allowed);
        }
    }

    /** Whether any grant in {@code grants} names {@code fellowshipId}, at any rank scope. */
    public static boolean namesFellowship(List<FellowshipGrant> grants, String fellowshipId) {
        for (FellowshipGrant g : grants) {
            if (g.fellowship().equals(fellowshipId)) {
                return true;
            }
        }
        return false;
    }

    private static EnumSet<InteractionType> mutableCopy(Collection<InteractionType> allowed) {
        return allowed.isEmpty() ? EnumSet.noneOf(InteractionType.class) : EnumSet.copyOf(allowed);
    }

    private static EnumSet<InteractionType> toggled(Set<InteractionType> allowed, InteractionType type) {
        EnumSet<InteractionType> copy = mutableCopy(allowed);
        if (copy.remove(type)) {
            return copy;
        }
        // A grantee who can edit the list can tick on any other category anyway, so grant them all.
        if (type == InteractionType.MODIFY_PERMISSIONS) {
            return EnumSet.allOf(InteractionType.class);
        }
        copy.add(type);
        return copy;
    }

    // --- fellowship grant list mutators ----------------------------------------------------------

    /**
     * Adds a fellowship grantee reaching down to {@code minRole}, with no categories enabled. A
     * no-op if that exact scope is already listed; the same fellowship at a different rank is a
     * separate grantee.
     */
    public static List<FellowshipGrant> addFellowship(List<FellowshipGrant> grants, String fellowship,
                                                      Role minRole) {
        for (FellowshipGrant g : grants) {
            if (g.sameScope(fellowship, minRole)) {
                return grants;
            }
        }
        List<FellowshipGrant> copy = new ArrayList<>(grants);
        copy.add(new FellowshipGrant(fellowship, minRole, EnumSet.noneOf(InteractionType.class)));
        return copy;
    }

    /** Removes one scope, or — when {@code minRole} is null — every grant naming this fellowship. */
    public static List<FellowshipGrant> removeFellowship(List<FellowshipGrant> grants, String fellowship,
                                                         Role minRole) {
        List<FellowshipGrant> copy = new ArrayList<>(grants);
        copy.removeIf(g -> minRole == null
                ? g.fellowship().equals(fellowship)
                : g.sameScope(fellowship, minRole));
        return copy;
    }

    /** Moves a fellowship grant to a different rank scope, keeping its categories. No-op if the destination scope already exists. */
    public static List<FellowshipGrant> rescopeFellowship(List<FellowshipGrant> grants, String fellowship,
                                                          Role from, Role to) {
        for (FellowshipGrant g : grants) {
            if (g.sameScope(fellowship, to)) {
                return grants;
            }
        }
        List<FellowshipGrant> copy = new ArrayList<>(grants.size());
        for (FellowshipGrant g : grants) {
            copy.add(g.sameScope(fellowship, from)
                    ? new FellowshipGrant(fellowship, to, g.allowed())
                    : g);
        }
        return copy;
    }

    public static List<FellowshipGrant> toggleFellowshipCategory(List<FellowshipGrant> grants, String fellowship,
                                                                 Role minRole, InteractionType type) {
        List<FellowshipGrant> copy = new ArrayList<>(grants.size());
        for (FellowshipGrant g : grants) {
            copy.add(g.sameScope(fellowship, minRole) ? g.withAllowed(toggled(g.allowed(), type)) : g);
        }
        return copy;
    }

    // --- player grant list mutators ---------------------------------------------------------------

    /** Adds a player grantee with no categories enabled; a no-op if already present. */
    public static List<PlayerGrant> addPlayer(List<PlayerGrant> grants, UUID id) {
        for (PlayerGrant g : grants) {
            if (g.player().equals(id)) {
                return grants;
            }
        }
        List<PlayerGrant> copy = new ArrayList<>(grants);
        copy.add(new PlayerGrant(id, EnumSet.noneOf(InteractionType.class)));
        return copy;
    }

    /** Adds a player grantee with every category enabled, replacing any entry they already had. */
    public static List<PlayerGrant> addPlayerWithFullAccess(List<PlayerGrant> grants, UUID id) {
        List<PlayerGrant> copy = new ArrayList<>(grants.size() + 1);
        for (PlayerGrant g : grants) {
            if (!g.player().equals(id)) {
                copy.add(g);
            }
        }
        copy.add(new PlayerGrant(id, EnumSet.allOf(InteractionType.class)));
        return copy;
    }

    public static List<PlayerGrant> removePlayer(List<PlayerGrant> grants, UUID id) {
        List<PlayerGrant> copy = new ArrayList<>(grants);
        copy.removeIf(g -> g.player().equals(id));
        return copy;
    }

    public static List<PlayerGrant> togglePlayerCategory(List<PlayerGrant> grants, UUID id, InteractionType type) {
        List<PlayerGrant> copy = new ArrayList<>(grants.size());
        for (PlayerGrant g : grants) {
            copy.add(g.player().equals(id) ? g.withAllowed(toggled(g.allowed(), type)) : g);
        }
        return copy;
    }
}
