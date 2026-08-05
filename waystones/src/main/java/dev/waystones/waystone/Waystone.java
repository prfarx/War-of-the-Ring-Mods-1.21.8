package dev.waystones.waystone;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.util.Identifier;
import net.minecraft.util.Uuids;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * A placed waystone: its identity, position, and per-player discovery. {@code name} is always a
 * unique key into {@link WaystoneState} even before an op names it — {@link #named} is what
 * distinguishes a real, op-chosen name (usable as a source or destination) from the placeholder
 * assigned at placement. {@link #displayEntities} are the {@code item_display} entities
 * {@code WaystoneStructure} spawned for it, kept so removal never has to re-derive the layout.
 */
public record Waystone(String name, boolean named, String skin, Identifier dimension, BlockPos pos, Direction facing,
                        Set<UUID> discoveredBy, List<UUID> displayEntities) {

    public static final Codec<Waystone> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            Codec.STRING.fieldOf("name").forGetter(Waystone::name),
            Codec.BOOL.fieldOf("named").forGetter(Waystone::named),
            Codec.STRING.fieldOf("skin").forGetter(Waystone::skin),
            Identifier.CODEC.fieldOf("dimension").forGetter(Waystone::dimension),
            BlockPos.CODEC.fieldOf("pos").forGetter(Waystone::pos),
            Direction.CODEC.fieldOf("facing").forGetter(Waystone::facing),
            Uuids.CODEC.listOf().<Set<UUID>>xmap(HashSet::new, List::copyOf).fieldOf("discoveredBy").forGetter(Waystone::discoveredBy),
            Uuids.CODEC.listOf().fieldOf("displayEntities").forGetter(Waystone::displayEntities)
    ).apply(instance, Waystone::new));

    /** Same waystone with {@code player} added to its discovered set; unchanged if already present. */
    public Waystone discover(UUID player) {
        if (discoveredBy.contains(player)) {
            return this;
        }
        Set<UUID> updated = new HashSet<>(discoveredBy);
        updated.add(player);
        return new Waystone(name, named, skin, dimension, pos, facing, updated, displayEntities);
    }

    public boolean isDiscoveredBy(UUID player) {
        return discoveredBy.contains(player);
    }

    /** Same waystone under a new, op-chosen name. Callers must remove the old key from {@link WaystoneState} themselves. */
    public Waystone renamed(String newName) {
        return new Waystone(newName, true, skin, dimension, pos, facing, discoveredBy, displayEntities);
    }
}
