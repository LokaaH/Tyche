package dev.lokaa.tyche.testkit;

import com.mojang.authlib.GameProfile;
import net.fabricmc.fabric.api.entity.FakePlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundPlayerInfoRemovePacket;
import net.minecraft.network.protocol.game.ClientboundPlayerInfoUpdatePacket;
import net.minecraft.server.level.ServerPlayer;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;

/** The Dungeon Hub's part of Hypixel's tab list. Its lines are the names of players who don't exist. */
final class TabList {

    private TabList() {}

    private static final int LINES = 3;

    static void hub(ServerPlayer player, int unclaimed) {
        hide(player);
        List<String> lines = List.of("Info", "Area: Dungeon Hub", " Unclaimed chests: " + unclaimed);
        for (int i = 0; i < LINES; i++) {
            String line = lines.get(i);
            ServerPlayer entry = new FakePlayer(player.level(), new GameProfile(id(i), "!A-" + i)) {
                @Override
                public Component getTabListDisplayName() {
                    return Component.literal(line);
                }
            };
            player.connection.send(ClientboundPlayerInfoUpdatePacket.createPlayerInitializing(List.of(entry)));
        }
    }

    static void hide(ServerPlayer player) {
        player.connection.send(new ClientboundPlayerInfoRemovePacket(List.of(id(0), id(1), id(2))));
    }

    private static UUID id(int line) {
        return UUID.nameUUIDFromBytes(("kismet_kit tab " + line).getBytes(StandardCharsets.UTF_8));
    }
}
