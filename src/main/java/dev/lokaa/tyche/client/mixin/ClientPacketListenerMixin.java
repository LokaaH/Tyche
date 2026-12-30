package dev.lokaa.tyche.client.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import dev.lokaa.tyche.client.SoundWatcher;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.protocol.game.ClientboundSoundEntityPacket;
import net.minecraft.network.protocol.game.ClientboundSoundPacket;
import org.spongepowered.asm.mixin.Mixin;

/** Every sound the server plays arrives here. They are only noted, never changed or held back. */
@Mixin(ClientPacketListener.class)
abstract class ClientPacketListenerMixin {

    @WrapMethod(method = "handleSoundEvent")
    private void tyche$noteSound(ClientboundSoundPacket packet, Operation<Void> original) {
        SoundWatcher.server(packet.getSound(), packet.getVolume(), packet.getPitch(), () -> original.call(packet));
    }

    @WrapMethod(method = "handleSoundEntityEvent")
    private void tyche$noteEntitySound(ClientboundSoundEntityPacket packet, Operation<Void> original) {
        SoundWatcher.server(packet.getSound(), packet.getVolume(), packet.getPitch(), () -> original.call(packet));
    }
}
