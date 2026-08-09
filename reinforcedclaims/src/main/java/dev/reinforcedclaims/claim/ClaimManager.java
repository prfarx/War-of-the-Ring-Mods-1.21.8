package dev.reinforcedclaims.claim;

import dev.reinforcedclaims.config.Config;
import dev.reinforcedclaims.protection.AccessGrant;
import dev.reinforcedclaims.protection.AccessGrant.FellowshipGrant;
import dev.reinforcedclaims.protection.AccessGrant.PlayerGrant;
import dev.reinforcedclaims.protection.AccessLocks;
import dev.reinforcedclaims.protection.InteractionType;
import dev.reinforcedclaims.protection.ProtectionManager;
import dev.reinforcedclaims.protection.ProtectionModes;
import dev.reinforcedclaims.reinforcement.Reinforcement;
import dev.reinforcedclaims.reinforcement.ReinforcementState;
import dev.reinforcedclaims.fellowship.Fellowship;
import dev.reinforcedclaims.fellowship.FellowshipState;
import dev.reinforcedclaims.fellowship.Role;
import dev.reinforcedclaims.gui.FellowshipPickerScreen;
import dev.reinforcedclaims.ReinforcedClaims;
import dev.reinforcedclaims.util.MultiBlock;
import dev.reinforcedclaims.util.Players;
import dev.reinforcedclaims.util.ProtectionView;
import dev.reinforcedclaims.util.Raycast;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.registry.RegistryKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.command.ServerCommandSource;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.text.Text;
import net.minecraft.util.ActionResult;
import net.minecraft.util.Formatting;
import net.minecraft.util.Hand;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.world.World;
import net.minecraft.world.chunk.WorldChunk;

import it.unimi.dsi.fastutil.longs.Long2ObjectMap;
import it.unimi.dsi.fastutil.longs.LongArrayList;
import it.unimi.dsi.fastutil.longs.LongIterator;
import it.unimi.dsi.fastutil.longs.LongLinkedOpenHashSet;
import it.unimi.dsi.fastutil.longs.LongList;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import it.unimi.dsi.fastutil.longs.LongSet;
import it.unimi.dsi.fastutil.objects.ObjectIterator;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.Deque;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Manages claims and reinforcements: creation, access checks, HP, orphan cleanup, and the
 * periodic snitch entry/exit scan. An explicit reinforcement overrides the claim for that block.
 */
public final class ClaimManager {

    private static int tickCounter = 0;

    /** Identifies one snitch. Keys {@link #INSIDE}, which is transient and cleared on disconnect. */
    private record SnitchKey(RegistryKey<World> world, BlockPos pos) {
    }

    private static final Map<SnitchKey, Set<UUID>> INSIDE = new ConcurrentHashMap<>();

    /** Chunks processed per tick by {@code /clm validate all}. */
    private static final int SWEEP_CHUNKS_PER_TICK = 8;
    private static Sweep sweep;

    private ClaimManager() {
    }

    public static ClaimState getState(ServerWorld world) {
        return world.getPersistentStateManager().getOrCreate(ClaimState.TYPE);
    }

    /** Whether {@code id} is in the grant's fellowship, at the rank the grant requires. */
    private static boolean grantApplies(FellowshipState fellowships, FellowshipGrant grant, UUID id) {
        Fellowship f = fellowships.get(grant.fellowship());
        return f != null && grant.covers(f.roleOf(id));
    }

    private static boolean ownerOrBypass(UUID owner, UUID id) {
        return owner.equals(id) || ProtectionModes.isBypassing(id);
    }

    /**
     * A refusal that deliberately carries no message: naming what stopped the caller would leak
     * whether a claim, a fellowship or somebody else's open editor exists. {@link Players#sendIfPresent}
     * drops it rather than sending an empty line.
     */
    private static Text silent() {
        return Text.literal("");
    }

    // --- geometry -------------------------------------------------------------------------------

    /** True if {@code claim}'s square covers {@code (x, z)}; false once config has dropped its tier. */
    private static boolean covers(long center, ClaimState.Claim claim, int x, int z) {
        Config.Tier tier = Config.get().tier(claim.tier());
        return tier != null && inSquare(center, tier.size, x, z);
    }

    private static boolean inSquare(long center, int size, int x, int z) {
        return Math.abs(x - BlockPos.unpackLongX(center)) <= size
                && Math.abs(z - BlockPos.unpackLongZ(center)) <= size;
    }

    /** True if any claim's square covers this position. */
    public static boolean isInsideAnyClaim(ClaimState state, BlockPos pos) {
        LongIterator candidates = state.candidatesAt(pos.getX(), pos.getZ()).iterator();
        while (candidates.hasNext()) {
            long b = candidates.nextLong();
            ClaimState.Claim claim = state.get(b);
            if (claim == null) {
                ReinforcedClaims.LOGGER.warn("Claim chunk index references a missing record at {}",
                        BlockPos.fromLong(b));
                continue;
            }
            if (covers(b, claim, pos.getX(), pos.getZ())) {
                return true;
            }
        }
        return false;
    }

    /**
     * True when moving something from {@code from} to {@code to} enters a claim that didn't
     * already cover {@code from}. Used by the piston and dispenser mixins.
     */
    public static boolean crossesIntoClaim(ClaimState state, BlockPos from, BlockPos to) {
        Config config = Config.get();
        LongIterator candidates = state.candidatesAt(to.getX(), to.getZ()).iterator();
        while (candidates.hasNext()) {
            long b = candidates.nextLong();
            ClaimState.Claim claim = state.get(b);
            if (claim == null) {
                continue;
            }
            // One tier lookup for both ends: the same claim decides whether each is inside it.
            Config.Tier tier = config.tier(claim.tier());
            if (tier == null || !inSquare(b, tier.size, to.getX(), to.getZ())) {
                continue;
            }
            if (!inSquare(b, tier.size, from.getX(), from.getZ())) {
                return true;
            }
        }
        return false;
    }

    /** True when a move between {@code from} and {@code to} crosses a claim edge, either direction. */
    public static boolean crossesClaimBoundary(ClaimState state, BlockPos from, BlockPos to) {
        return crossesIntoClaim(state, from, to) || crossesIntoClaim(state, to, from);
    }

    /** Whether a block was reinforced by hand, as opposed to carrying a claim's default HP. */
    public static boolean isExplicitlyReinforced(ReinforcementState store, BlockPos pos) {
        Reinforcement record = store.get(pos);
        return record != null && record.isExplicit();
    }

    /** Claim block positions whose square covers {@code pos}. */
    private static LongList coveringClaims(ClaimState state, BlockPos pos) {
        LongList covering = new LongArrayList();
        LongIterator candidates = state.candidatesAt(pos.getX(), pos.getZ()).iterator();
        while (candidates.hasNext()) {
            long b = candidates.nextLong();
            ClaimState.Claim claim = state.get(b);
            if (claim != null && covers(b, claim, pos.getX(), pos.getZ())) {
                covering.add(b);
            }
        }
        return covering;
    }

    /** Claim block positions covering any of {@code positions}, for a multi-block straddling an edge. */
    private static LongList coveringClaims(ClaimState state, List<BlockPos> positions) {
        if (positions.size() == 1) {
            return coveringClaims(state, positions.get(0));
        }
        LongLinkedOpenHashSet union = new LongLinkedOpenHashSet();
        for (BlockPos pos : positions) {
            union.addAll(coveringClaims(state, pos));
        }
        return new LongArrayList(union);
    }

    /** Claim block positions whose square would overlap a new {@code tier} claim placed at {@code pos}. */
    private static LongList overlappingClaims(ClaimState state, BlockPos pos, String tier) {
        int size = Math.max(0, Config.get().tierSize(tier));
        long self = pos.asLong();
        LongList overlapping = new LongArrayList();
        LongOpenHashSet seen = new LongOpenHashSet();
        for (int cx = (pos.getX() - size) >> 4; cx <= (pos.getX() + size) >> 4; cx++) {
            for (int cz = (pos.getZ() - size) >> 4; cz <= (pos.getZ() + size) >> 4; cz++) {
                LongIterator candidates = state.candidatesAt(cx << 4, cz << 4).iterator();
                while (candidates.hasNext()) {
                    long b = candidates.nextLong();
                    if (b == self || !seen.add(b)) {
                        continue;
                    }
                    ClaimState.Claim other = state.get(b);
                    if (other == null) {
                        continue;
                    }
                    int reach = Config.get().tierSize(other.tier());
                    if (reach < 0) {
                        continue;
                    }
                    reach += size;
                    if (Math.abs(BlockPos.unpackLongX(b) - pos.getX()) <= reach
                            && Math.abs(BlockPos.unpackLongZ(b) - pos.getZ()) <= reach) {
                        overlapping.add(b);
                    }
                }
            }
        }
        return overlapping;
    }

    /** The claim nearest {@code pos} among {@code positions}. */
    private static ClaimState.Claim nearestClaim(ClaimState state, BlockPos pos, LongList positions) {
        long best = 0;
        long bestDistance = Long.MAX_VALUE;
        for (int i = 0; i < positions.size(); i++) {
            long b = positions.getLong(i);
            long dx = BlockPos.unpackLongX(b) - pos.getX();
            long dz = BlockPos.unpackLongZ(b) - pos.getZ();
            long distance = dx * dx + dz * dz;
            // The packed position breaks ties, so the result doesn't depend on iteration order.
            if (distance < bestDistance || (distance == bestDistance && b < best)) {
                best = b;
                bestDistance = distance;
            }
        }
        return state.get(best);
    }

    /** Blocks that an explosion must not touch: inside a claim, or explicitly reinforced. */
    public static boolean isExplosionProtected(ClaimState claims, ReinforcementState reinforcements, BlockPos pos) {
        Reinforcement r = reinforcements.get(pos);
        if (r != null && r.isExplicit()) {
            return true;
        }
        return isInsideAnyClaim(claims, pos);
    }

    // --- access ---------------------------------------------------------------------------------

    /**
     * True if a grant on these lists reaches {@code id}. A null {@code type} matches a grantee
     * however few categories they hold, for "is this player listed at all".
     */
    private static boolean granted(FellowshipState fellowships, List<FellowshipGrant> fellowshipGrants,
                                   List<PlayerGrant> playerGrants, UUID id, InteractionType type) {
        for (FellowshipGrant g : fellowshipGrants) {
            if ((type == null || g.allowed().contains(type)) && grantApplies(fellowships, g, id)) {
                return true;
            }
        }
        for (PlayerGrant g : playerGrants) {
            if (g.player().equals(id) && (type == null || g.allowed().contains(type))) {
                return true;
            }
        }
        return false;
    }

    /** True if {@code id} holds every {@link InteractionType} on the claim, required to reinforce or overlap inside it. */
    private static boolean canAdminister(FellowshipState fellowships, ClaimState.Claim c, UUID id) {
        if (c == null) {
            return false;
        }
        if (c.owner().equals(id)) {
            return true;
        }
        EnumSet<InteractionType> held = EnumSet.noneOf(InteractionType.class);
        for (FellowshipGrant g : c.fellowshipGrants()) {
            if (!g.allowed().isEmpty() && grantApplies(fellowships, g, id)) {
                held.addAll(g.allowed());
            }
        }
        for (PlayerGrant g : c.playerGrants()) {
            if (g.player().equals(id)) {
                held.addAll(g.allowed());
            }
        }
        return held.size() == InteractionType.values().length;
    }

    /** True if the player may perform this category of interaction here (or it isn't protected). */
    public static boolean canInteract(ServerWorld world, BlockPos pos, PlayerEntity player, InteractionType type) {
        UUID id = player.getUuid();
        if (ProtectionModes.isBypassing(id)) {
            return true;
        }
        MinecraftServer server = world.getServer();
        Reinforcement rec = ProtectionManager.reinforcements(world).get(pos);
        if (rec != null && rec.isExplicit()) {
            return rec.owner().get().equals(id)
                    || granted(ProtectionManager.fellowships(server), rec.fellowshipGrants(),
                            rec.playerGrants(), id, type);
        }
        ClaimState state = getState(world);
        LongSet candidates = state.candidatesAt(pos.getX(), pos.getZ());
        if (candidates.isEmpty()) {
            // The common case by a wide margin: nothing indexed near this block, so nothing to check
            // and no reason to go and resolve the fellowship store.
            return true;
        }
        FellowshipState fellowships = ProtectionManager.fellowships(server);
        LongIterator it = candidates.iterator();
        while (it.hasNext()) {
            long b = it.nextLong();
            ClaimState.Claim claim = state.get(b);
            if (claim != null && covers(b, claim, pos.getX(), pos.getZ())
                    && !claim.owner().equals(id)
                    && !granted(fellowships, claim.fellowshipGrants(), claim.playerGrants(), id, type)) {
                return false;
            }
        }
        return true;
    }

    public static boolean handleEnemyPlacement(ServerWorld world, BlockPos placePos, PlayerEntity player) {
        if (canInteract(world, placePos, player, InteractionType.PLACE_BREAK)) {
            return false;
        }
        if (player instanceof ServerPlayerEntity sp) {
            sp.sendMessage(Text.literal("This area is claimed").formatted(Formatting.RED), true);
        }
        return true;
    }

    /**
     * Per-block default HP for a position from its covering claim(s); {@code -1} if any is infinite,
     * {@code 0} if no claim covers it.
     */
    public static int claimDefaultHealth(ServerWorld world, BlockPos pos) {
        ClaimState state = getState(world);
        Config config = Config.get();
        int best = 0;
        LongIterator candidates = state.candidatesAt(pos.getX(), pos.getZ()).iterator();
        while (candidates.hasNext()) {
            long b = candidates.nextLong();
            ClaimState.Claim claim = state.get(b);
            if (claim == null) {
                continue;
            }
            // One tier lookup for both the square and the HP it carries.
            Config.Tier tier = config.tier(claim.tier());
            if (tier == null || !inSquare(b, tier.size, pos.getX(), pos.getZ())) {
                continue;
            }
            if (Reinforcement.isInfinite(tier.defaultHealth)) {
                return Reinforcement.INFINITE;
            }
            best = Math.max(best, tier.defaultHealth);
        }
        return best;
    }

    // --- multi-block records ----------------------------------------------------------------------

    /** Writes one record to every part of a multi-block, so its blocks agree on owner, grants and HP. */
    private static void putParts(ReinforcementState store, List<BlockPos> parts, Reinforcement record) {
        for (BlockPos part : parts) {
            store.put(part, record);
        }
        store.markDirty();
    }

    /** Drops the records for every part. Called before the break, while the object is still whole. */
    private static void removeParts(ReinforcementState store, List<BlockPos> parts) {
        boolean removed = false;
        for (BlockPos part : parts) {
            removed |= store.remove(part) != null;
        }
        if (removed) {
            store.markDirty();
        }
    }

    /** What one hit on a block's protection did to it. */
    private enum Chip {
        /** No reinforcement and no claim HP here: the block is not protected at all. */
        UNPROTECTED,
        /** Protected and unbreakable; nothing was written. */
        INFINITE,
        /** HP came down but the block survives. */
        DAMAGED,
        /** The last point went; the records are already gone, but the block itself is still standing. */
        BROKEN
    }

    /**
     * Takes a point of HP off whatever protects {@code pos} — an existing record, or a covering
     * claim's default materialized here as a base record so the chip can persist — and reports what
     * that did. Shared by the break and arrow paths, which differ only in how they answer each
     * outcome. Feedback for {@link Chip#DAMAGED} is sent here, being identical either way.
     */
    private static Chip chip(ServerWorld world, BlockPos pos, ReinforcementState store, PlayerEntity actor) {
        Reinforcement current = store.get(pos);
        if (current == null) {
            int hp = claimDefaultHealth(world, pos);
            if (hp == 0) {
                return Chip.UNPROTECTED;
            }
            if (Reinforcement.isInfinite(hp)) {
                return Chip.INFINITE;
            }
            current = new Reinforcement(Optional.empty(), List.of(), List.of(), hp, hp);
        } else if (current.isInfinite()) {
            return Chip.INFINITE;
        }
        // Resolved while the object is still whole, in case this hit finishes it off.
        List<BlockPos> parts = MultiBlock.parts(world, pos);
        Reinforcement damaged = current.damaged(1);
        if (damaged.isDepleted()) {
            removeParts(store, parts);
            return Chip.BROKEN;
        }
        putParts(store, parts, damaged);
        actor.sendMessage(Text.literal(damaged.healthString()).formatted(Formatting.RED), true);
        return Chip.DAMAGED;
    }

    /** Break handler. Chips HP (explicit record, or a claim's default) and cancels until zero. */
    public static boolean onBreakAttempt(ServerWorld world, BlockPos pos, ServerPlayerEntity player) {
        ReinforcementState store = ProtectionManager.reinforcements(world);
        if (canInteract(world, pos, player, InteractionType.PLACE_BREAK)) {
            // Resolved before anything breaks: once the block is gone, so is the object's shape.
            removeParts(store, MultiBlock.parts(world, pos));
            return true;
        }
        return switch (chip(world, pos, store, player)) {
            case UNPROTECTED -> {
                removeParts(store, MultiBlock.parts(world, pos));
                yield true;
            }
            case BROKEN -> true;
            case INFINITE -> {
                player.sendMessage(Text.literal("This area is claimed").formatted(Formatting.RED), true);
                yield false;
            }
            case DAMAGED -> {
                player.getMainHandStack().postMine(world, world.getBlockState(pos), pos, player);
                yield false;
            }
        };
    }

    /**
     * A player's arrow struck the block at {@code pos}. Chips its HP like a break attempt and breaks
     * the block once depleted. Only a player {@code shooter} sieges a block; stray mob or dispenser
     * fire, or a shooter already allowed to build here, is left alone. Returns true when the block is
     * protected, so the caller consumes the arrow.
     */
    public static boolean onProjectileHit(ServerWorld world, BlockPos pos, PlayerEntity shooter) {
        if (shooter == null || canInteract(world, pos, shooter, InteractionType.PLACE_BREAK)) {
            return false;
        }
        ReinforcementState store = ProtectionManager.reinforcements(world);
        return switch (chip(world, pos, store, shooter)) {
            case UNPROTECTED -> false;
            // Protected and unbreakable: the arrow is stopped but does no damage.
            case INFINITE, DAMAGED -> true;
            case BROKEN -> {
                world.breakBlock(pos, true);
                // No PlayerBlockBreakEvents.AFTER fires for this break, so tear the claim down directly.
                onBlockBroken(world, pos);
                yield true;
            }
        };
    }

    // --- reinforcement (anywhere) -----------------------------------------------------------------

    /** Whether an item id is configured as a reinforcement material; {@code null} means it isn't one. */
    private static Integer materialHealth(ItemStack stack) {
        if (stack.isEmpty()) {
            return null;
        }
        Integer configured = Config.get().reinforcementForItem(stack.getItem());
        return configured == null || configured == 0 ? null : configured;
    }

    private static Text needsFullClaimAccess() {
        return Text.literal("Insufficient permissions")
                .formatted(Formatting.RED);
    }

    /** True if a claim covering {@code pos} denies {@code id} the right to reinforce a block there. */
    private static boolean claimForbidsReinforcing(ServerWorld world, BlockPos pos, UUID id) {
        if (ProtectionModes.isBypassing(id)) {
            return false;
        }
        ClaimState state = getState(world);
        LongList covering = coveringClaims(state, pos);
        if (covering.isEmpty()) {
            return false;
        }
        FellowshipState fellowships = ProtectionManager.fellowships(world.getServer());
        for (int i = 0; i < covering.size(); i++) {
            if (!canAdminister(fellowships, state.get(covering.getLong(i)), id)) {
                return true;
            }
        }
        return false;
    }

    /**
     * The reinforcement record for {@code player} reinforcing the object made of {@code parts}, or
     * null if a covering claim forbids it (the refusal is reported). Outside a claim the player owns
     * the record; inside one the claim's owner does and the player gets full access instead.
     * {@code pos} is the part they touched, which picks the claim when several overlap.
     */
    private static Reinforcement reinforcementFor(ServerWorld world, List<BlockPos> parts, BlockPos pos,
                                                  ServerPlayerEntity player, int hp) {
        UUID id = player.getUuid();
        ClaimState state = getState(world);
        LongList covering = ProtectionModes.isBypassing(id) ? LongList.of() : coveringClaims(state, parts);
        if (covering.isEmpty()) {
            return new Reinforcement(Optional.of(id), List.of(), List.of(), hp, hp);
        }
        FellowshipState fellowships = ProtectionManager.fellowships(world.getServer());
        for (int i = 0; i < covering.size(); i++) {
            if (!canAdminister(fellowships, state.get(covering.getLong(i)), id)) {
                player.sendMessage(needsFullClaimAccess(), true);
                return null;
            }
        }
        UUID owner = nearestClaim(state, pos, covering).owner();
        List<PlayerGrant> grants = owner.equals(id) ? List.of() : AccessGrant.addPlayerWithFullAccess(List.of(), id);
        return new Reinforcement(Optional.of(owner), List.of(), grants, hp, hp);
    }

    /** Feedback message for a new reinforcement */
    private static Text reinforceFeedback(Reinforcement record) {
        return Text.literal(record.healthString()).formatted(Formatting.GREEN);
    }

    /**
     * True if the block about to be placed would be reinforced (reinforce mode on, material in the
     * other hand) but a covering claim forbids it. Checked before placement, so the block and
     * material stay in the player's hands.
     */
    public static boolean handleBlockedReinforcedPlacement(ServerWorld world, BlockPos pos, PlayerEntity player, Hand placingHand) {
        UUID id = player.getUuid();
        if (!ProtectionModes.isReinforcing(id)) {
            return false;
        }
        Hand other = placingHand == Hand.MAIN_HAND ? Hand.OFF_HAND : Hand.MAIN_HAND;
        if (materialHealth(player.getStackInHand(other)) == null) {
            return false;
        }
        if (!claimForbidsReinforcing(world, pos, id)) {
            return false;
        }
        if (player instanceof ServerPlayerEntity sp) {
            sp.sendMessage(needsFullClaimAccess(), true);
        }
        return true;
    }

    /**
     * Reinforces a block as it's placed, from material in the other hand, while reinforce mode is
     * on. {@link #handleBlockedReinforcedPlacement} has already cancelled a placement a claim forbids.
     */
    public static void autoReinforce(ServerWorld world, BlockPos pos, ServerPlayerEntity player, Hand placingHand) {
        if (!ProtectionModes.isReinforcing(player.getUuid())) {
            return;
        }
        Hand other = placingHand == Hand.MAIN_HAND ? Hand.OFF_HAND : Hand.MAIN_HAND;
        ItemStack material = player.getStackInHand(other);
        Integer hp = materialHealth(material);
        if (hp == null) {
            return;
        }
        List<BlockPos> parts = MultiBlock.parts(world, pos);
        Reinforcement record = reinforcementFor(world, parts, pos, player, hp);
        if (record == null) {
            return;
        }
        if (!player.getAbilities().creativeMode) {
            material.decrement(1);
        }
        putParts(ProtectionManager.reinforcements(world), parts, record);
        player.sendMessage(reinforceFeedback(record), true);
    }

    /**
     * Right-click reinforce: material in the main hand, off hand empty, block not already explicitly
     * reinforced. Null means this wasn't a reinforce click, so normal use handling takes over.
     */
    public static ActionResult tryReinforceExisting(ServerWorld world, BlockPos pos, ServerPlayerEntity player) {
        if (!player.getOffHandStack().isEmpty()) {
            return null;
        }
        ItemStack material = player.getMainHandStack();
        Integer hp = materialHealth(material);
        if (hp == null) {
            return null;
        }
        ReinforcementState store = ProtectionManager.reinforcements(world);
        Reinforcement existing = store.get(pos);
        if (existing != null && existing.isExplicit()) {
            // The material may also be a block item, so undo the client's predicted placement.
            player.playerScreenHandler.syncState();
            return ActionResult.FAIL;
        }
        if (!canInteract(world, pos, player, InteractionType.PLACE_BREAK)) {
            return null;
        }
        List<BlockPos> parts = MultiBlock.parts(world, pos);
        Reinforcement record = reinforcementFor(world, parts, pos, player, hp);
        if (record == null) {
            // FAIL, not null: spends the click, so a material that is also a block item isn't placed.
            player.playerScreenHandler.syncState();
            return ActionResult.FAIL;
        }
        if (!player.getAbilities().creativeMode) {
            material.decrement(1);
        }
        putParts(store, parts, record);
        // No block changed, so nothing else tells the overlay this position is worth redrawing.
        ProtectionView.invalidate(world, pos);
        player.sendMessage(reinforceFeedback(record), true);
        return ActionResult.SUCCESS;
    }

    // --- lifecycle ------------------------------------------------------------------------------

    public static void onBlockPlaced(ServerWorld world, BlockPos pos, BlockState placed, ServerPlayerEntity player, Hand hand) {
        Block claimBlock = Config.get().claimBlock();
        if (placed.isOf(claimBlock)) {
            createClaim(world, pos, player);
        } else if (placed.isOf(Blocks.JUKEBOX)) {
            linkSnitch(world, pos.down(), player);
        } else if (world.getBlockState(pos.up()).isOf(claimBlock)) {
            createClaim(world, pos.up(), player);
        }
        autoReinforce(world, pos, player, hand);
    }

    /**
     * Creates a claim at {@code pos}. Overlapping an existing claim makes it the nearest one's
     * owner's, with the placer given full access; without admin access to every claim it overlaps,
     * the block stays placed but no claim is created.
     */
    private static void createClaim(ServerWorld world, BlockPos pos, ServerPlayerEntity player) {
        String tier = Config.get().tierForBlock(world.getBlockState(pos.down()).getBlock());
        if (tier == null) {
            return;
        }
        ClaimState state = getState(world);
        UUID id = player.getUuid();
        UUID owner = id;
        List<PlayerGrant> playerGrants = List.of();
        LongList overlapping = ProtectionModes.isBypassing(id) ? LongList.of() : overlappingClaims(state, pos, tier);
        if (!overlapping.isEmpty()) {
            FellowshipState fellowships = ProtectionManager.fellowships(world.getServer());
            for (int i = 0; i < overlapping.size(); i++) {
                if (!canAdminister(fellowships, state.get(overlapping.getLong(i)), id)) {
                    player.sendMessage(Text.literal("Insufficient permissions")
                            .formatted(Formatting.RED), true);
                    return;
                }
            }
            owner = nearestClaim(state, pos, overlapping).owner();
            if (!owner.equals(id)) {
                playerGrants = AccessGrant.addPlayerWithFullAccess(List.of(), id);
            }
        }
        boolean snitch = world.getBlockState(pos.up()).isOf(Blocks.JUKEBOX);
        state.put(pos.toImmutable(), new ClaimState.Claim(tier, List.of(), playerGrants, snitch, owner, ""));
        state.markDirty();
        player.sendMessage(Text.literal("Area claimed" + (snitch ? "; snitch linked" : ""))
                .formatted(Formatting.GREEN), true);
    }

    private static void linkSnitch(ServerWorld world, BlockPos claimPos, ServerPlayerEntity player) {
        ClaimState state = getState(world);
        ClaimState.Claim claim = state.get(claimPos);
        if (claim == null) {
            return;
        }
        if (!canInteract(world, claimPos, player, InteractionType.PLACE_BREAK)) {
            player.sendMessage(Text.literal("Insufficient permissions").formatted(Formatting.RED), true);
            return;
        }
        state.put(claimPos, claim.withSnitch(true));
        state.markDirty();
        player.sendMessage(Text.literal("Snitch linked").formatted(Formatting.GREEN), true);
    }

    /** Renames (blank clears) the claim at {@code claimPos}. Only the owner, or bypass, may. */
    public static Text setClaimName(ServerPlayerEntity player, ServerWorld world, BlockPos claimPos, String name) {
        ClaimState state = getState(world);
        ClaimState.Claim claim = state.get(claimPos);
        if (claim == null) {
            return silent();
        }
        if (!ownerOrBypass(claim.owner(), player.getUuid())) {
            return notYours();
        }
        state.put(claimPos, claim.withName(name));
        state.markDirty();
        return silent();
    }

    /** Whether {@code id} may rename the claim at {@code claimPos}: owner, or bypass. */
    public static boolean canRenameClaim(ServerWorld world, BlockPos claimPos, UUID id) {
        ClaimState.Claim claim = getState(world).get(claimPos);
        return claim != null && ownerOrBypass(claim.owner(), id);
    }

    public static void onBlockBroken(ServerWorld world, BlockPos pos) {
        ClaimState state = getState(world);
        if (removeClaim(world, state, pos.toImmutable())) {
            return;
        }
        if (removeClaim(world, state, pos.up())) {
            return;
        }
        BlockPos below = pos.down();
        ClaimState.Claim claim = state.get(below);
        if (claim != null && claim.snitch()) {
            state.put(below, claim.withSnitch(false));
            INSIDE.remove(new SnitchKey(world.getRegistryKey(), below.toImmutable()));
            state.markDirty();
        }
    }

    private static boolean removeClaim(ServerWorld world, ClaimState state, BlockPos claimBlockPos) {
        if (state.remove(claimBlockPos) == null) {
            return false;
        }
        state.clearLogs(claimBlockPos.asLong());
        INSIDE.remove(new SnitchKey(world.getRegistryKey(), claimBlockPos.toImmutable()));
        state.markDirty();
        return true;
    }

    // --- orphan validation ----------------------------------------------------------------------

    private static final int REPORT_LIST_CAP = 10;

    private record Orphan(BlockPos pos, String tier, UUID owner, String reason) {
    }

    /** Why a claim record no longer matches the world, or null when it still does. */
    private static String orphanReason(WorldChunk chunk, BlockPos pos, ClaimState.Claim claim) {
        if (!chunk.getBlockState(pos).isOf(Config.get().claimBlock())) {
            return "Claim block invalid";
        }
        if (Config.get().tierForBlock(chunk.getBlockState(pos.down()).getBlock()) == null) {
            return "Resource block invalid";
        }
        if (Config.get().tier(claim.tier()) == null) {
            return "Tier " + claim.tier() + " invalid";
        }
        return null;
    }

    /** Chunk load/unload hook: drops claim records whose blocks are gone, and repairs stale grants. */
    public static void onChunkValidated(ServerWorld world, WorldChunk chunk) {
        pruneChunk(world, chunk);
        List<Orphan> removed = validateChunk(world, chunk);
        if (removed.isEmpty()) {
            return;
        }
        if (sweep != null) {
            sweep.removed += removed.size();
            logRemovals(world, removed);
            return;
        }
        reportRemovals(world, removed, "chunk load/unload");
    }

    private static List<Orphan> validateChunk(ServerWorld world, WorldChunk chunk) {
        ClaimState state = getState(world);
        if (state.isEmpty()) {
            return List.of();
        }
        ChunkPos cp = chunk.getPos();
        List<Orphan> stale = new ArrayList<>();
        LongIterator candidates = state.candidatesAt(cp.getStartX(), cp.getStartZ()).iterator();
        while (candidates.hasNext()) {
            long packed = candidates.nextLong();
            if ((BlockPos.unpackLongX(packed) >> 4) != cp.x || (BlockPos.unpackLongZ(packed) >> 4) != cp.z) {
                continue;
            }
            ClaimState.Claim claim = state.get(packed);
            BlockPos pos = BlockPos.fromLong(packed);
            if (claim == null) {
                ReinforcedClaims.LOGGER.warn("Claim chunk index references missing claim at {}", pos);
                continue;
            }
            String reason = orphanReason(chunk, pos, claim);
            if (reason != null) {
                stale.add(new Orphan(pos, claim.tier(), claim.owner(), reason));
            }
        }
        for (Orphan orphan : stale) {
            removeClaim(world, state, orphan.pos());
        }
        return stale;
    }

    /** Validates every claim in this dimension whose chunk is already loaded. */
    public static int validateLoaded(ServerWorld world) {
        ClaimState state = getState(world);
        if (state.isEmpty()) {
            return 0;
        }
        List<Orphan> stale = new ArrayList<>();
        for (ObjectIterator<Long2ObjectMap.Entry<ClaimState.Claim>> it = state.fastIterator(); it.hasNext(); ) {
            Long2ObjectMap.Entry<ClaimState.Claim> e = it.next();
            long packed = e.getLongKey();
            WorldChunk chunk = world.getChunkManager()
                    .getWorldChunk(BlockPos.unpackLongX(packed) >> 4, BlockPos.unpackLongZ(packed) >> 4);
            if (chunk == null) {
                continue;
            }
            BlockPos pos = BlockPos.fromLong(packed);
            String reason = orphanReason(chunk, pos, e.getValue());
            if (reason != null) {
                stale.add(new Orphan(pos, e.getValue().tier(), e.getValue().owner(), reason));
            }
        }
        for (Orphan orphan : stale) {
            removeClaim(world, state, orphan.pos());
        }
        if (!stale.isEmpty()) {
            reportRemovals(world, stale, "manual validate");
        }
        return stale.size();
    }

    private static void logRemovals(ServerWorld world, List<Orphan> removed) {
        String dimension = world.getRegistryKey().getValue().toString();
        for (Orphan orphan : removed) {
            ReinforcedClaims.LOGGER.info("Removed claim at {} in {} owned by {}: {}",
                    orphan.pos().toShortString(), dimension, orphan.owner(), orphan.reason());
        }
    }

    /** Logs every removal, and tells online ops (permission level 2+) with a capped summary. */
    private static void reportRemovals(ServerWorld world, List<Orphan> removed, String context) {
        logRemovals(world, removed);
        MinecraftServer server = world.getServer();
        String dimension = world.getRegistryKey().getValue().toString();
        List<Text> lines = new ArrayList<>();
        lines.add(Text.literal("Removed " + removed.size() + " invalid reinforcement(s)"
                + " in " + dimension + " (" + context + ")")
                .formatted(Formatting.YELLOW));
        int shown = Math.min(removed.size(), REPORT_LIST_CAP);
        for (int i = 0; i < shown; i++) {
            Orphan orphan = removed.get(i);
            String owner = Players.name(server, orphan.owner());
            lines.add(Text.literal("  " + orphan.tier() + " @ " + orphan.pos().toShortString()
                    + " – " + (owner != null ? owner : orphan.owner().toString().substring(0, 8))
                    + " – " + orphan.reason())
                    .formatted(Formatting.GRAY));
        }
        if (removed.size() > shown) {
            lines.add(Text.literal("  ...and " + (removed.size() - shown) + " more")
                    .formatted(Formatting.DARK_GRAY));
        }
        for (ServerPlayerEntity player : server.getPlayerManager().getPlayerList()) {
            if (!player.hasPermissionLevel(2)) {
                continue;
            }
            for (Text line : lines) {
                player.sendMessage(line, false);
            }
        }
    }

    // --- full sweep (/clm validate all) ---------------------------------------------------

    private record SweepChunk(ServerWorld world, int x, int z) {
    }

    private static final class Sweep {
        final ServerCommandSource source;
        final Deque<SweepChunk> pending;
        int removed;
        int visited;

        Sweep(ServerCommandSource source, Deque<SweepChunk> pending) {
            this.source = source;
            this.pending = pending;
        }
    }

    /** Starts a full sweep of every claim's chunk in every dimension. False if one is already running. */
    public static boolean startSweep(ServerCommandSource source) {
        if (sweep != null) {
            return false;
        }
        Deque<SweepChunk> pending = new ArrayDeque<>();
        for (ServerWorld world : source.getServer().getWorlds()) {
            ClaimState state = getState(world);
            if (state.isEmpty()) {
                continue;
            }
            LongLinkedOpenHashSet seen = new LongLinkedOpenHashSet();
            for (ObjectIterator<Long2ObjectMap.Entry<ClaimState.Claim>> it = state.fastIterator(); it.hasNext(); ) {
                long packed = it.next().getLongKey();
                int cx = BlockPos.unpackLongX(packed) >> 4;
                int cz = BlockPos.unpackLongZ(packed) >> 4;
                if (seen.add(ChunkPos.toLong(cx, cz))) {
                    pending.add(new SweepChunk(world, cx, cz));
                }
            }
        }
        int total = pending.size();
        sweep = new Sweep(source, pending);
        source.sendFeedback(() -> Text.literal("Validating " + total + " chunk(s)")
                .formatted(Formatting.GRAY), false);
        return true;
    }

    private static void pumpSweep() {
        if (sweep == null) {
            return;
        }
        for (int i = 0; i < SWEEP_CHUNKS_PER_TICK && !sweep.pending.isEmpty(); i++) {
            SweepChunk next = sweep.pending.poll();
            WorldChunk chunk = next.world().getChunk(next.x(), next.z());
            List<Orphan> removed = validateChunk(next.world(), chunk);
            if (!removed.isEmpty()) {
                sweep.removed += removed.size();
                logRemovals(next.world(), removed);
            }
            sweep.visited++;
        }
        if (!sweep.pending.isEmpty()) {
            return;
        }
        Sweep done = sweep;
        sweep = null;
        Text summary = Text.literal("Claim validation complete: " + done.visited + " chunk(s) validated, "
                + done.removed + " invalid claim(s) removed").formatted(Formatting.YELLOW);
        done.source.sendFeedback(() -> summary, true);
        ReinforcedClaims.LOGGER.info("Claim validation complete: {} chunk(s) validated, {} invalid claims removed.",
                done.visited, done.removed);
    }

    // --- transient snitch state ------------------------------------------------------------------

    /** Logs an EXIT for the disconnecting player on every snitch that had them inside. */
    public static void onPlayerDisconnect(ServerPlayerEntity player) {
        MinecraftServer server = player.getServer();
        if (server == null) {
            return;
        }
        UUID id = player.getUuid();
        String name = player.getGameProfile().getName();
        Iterator<Map.Entry<SnitchKey, Set<UUID>>> it = INSIDE.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<SnitchKey, Set<UUID>> entry = it.next();
            if (!entry.getValue().remove(id)) {
                continue;
            }
            SnitchKey key = entry.getKey();
            ServerWorld world = server.getWorld(key.world());
            if (world != null) {
                ClaimState state = getState(world);
                ClaimState.Claim claim = state.get(key.pos());
                if (claim != null && claim.snitch()) {
                    state.appendLog(key.pos(), LogEntry.now(LogEntry.Type.EXIT, name));
                    notifyClaim(server, claim, name + " left " + claim.territoryPhrase());
                    state.markDirty();
                }
            }
            if (entry.getValue().isEmpty()) {
                it.remove();
            }
        }
    }

    /** Resets all transient snitch/sweep state, e.g. on server stop. */
    public static void clearTransient() {
        INSIDE.clear();
        sweep = null;
        tickCounter = 0;
    }

    // --- access editing (looking at a reinforced block or claim block) --------------------------

    /**
     * An explicit reinforcement or a claim, resolved from a position or from where a player is
     * looking. An actual claim record at the position wins over a reinforcement it may also carry
     * (see {@link #resolveTarget}); {@link #canInteract} still checks the reinforcement first, so
     * {@link #save} mirrors claim-grant edits onto a co-located reinforcement to keep the two from
     * diverging.
     */
    public record AccessTarget(boolean reinforcement, ServerWorld world, BlockPos pos, UUID owner,
                                List<FellowshipGrant> fellowshipGrants, List<PlayerGrant> playerGrants) {

        /** Writes new grant lists to the live record, and to the rest of the object it belongs to. */
        public void save(List<FellowshipGrant> newFellowshipGrants, List<PlayerGrant> newPlayerGrants) {
            if (reinforcement) {
                saveReinforcement(newFellowshipGrants, newPlayerGrants);
            } else {
                ClaimState state = getState(world);
                ClaimState.Claim claim = state.get(pos);
                if (claim == null) {
                    return;
                }
                state.put(pos, claim.withFellowshipGrants(newFellowshipGrants).withPlayerGrants(newPlayerGrants));
                state.markDirty();
                // The claim block itself may also carry an explicit reinforcement (e.g. placed while
                // reinforce mode was on); keep it in step so canInteract's reinforcement-wins rule
                // doesn't silently outlive what this screen just showed as the block's permissions.
                saveReinforcement(newFellowshipGrants, newPlayerGrants);
            }
        }

        private void saveReinforcement(List<FellowshipGrant> newFellowshipGrants, List<PlayerGrant> newPlayerGrants) {
            ReinforcementState store = ProtectionManager.reinforcements(world);
            Reinforcement rec = store.get(pos);
            if (rec == null || !rec.isExplicit()) {
                return;
            }
            Reinforcement edited = rec.withFellowshipGrants(newFellowshipGrants).withPlayerGrants(newPlayerGrants);
            for (BlockPos part : MultiBlock.parts(world, pos)) {
                // Only parts that already have a record; never protect one that doesn't.
                if (store.get(part) != null) {
                    store.put(part, edited);
                }
            }
            store.markDirty();
        }
    }

    /** The access target at a known position, or null if it's neither an explicit reinforcement nor a claim. */
    public static AccessTarget resolveTargetAt(ServerWorld world, BlockPos pos, boolean reinforcement) {
        if (reinforcement) {
            Reinforcement rec = ProtectionManager.reinforcements(world).get(pos);
            if (rec == null || !rec.isExplicit()) {
                return null;
            }
            return new AccessTarget(true, world, pos, rec.owner().orElseThrow(),
                    rec.fellowshipGrants(), rec.playerGrants());
        }
        ClaimState.Claim claim = getState(world).get(pos);
        if (claim == null) {
            return null;
        }
        return new AccessTarget(false, world, pos, claim.owner(),
                claim.fellowshipGrants(), claim.playerGrants());
    }

    /** Drops grants naming a fellowship {@code owner} is no longer in. Null if nothing changed. */
    private static List<FellowshipGrant> prunedGrants(FellowshipState fellowships,
                                                      List<FellowshipGrant> grants, UUID owner) {
        List<FellowshipGrant> living = new ArrayList<>(grants.size());
        for (FellowshipGrant g : grants) {
            Fellowship f = fellowships.get(g.fellowship());
            if (f != null && f.isMember(owner)) {
                living.add(g);
            }
        }
        return living.size() == grants.size() ? null : living;
    }

    /** Repairs stale fellowship grants on the claims and reinforcements in one chunk, as it loads or unloads. */
    public static void pruneChunk(ServerWorld world, WorldChunk chunk) {
        ClaimState claims = getState(world);
        ReinforcementState store = ProtectionManager.reinforcements(world);
        if (claims.isEmpty() && store.isEmpty()) {
            return;
        }
        ChunkPos cp = chunk.getPos();
        LongSet nearbyClaims = claims.candidatesAt(cp.getStartX(), cp.getStartZ());
        LongSet reinforced = store.inChunk(cp.x, cp.z);
        if (nearbyClaims.isEmpty() && reinforced.isEmpty()) {
            // Nothing of ours in this chunk. Every chunk load and unload lands here, and on most
            // maps most chunks hold neither, so this is the path worth keeping short.
            return;
        }
        FellowshipState fellowships = ProtectionManager.fellowships(world.getServer());
        // Snapshotted: pruning writes back through put(), which reindexes and so mutates these sets.
        for (long pos : nearbyClaims.toLongArray()) {
            if ((BlockPos.unpackLongX(pos) >> 4) == cp.x && (BlockPos.unpackLongZ(pos) >> 4) == cp.z) {
                pruneClaim(claims, fellowships, pos);
            }
        }
        for (long pos : reinforced.toLongArray()) {
            pruneReinforcement(store, fellowships, pos);
        }
    }

    /** {@link #pruneStaleGrants(MinecraftServer, Collection)} for a single fellowship. */
    public static void pruneStaleGrants(MinecraftServer server, String fellowshipId) {
        pruneStaleGrants(server, List.of(fellowshipId));
    }

    /**
     * Repairs stale fellowship grants on currently loaded claims and reinforcements, after a leave,
     * kick, or disband. Unloaded ones fall to {@link #pruneChunk}.
     *
     * <p>Reached through each store's fellowship index, so this costs what the changed fellowships
     * actually touched rather than a walk of every claim and every reinforcement in every dimension.
     * The records it does reach are still repaired in full — every grant naming a fellowship their
     * owner has left goes, not just the ones named here.
     */
    public static void pruneStaleGrants(MinecraftServer server, Collection<String> fellowshipIds) {
        if (fellowshipIds.isEmpty()) {
            return;
        }
        FellowshipState fellowships = ProtectionManager.fellowships(server);
        for (ServerWorld world : server.getWorlds()) {
            ClaimState claims = getState(world);
            ReinforcementState store = ProtectionManager.reinforcements(world);
            for (String id : fellowshipIds) {
                // Snapshotted: pruning writes back through put(), which reindexes and so mutates
                // the very set being iterated.
                for (long pos : claims.grantingTo(id).toLongArray()) {
                    if (loaded(world, pos)) {
                        pruneClaim(claims, fellowships, pos);
                    }
                }
                for (long pos : store.grantingTo(id).toLongArray()) {
                    if (loaded(world, pos)) {
                        pruneReinforcement(store, fellowships, pos);
                    }
                }
            }
        }
    }

    private static boolean loaded(ServerWorld world, long pos) {
        return world.getChunkManager()
                .getWorldChunk(BlockPos.unpackLongX(pos) >> 4, BlockPos.unpackLongZ(pos) >> 4) != null;
    }

    private static void pruneClaim(ClaimState claims, FellowshipState fellowships, long pos) {
        ClaimState.Claim claim = claims.get(pos);
        if (claim == null || claim.fellowshipGrants().isEmpty()) {
            return;
        }
        List<FellowshipGrant> living = prunedGrants(fellowships, claim.fellowshipGrants(), claim.owner());
        if (living != null) {
            claims.put(pos, claim.withFellowshipGrants(living));
            claims.markDirty();
        }
    }

    private static void pruneReinforcement(ReinforcementState store, FellowshipState fellowships, long pos) {
        Reinforcement rec = store.get(pos);
        if (rec == null || rec.owner().isEmpty() || rec.fellowshipGrants().isEmpty()) {
            return;
        }
        List<FellowshipGrant> living = prunedGrants(fellowships, rec.fellowshipGrants(), rec.owner().get());
        if (living != null) {
            store.put(pos, rec.withFellowshipGrants(living));
            store.markDirty();
        }
    }

    /**
     * The access target the player is looking at, or null if it's neither. An actual claim record
     * at the position wins over a reinforcement it may also carry, so {@code /clm manage}/{@code
     * assign} edit the claim (and {@link AccessTarget#save} mirrors onto the reinforcement) rather
     * than silently editing a reinforcement that just happens to have grabbed the claim block itself.
     */
    public static AccessTarget resolveTarget(ServerPlayerEntity player) {
        BlockPos pos = Raycast.lookedAtBlock(player);
        if (pos == null) {
            return null;
        }
        ServerWorld world = (ServerWorld) player.getWorld();
        ClaimState.Claim claim = getState(world).get(pos);
        if (claim != null) {
            return new AccessTarget(false, world, pos, claim.owner(),
                    claim.fellowshipGrants(), claim.playerGrants());
        }
        return resolveTargetAt(world, pos, true);
    }

    private static Text notYours() {
        return Text.literal("Insufficient permissions").formatted(Formatting.RED);
    }

    /** Whether {@code id} may edit this target's grants: owner, bypassing op, or a grantee with {@code MODIFY_PERMISSIONS}. */
    public static boolean canModifyPermissions(MinecraftServer server, AccessTarget target, UUID id) {
        return ownerOrBypass(target.owner(), id)
                || granted(ProtectionManager.fellowships(server), target.fellowshipGrants(),
                        target.playerGrants(), id, InteractionType.MODIFY_PERMISSIONS);
    }

    /**
     * True if this edit would leave {@code id} unable to modify permissions here. Owners and
     * bypassing ops always have their own way in, so it never applies to them.
     */
    public static boolean revokesOwnModifyAccess(MinecraftServer server, AccessTarget target, UUID id,
                                                  List<FellowshipGrant> fellowshipGrants, List<PlayerGrant> playerGrants) {
        if (ownerOrBypass(target.owner(), id)) {
            return false;
        }
        AccessTarget edited = new AccessTarget(target.reinforcement(), target.world(), target.pos(), target.owner(),
                fellowshipGrants, playerGrants);
        return !canModifyPermissions(server, edited, id);
    }

    /** The lock identifying a target, so only one player edits its permissions at a time. */
    public static AccessLocks.Key lockKey(AccessTarget target) {
        return new AccessLocks.Key(target.world().getRegistryKey(), target.pos(), target.reinforcement());
    }

    /** Refusal for a lock that couldn't be taken, when the holder isn't known any more. */
    public static Text editBusy() {
        return silent();
    }

    /** Refusal for whoever is holding the edit lock, or null when the caller may proceed. */
    public static Text editLockedBy(MinecraftServer server, AccessTarget target, UUID id) {
        UUID holder = AccessLocks.holder(lockKey(target));
        if (holder == null || holder.equals(id)) {
            return null;
        }
        return silent();
    }

    /** Why {@code player} may not edit this target's grants right now, or null when they may. */
    public static Text editRefusal(ServerPlayerEntity player, AccessTarget target) {
        MinecraftServer server = player.getServer();
        if (!canModifyPermissions(server, target, player.getUuid())) {
            return notYours();
        }
        return editLockedBy(server, target, player.getUuid());
    }

    private static Text lookAtSomething() {
        return silent();
    }

    /**
     * Opens the fellowship picker for {@code /clm assign}, or returns why it can't open. One row per
     * rank scope not already granted; narrowing an existing grant is {@code /clm manage}'s job.
     */
    public static Text openFellowshipAssign(ServerPlayerEntity player) {
        AccessTarget target = resolveTarget(player);
        if (target == null) {
            return lookAtSomething();
        }
        Text refusal = editRefusal(player, target);
        if (refusal != null) {
            return refusal;
        }
        // Bypass widens the menu to every fellowship on the server, same as the /fs commands.
        FellowshipState fellowships = ProtectionManager.fellowships(player.getServer());
        boolean bypassing = ProtectionModes.isBypassing(player.getUuid());
        List<Fellowship> candidates = bypassing
                ? new ArrayList<>(fellowships.all())
                : new ArrayList<>(fellowships.forMember(player.getUuid()));
        candidates.sort(Comparator.comparing(Fellowship::name, String.CASE_INSENSITIVE_ORDER)
                .thenComparing(Fellowship::id));
        // One row per rank scope not already granted. Empty when the player has nothing left to
        // assign — the picker still opens, just with nothing in it.
        List<FellowshipPickerScreen.Choice> choices = new ArrayList<>();
        for (Fellowship f : candidates) {
            for (Role scope : Role.grantScopes(f.faction())) {
                if (!hasScope(target.fellowshipGrants(), f.id(), scope)) {
                    choices.add(new FellowshipPickerScreen.Choice(f.id(), scope));
                }
            }
        }
        // Held while the picker is open, since the grant list could change out from under it.
        AccessLocks.Key lock = lockKey(target);
        if (!AccessLocks.acquire(lock, player.getUuid())) {
            Text held = editLockedBy(player.getServer(), target, player.getUuid());
            return held != null ? held : editBusy();
        }
        // Re-resolved by position, not a fresh raycast: the player is looking at a menu now, not the block.
        boolean reinforcement = target.reinforcement();
        ServerWorld world = target.world();
        BlockPos pos = target.pos();
        FellowshipPickerScreen.openScoped(player,
                Text.literal("Fellowships").formatted(Formatting.DARK_GRAY), choices,
                (picked, scope) -> Players.sendIfPresent(player,
                        applyAssign(player, world, pos, reinforcement, picked, scope), false),
                lock);
        return null;
    }

    private static boolean hasScope(List<FellowshipGrant> grants, String fellowship, Role minRole) {
        for (FellowshipGrant g : grants) {
            if (g.sameScope(fellowship, minRole)) {
                return true;
            }
        }
        return false;
    }

    /** Re-resolves the target, since it may have changed while the chooser was open, then assigns. */
    private static Text applyAssign(ServerPlayerEntity player, ServerWorld world, BlockPos pos,
                                    boolean reinforcement, Fellowship f, Role scope) {
        AccessTarget target = resolveTargetAt(world, pos, reinforcement);
        if (target == null) {
            return silent();
        }
        Text refusal = editRefusal(player, target);
        if (refusal != null) {
            return refusal;
        }
        // The owner, not the caller, must be a member; bypass doesn't override it, since a grant
        // made against this rule is pruned away on the next chunk cycle anyway.
        if (!f.isMember(target.owner())) {
            return Text.literal("Claim owner not in " + f.name())
                    .formatted(Formatting.RED);
        }
        // No duplicate check needed: the picker already excluded existing scopes.
        String label = AccessGrant.scopeLabel(f.name(), scope, f.faction());
        target.save(AccessGrant.addFellowship(target.fellowshipGrants(), f.id(), scope),
                target.playerGrants());
        return Text.literal("Assigned " + label)
                .formatted(Formatting.GREEN);
    }

    public static Text assignPlayer(ServerPlayerEntity player, UUID id, String name) {
        AccessTarget target = resolveTarget(player);
        if (target == null) {
            return lookAtSomething();
        }
        Text refusal = editRefusal(player, target);
        if (refusal != null) {
            return refusal;
        }
        if (id.equals(target.owner())) {
            return Text.literal("Claim owned by " + name).formatted(Formatting.GRAY);
        }
        target.save(target.fellowshipGrants(), AccessGrant.addPlayer(target.playerGrants(), id));
        return Text.literal("Assigned " + name).formatted(Formatting.GREEN);
    }


    // --- per-claim snitch scan ----------------------------------------------------------------

    public static void tick(MinecraftServer server) {
        pumpSweep();
        if (++tickCounter < Config.get().pingIntervalTicks()) {
            return;
        }
        tickCounter = 0;

        for (ServerWorld world : server.getWorlds()) {
            ClaimState state = getState(world);
            if (!state.isEmpty()) {
                scanSnitches(server, world, state);
            }
        }
    }

    /** Scans snitches near each player for entry/exit, revisiting any that still owe an EXIT. */
    private static void scanSnitches(MinecraftServer server, ServerWorld world, ClaimState state) {
        RegistryKey<World> dimension = world.getRegistryKey();
        // Both stay null until a player is actually standing in a snitched claim they don't hold,
        // which on most ticks never happens — this runs several times a second, per dimension.
        Map<BlockPos, Set<UUID>> nowInside = null;
        Map<UUID, String> names = null;
        FellowshipState fellowships = null;

        for (ServerPlayerEntity player : world.getPlayers()) {
            UUID id = player.getUuid();
            int x = player.getBlockX();
            int z = player.getBlockZ();
            LongIterator candidates = state.candidatesAt(x, z).iterator();
            while (candidates.hasNext()) {
                long packed = candidates.nextLong();
                ClaimState.Claim claim = state.get(packed);
                if (claim == null || !claim.snitch() || !covers(packed, claim, x, z)
                        || claim.owner().equals(id)) {
                    continue;
                }
                if (fellowships == null) {
                    fellowships = ProtectionManager.fellowships(server);
                }
                if (granted(fellowships, claim.fellowshipGrants(), claim.playerGrants(), id, null)) {
                    continue;
                }
                if (nowInside == null) {
                    nowInside = new HashMap<>();
                    names = new HashMap<>();
                }
                // Only a snitch this player is actually standing in needs a key object; the rest of
                // the scan never leaves packed form.
                nowInside.computeIfAbsent(BlockPos.fromLong(packed), k -> new HashSet<>()).add(id);
                names.put(id, player.getGameProfile().getName());
            }
        }

        Set<BlockPos> touched = nowInside == null ? new HashSet<>() : new HashSet<>(nowInside.keySet());
        for (SnitchKey key : INSIDE.keySet()) {
            if (key.world().equals(dimension)) {
                touched.add(key.pos());
            }
        }
        if (touched.isEmpty()) {
            return;
        }
        if (nowInside == null) {
            nowInside = Map.of();
            names = Map.of();
        }

        boolean dirty = false;
        for (BlockPos pos : touched) {
            SnitchKey insideKey = new SnitchKey(dimension, pos);
            ClaimState.Claim claim = state.get(pos);
            if (claim == null || !claim.snitch()) {
                INSIDE.remove(insideKey);
                continue;
            }
            Set<UUID> current = nowInside.getOrDefault(pos, Set.of());
            Set<UUID> previous = INSIDE.getOrDefault(insideKey, Set.of());

            for (UUID id : current) {
                if (previous.contains(id)) {
                    continue;
                }
                String name = displayName(server, names, id);
                state.appendLog(pos, LogEntry.now(LogEntry.Type.ENTER, name));
                notifyClaim(server, claim, name + " entered " + claim.territoryPhrase());
                dirty = true;
            }
            for (UUID gone : previous) {
                if (current.contains(gone)) {
                    continue;
                }
                String name = displayName(server, names, gone);
                state.appendLog(pos, LogEntry.now(LogEntry.Type.EXIT, name));
                notifyClaim(server, claim, name + " left " + claim.territoryPhrase());
                dirty = true;
            }

            if (current.isEmpty()) {
                INSIDE.remove(insideKey);
            } else {
                INSIDE.put(insideKey, current);
            }
        }
        if (dirty) {
            state.markDirty();
        }
    }

    /** Name for a log line: seen this scan, else still online somewhere, else a short id. */
    private static String displayName(MinecraftServer server, Map<UUID, String> seen, UUID id) {
        String name = seen.get(id);
        if (name != null) {
            return name;
        }
        ServerPlayerEntity player = server.getPlayerManager().getPlayer(id);
        return player != null ? player.getGameProfile().getName() : id.toString().substring(0, 8);
    }

    private static void notifyClaim(MinecraftServer server, ClaimState.Claim claim, String message) {
        Text text = Text.literal("[Snitch] ").formatted(Formatting.RED).append(Text.literal(message).formatted(Formatting.WHITE));
        Set<UUID> recipients = new HashSet<>();
        recipients.add(claim.owner());
        FellowshipState fellowships = ProtectionManager.fellowships(server);
        for (FellowshipGrant g : claim.fellowshipGrants()) {
            Fellowship f = fellowships.get(g.fellowship());
            if (f == null) {
                continue;
            }
            // Only notify ranks the grant covers.
            if (g.covers(f.topRole())) {
                recipients.add(f.owner());
            }
            for (Fellowship.Member member : f.members()) {
                if (g.covers(member.role())) {
                    recipients.add(member.id());
                }
            }
        }
        for (PlayerGrant g : claim.playerGrants()) {
            recipients.add(g.player());
        }
        for (UUID id : recipients) {
            ServerPlayerEntity p = server.getPlayerManager().getPlayer(id);
            if (p != null) {
                p.sendMessage(text, false);
            }
        }
    }

    // --- viewers --------------------------------------------------------------------------------

    /** The snitch entry/exit log for the claim at {@code claimPos}, newest first. */
    public static List<LogEntry> snitchLogs(ServerWorld world, BlockPos claimPos) {
        return getState(world).logsAt(claimPos);
    }
}
