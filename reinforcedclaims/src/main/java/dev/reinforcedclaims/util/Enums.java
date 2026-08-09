package dev.reinforcedclaims.util;

import com.mojang.serialization.Codec;

/**
 * Enum lookups by name, for the mod's persisted enums. Every one of them decodes leniently: a name
 * the current build no longer knows must never fail the whole store's decode and cost a server its
 * claims, so it falls back to a safe constant instead.
 */
public final class Enums {

    private Enums() {
    }

    /**
     * The constant in {@code values} named {@code name}, or {@code fallback} when none matches.
     * Pass a cached {@code values()} array — {@link Class#getEnumConstants()} and {@code values()}
     * both hand back a fresh clone on every call.
     */
    public static <E extends Enum<E>> E byName(E[] values, String name, E fallback) {
        for (E value : values) {
            if (value.name().equals(name)) {
                return value;
            }
        }
        return fallback;
    }

    /** A string codec over {@code values} that falls back rather than failing on an unknown name. */
    public static <E extends Enum<E>> Codec<E> lenientCodec(E[] values, E fallback) {
        return Codec.STRING.xmap(name -> byName(values, name, fallback), Enum::name);
    }
}
