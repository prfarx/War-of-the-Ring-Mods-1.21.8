package dev.reinforcedclaims.gui;

import dev.reinforcedclaims.config.Config;
import dev.reinforcedclaims.fellowship.Fellowship;
import dev.reinforcedclaims.fellowship.FellowshipInvite;
import dev.reinforcedclaims.fellowship.InviteState;
import dev.reinforcedclaims.fellowship.Role;
import dev.reinforcedclaims.protection.ProtectionManager;
import dev.reinforcedclaims.protection.ProtectionModes;
import dev.reinforcedclaims.util.Players;
import dev.reinforcedclaims.util.RelativeTime;
import net.minecraft.entity.player.PlayerInventory;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.screen.SimpleNamedScreenHandlerFactory;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * The chest menu {@code /fs uninvite} opens: the invites still waiting on somebody else's answer,
 * one per row — the invited player's head, the fellowship's icon, and a withdraw button. The other
 * direction from {@link InviteScreen}. An invite is listed only if the viewer may invite to that
 * fellowship, regardless of who actually sent it.
 */
public final class OutgoingInviteScreen {

    /** One invite per row, minus the bottom row the page arrows live on. */
    private static final int PAGE_SIZE = Menus.NAV_ROW;

    private static final int HEAD_COLUMN = 0;
    private static final int ICON_COLUMN = 1;
    private static final int WITHDRAW_COLUMN = 8;

    private OutgoingInviteScreen() {
    }

    /**
     * Opens the menu, which stands empty rather than refusing when nothing is outstanding:
     * withdrawing the last invite leaves you looking at the empty menu, not at a closed one.
     */
    public static void open(ServerPlayerEntity player) {
        Menus.open(player, new SimpleNamedScreenHandlerFactory(
                (syncId, inventory, ignored) -> new Handler(syncId, inventory, player),
                Text.literal("Pending Invites").formatted(Formatting.DARK_GRAY)));
    }

    /** The invites this player may withdraw: every unanswered one to a fellowship they can invite to. Bypass widens that to the whole server. */
    private static List<InviteState.Outgoing> pending(ServerPlayerEntity player) {
        MinecraftServer server = player.getServer();
        boolean bypass = ProtectionModes.isBypassing(player.getUuid());
        Set<String> reachable = new HashSet<>();
        for (Fellowship fellowship : bypass
                ? ProtectionManager.fellowships(server).all()
                : ProtectionManager.fellowships(server).forMember(player.getUuid())) {
            Role role = fellowship.roleOf(player.getUuid());
            if (bypass || (role != null && role.canInvite())) {
                reachable.add(fellowship.id());
            }
        }
        return ProtectionManager.invites(server).outgoing(reachable);
    }

    // --- screen handler ------------------------------------------------------------------------

    private static final class Handler extends PagedMenu {

        private List<InviteState.Outgoing> invites = List.of();

        private Handler(int syncId, PlayerInventory playerInventory, ServerPlayerEntity player) {
            super(syncId, playerInventory, player);
            refresh();
        }

        @Override
        protected int pageSize() {
            return PAGE_SIZE;
        }

        @Override
        protected int itemCount() {
            return invites.size();
        }

        @Override
        protected boolean reload() {
            invites = pending(player);
            // Never false: an empty list is a list, not a menu whose subject has gone.
            return true;
        }

        @Override
        protected void renderPage() {
            MinecraftServer server = player.getServer();
            for (int row = 0; row < PAGE_SIZE; row++) {
                int index = page * PAGE_SIZE + row;
                if (index >= invites.size()) {
                    break;
                }
                InviteState.Outgoing outgoing = invites.get(index);
                int base = row * 9;
                inventory.setStack(base + HEAD_COLUMN, head(server, outgoing));
                inventory.setStack(base + ICON_COLUMN, icon(server, outgoing.invite()));
                inventory.setStack(base + WITHDRAW_COLUMN, Menus.stack(Items.RED_CONCRETE,
                        Menus.label("Withdraw", Formatting.RED),
                        List.of()));
            }
        }

        @Override
        protected void onContentClick(int row, int column) {
            if (column != WITHDRAW_COLUMN) {
                return;
            }
            int index = page * PAGE_SIZE + row;
            if (index >= invites.size()) {
                return;
            }
            InviteState.Outgoing outgoing = invites.get(index);
            withdraw(outgoing);
            click();
            refreshOrClose();
        }

        private void withdraw(InviteState.Outgoing outgoing) {
            MinecraftServer server = player.getServer();
            FellowshipInvite removed = ProtectionManager.invites(server)
                    .remove(outgoing.player(), outgoing.invite().key());
            if (removed == null) {
                // Answered while the menu sat open.
                return;
            }
            String name = Players.name(server, outgoing.player());
            player.sendMessage(Text.literal("Withdrew " + (name == null ? "that" : name + "'s")
                    + " invite to " + removed.fellowship()).formatted(Formatting.GRAY), false);
        }
    }

    // --- menu items ----------------------------------------------------------------------------

    /** The head of whoever was invited, with who sent it — coloured and labelled by the sender's current rank — and when. */
    private static ItemStack head(MinecraftServer server, InviteState.Outgoing outgoing) {
        FellowshipInvite invite = outgoing.invite();
        String name = Players.name(server, outgoing.player());
        Fellowship fellowship = ProtectionManager.fellowships(server).get(invite.key());
        Role senderRole = fellowship != null ? fellowship.roleOf(invite.inviter()) : null;
        Role effective = senderRole != null ? senderRole : Role.GUEST;
        String rankLabel = fellowship != null ? fellowship.labelOf(effective) : effective.label(false);
        return Menus.head(outgoing.player(), name == null ? "Unknown player" : name, Formatting.WHITE,
                List.of(Menus.label("Invited to " + invite.fellowship() + "", Formatting.DARK_GRAY),
                        Menus.label("By " + invite.inviterName(), Menus.roleColour(effective)),
                        Menus.label(rankLabel, Menus.roleColour(effective)),
                        Menus.label("Sent " + RelativeTime.verbose(invite.sent()),
                                Formatting.DARK_GRAY)));
    }

    /** The fellowship's own icon, or the configured default if it has since been renamed away. */
    private static ItemStack icon(MinecraftServer server, FellowshipInvite invite) {
        Fellowship fellowship = ProtectionManager.fellowships(server).get(invite.key());
        Item item = fellowship != null ? fellowship.iconItem() : Config.get().fellowshipIcon("");
        return Menus.stack(item, Menus.label(fellowship != null ? fellowship.name() : invite.fellowship(),
                Formatting.WHITE), List.of());
    }
}
