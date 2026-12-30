package dev.lokaa.tyche.client;

import com.mojang.blaze3d.platform.InputConstants;
import dev.lokaa.tyche.core.ChatButton;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenMouseEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.gui.screens.Screen;

/** With the chat open, a left click on nothing presses the mod's last button there, so that nobody has to aim at it. */
final class ClickAnywhere {

    static final ChatButton LAST = new ChatButton();

    private ClickAnywhere() {}

    static void init() {
        ScreenEvents.AFTER_INIT.register((client, screen, width, height) -> {
            if (!(screen instanceof ChatScreen)) return;
            ScreenMouseEvents.afterMouseClick(screen).register((s, click, consumed) -> {
                if (click.button() != InputConstants.MOUSE_BUTTON_LEFT) return consumed;
                if (!consumed) return press(s);
                // A command in the chat closes it, so the player pressed a button on their own.
                if (Minecraft.getInstance().gui.screen() != s) LAST.clear();
                return true;
            });
        });
    }

    /** Returns whether there was a button to press. A message being typed is left alone, because running the command would close the chat. */
    private static boolean press(Screen chat) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || !KismetClient.settings().clickAnywhere) return false;
        for (var child : chat.children()) if (child instanceof EditBox box && !box.getValue().isBlank()) return false;
        String command = LAST.press(System.currentTimeMillis());
        if (command == null) return false;
        mc.gui.setScreen(null);
        mc.player.connection.sendCommand(command.substring(1));
        return true;
    }
}
