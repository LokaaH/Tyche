package dev.lokaa.tyche.client.mixin;

import dev.lokaa.tyche.client.KismetClient;
import dev.lokaa.tyche.client.Overlay;
import dev.lokaa.tyche.client.RngMeterTracker;
import dev.lokaa.tyche.client.TrackerWatcher;
import net.minecraft.client.multiplayer.MultiPlayerGameMode;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ContainerInput;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Every way to click a slot, by mouse, number key or drop key, passes here before it is sent to the server. */
@Mixin(MultiPlayerGameMode.class)
abstract class MultiPlayerGameModeMixin {

    @Inject(method = "handleContainerInput", at = @At("HEAD"), cancellable = true)
    private void tyche$holdBackReroll(int containerId, int slotId, int button, ContainerInput input, Player player, CallbackInfo ci) {
        if (KismetClient.off()) return;
        if (Overlay.blocksReroll(containerId, slotId)) ci.cancel();
        else {
            TrackerWatcher.onSlotClick(containerId, slotId);
            RngMeterTracker.onSlotClick(containerId, slotId);
        }
    }
}
