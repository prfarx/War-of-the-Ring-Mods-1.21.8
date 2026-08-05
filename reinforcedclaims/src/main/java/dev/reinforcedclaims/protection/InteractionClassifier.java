package dev.reinforcedclaims.protection;

import net.minecraft.block.AbstractRedstoneGateBlock;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.ButtonBlock;
import net.minecraft.block.DaylightDetectorBlock;
import net.minecraft.block.DoorBlock;
import net.minecraft.block.EnderChestBlock;
import net.minecraft.block.FenceGateBlock;
import net.minecraft.block.LeverBlock;
import net.minecraft.block.TrapdoorBlock;
import net.minecraft.inventory.Inventory;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;

/**
 * Classifies a right-click use of an already-placed block into an {@link InteractionType}
 * category, for {@code /clm manage}'s per-category access grants. {@code PLACE_BREAK} isn't
 * produced here — it's assigned directly at the break/place call sites.
 */
public final class InteractionClassifier {

    private InteractionClassifier() {
    }

    public static InteractionType classify(World world, BlockPos pos, BlockState state) {
        Block block = state.getBlock();
        if (block instanceof EnderChestBlock) {
            return InteractionType.ENDERCHEST;
        }
        if (block instanceof DoorBlock || block instanceof TrapdoorBlock || block instanceof FenceGateBlock) {
            return InteractionType.DOOR;
        }
        if (block instanceof ButtonBlock || block instanceof LeverBlock
                || block instanceof AbstractRedstoneGateBlock || block instanceof DaylightDetectorBlock) {
            return InteractionType.REDSTONE;
        }
        if (world.getBlockEntity(pos) instanceof Inventory) {
            return InteractionType.CONTAINER;
        }
        return InteractionType.OTHER_INTERACT;
    }
}
