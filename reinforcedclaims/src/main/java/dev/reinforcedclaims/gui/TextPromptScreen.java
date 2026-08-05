package dev.reinforcedclaims.gui;

import net.minecraft.block.BlockState;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.entity.player.PlayerInventory;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.screen.AnvilScreenHandler;
import net.minecraft.screen.ScreenHandler;
import net.minecraft.screen.SimpleNamedScreenHandlerFactory;
import net.minecraft.screen.slot.SlotActionType;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvents;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;

import java.util.List;
import java.util.function.Consumer;

/**
 * A one-line text entry, for when a menu needs typed input rather than a clickable list. Built on
 * the anvil's rename field, the only text input a vanilla client will show on the server's say-so.
 * Not an anvil otherwise: the left slot is a label, the right a confirm button, and nothing costs
 * or leaves anything.
 *
 * <p>The left item's name <em>is</em> the text the field starts on — the client mirrors one into the
 * other, so they can't be set independently. Pass the current value there when there is one (it
 * doubles as identifying what's being edited); pass {@code ""} and use {@code hint} for a subject
 * that isn't itself a value to edit, e.g. "Invite".
 */
public final class TextPromptScreen {

    private TextPromptScreen() {
    }

    /**
     * Opens the prompt. {@code onSubmit} runs with whatever was typed, trimmed, once the player
     * clicks confirm; closing the screen without confirming does nothing, and so does confirming an
     * empty field.
     *
     * @param initial the item's name and the text the field starts on: the current value being
     *                edited, or {@code ""} for a fresh answer
     */
    public static void open(ServerPlayerEntity player, Text title, String initial, Consumer<String> onSubmit) {
        open(player, title, initial, null, null, onSubmit);
    }

    /**
     * As above, with {@code hint} shown as lore under the item — for when {@code initial} is blank
     * and doesn't itself say what's being edited.
     */
    public static void open(ServerPlayerEntity player, Text title, String initial, String hint,
                            Consumer<String> onSubmit) {
        open(player, title, initial, hint, null, onSubmit);
    }

    /**
     * As above, but an empty field is an answer of its own, submitted as {@code ""}, for callers
     * whose value can be cleared as well as set.
     *
     * @param emptyLabel lore explaining what confirming an empty field does, e.g. "Clear the name"
     */
    public static void open(ServerPlayerEntity player, Text title, String initial, String hint, String emptyLabel,
                            Consumer<String> onSubmit) {
        Menus.open(player, new SimpleNamedScreenHandlerFactory(
                (syncId, inventory, ignored) -> new Handler(syncId, inventory, player, initial, hint, emptyLabel, onSubmit),
                title));
    }

    private static final class Handler extends AnvilScreenHandler {

        private final ServerPlayerEntity player;
        /** What confirming an empty field means, or null when an empty field is no answer at all. */
        private final String emptyLabel;
        private final Consumer<String> onSubmit;
        private String typed;

        private Handler(int syncId, PlayerInventory playerInventory, ServerPlayerEntity player,
                        String initial, String hint, String emptyLabel, Consumer<String> onSubmit) {
            // The no-context constructor, so this isn't tied to a real anvil in the world.
            super(syncId, playerInventory);
            this.player = player;
            this.emptyLabel = emptyLabel;
            this.onSubmit = onSubmit;
            this.typed = initial;
            List<Text> lore = hint == null ? List.of() : List.of(Menus.label(hint, Formatting.DARK_GRAY));
            this.input.setStack(0, Menus.stack(Items.NAME_TAG, Text.literal(initial).formatted(Formatting.WHITE), lore));
            updateResult();
        }

        /** Everything the client types arrives here, keystroke by keystroke. */
        @Override
        public boolean setNewItemName(String name) {
            typed = name;
            updateResult();
            sendContentUpdates();
            return true;
        }

        /** The right-hand slot is always named "Confirm"; only its item and colour say whether it's live. */
        @Override
        public void updateResult() {
            String trimmed = typed.trim();
            if (!trimmed.isEmpty()) {
                output.setStack(0, Menus.stack(Items.WRITABLE_BOOK, Menus.label("Confirm", Formatting.GREEN), List.of()));
            } else if (emptyLabel != null) {
                output.setStack(0, Menus.stack(Items.WRITABLE_BOOK, Menus.label("Confirm", Formatting.YELLOW),
                        List.of(Menus.label(emptyLabel, Formatting.DARK_GRAY))));
            } else {
                output.setStack(0, Menus.stack(Items.BARRIER, Menus.label("Confirm", Formatting.GRAY), List.of()));
            }
        }

        @Override
        protected boolean canTakeOutput(PlayerEntity clicker, boolean present) {
            return !typed.trim().isEmpty() || emptyLabel != null;
        }

        @Override
        protected void onTakeOutput(PlayerEntity clicker, ItemStack stack) {
            String answer = typed.trim();
            // Cleared first: the superclass would otherwise hand the label item back on close.
            input.setStack(0, ItemStack.EMPTY);
            output.setStack(0, ItemStack.EMPTY);
            player.getServer().execute(() -> {
                ScreenHandler open = player.currentScreenHandler;
                if (!answer.isEmpty() || emptyLabel != null) {
                    onSubmit.accept(answer);
                }
                // Only dismissed here when the continuation didn't already replace this handler.
                if (player.currentScreenHandler == open) {
                    player.closeHandledScreen();
                }
            });
        }

        /** Only the confirm slot is live; every other click, including on the player's own inventory, is swallowed. */
        @Override
        public void onSlotClick(int slotIndex, int button, SlotActionType actionType, PlayerEntity clicker) {
            if (slotIndex != getResultSlotIndex()) {
                return;
            }
            if (!canTakeOutput(clicker, true)) {
                return;
            }
            player.playSoundToPlayer(SoundEvents.UI_BUTTON_CLICK.value(), SoundCategory.MASTER, 0.4f, 1.0f);
            onTakeOutput(clicker, output.getStack(0));
        }

        @Override
        public ItemStack quickMove(PlayerEntity clicker, int slot) {
            return ItemStack.EMPTY;
        }

        @Override
        public boolean canUse(PlayerEntity clicker) {
            return true;
        }

        @Override
        protected boolean canUse(BlockState state) {
            return true;
        }

        /** Nothing is left in the slots to give back. */
        @Override
        public void onClosed(PlayerEntity closing) {
            input.setStack(0, ItemStack.EMPTY);
            output.setStack(0, ItemStack.EMPTY);
            super.onClosed(closing);
        }
    }
}
