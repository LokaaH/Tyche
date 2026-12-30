package dev.lokaa.tyche.client;

import com.mojang.brigadier.CommandDispatcher;
import dev.lokaa.tyche.core.Shortcuts;
import net.fabricmc.fabric.api.client.command.v2.ClientCommands;
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource;

/**
 * /dh, /f1-/f7, /m1-/m7 and /t1-/t5. Each sends the command it stands for to the server when you type it.
 * With the setting off they go to the server as typed, as if the mod didn't have them.
 */
final class ShortcutCommands {

    private ShortcutCommands() {}

    static void register(CommandDispatcher<FabricClientCommandSource> d) {
        Shortcuts.all().forEach((shortcut, command) ->
                d.register(ClientCommands.literal(shortcut).requires(s -> KismetClient.settings().shortcuts).executes(c -> {
                    c.getSource().getPlayer().connection.sendCommand(command);
                    return 1;
                })));
    }
}
