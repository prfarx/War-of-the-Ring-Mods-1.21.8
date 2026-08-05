package dev.reinforcedclaims.mixin.middleearth;

import net.sevenstars.middleearth.resources.StateSaverAndLoader;
import net.sevenstars.middleearth.resources.persistent_datas.PlayerData;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

import java.util.HashMap;
import java.util.UUID;

/**
 * Exposes the UUID-keyed player map behind the Middle-earth mod's save state, since its own public
 * accessor takes a {@code PlayerEntity} and can't answer for offline players. Read-only: the other
 * mod owns this data.
 */
@Mixin(StateSaverAndLoader.class)
public interface StateSaverAndLoaderAccessor {

    @Accessor("players")
    HashMap<UUID, PlayerData> reinforcedclaims$players();
}
