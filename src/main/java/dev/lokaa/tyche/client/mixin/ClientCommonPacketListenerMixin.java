package dev.lokaa.tyche.client.mixin;

import dev.lokaa.tyche.client.ServerTicks;
import net.minecraft.client.multiplayer.ClientCommonPacketListenerImpl;
import net.minecraft.network.protocol.common.ClientboundPingPacket;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** The server's pings are only counted. The game answers them as always. */
@Mixin(ClientCommonPacketListenerImpl.class)
abstract class ClientCommonPacketListenerMixin {

    /** At the end, because the game first moves the packet to its own thread, by leaving this method early. */
    @Inject(method = "handlePing", at = @At("TAIL"))
    private void tyche$countPing(ClientboundPingPacket packet, CallbackInfo ci) {
        ServerTicks.ping(packet.getId());
    }
}
