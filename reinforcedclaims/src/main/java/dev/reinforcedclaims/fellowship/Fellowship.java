package dev.reinforcedclaims.fellowship;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.reinforcedclaims.config.Config;
import net.minecraft.item.Item;
import net.minecraft.util.Uuids;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

/**
 * A named fellowship of players that share access to reinforced blocks.
 *
 * <p>A <strong>faction</strong> is a fellowship an op 4 created with {@code /fs faction}. Its
 * {@link #owner} is the {@link Role#ADMINISTRATOR}, {@link Role#OWNER} becomes a promotable
 * "Leader" role beneath them, and only the Administrator may disband it.
 *
 * @param id              the stable key this fellowship is stored and referred to by
 * @param name            the display name, not unique
 * @param owner           the creator; always a member, implicitly at {@link #topRole()}
 * @param members         every other member, each with their own {@link Role}
 * @param icon            item id shown in menus, or blank for the configured default
 * @param pvpOff          when true, members can't damage each other in combat
 * @param faction         whether this is a faction rather than a plain fellowship
 * @param requiredFaction for a faction, the Middle-earth faction id required to be invited; blank
 *                        for no restriction. See {@link PlayerFactionData}.
 */
public record Fellowship(String id, String name, UUID owner, List<Member> members, String icon, boolean pvpOff,
                         boolean faction, String requiredFaction) {

    /** Characters and length of a fresh id's random suffix. Lowercase, and free of easily-confused glyphs. */
    private static final String ID_ALPHABET = "abcdefghijkmnpqrstuvwxyz23456789";
    private static final int ID_SUFFIX_LENGTH = 6;

    /** A fresh id: the display name, lowercased, plus a random suffix so two fellowships can share a name. */
    public static String freshId(String name) {
        StringBuilder id = new StringBuilder(name.toLowerCase(Locale.ROOT)).append('#');
        for (int i = 0; i < ID_SUFFIX_LENGTH; i++) {
            id.append(ID_ALPHABET.charAt(ThreadLocalRandom.current().nextInt(ID_ALPHABET.length())));
        }
        return id.toString();
    }

    /** A non-owner member and the role they hold. */
    public record Member(UUID id, Role role) {
        public static final Codec<Member> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                Uuids.CODEC.fieldOf("id").forGetter(Member::id),
                Role.CODEC.fieldOf("role").forGetter(Member::role)
        ).apply(instance, Member::new));
    }

    public static final Codec<Fellowship> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            Codec.STRING.fieldOf("id").forGetter(Fellowship::id),
            Codec.STRING.fieldOf("name").forGetter(Fellowship::name),
            Uuids.CODEC.fieldOf("owner").forGetter(Fellowship::owner),
            Member.CODEC.listOf().fieldOf("members").forGetter(Fellowship::members),
            Codec.STRING.optionalFieldOf("icon", "").forGetter(Fellowship::icon),
            Codec.BOOL.optionalFieldOf("pvpOff", false).forGetter(Fellowship::pvpOff),
            Codec.BOOL.optionalFieldOf("faction", false).forGetter(Fellowship::faction),
            Codec.STRING.optionalFieldOf("requiredFaction", "").forGetter(Fellowship::requiredFaction)
    ).apply(instance, Fellowship::new));

    /** A brand-new fellowship with the default icon and PvP left on. */
    public Fellowship(String id, String name, UUID owner, List<Member> members) {
        this(id, name, owner, members, "", false, false, "");
    }

    /** A brand-new faction, {@code administrator} at its head and optionally gated on a faction id. */
    public static Fellowship faction(String id, String name, UUID administrator, String requiredFaction) {
        return new Fellowship(id, name, administrator, new ArrayList<>(), "", false, true, requiredFaction);
    }

    /** Whether this player is in the fellowship. */
    public boolean isMember(UUID id) {
        return roleOf(id) != null;
    }

    /** The rank {@link #owner} holds: Administrator in a faction, Owner in a plain fellowship. */
    public Role topRole() {
        return faction ? Role.ADMINISTRATOR : Role.OWNER;
    }

    /** This player's rank, {@link #topRole()} for the owner, or null if they aren't in it at all. */
    public Role roleOf(UUID id) {
        if (owner.equals(id)) {
            return topRole();
        }
        for (Member m : members) {
            if (m.id().equals(id)) {
                return m.role();
            }
        }
        return null;
    }

    /** How a rank reads in this fellowship — {@link Role#OWNER} is "Leader" inside a faction. */
    public String labelOf(Role role) {
        return role.label(faction);
    }

    /**
     * The same fellowship under a new owner. {@code members} must already reflect the swap. Never
     * used on a faction, whose owner (the Administrator) isn't transferable.
     */
    public Fellowship withOwner(UUID owner, List<Member> members) {
        return new Fellowship(id, name, owner, members, icon, pvpOff, faction, requiredFaction);
    }

    /** The same fellowship under a new display name. The {@link #id} never changes. */
    public Fellowship withName(String name) {
        return new Fellowship(id, name, owner, members, icon, pvpOff, faction, requiredFaction);
    }

    public Fellowship withMembers(List<Member> members) {
        return new Fellowship(id, name, owner, members, icon, pvpOff, faction, requiredFaction);
    }

    public Fellowship withIcon(String icon) {
        return new Fellowship(id, name, owner, members, icon, pvpOff, faction, requiredFaction);
    }

    /** Points a faction at a different Middle-earth faction id, or clears the restriction when blank. */
    public Fellowship withRequiredFaction(String requiredFaction) {
        return new Fellowship(id, name, owner, members, icon, pvpOff, faction, requiredFaction);
    }

    public Fellowship withPvpOff(boolean pvpOff) {
        return new Fellowship(id, name, owner, members, icon, pvpOff, faction, requiredFaction);
    }

    /** The item this fellowship shows as in menus: its own icon, or the configured default. */
    public Item iconItem() {
        return Config.get().fellowshipIcon(icon);
    }
}
