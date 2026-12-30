package dev.lokaa.tyche.gametest.mixin;

import com.llamalad7.mixinextras.injector.v2.WrapWithCondition;
import dev.lokaa.tyche.gametest.GameClock;
import net.minecraft.client.Camera;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.extract.LevelExtractor;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(GameRenderer.class)
public class GameRendererMixin {

    /**
     * The world hands over each change once, to the frame that draws it. A frame without pixels would lose the change, and
     * a new world that lost the part around the player never finishes loading. So such a frame leaves the world alone.
     */
    @WrapWithCondition(method = "extract", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/extract/LevelExtractor;extract(Lnet/minecraft/client/DeltaTracker;Lnet/minecraft/client/Camera;F)V"))
    private boolean kismet$layOutWorld(LevelExtractor world, DeltaTracker time, Camera camera, float partialTick) {
        return GameClock.laysOutWorld();
    }
}
