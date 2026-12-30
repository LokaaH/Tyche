package dev.lokaa.tyche.client;

import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.minecraft.client.KeyMapping;
import net.minecraft.resources.Identifier;

/** The key to hold to reroll a chest the panel says DON'T KISMET or OPEN for. It is rebound in Options > Controls > Key Binds. */
public final class RerollKey {

    private RerollKey() {}

    private static KeyMapping key;

    static void register() {
        KeyMapping.Category category = KeyMapping.Category.register(Identifier.fromNamespaceAndPath(KismetClient.MOD_ID, "main"));
        // Only used in screens, so it can share left Ctrl with sprinting.
        // The name is from before the mod was renamed. The game saves the player's own key under it, so it has to stay.
        key = GameInput.registerScreenKey("key.kismetcalc.reroll_anyway", InputConstants.KEY_LCONTROL, category);
    }

    static boolean held() {
        // Opening a screen lets go of every key mapping, so one held since before that is asked for directly. So is a mouse button,
        // as a chest takes every press of one before the game's key mappings hear of it.
        return key.isDown() || GameInput.held(KeyMappingHelper.getBoundKeyOf(key));
    }

    /** What to do to reroll anyway, for the blocked message. */
    static String hint() {
        return key.isUnbound() ? "Set a Reroll Anyway key in Controls to override."
                : "Hold " + key.getTranslatedKeyMessage().getString() + " to reroll anyway.";
    }
}
