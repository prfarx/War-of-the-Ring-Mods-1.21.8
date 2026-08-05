package dev.waystones.waystone;

import com.mojang.authlib.properties.Property;
import com.mojang.authlib.properties.PropertyMap;
import net.minecraft.component.DataComponentTypes;
import net.minecraft.component.type.ProfileComponent;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.registry.Registries;
import net.minecraft.util.Identifier;

import java.util.Locale;
import java.util.Optional;
import java.util.UUID;

/**
 * A waystone's block-and-head skin: a base block, a matching slab, and four head textures for the
 * decorative middle band. Every id and texture blob here is ported verbatim from KawaMood's
 * pk_waystones datapack (CC BY-NC-SA 4.0) — see NOTICE.md. In that datapack the slab id is always
 * reused for both the base's cap and the top piece, so this enum only stores one slab field.
 */
public enum WaystoneSkin {

    ANDESITE("andesite", "polished_andesite_slab",
            "eyJ0ZXh0dXJlcyI6eyJTS0lOIjp7InVybCI6Imh0dHA6Ly90ZXh0dXJlcy5taW5lY3JhZnQubmV0L3RleHR1cmUvOTg2YTgyN2U5Yjg0YWVkNDllY2UyY2NkN2I0NjE1ZTFlNGMwNDNlYTg0MTkwZDhhYmY0NjUyMmM0NzNlMWY0ZSJ9fX0=",
            "eyJ0ZXh0dXJlcyI6eyJTS0lOIjp7InVybCI6Imh0dHA6Ly90ZXh0dXJlcy5taW5lY3JhZnQubmV0L3RleHR1cmUvYzM2ZTNiNDY5M2M5ODIwMTA3YjcwNTc0ZjJlNzEzMzAyYmVhNWY5NTBjNDgxOGQ4MWRjY2U1N2RlM2I0N2Y3MyJ9fX0=",
            "eyJ0ZXh0dXJlcyI6eyJTS0lOIjp7InVybCI6Imh0dHA6Ly90ZXh0dXJlcy5taW5lY3JhZnQubmV0L3RleHR1cmUvOGEwZmViZGY1YjZmNDU1MGFlMmFhNTdlZjFiMWM1NzlkYzlhMWI1MTk0YTZkMzk5ZDhiMDU3OTU0OWFlNDE1In19fQ==",
            "eyJ0ZXh0dXJlcyI6eyJTS0lOIjp7InVybCI6Imh0dHA6Ly90ZXh0dXJlcy5taW5lY3JhZnQubmV0L3RleHR1cmUvNmEzMzYxNTM1YWM5ZTlkMDhjZGEzYjZmNDk5ZmM0YjU4N2ZlMzViNmNiODE4Njc2ODc0ZGU1ODk3YmU5MzU5OCJ9fX0="),
    COPPER("copper_block", "cut_copper_slab",
            "eyJ0ZXh0dXJlcyI6eyJTS0lOIjp7InVybCI6Imh0dHBzOi8vdGV4dHVyZXMubWluZWNyYWZ0Lm5ldC90ZXh0dXJlL2ZhOTJjMzI5YTA0NDEzZjk2MDk2MTBlZGFlNGZiZDlmNzhjZjAzNDBhMjAzNDIyMmM2NTNiMWZkZGMzZjg0MCJ9fX0=",
            "eyJ0ZXh0dXJlcyI6eyJTS0lOIjp7InVybCI6Imh0dHBzOi8vdGV4dHVyZXMubWluZWNyYWZ0Lm5ldC90ZXh0dXJlL2JmNDI3Mzc3MTQ3OWEyMDAzOWRjNmUzYWNhOWU1ZTkxOGRkNzRjYzVmMzAyMWY3MjJhMjQ3NzU0ZWU1YjRiMjUifX19",
            "eyJ0ZXh0dXJlcyI6eyJTS0lOIjp7InVybCI6Imh0dHBzOi8vdGV4dHVyZXMubWluZWNyYWZ0Lm5ldC90ZXh0dXJlLzhiZDYxZTdmNTkwODU0Yzk4OWE0YWEyNzEwM2EwNWUzYjExZDEzMGIwZDNlZGE3NzFhMmMwMmI4MjhlNjU3YWIifX19",
            "eyJ0ZXh0dXJlcyI6eyJTS0lOIjp7InVybCI6Imh0dHBzOi8vdGV4dHVyZXMubWluZWNyYWZ0Lm5ldC90ZXh0dXJlLzY2MmE4M2M4NjI0OGY0N2M4MWQ3ZDY1ZDAxYzFiMGYxYTVkYTVmOTBhZGE4MmNhYmY4MWY2ZTc5ZmU5NmM1NGMifX19"),
    DEEPSLATE("deepslate", "deepslate_brick_slab",
            "eyJ0ZXh0dXJlcyI6eyJTS0lOIjp7InVybCI6Imh0dHA6Ly90ZXh0dXJlcy5taW5lY3JhZnQubmV0L3RleHR1cmUvNGJlZThlYjNjNWM4NTYwYzg0YzcwYzA1OWE1MWM2ZWU4YjdiODkwYzNjMjk3ZWYwNzBmZjU1ZTM1M2JhYTliMiJ9fX0=",
            "eyJ0ZXh0dXJlcyI6eyJTS0lOIjp7InVybCI6Imh0dHA6Ly90ZXh0dXJlcy5taW5lY3JhZnQubmV0L3RleHR1cmUvMTJkM2UzYWRjNWY4MWM4ZTA1MzM1NTZiYzhiYTMwN2U2ZGU0ZDRmZmNkZjdiY2M3NzEzMDIxMDUzYWQxZGZjIn19fQ==",
            "eyJ0ZXh0dXJlcyI6eyJTS0lOIjp7InVybCI6Imh0dHA6Ly90ZXh0dXJlcy5taW5lY3JhZnQubmV0L3RleHR1cmUvNDViNDVkYjM3MzczZGIwOTU0YWU1ZDAwOTgxMzgyZTM5MmJjYmUzMjVhYWFiMGYwMzgyMTU4YzFiZWM5ZTcwMCJ9fX0=",
            "eyJ0ZXh0dXJlcyI6eyJTS0lOIjp7InVybCI6Imh0dHA6Ly90ZXh0dXJlcy5taW5lY3JhZnQubmV0L3RleHR1cmUvOGMxZGVmMzVhMDVmOGU4NWFkNDc4YTkzN2NhMjY2YjRiOTRhYTViOWU2YTNjZTljMjIwMWIyNGY2MTQ0MjZmMiJ9fX0="),
    MOSSY("mossy_cobblestone", "mossy_stone_brick_slab",
            "eyJ0ZXh0dXJlcyI6eyJTS0lOIjp7InVybCI6Imh0dHBzOi8vdGV4dHVyZXMubWluZWNyYWZ0Lm5ldC90ZXh0dXJlLzhkNTYyOTAyNzUxMzM5Y2ZiOTIwYWIwMDk0NmViODFjYTllZWFhODQzYzA1ZjQ2OWY5M2Y5MmYyOTk5YjUxYzYifX19",
            "eyJ0ZXh0dXJlcyI6eyJTS0lOIjp7InVybCI6Imh0dHBzOi8vdGV4dHVyZXMubWluZWNyYWZ0Lm5ldC90ZXh0dXJlL2VmMDNjN2I3Yzg2ZjkwYzZiOWEwYjY2MzdmOTEwMDQ4NGU2N2M5Y2ZhZjViYTEwYjNlY2U2N2FlOTU1OTI5YzkifX19",
            "eyJ0ZXh0dXJlcyI6eyJTS0lOIjp7InVybCI6Imh0dHBzOi8vdGV4dHVyZXMubWluZWNyYWZ0Lm5ldC90ZXh0dXJlL2Q0NzE3YjkxNWZkYjk4MmMwOTljYjA5M2UzZWE4MTU5YjM5ZGJhMmNjNGQ5YjFjZTU5MGVkNzg2NmVhNzhlMjMifX19",
            "eyJ0ZXh0dXJlcyI6eyJTS0lOIjp7InVybCI6Imh0dHBzOi8vdGV4dHVyZXMubWluZWNyYWZ0Lm5ldC90ZXh0dXJlLzQ5NWE4ZDQ3ZDA3MmJhZDBlYWU3YWEwOTI1MGNmZDc4NjYwOTA4NzhmZWU3NjY2OGQyZmIxNzJmYzUzNTc4ZTgifX19"),
    NETHER("nether_bricks", "nether_brick_slab",
            "eyJ0ZXh0dXJlcyI6eyJTS0lOIjp7InVybCI6Imh0dHA6Ly90ZXh0dXJlcy5taW5lY3JhZnQubmV0L3RleHR1cmUvMWQ0MmM5ODc1NDZmOWY5YWQ1MDlkM2Q3ODFiOGE4YjI2ZjQ0OGYxN2UzOTY3ZGE0YWM0YzE3NjllMTliMjE3NiJ9fX0=",
            "eyJ0ZXh0dXJlcyI6eyJTS0lOIjp7InVybCI6Imh0dHA6Ly90ZXh0dXJlcy5taW5lY3JhZnQubmV0L3RleHR1cmUvYzA5ZmJjOWFkYzg0ZDczZTg0MDQzNWUwZjUxMTJlZDVmZjA0ZmFlMmY4ZjI4M2RmMjM2MWU4ZjY0YjllMTZkMyJ9fX0=",
            "eyJ0ZXh0dXJlcyI6eyJTS0lOIjp7InVybCI6Imh0dHA6Ly90ZXh0dXJlcy5taW5lY3JhZnQubmV0L3RleHR1cmUvNzEzM2JiYjVhZmQ0M2IwYjk1M2IzNzJlZDE3ZDc4ODU3ZTFmMTg5OTM0ZmRhNWMzNDhhN2EzZmVlNDdkOTI5YSJ9fX0=",
            "eyJ0ZXh0dXJlcyI6eyJTS0lOIjp7InVybCI6Imh0dHA6Ly90ZXh0dXJlcy5taW5lY3JhZnQubmV0L3RleHR1cmUvNWNhNzBiNzViMzIyYTE4OGUxYWMzNjJlMzMzMDEwODZkNzIyYzkwODBjY2FiM2NhODEyMmZjMmYxYmMxYjM0NSJ9fX0="),
    PRISMARINE("prismarine_bricks", "prismarine_brick_slab",
            "eyJ0ZXh0dXJlcyI6eyJTS0lOIjp7InVybCI6Imh0dHBzOi8vdGV4dHVyZXMubWluZWNyYWZ0Lm5ldC90ZXh0dXJlL2IzMGRhYjc2NGRlOGRhOTI1NGQxOWJkNjEyZmY1NjVkZmE2NTFjNTFhNjFmOGIxNmJmNGI5YzEzNmRiODhiZTkifX19",
            "eyJ0ZXh0dXJlcyI6eyJTS0lOIjp7InVybCI6Imh0dHBzOi8vdGV4dHVyZXMubWluZWNyYWZ0Lm5ldC90ZXh0dXJlLzEzNjJiZmRhMzQyMjA4OWEzZjg1Y2E2NDZjODViYzYwYWI4YzMwNWE2ZmUxZjI2NWU2OTYxOWM4MTEzMGM4NTQifX19",
            "eyJ0ZXh0dXJlcyI6eyJTS0lOIjp7InVybCI6Imh0dHBzOi8vdGV4dHVyZXMubWluZWNyYWZ0Lm5ldC90ZXh0dXJlLzNjMjZjYmMxZDMxOWRiNzllYjJhNmRlYTBmOTk1YmNjMDdkZDk1OGQ4YmQ3NmZlNzA4NGQxNjE4MjY4OWYyMjMifX19",
            "eyJ0ZXh0dXJlcyI6eyJTS0lOIjp7InVybCI6Imh0dHBzOi8vdGV4dHVyZXMubWluZWNyYWZ0Lm5ldC90ZXh0dXJlL2NmYWJkM2M0OWIyYjdmM2U0ZWRjYTI4MzQyNmQ2NTAzMGEzYzVjMmUzOTY2M2EwNmEyM2M1OTgzOTgwOWNiZTEifX19"),
    SAND("sandstone", "cut_sandstone_slab",
            "eyJ0ZXh0dXJlcyI6eyJTS0lOIjp7InVybCI6Imh0dHA6Ly90ZXh0dXJlcy5taW5lY3JhZnQubmV0L3RleHR1cmUvZTAwM2E1NGQyNTUyN2ZkYmI0Y2M3MTExZmJiNjhiZDZkOWIxNTVhY2QyMmIyYTY3NzE0NmEzZjhlMGUyM2IzMyJ9fX0=",
            "eyJ0ZXh0dXJlcyI6eyJTS0lOIjp7InVybCI6Imh0dHA6Ly90ZXh0dXJlcy5taW5lY3JhZnQubmV0L3RleHR1cmUvNDhmOGYzZGZjZjY5Yjk5Y2Q4MDcxMjMyYTU3YzBkYzNlYmZmYzY1NWMxZTJiNGY0NDA2OWQ0M2Y3Nzc4YjE0NiJ9fX0=",
            "eyJ0ZXh0dXJlcyI6eyJTS0lOIjp7InVybCI6Imh0dHA6Ly90ZXh0dXJlcy5taW5lY3JhZnQubmV0L3RleHR1cmUvYjI2YzZjZmVhZTBlYzAzMzlmNjA4ZTA3NWYyNTc3ZDJiY2NlYjM4ZTYzZTRiNDg1N2MwYzg4Nzg2Nzg1YTkwMCJ9fX0=",
            "eyJ0ZXh0dXJlcyI6eyJTS0lOIjp7InVybCI6Imh0dHA6Ly90ZXh0dXJlcy5taW5lY3JhZnQubmV0L3RleHR1cmUvYmI0ZWFiNmVlMzJiOTAwYzliMmUxMDVjNTYwZThmYTE5NmU5NDgyOTE4MDIzZWQwOTZjMjEwZmE4NjY1Yzg1ZiJ9fX0="),
    TUFF("tuff", "polished_tuff_slab",
            "eyJ0ZXh0dXJlcyI6eyJTS0lOIjp7InVybCI6Imh0dHBzOi8vdGV4dHVyZXMubWluZWNyYWZ0Lm5ldC90ZXh0dXJlLzUyN2JlMTE2YTc5ZjIzMmRmYmNhMjFkMGVhZDI0Nzk3ZmMzNmM4MjBkYmRmY2E1ZGM2YWUxMjExZjc4NGJlZTUifX19",
            "eyJ0ZXh0dXJlcyI6eyJTS0lOIjp7InVybCI6Imh0dHBzOi8vdGV4dHVyZXMubWluZWNyYWZ0Lm5ldC90ZXh0dXJlLzIwNTNmNWEwMmEzNjRhYTgwYTI3ZmYzN2ViOWE4N2Q1NmM2MTk2MWFiMzJlOWFjZTA2MGFmZmZiOTYwYWY2OWEifX19",
            "eyJ0ZXh0dXJlcyI6eyJTS0lOIjp7InVybCI6Imh0dHBzOi8vdGV4dHVyZXMubWluZWNyYWZ0Lm5ldC90ZXh0dXJlLzYzMDJkZjM1ZTRlNGJiYTA2YzhjODc4NmQ4MjgwOTk2ZDFhYjFmN2MyNzlmYjgyMDJhZjI2ZDI3NjE5ZWY5M2IifX19",
            "eyJ0ZXh0dXJlcyI6eyJTS0lOIjp7InVybCI6Imh0dHBzOi8vdGV4dHVyZXMubWluZWNyYWZ0Lm5ldC90ZXh0dXJlLzZmYmVjYzhmM2M3MDliM2MxMjBhZmQ0MzBiNDNjYjc4ODBhMzAyZjk0Y2I2OGYzMDczZTMyYzZjOGRiZGZmOTgifX19");

    public final String base;
    public final String slab;
    private final String[] headTextures;

    WaystoneSkin(String base, String slab, String s1, String s2, String s3, String s4) {
        this.base = base;
        this.slab = slab;
        this.headTextures = new String[]{s1, s2, s3, s4};
    }

    /** The config/command-facing id, e.g. {@code "andesite"}. */
    public String id() {
        return name().toLowerCase(Locale.ROOT);
    }

    public static WaystoneSkin byId(String id) {
        if (id == null) {
            return null;
        }
        try {
            return valueOf(id.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    public Item baseItem() {
        return resolve(base);
    }

    public Item slabItem() {
        return resolve(slab);
    }

    /** A player-head item wearing this skin's {@code index}-th (0-3) face texture. */
    public ItemStack headStack(int index) {
        ItemStack stack = new ItemStack(Items.PLAYER_HEAD);
        PropertyMap properties = new PropertyMap();
        properties.put("textures", new Property("textures", headTextures[index]));
        UUID fakeProfileId = UUID.nameUUIDFromBytes((name() + "#" + index).getBytes());
        stack.set(DataComponentTypes.PROFILE, new ProfileComponent(Optional.of("Waystone"), Optional.of(fakeProfileId), properties));
        return stack;
    }

    private static Item resolve(String id) {
        Item item = Registries.ITEM.get(Identifier.of("minecraft", id));
        return item != Items.AIR ? item : Items.BARRIER;
    }
}
