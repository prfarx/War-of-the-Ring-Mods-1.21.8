package dev.reinforcedclaims.reinforcement;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.world.PersistentState;
import net.minecraft.world.PersistentStateType;

import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/**
 * Per-dimension store of reinforced blocks, keyed by position, with a chunk index for
 * chunk-scoped lookups. Mutate only through {@link #put} and {@link #remove} so the index stays correct.
 */
public class ReinforcementState extends PersistentState {

    private final Map<BlockPos, Reinforcement> reinforcements = new HashMap<>();
    private final Map<BlockPos, Reinforcement> reinforcementsView = Collections.unmodifiableMap(reinforcements);

    /** Chunk key → the reinforced positions in that chunk. Not serialized. */
    private final Map<Long, Set<BlockPos>> byChunk = new HashMap<>();

    public ReinforcementState() {
    }

    // --- accessors ------------------------------------------------------------------------------

    public Reinforcement get(BlockPos pos) {
        return reinforcements.get(pos);
    }

    public boolean isEmpty() {
        return reinforcements.isEmpty();
    }

    /** Read-only view; mutate with {@link #put} / {@link #remove} so the chunk index stays in step. */
    public Set<Map.Entry<BlockPos, Reinforcement>> entries() {
        return reinforcementsView.entrySet();
    }

    /** The reinforced positions in one chunk. Backed by the live index; snapshot before mutating while iterating. */
    public Set<BlockPos> inChunk(int chunkX, int chunkZ) {
        return byChunk.getOrDefault(ChunkPos.toLong(chunkX, chunkZ), Set.of());
    }

    // --- mutators -------------------------------------------------------------------------------

    public void put(BlockPos pos, Reinforcement reinforcement) {
        BlockPos key = pos.toImmutable();
        if (reinforcements.put(key, reinforcement) == null) {
            byChunk.computeIfAbsent(chunkKey(key), k -> new HashSet<>()).add(key);
        }
    }

    public Reinforcement remove(BlockPos pos) {
        Reinforcement old = reinforcements.remove(pos);
        if (old != null) {
            long key = chunkKey(pos);
            Set<BlockPos> positions = byChunk.get(key);
            if (positions != null && positions.remove(pos) && positions.isEmpty()) {
                byChunk.remove(key);
            }
        }
        return old;
    }

    private static long chunkKey(BlockPos pos) {
        return ChunkPos.toLong(pos.getX() >> 4, pos.getZ() >> 4);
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
            state -> state.entries().stream()
                    .map(e -> new Entry(e.getKey(), e.getValue()))
                    .toList()
    );

    public static final PersistentStateType<ReinforcementState> TYPE = new PersistentStateType<>(
            "reinforcedclaims_reinforcements",
            ReinforcementState::new,
            CODEC,
            null
    );
}
