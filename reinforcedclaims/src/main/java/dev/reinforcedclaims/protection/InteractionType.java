package dev.reinforcedclaims.protection;

/**
 * A category of block interaction that per-grantee {@link AccessGrant} entries are checked
 * against. {@code PLACE_BREAK} is assigned directly by the break/place call sites and
 * {@code MODIFY_PERMISSIONS} only by the access-editing commands and menus; every other category is
 * derived from the block itself via {@link InteractionClassifier}.
 */
public enum InteractionType {
    PLACE_BREAK,
    CONTAINER,
    DOOR,
    REDSTONE,
    ENDERCHEST,
    OTHER_INTERACT,
    /** Lets a grantee edit the grant list, and reinforce or overlap inside a claim. Never produced by a block interaction. */
    MODIFY_PERMISSIONS
}
