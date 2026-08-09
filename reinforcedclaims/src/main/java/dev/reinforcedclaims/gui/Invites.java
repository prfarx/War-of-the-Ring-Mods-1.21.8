package dev.reinforcedclaims.gui;

import dev.reinforcedclaims.config.Config;
import dev.reinforcedclaims.fellowship.Fellowship;
import dev.reinforcedclaims.fellowship.FellowshipInvite;
import dev.reinforcedclaims.fellowship.Role;
import dev.reinforcedclaims.protection.ProtectionManager;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.server.MinecraftServer;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;

import java.util.List;
import java.util.UUID;

/**
 * The row pieces {@link InviteScreen} and {@link OutgoingInviteScreen} draw the same way — they show
 * the two ends of one invite, so an invite reads identically whichever side is looking at it. Each
 * has to cope with the fellowship having been disbanded or renamed since the invite was sent, which
 * is the only reason these are more than a call to {@link Menus#stack}.
 */
final class Invites {

    private Invites() {
    }

    /** The fellowship an invite names, or null once it has been disbanded. */
    static Fellowship fellowshipOf(MinecraftServer server, FellowshipInvite invite) {
        return ProtectionManager.fellowships(server).get(invite.key());
    }

    /** The sender's current rank there, falling back to Guest when the fellowship is gone. */
    static Role senderRole(Fellowship fellowship, UUID inviter) {
        Role role = fellowship != null ? fellowship.roleOf(inviter) : null;
        return role != null ? role : Role.GUEST;
    }

    /** How that rank reads — a faction's top member rank shows as "Leader". */
    static String rankLabel(Fellowship fellowship, Role role) {
        return fellowship != null ? fellowship.labelOf(role) : role.label(false);
    }

    /**
     * The invited fellowship's icon under its current name, falling back to the name snapshotted on
     * the invite and the configured default icon once the fellowship itself has gone.
     */
    static ItemStack icon(Fellowship fellowship, FellowshipInvite invite) {
        Item item = fellowship != null ? fellowship.iconItem() : Config.get().fellowshipIcon("");
        String name = fellowship != null ? fellowship.name() : invite.fellowship();
        return Menus.stack(item, Menus.label(name, Formatting.WHITE), List.<Text>of());
    }
}
