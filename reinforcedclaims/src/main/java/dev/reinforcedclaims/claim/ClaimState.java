package dev.reinforcedclaims.claim;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.reinforcedclaims.config.Config;
import dev.reinforcedclaims.protection.AccessGrant.FellowshipGrant;
import dev.reinforcedclaims.protection.AccessGrant.PlayerGrant;
import net.minecraft.util.Uuids;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.world.PersistentState;
import net.minecraft.world.PersistentStateType;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.LongConsumer;

/**
 * Per-dimension store of claims and their snitch logs, keyed by the claim block's position.
 * Mutate only through {@link #put} and {@link #remove} so the chunk index stays correct.
 */
public class ClaimState extends PersistentState {

    public record Claim(String tier, List<FellowshipGrant> fellowshipGrants, List<PlayerGrant> playerGrants,
                         boolean snitch, UUID owner, String name) {
        public static final Codec<Claim> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                Codec.STRING.fieldOf("tier").forGetter(Claim::tier),
                FellowshipGrant.CODEC.listOf().optionalFieldOf("fellowshipGrants", List.of()).forGetter(Claim::fellowshipGrants),
                PlayerGrant.CODEC.listOf().optionalFieldOf("playerGrants", List.of()).forGetter(Claim::playerGrants),
                Codec.BOOL.optionalFieldOf("snitch", false).forGetter(Claim::snitch),
                Uuids.CODEC.fieldOf("owner").forGetter(Claim::owner),
                Codec.STRING.optionalFieldOf("name", "").forGetter(Claim::name)
        ).apply(instance, Claim::new));

        public Claim withSnitch(boolean value) {
            return new Claim(tier, fellowshipGrants, playerGrants, value, owner, name);
        }

        public Claim withFellowshipGrants(List<FellowshipGrant> newGrants) {
            return new Claim(tier, List.copyOf(newGrants), playerGrants, snitch, owner, name);
        }

        public Claim withPlayerGrants(List<PlayerGrant> newGrants) {
            return new Claim(tier, fellowshipGrants, List.copyOf(newGrants), snitch, owner, name);
        }

        public Claim withName(String newName) {
            return new Claim(tier, fellowshipGrants, playerGrants, snitch, owner, newName);
        }

        /** Quoted name if named, else a generic fallback, for territory/snitch messages. */
        public String territoryPhrase() {
            return name.isBlank() ? "your claim" : name;
        }
    }

    private final Map<BlockPos, Claim> claims = new HashMap<>();
    private final Map<BlockPos, Claim> claimsView = Collections.unmodifiableMap(claims);

    /** Chunk key → positions of every claim whose square overlaps that chunk. Not serialized. */
    private final Map<Long, Set<BlockPos>> byChunk = new HashMap<>();

    public final Map<String, List<LogEntry>> logs = new HashMap<>();

    public ClaimState() {
    }

    // --- accessors ------------------------------------------------------------------------------

    public Claim get(BlockPos pos) {
        return claims.get(pos);
    }

    public boolean isEmpty() {
        return claims.isEmpty();
    }

    /** Read-only view; mutate with {@link #put} / {@link #remove} so the chunk index stays in step. */
    public Set<Map.Entry<BlockPos, Claim>> entries() {
        return claimsView.entrySet();
    }

    /** Claims whose square might cover {@code (x, z)}; callers must still check the exact square. */
    public Set<BlockPos> candidatesAt(int x, int z) {
        return byChunk.getOrDefault(ChunkPos.toLong(x >> 4, z >> 4), Set.of());
    }

    // --- mutators -------------------------------------------------------------------------------

    public void put(BlockPos pos, Claim claim) {
        BlockPos key = pos.toImmutable();
        Claim old = claims.put(key, claim);
        if (old != null) {
            unindex(key, old);
        }
        index(key, claim);
    }

    public Claim remove(BlockPos pos) {
        Claim old = claims.remove(pos);
        if (old != null) {
            unindex(pos, old);
        }
        return old;
    }

    // --- chunk index ----------------------------------------------------------------------------

    private void index(BlockPos pos, Claim claim) {
        forEachChunk(pos, claim, key -> byChunk.computeIfAbsent(key, k -> new HashSet<>()).add(pos));
    }

    private void unindex(BlockPos pos, Claim claim) {
        forEachChunk(pos, claim, key -> {
            Set<BlockPos> set = byChunk.get(key);
            if (set != null && set.remove(pos) && set.isEmpty()) {
                byChunk.remove(key);
            }
        });
    }

    private static void forEachChunk(BlockPos pos, Claim claim, LongConsumer action) {
        int size = Math.max(0, Config.get().tierSize(claim.tier()));
        int minX = (pos.getX() - size) >> 4;
        int maxX = (pos.getX() + size) >> 4;
        int minZ = (pos.getZ() - size) >> 4;
        int maxZ = (pos.getZ() + size) >> 4;
        for (int cx = minX; cx <= maxX; cx++) {
            for (int cz = minZ; cz <= maxZ; cz++) {
                action.accept(ChunkPos.toLong(cx, cz));
            }
        }
    }

    // --- persistence ----------------------------------------------------------------------------

    private record Entry(BlockPos pos, Claim claim) {
        static final Codec<Entry> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                BlockPos.CODEC.fieldOf("pos").forGetter(Entry::pos),
                Claim.CODEC.fieldOf("claim").forGetter(Entry::claim)
        ).apply(instance, Entry::new));
    }

    public static final Codec<ClaimState> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            Entry.CODEC.listOf().fieldOf("claims").forGetter(state ->
                    state.entries().stream().map(e -> new Entry(e.getKey(), e.getValue())).toList()),
            Codec.unboundedMap(Codec.STRING, LogEntry.CODEC.listOf()).optionalFieldOf("logs", Map.of())
                    .forGetter(state -> state.logs)
    ).apply(instance, (claimList, logMap) -> {
        ClaimState state = new ClaimState();
        for (Entry entry : claimList) {
            state.put(entry.pos(), entry.claim());
        }
        logMap.forEach((key, list) -> state.logs.put(key, new ArrayList<>(list)));
        return state;
    }));

    public static final PersistentStateType<ClaimState> TYPE = new PersistentStateType<>(
            "reinforcedclaims_claims",
            ClaimState::new,
            CODEC,
            null
    );
}
