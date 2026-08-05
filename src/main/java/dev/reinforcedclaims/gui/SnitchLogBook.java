package dev.reinforcedclaims.gui;

import dev.reinforcedclaims.claim.LogEntry;
import dev.reinforcedclaims.util.RelativeTime;
import net.minecraft.component.DataComponentTypes;
import net.minecraft.component.type.WrittenBookContentComponent;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.network.packet.s2c.play.OpenWrittenBookS2CPacket;
import net.minecraft.network.packet.s2c.play.ScreenHandlerSlotUpdateS2CPacket;
import net.minecraft.screen.PlayerScreenHandler;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.text.MutableText;
import net.minecraft.text.RawFilteredPair;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import net.minecraft.util.Hand;

import java.util.ArrayList;
import java.util.List;

/**
 * A snitch's entry/exit log, shown as a written book. Not a real book: the client is told its held
 * stack is one (a slot update, then the open packet), and a resync puts the real item back. The
 * server's inventory is never touched.
 */
public final class SnitchLogBook {

    /** Entries one page holds. Each takes two lines — its time, then who and which way they went. */
    private static final int ENTRIES_PER_PAGE = 6;

    private SnitchLogBook() {
    }

    /** Replaces whatever menu the player has open with the book. */
    public static void open(ServerPlayerEntity player, String claimName, List<LogEntry> logs) {
        Menus.dropOpenScreen(player);
        ItemStack book = new ItemStack(Items.WRITTEN_BOOK);
        book.set(DataComponentTypes.WRITTEN_BOOK_CONTENT, new WrittenBookContentComponent(
                RawFilteredPair.of(claimName.isBlank() ? "Snitch Log" : "Snitch Log of " + claimName),
                "Reinforced Claims", 0, pages(claimName, logs), true));

        int slot = PlayerScreenHandler.HOTBAR_START + player.getInventory().getSelectedSlot();
        player.networkHandler.sendPacket(new ScreenHandlerSlotUpdateS2CPacket(
                player.playerScreenHandler.syncId, player.playerScreenHandler.nextRevision(), slot, book));
        player.networkHandler.sendPacket(new OpenWrittenBookS2CPacket(Hand.MAIN_HAND));
        // Puts the real held item back, after the open packet so the client has already copied the pages out.
        player.playerScreenHandler.syncState();
    }

    // --- page building ----------------------------------------------------------------------------

    private static List<RawFilteredPair<Text>> pages(String claimName, List<LogEntry> logs) {
        List<RawFilteredPair<Text>> pages = new ArrayList<>();
        // An empty root with the heading as a sibling, so appended text doesn't inherit the heading's bold style.
        MutableText page = Text.empty().append(
                Text.literal((claimName.isBlank() ? "Snitch Log" : claimName) + "\n\n")
                        .formatted(Formatting.BOLD, Formatting.GRAY));
        if (logs.isEmpty()) {
            pages.add(RawFilteredPair.of(page));
            return pages;
        }
        // The heading takes an entry's worth of room, so the first page holds one fewer.
        int room = ENTRIES_PER_PAGE - 1;
        for (LogEntry log : logs) {
            if (room == 0) {
                pages.add(RawFilteredPair.of(page));
                page = Text.empty();
                room = ENTRIES_PER_PAGE;
            }
            page.append(line(log));
            room--;
        }
        pages.add(RawFilteredPair.of(page));
        return pages;
    }

    /** {@code "5m ago"} over the name, so a long player name can't push the timestamp off the page. */
    private static MutableText line(LogEntry log) {
        boolean entered = log.type() == LogEntry.Type.ENTER;
        return Text.literal(RelativeTime.compact(log.time()) + "\n").formatted(Formatting.GRAY)
                .append(Text.literal((entered ? "→ " : "← ") + log.player() + "\n")
                        .formatted(entered ? Formatting.GREEN : Formatting.RED));
    }
}
