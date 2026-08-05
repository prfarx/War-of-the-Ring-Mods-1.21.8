package dev.reinforcedclaims.mixin;

import dev.reinforcedclaims.util.ProtectionView;
import net.minecraft.block.BlockState;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Feeds block changes to the {@code /clm view} overlay, which redraws on demand rather than on a
 * timer and so has to hear when the world a viewer is looking at moves. Fabric has no block-change
 * event; {@code updateListeners} is the point vanilla itself decides a change is worth telling
 * clients about, which is exactly the set the overlay cares about.
 */
@Mixin(ServerWorld.class)
public abstract class ServerWorldMixin {

    @Inject(method = "updateListeners", at = @At("TAIL"))
    private void reinforcedclaims$scheduleOverlayRedraw(BlockPos pos, BlockState oldState, BlockState newState,
                                                        int flags, CallbackInfo ci) {
        ProtectionView.invalidate((ServerWorld) (Object) this, pos);
    }
}
