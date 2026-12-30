package dev.lokaa.tyche.gametest.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import dev.lokaa.tyche.testclock.TestClock;
import net.minecraft.util.Util;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Minecraft's own clock, which its client and server tick by. */
@Mixin(Util.class)
public class UtilMixin {

    @ModifyReturnValue(method = "getNanos", at = @At("RETURN"))
    private static long kismet$skipIdleTime(long nanos) {
        return nanos + TestClock.skipped();
    }
}
