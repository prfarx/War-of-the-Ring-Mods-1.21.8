package dev.reinforcedclaims.claim;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;

/** A snitch log line: a territory entry or exit (see {@link Type}). */
public record LogEntry(long time, Type type, String player) {

    public enum Type {
        ENTER, EXIT
    }

    /** Lenient: an unreadable type must not fail the whole {@code ClaimState} decode, so it reads as {@link Type#EXIT}. */
    private static final Codec<Type> TYPE_CODEC = Codec.STRING.xmap(LogEntry::typeByName, Type::name);

    private static Type typeByName(String name) {
        for (Type type : Type.values()) {
            if (type.name().equals(name)) {
                return type;
            }
        }
        return Type.EXIT;
    }

    public static final Codec<LogEntry> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            Codec.LONG.fieldOf("time").forGetter(LogEntry::time),
            TYPE_CODEC.fieldOf("type").forGetter(LogEntry::type),
            Codec.STRING.fieldOf("player").forGetter(LogEntry::player)
    ).apply(instance, LogEntry::new));

    public static LogEntry now(Type type, String player) {
        return new LogEntry(System.currentTimeMillis(), type, player);
    }
}
