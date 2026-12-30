package dev.lokaa.tyche.gametest.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/** Coflnet counts requests in real time, whatever the game skips, so its limits have to be kept in real time too. */
@Mixin(targets = "dev.lokaa.tyche.price.RateLimit")
public class RateLimitMixin {

    @ModifyVariable(method = {"delay", "take", "pause"}, at = @At("HEAD"), argsOnly = true, ordinal = 0)
    private long kismet$realTime(long now) {
        return System.currentTimeMillis();
    }
}
