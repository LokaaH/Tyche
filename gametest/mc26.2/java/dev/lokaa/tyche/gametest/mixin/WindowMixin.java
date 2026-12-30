package dev.lokaa.tyche.gametest.mixin;

import com.llamalad7.mixinextras.injector.v2.WrapWithCondition;
import com.mojang.blaze3d.systems.GpuSurface;
import dev.lokaa.tyche.gametest.GameClock;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GameRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Goes with {@link MinecraftMixin}. Drawing a frame differs between the versions of Minecraft, so there is one of these for each. */
@Mixin(Minecraft.class)
public class WindowMixin {

    /** The last step of a frame: by now the game and the mod have laid out all that it shows. Screenshots don't come this way. */
    @WrapWithCondition(method = "renderFrame", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/GameRenderer;render(Lnet/minecraft/client/DeltaTracker;Z)V"))
    private boolean kismet$drawPixels(GameRenderer renderer, DeltaTracker time, boolean ticks) {
        return GameClock.drawsPixels();
    }

    /** Without the window's next picture the game doesn't show the frame either, as when the window is hidden. */
    @WrapWithCondition(method = "renderFrame", at = @At(value = "INVOKE", target = "Lcom/mojang/blaze3d/systems/GpuSurface;acquireNextTexture()V"))
    private boolean kismet$showPixels(GpuSurface window) {
        return GameClock.drawsPixels();
    }
}
