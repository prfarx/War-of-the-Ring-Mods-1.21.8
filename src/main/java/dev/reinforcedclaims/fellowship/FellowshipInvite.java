package dev.reinforcedclaims.fellowship;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.util.Uuids;

import java.util.UUID;

/**
 * A pending invitation to join a {@link Fellowship}. Stored against the invited player (see
 * {@link InviteState}) and only becomes membership once they accept it.
 *
 * @param key         the invited fellowship's {@link Fellowship#id()} — the only thing that
 *                    identifies it, since display names aren't unique
 * @param fellowship  the fellowship's display name at the time the invite was sent, for display only
 * @param inviter     the fellowship owner who sent it
 * @param inviterName the inviter's cached name
 * @param sent        wall-clock time the invite was created
 */
public record FellowshipInvite(String key, String fellowship, UUID inviter, String inviterName, long sent) {

    public static final Codec<FellowshipInvite> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            Codec.STRING.fieldOf("key").forGetter(FellowshipInvite::key),
            Codec.STRING.fieldOf("fellowship").forGetter(FellowshipInvite::fellowship),
            Uuids.CODEC.fieldOf("inviter").forGetter(FellowshipInvite::inviter),
            Codec.STRING.fieldOf("inviterName").forGetter(FellowshipInvite::inviterName),
            Codec.LONG.fieldOf("sent").forGetter(FellowshipInvite::sent)
    ).apply(instance, FellowshipInvite::new));
}
