package dev.waystones.item;

import dev.waystones.waystone.WaystoneSkin;
import net.minecraft.component.DataComponentTypes;
import net.minecraft.component.type.LoreComponent;
import net.minecraft.component.type.NbtComponent;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;

import java.util.List;

/**
 * A waystone-placer is a normal vanilla block item (the skin's own base block, e.g.
 * {@code minecraft:andesite}) tagged with custom data — never a registered mod item, so a vanilla
 * client's inventory never has to know about an id it doesn't recognise. {@code WaystoneEvents}
 * intercepts placement of a tagged stack before vanilla ever places the real block.
 */
public final class WaystoneItem {

    private static final String SKIN_KEY = "WaystonesSkin";

    private WaystoneItem() {
    }

    /** A single waystone-placer for {@code skin}, ready to give to an operator. */
    public static ItemStack create(WaystoneSkin skin) {
        ItemStack stack = new ItemStack(skin.baseItem());
        stack.set(DataComponentTypes.CUSTOM_NAME, Text.literal("Waystone (" + displayName(skin) + ")")
                .formatted(Formatting.GOLD).styled(style -> style.withItalic(false)));
        stack.set(DataComponentTypes.LORE, new LoreComponent(List.of(
                Text.literal("Right-click a block face to place.").formatted(Formatting.GRAY).styled(s -> s.withItalic(false)))));
        NbtCompound tag = new NbtCompound();
        tag.putString(SKIN_KEY, skin.id());
        stack.set(DataComponentTypes.CUSTOM_DATA, NbtComponent.of(tag));
        return stack;
    }

    /** The skin {@code stack} places, or null if it isn't a waystone-placer. */
    public static WaystoneSkin skinOf(ItemStack stack) {
        NbtComponent data = stack.getOrDefault(DataComponentTypes.CUSTOM_DATA, NbtComponent.DEFAULT);
        if (data.isEmpty() || !data.contains(SKIN_KEY)) {
            return null;
        }
        return WaystoneSkin.byId(data.copyNbt().getString(SKIN_KEY, ""));
    }

    private static String displayName(WaystoneSkin skin) {
        String id = skin.id();
        return Character.toUpperCase(id.charAt(0)) + id.substring(1);
    }
}
