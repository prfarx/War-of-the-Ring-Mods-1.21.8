package dev.reinforcedclaims.reinforcement;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.reinforcedclaims.protection.AccessGrant.FellowshipGrant;
import it.unimi.dsi.fastutil.longs.Long2ObjectMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import it.unimi.dsi.fastutil.longs.LongSet;
import it.unimi.dsi.fastutil.longs.LongSets;
import it.unimi.dsi.fastutil.objects.ObjectIterator;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.world.PersistentState;
import net.minecraft.world.PersistentStateType;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Per-dimension store of reinforced blocks, keyed by {@link BlockPos#asLong() packed position}, with
 * a chunk index for chunk-scoped lookups. Mutate only through {@link #put} and {@link #remove} so the
 * index stays correct.
 *
 * <p>Packed longs rather than {@code BlockPos} keys throughout: a busy server's store holds hundreds
 * of thousands of records, where a key object plus a boxed chunk key costs more than the records
 * themselves. Callers that already hold a packed position should use the {@code long} overloads and
 * skip materialising one.
 */
public class ReinforcementState extends PersistentState {

    private final Long2ObjectOpenHashMap<Reinforcement> reinforcements = new Long2ObjectOpenHashMap<>();

    /** Chunk key → the packed reinforced positions in that chunk. Not serialized. */
    private final Long2ObjectOpenHashMap<LongOpenHashSet> byChunk = new Long2ObjectOpenHashMap<>();

    /**
     * Fellowship id → the packed positions of every record granting to it, at any rank scope. Not
     * serialized. Only explicit records with fellowship grants appear, which is a small share of a
     * big store — base records carrying nothing but a claim's HP never enter it at all.
     */
    private final Map<String, LongOpenHashSet> byFellowship = new HashMap<>();

    public ReinforcementState() {
    }

    // --- accessors ------------------------------------------------------------------------------

    public Reinforcement get(BlockPos pos) {
        return reinforcements.get(pos.asLong());
    }

    /** As {@link #get(BlockPos)}, for a caller that already holds the packed position. */
    public Reinforcement get(long pos) {
        return reinforcements.get(pos);
    }

    public boolean isEmpty() {
        return reinforcements.isEmpty();
    }

    /**
     * Every record, for a scan that has no better index to go through. The iterator reuses one entry
     * object, so don't retain it; snapshot the keys before mutating the store while iterating.
     */
    public ObjectIterator<Long2ObjectMap.Entry<Reinforcement>> fastIterator() {
        return reinforcements.long2ObjectEntrySet().fastIterator();
    }

    /** The packed reinforced positions in one chunk. Backed by the live index; snapshot before mutating while iterating. */
    public LongSet inChunk(int chunkX, int chunkZ) {
        LongOpenHashSet positions = byChunk.get(ChunkPos.toLong(chunkX, chunkZ));
        return positions == null ? LongSets.EMPTY_SET : positions;
    }

    /**
     * Records carrying a grant to this fellowship, at any rank scope. Backed by the live index —
     * snapshot before writing back through {@link #put}, which reindexes.
     */
    public LongSet grantingTo(String fellowshipId) {
        LongOpenHashSet positions = byFellowship.get(fellowshipId);
        return positions == null ? LongSets.EMPTY_SET : positions;
    }

    // --- mutators -------------------------------------------------------------------------------

    public void put(BlockPos pos, Reinforcement reinforcement) {
        put(pos.asLong(), reinforcement);
    }

    public void put(long pos, Reinforcement reinforcement) {
        Reinforcement old = reinforcements.put(pos, reinforcement);
        if (old == null) {
            // Only a position appearing for the first time changes which chunk holds what.
            long chunk = chunkKey(pos);
            LongOpenHashSet positions = byChunk.get(chunk);
            if (positions == null) {
                positions = new LongOpenHashSet(2);
                byChunk.put(chunk, positions);
            }
            positions.add(pos);
        } else {
            // A replacement can carry different grants, so the fellowship index always reindexes.
            unindexFellowships(pos, old);
        }
        indexFellowships(pos, reinforcement);
    }

    public Reinforcement remove(BlockPos pos) {
        return remove(pos.asLong());
    }

    public Reinforcement remove(long pos) {
        Reinforcement old = reinforcements.remove(pos);
        if (old != null) {
            long chunk = chunkKey(pos);
            LongOpenHashSet positions = byChunk.get(chunk);
            if (positions != null && positions.remove(pos) && positions.isEmpty()) {
                byChunk.remove(chunk);
            }
            unindexFellowships(pos, old);
        }
        return old;
    }

    private void indexFellowships(long pos, Reinforcement record) {
        for (FellowshipGrant g : record.fellowshipGrants()) {
            byFellowship.computeIfAbsent(g.fellowship(), id -> new LongOpenHashSet(2)).add(pos);
        }
    }

    private void unindexFellowships(long pos, Reinforcement record) {
        for (FellowshipGrant g : record.fellowshipGrants()) {
            LongOpenHashSet positions = byFellowship.get(g.fellowship());
            // Two grants naming the same fellowship at different ranks share one entry; the second
            // removal is simply a miss.
            if (positions != null && positions.remove(pos) && positions.isEmpty()) {
                byFellowship.remove(g.fellowship());
            }
        }
    }

    private static long chunkKey(long pos) {
        return ChunkPos.toLong(BlockPos.unpackLongX(pos) >> 4, BlockPos.unpackLongZ(pos) >> 4);
    }

    // --- persistence ----------------------------------------------------------------------------

    private record Entry(BlockPos pos, Reinforcement data) {
        static final Codec<Entry> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                BlockPos.CODEC.fieldOf("pos").forGetter(Entry::pos),
                Reinforcement.CODEC.fieldOf("data").forGetter(Entry::data)
        ).apply(instance, Entry::new));
    }

    public static final Codec<ReinforcementState> CODEC = Entry.CODEC.listOf().xmap(
            entries -> {
                ReinforcementState state = new ReinforcementState();
                for (Entry entry : entries) {
                    state.put(entry.pos(), entry.data());
                }
                return state;
            },
            state -> {
                List<Entry> out = new ArrayList<>(state.reinforcements.size());
                for (ObjectIterator<Long2ObjectMap.Entry<Reinforcement>> it = state.fastIterator(); it.hasNext(); ) {
                    Long2ObjectMap.Entry<Reinforcement> entry = it.next();
                    out.add(new Entry(BlockPos.fromLong(entry.getLongKey()), entry.getValue()));
                }
                return out;
            }
    );

    public static final PersistentStateType<ReinforcementState> TYPE = new PersistentStateType<>(
            "reinforcedclaims_reinforcements",
            ReinforcementState::new,
            CODEC,
            null
    );
}
