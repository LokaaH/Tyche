package dev.lokaa.tyche.client;

import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingContext;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import org.lwjgl.sdl.SDLMouse;

import java.nio.FloatBuffer;

/** Keys, mouse buttons and typing, which the game takes from SDL in this version. There is one of these files for each version. */
public final class GameInput {

    private GameInput() {}

    /** Adds a key that only counts in screens, so it can be the same as one for walking around. */
    static KeyMapping registerScreenKey(String name, int key, KeyMapping.Category category) {
        return KeyMappingHelper.registerKeyMapping(new KeyMapping(name, InputConstants.Type.KEYBOARD, key, category), KeyMappingContext.IN_SCREEN);
    }

    /** Whether a key or mouse button is held right now, whatever is on the screen. */
    static boolean held(InputConstants.Key key) {
        return switch (key.getType()) {
            case KEYBOARD -> !key.equals(InputConstants.UNKNOWN) && InputConstants.isKeyDown(key.getValue());
            case MOUSE -> (SDLMouse.SDL_GetMouseState((FloatBuffer) null, null) & 1 << key.getValue() - 1) != 0;
        };
    }

    /** The letter or digit on the key by the player's own keyboard layout, in lower case, or something else for any other key. */
    public static int letter(KeyEvent event) {
        return event.shortcutKey();
    }

    /** Has the system send what the player types to this screen, with its own typing windows where it has any. */
    public static void startTyping(Screen screen) {
        Minecraft.getInstance().textInputManager().startTextInput(screen);
    }

    public static void stopTyping(Screen screen) {
        Minecraft.getInstance().textInputManager().stopTextInput(screen);
    }
}
