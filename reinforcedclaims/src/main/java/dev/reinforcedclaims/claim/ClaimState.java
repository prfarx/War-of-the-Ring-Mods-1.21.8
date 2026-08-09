package dev.reinforcedclaims.claim;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.reinforcedclaims.ReinforcedClaims;
import dev.reinforcedclaims.config.Config;
import dev.reinforcedclaims.protection.AccessGrant.FellowshipGrant;
import dev.reinforcedclaims.protection.AccessGrant.PlayerGrant;
import it.unimi.dsi.fastutil.longs.Long2ObjectMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import net.minecraft.util.Uuids;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.world.PersistentState;
import net.minecraft.world.PersistentStateType;

import java.util.ArrayDeque;
import java.util.Collections;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.LongConsumer;

/**
 * Per-dimension store of claims and their snitch logs, keyed by the claim block's position.
 * Mutate only through {@link #put} and {@link #remove} so the chunk index stays correct, and reach
 * the logs through {@link #appendLog} / {@link #logsAt} / {@link #clearLogs} so their packed keys
 * stay an implementation detail.
 */
public class ClaimState extends PersistentState {

    /** Snitch log entries one claim keeps, and how long one lives, whichever runs out first. */
    private static final int LOG_CAP = 200;
    private static final long LOG_MAX_AGE_MS = 30L * 24 * 60 * 60 * 1000;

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
    private final Long2ObjectOpenHashMap<Set<BlockPos>> byChunk = new Long2ObjectOpenHashMap<>();

    /**
     * Claim block position (packed) → its snitch log, newest first. A deque rather than a list: every
     * append lands at the head and every expiry at the tail, which on a list would be an array copy
     * per snitch event.
     */
    private final Long2ObjectOpenHashMap<Deque<LogEntry>> logs = new Long2ObjectOpenHashMap<>();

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
        Set<BlockPos> found = byChunk.get(ChunkPos.toLong(x >> 4, z >> 4));
        return found == null ? Set.of() : found;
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

    // --- snitch logs ----------------------------------------------------------------------------

    /** This claim's entry/exit log, newest first; empty when it has never recorded one. */
    public List<LogEntry> logsAt(BlockPos claimPos) {
        Deque<LogEntry> found = logs.get(claimPos.asLong());
        return found == null ? List.of() : List.copyOf(found);
    }

    /** Records an entry at the head, then drops whatever has aged or overflowed off the tail. */
    public void appendLog(BlockPos claimPos, LogEntry entry) {
        long key = claimPos.asLong();
        Deque<LogEntry> log = logs.get(key);
        if (log == null) {
            log = new ArrayDeque<>();
            logs.put(key, log);
        }
        log.addFirst(entry);
        long cutoff = System.currentTimeMillis() - LOG_MAX_AGE_MS;
        while (!log.isEmpty() && (log.size() > LOG_CAP || log.peekLast().time() < cutoff)) {
            log.removeLast();
        }
    }

    public void clearLogs(BlockPos claimPos) {
        logs.remove(claimPos.asLong());
    }

    // --- chunk index ----------------------------------------------------------------------------

    private void index(BlockPos pos, Claim claim) {
        forEachChunk(pos, claim, key -> {
            Set<BlockPos> positions = byChunk.get(key);
            if (positions == null) {
                positions = new HashSet<>();
                byChunk.put(key, positions);
            }
            positions.add(pos);
        });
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

    /** Logs travel as a string-keyed map, NBT having no other kind; the live map keys on the packed position. */
    private static Map<String, List<LogEntry>> encodeLogs(ClaimState state) {
        Map<String, List<LogEntry>> out = new LinkedHashMap<>(state.logs.size());
        for (Long2ObjectMap.Entry<Deque<LogEntry>> entry : state.logs.long2ObjectEntrySet()) {
            out.put(Long.toString(entry.getLongKey()), List.copyOf(entry.getValue()));
        }
        return out;
    }

    private static void decodeLogs(ClaimState state, Map<String, List<LogEntry>> saved) {
        saved.forEach((key, list) -> {
            long pos;
            try {
                pos = Long.parseLong(key);
            } catch (NumberFormatException e) {
                ReinforcedClaims.LOGGER.warn("Dropping a snitch log under unreadable key '{}'", key);
                return;
            }
            state.logs.put(pos, new ArrayDeque<>(list));
        });
    }

    public static final Codec<ClaimState> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            Entry.CODEC.listOf().fieldOf("claims").forGetter(state ->
                    state.entries().stream().map(e -> new Entry(e.getKey(), e.getValue())).toList()),
            Codec.unboundedMap(Codec.STRING, LogEntry.CODEC.listOf()).optionalFieldOf("logs", Map.of())
                    .forGetter(ClaimState::encodeLogs)
    ).apply(instance, (claimList, logMap) -> {
        ClaimState state = new ClaimState();
        for (Entry entry : claimList) {
            state.put(entry.pos(), entry.claim());
        }
        decodeLogs(state, logMap);
        return state;
    }));

    public static final PersistentStateType<ClaimState> TYPE = new PersistentStateType<>(
            "reinforcedclaims_claims",
            ClaimState::new,
            CODEC,
            null
    );
}
