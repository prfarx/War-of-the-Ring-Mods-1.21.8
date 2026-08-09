package dev.reinforcedclaims.fellowship;

import com.mojang.serialization.Codec;
import dev.reinforcedclaims.util.Enums;

import java.util.List;

/**
 * A fellowship member's rank, in descending order of privilege. The creator always holds the top
 * rank implicitly. Promotion/demotion move a member one step at a time.
 *
 * <p>{@link #ADMINISTRATOR} only exists in a {@link Fellowship#faction() faction}, as the creator's
 * rank; {@link #OWNER} is then a promotable role labelled "Leader". In a plain fellowship the
 * creator is {@link #OWNER} and nobody holds ADMINISTRATOR.
 */
public enum Role {
    ADMINISTRATOR, OWNER, GUIDE, MEMBER, GUEST;

    private static final Role[] VALUES = values();
    private static final List<Role> FACTION_SCOPES = List.of(GUEST, MEMBER, GUIDE, OWNER, ADMINISTRATOR);
    private static final List<Role> FELLOWSHIP_SCOPES = List.of(GUEST, MEMBER, GUIDE, OWNER);

    /** Lenient: an unreadable rank falls back to {@link #GUEST} rather than failing the whole store's decode. */
    public static final Codec<Role> CODEC = Enums.lenientCodec(VALUES, GUEST);

    /** Whether this rank satisfies a grant that reaches down to {@code minimum}. Higher ranks are included too. */
    public boolean atLeast(Role minimum) {
        return ordinal() <= minimum.ordinal();
    }

    /** The rank scopes an access grant may take, widest first. ADMINISTRATOR is only offered in a faction. */
    public static List<Role> grantScopes(boolean faction) {
        return faction ? FACTION_SCOPES : FELLOWSHIP_SCOPES;
    }

    public boolean canInvite() {
        return this == ADMINISTRATOR || this == OWNER || this == GUIDE;
    }

    public boolean canTogglePvp() {
        return this != GUEST;
    }

    /** In a faction only the Administrator may disband. */
    public boolean canDisband(boolean faction) {
        return faction ? this == ADMINISTRATOR : this == OWNER;
    }

    /** Also governs who may demote {@code target}; demoting a Guest is a kick. */
    public boolean canKick(Role target) {
        return switch (this) {
            case ADMINISTRATOR, OWNER -> target.ordinal() > ordinal();
            case GUIDE -> target == MEMBER || target == GUEST;
            default -> false;
        };
    }

    /**
     * True if this rank may promote {@code target} up one step. The ceiling is the highest rank it
     * may promote anyone to: an Owner outside a faction can promote to Owner, handing the
     * fellowship over, while a faction's Leader stops at Guide.
     */
    public boolean canPromote(Role target, boolean faction) {
        Role ceiling = switch (this) {
            case ADMINISTRATOR -> OWNER;
            case OWNER -> faction ? GUIDE : OWNER;
            case GUIDE -> MEMBER;
            default -> null;
        };
        if (ceiling == null || target == ADMINISTRATOR) {
            return false;
        }
        return promoted(target).ordinal() >= ceiling.ordinal();
    }

    /** The role {@code target} becomes after one promotion step. Only meaningful when {@link #canPromote}. */
    public static Role promoted(Role target) {
        return VALUES[target.ordinal() - 1];
    }

    /** The role {@code target} becomes after one demotion step, or null when that should be a kick instead. */
    public static Role demoted(Role target) {
        return target == GUEST ? null : VALUES[target.ordinal() + 1];
    }

    /** The display name of this rank; the top member role reads as "Leader" inside a faction. */
    public String label(boolean faction) {
        return switch (this) {
            case ADMINISTRATOR -> "Administrator";
            case OWNER -> faction ? "Leader" : "Owner";
            case GUIDE -> "Guide";
            case MEMBER -> "Member";
            case GUEST -> "Guest";
        };
    }
}
