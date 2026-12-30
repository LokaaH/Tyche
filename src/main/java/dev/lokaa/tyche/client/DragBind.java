package dev.lokaa.tyche.client;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.Minecraft;
import net.minecraft.client.input.KeyEvent;

/** The mouse button or key to hold for dragging what the mod draws on screen. It is set in the menu's settings. */
public final class DragBind {

    private DragBind() {}

    /** The setting that {@link #bound} was read from. */
    private static String name = null;
    private static InputConstants.Key bound = null;

    private static InputConstants.Key bound() {
        String now = KismetClient.settings().dragButton;
        if (now.equals(name)) return bound;
        name = now;
        try {
            bound = InputConstants.getKey(now);
        } catch (IllegalArgumentException e) { // a key that doesn't exist, in a file edited by hand
            bound = InputConstants.Type.MOUSE.getOrCreate(InputConstants.MOUSE_BUTTON_LEFT);
        }
        return bound;
    }

    public static boolean isButton(int button) {
        return bound().getType() == InputConstants.Type.MOUSE && bound().getValue() == button;
    }

    public static boolean isKey(KeyEvent event) {
        return bound().getType() != InputConstants.Type.MOUSE && bound().equals(InputConstants.getKey(event));
    }

    /** As Minecraft's own controls name it, such as "Left Button". */
    public static String shown() {
        return bound().getDisplayName().getString();
    }

    /** How to move something, for the screens that are there for it. */
    public static String hint() {
        return (isButton(InputConstants.MOUSE_BUTTON_LEFT) ? "Drag" : "Hold " + shown()) + " to move, scroll to resize";
    }

    /** Where the mouse is, which a key press doesn't say, in GUI pixels. */
    public static double mouseX() {
        Minecraft mc = Minecraft.getInstance();
        return mc.mouseHandler.getScaledXPos(mc.getWindow());
    }

    public static double mouseY() {
        Minecraft mc = Minecraft.getInstance();
        return mc.mouseHandler.getScaledYPos(mc.getWindow());
    }
}
