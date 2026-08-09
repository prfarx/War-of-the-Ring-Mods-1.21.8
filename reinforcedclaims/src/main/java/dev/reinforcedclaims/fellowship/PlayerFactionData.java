package dev.reinforcedclaims.fellowship;

import dev.reinforcedclaims.ReinforcedClaims;
import dev.reinforcedclaims.compat.MiddleEarthFactions;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.server.MinecraftServer;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;

import java.util.Set;
import java.util.UUID;

/**
 * Read-only view of which Middle-earth faction each player has picked; the other mod owns the data.
 * Without that mod, {@link #isAvailable()} reads false and the refusal checks never refuse. Faction
 * changes reach {@link FactionSync} from the mixins in {@code mixin/middleearth/}.
 */
public final class PlayerFactionData {

    private static final String MIDDLE_EARTH = "middle-earth";

    private static MinecraftServer server;
    private static boolean available;

    private PlayerFactionData() {
    }

    public static void register() {
        ServerLifecycleEvents.SERVER_STARTED.register(started -> {
            available = FabricLoader.getInstance().isModLoaded(MIDDLE_EARTH);
            server = available ? started : null;
            if (available) {
                ReinforcedClaims.LOGGER.info("Middle-earth player data found; factions restricted.");
            } else {
                ReinforcedClaims.LOGGER.info("Middle-earth player data not found; factions unrestricted.");
            }
        });
        ServerLifecycleEvents.SERVER_STOPPED.register(stopped -> {
            server = null;
            available = false;
        });
    }

    /** Whether Middle-earth is installed. False disables every faction-membership check. */
    public static boolean isAvailable() {
        return available;
    }

    /** The faction id this player has chosen, or blank if they have none (or the mod is absent). */
    public static String factionOf(UUID id) {
        return available ? MiddleEarthFactions.factionOf(server, id) : "";
    }

    /** Every faction id anyone on this server has picked, for command suggestions. */
    public static Set<String> knownFactions() {
        return available ? MiddleEarthFactions.knownFactions(server) : Set.of();
    }

    /** Whether this player's faction lets them be in {@code fellowship}. Always true if it has no required faction. */
    public static boolean qualifies(Fellowship fellowship, UUID id) {
        return !barred(fellowship, id);
    }

    /**
     * Why {@code id}'s Middle-earth faction bars them from {@code fellowship}, or null when it
     * doesn't. Checked both when an invite is sent and again when it is accepted — the invitee's
     * faction, or the fellowship's requirement, may have moved in between.
     */
    public static Text refusal(Fellowship fellowship, UUID id) {
        if (!barred(fellowship, id)) {
            return null;
        }
        return Text.literal(fellowship.name() + " restricted to "
                + fellowship.requiredFaction()).formatted(Formatting.RED);
    }

    /** Whether this fellowship's required faction shuts this player out. */
    private static boolean barred(Fellowship fellowship, UUID id) {
        if (!available || fellowship.requiredFaction().isBlank()) {
            return false;
        }
        return !fellowship.requiredFaction().equalsIgnoreCase(factionOf(id));
    }
}
