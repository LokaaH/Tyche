package dev.lokaa.tyche.gametest.mixin;

import com.llamalad7.mixinextras.injector.v2.WrapWithCondition;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.renderpearl.api.device.GpuSurface;
import dev.lokaa.tyche.gametest.GameClock;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GameRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Minecraft.class)
public class MinecraftMixin {

    @Inject(method = "runTick", at = @At("HEAD"))
    private void kismet$nextFrame(CallbackInfo ci) {
        GameClock.nextFrame();
    }

    /** Lays out what a frame shows. A screenshot does the same for itself, but not from here. */
    @WrapOperation(method = "renderFrame", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/GameRenderer;extract(Lnet/minecraft/client/DeltaTracker;Z)V"))
    private void kismet$layOut(GameRenderer renderer, DeltaTracker time, boolean ticks, Operation<Void> original) {
        GameClock.layOut(() -> original.call(renderer, time, ticks));
    }

    /** The last step of a frame: by now the game and the mod have laid out all that it shows. Screenshots don't come this way. */
    @WrapWithCondition(method = "renderFrame", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/GameRenderer;render()V"))
    private boolean kismet$drawPixels(GameRenderer renderer) {
        return GameClock.drawsPixels();
    }

    /** Without the window's next picture the game doesn't show the frame either, as when the window is hidden. */
    @WrapWithCondition(method = "renderFrame", at = @At(value = "INVOKE", target = "Lcom/mojang/renderpearl/api/device/GpuSurface;acquireNextTexture()V"))
    private boolean kismet$showPixels(GpuSurface window) {
        return GameClock.drawsPixels();
    }
}
