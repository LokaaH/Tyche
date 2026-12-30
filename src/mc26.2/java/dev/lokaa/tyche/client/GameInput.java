package dev.lokaa.tyche.client;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.platform.Window;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import org.lwjgl.glfw.GLFW;

/** Keys, mouse buttons and typing, which the game takes from GLFW in this version. There is one of these files for each version. */
public final class GameInput {

    private GameInput() {}

    /** Adds a key that only counts in screens, so it can be the same as one for walking around. */
    static KeyMapping registerScreenKey(String name, int key, KeyMapping.Category category) {
        // Several keys of the game can be on one button here without being told so.
        return KeyMappingHelper.registerKeyMapping(new KeyMapping(name, InputConstants.Type.KEYSYM, key, category));
    }

    /** Whether a key or mouse button is held right now, whatever is on the screen. */
    static boolean held(InputConstants.Key key) {
        Window window = Minecraft.getInstance().getWindow();
        return switch (key.getType()) {
            case KEYSYM -> !key.equals(InputConstants.UNKNOWN) && InputConstants.isKeyDown(window, key.getValue());
            case MOUSE -> GLFW.glfwGetMouseButton(window.handle(), key.getValue()) == GLFW.GLFW_PRESS;
            case SCANCODE -> false;
        };
    }

    /** The letter or digit on the key by the player's own keyboard layout, in lower case, or something else for any other key. */
    public static int letter(KeyEvent event) {
        // From here on they are keys such as Escape, the arrows and the number pad, whose codes are letters of other alphabets.
        if (event.key() >= GLFW.GLFW_KEY_ESCAPE) return 0;
        String name = GLFW.glfwGetKeyName(event.key(), event.scancode());
        return Character.toLowerCase(name != null && name.length() == 1 ? name.charAt(0) : event.key());
    }

    /** Has the system send what the player types to this screen, with its own typing windows where it has any. */
    public static void startTyping(Screen screen) {
        Minecraft.getInstance().textInputManager().startTextInput();
    }

    public static void stopTyping(Screen screen) {
        Minecraft.getInstance().textInputManager().stopTextInput();
    }
}
