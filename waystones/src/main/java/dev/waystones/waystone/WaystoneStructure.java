package dev.waystones.waystone;

import net.minecraft.block.Blocks;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.SpawnReason;
import net.minecraft.item.ItemDisplayContext;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtElement;
import net.minecraft.nbt.NbtFloat;
import net.minecraft.nbt.NbtList;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.NbtString;
import net.minecraft.registry.RegistryOps;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Builds and tears down a waystone's vanilla-client-compatible visual: a {@code barrier} block for
 * collision (and as the thing a player right-clicks), topped with {@code item_display} entities
 * showing block items and custom-textured player heads. No custom block or item registry entry is
 * ever involved, so a stock vanilla client renders this correctly with no mod installed. See
 * NOTICE.md for the origin of the skin textures, and this subproject's CLAUDE.md for why entities
 * are spawned via hand-built NBT rather than direct API calls.
 */
public final class WaystoneStructure {

    public static final String PART_TAG = "waystones:part";

    private WaystoneStructure() {
    }

    /** Places the barrier and every display entity for {@code skin} at {@code pos}. Returns the spawned entities' ids. */
    public static List<UUID> place(ServerWorld world, BlockPos pos, WaystoneSkin skin) {
        world.setBlockState(pos, Blocks.BARRIER.getDefaultState());

        List<UUID> ids = new ArrayList<>();
        ItemStack base = new ItemStack(skin.baseItem());
        ItemStack slab = new ItemStack(skin.slabItem());

        // Base: a shrunk block near the bottom, a slab at mid-height, and a flared slab capping it.
        ids.add(spawnPart(world, pos, base, ItemDisplayContext.FIXED, 0.6875f, 0.5f, 0.755f, 0.5f));
        ids.add(spawnPart(world, pos, slab, ItemDisplayContext.FIXED, 1f, 0.5f, 0.5f, 0.5f));
        ids.add(spawnPart(world, pos, slab, ItemDisplayContext.FIXED, 0.9375f, 0.5f, 1.235f, 0.5f));
        // Top: same slab, one block higher (translation y bakes in the +2 the datapack applies via /positioned).
        ids.add(spawnPart(world, pos, slab, ItemDisplayContext.FIXED, 0.9375f, 0.5f, 2.177f, 0.5f));

        // Middle band: 4 skin textures, each on 2 opposite corners, at two heights.
        float[][] headSpots = {
                {0.7505f, 2.0005f, 0.2495f}, {0.2495f, 1.4995f, 0.7505f}, // texture 0
                {0.2495f, 2.0005f, 0.2495f}, {0.7505f, 1.4995f, 0.7505f}, // texture 1
                {0.7505f, 2.0005f, 0.7505f}, {0.2495f, 1.4995f, 0.2495f}, // texture 2
                {0.2495f, 2.0005f, 0.7505f}, {0.7505f, 1.4995f, 0.2495f}, // texture 3
        };
        for (int i = 0; i < headSpots.length; i++) {
            ItemStack head = skin.headStack(i / 2);
            float[] spot = headSpots[i];
            ids.add(spawnPart(world, pos, head, ItemDisplayContext.HEAD, 1.002f, spot[0], spot[1], spot[2]));
        }
        return ids;
    }

    /** Discards every display entity in {@code ids} and clears the barrier. */
    public static void remove(ServerWorld world, BlockPos pos, List<UUID> ids) {
        for (UUID id : ids) {
            Entity entity = world.getEntity(id);
            if (entity != null) {
                entity.discard();
            }
        }
        if (world.getBlockState(pos).isOf(Blocks.BARRIER)) {
            world.setBlockState(pos, Blocks.AIR.getDefaultState());
        }
    }

    private static UUID spawnPart(ServerWorld world, BlockPos pos, ItemStack stack, ItemDisplayContext context,
                                   float scale, float tx, float ty, float tz) {
        NbtCompound nbt = new NbtCompound();
        nbt.putString("id", "minecraft:item_display");
        RegistryOps<NbtElement> ops = RegistryOps.of(NbtOps.INSTANCE, world.getRegistryManager());
        nbt.put("item", ItemStack.CODEC, ops, stack);
        nbt.putString("item_display", context.asString());
        NbtCompound transformation = new NbtCompound();
        transformation.put("translation", floatList(tx, ty, tz));
        transformation.put("scale", floatList(scale, scale, scale));
        nbt.put("transformation", transformation);
        NbtList tags = new NbtList();
        tags.add(NbtString.of(PART_TAG));
        nbt.put("Tags", tags);

        Entity entity = EntityType.loadEntityWithPassengers(nbt, world, SpawnReason.TRIGGERED, e -> {
            e.refreshPositionAndAngles(pos.getX(), pos.getY(), pos.getZ(), 0f, 0f);
            world.spawnEntity(e);
            return e;
        });
        return entity.getUuid();
    }

    private static NbtList floatList(float a, float b, float c) {
        NbtList list = new NbtList();
        list.add(NbtFloat.of(a));
        list.add(NbtFloat.of(b));
        list.add(NbtFloat.of(c));
        return list;
    }
}
