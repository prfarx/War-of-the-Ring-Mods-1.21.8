package dev.reinforcedclaims.mixin;

import net.minecraft.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

import java.util.concurrent.atomic.AtomicInteger;

/**
 * Exposes the counter every entity draws its network id from, so the {@code /clm view} overlay can
 * mint ids for displays it never adds to the world without colliding with a real entity's.
 */
@Mixin(Entity.class)
public interface EntityIdAccessor {

    @Accessor("CURRENT_ID")
    static AtomicInteger reinforcedclaims$currentId() {
        throw new AssertionError("mixin not applied");
    }
}
