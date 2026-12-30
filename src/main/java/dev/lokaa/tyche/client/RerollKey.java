package dev.lokaa.tyche.client;

import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingContext;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.minecraft.client.KeyMapping;
import net.minecraft.resources.Identifier;
import org.lwjgl.sdl.SDLMouse;

import java.nio.FloatBuffer;

/** The key to hold to reroll a chest the panel says DON'T KISMET or OPEN for. It is rebound in Options > Controls > Key Binds. */
public final class RerollKey {

    private RerollKey() {}

    private static KeyMapping key;

    static void register() {
        KeyMapping.Category category = KeyMapping.Category.register(Identifier.fromNamespaceAndPath(KismetClient.MOD_ID, "main"));
        // Only used in screens, so it can share left Ctrl with sprinting.
        // The name is from before the mod was renamed. The game saves the player's own key under it, so it has to stay.
        key = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.kismetcalc.reroll_anyway", InputConstants.Type.KEYBOARD,
                InputConstants.KEY_LCONTROL, category), KeyMappingContext.IN_SCREEN);
    }

    static boolean held() {
        if (key.isDown()) return true;
        // Opening a screen lets go of every key mapping, so one held since before that is asked for directly.
        InputConstants.Key bound = KeyMappingHelper.getBoundKeyOf(key);
        if (bound.getType() == InputConstants.Type.KEYBOARD) return !key.isUnbound() && InputConstants.isKeyDown(bound.getValue());
        // A chest takes every press of a mouse button before the game's key mappings hear of it.
        return bound.getType() == InputConstants.Type.MOUSE && (SDLMouse.SDL_GetMouseState((FloatBuffer) null, null) & 1 << bound.getValue() - 1) != 0;
    }

    /** What to do to reroll anyway, for the blocked message. */
    static String hint() {
        return key.isUnbound() ? "Set a Reroll Anyway key in Controls to override."
                : "Hold " + key.getTranslatedKeyMessage().getString() + " to reroll anyway.";
    }
}
