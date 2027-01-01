package dev.lokaa.tyche.client;

import dev.lokaa.tyche.client.draw.Canvas;
import dev.lokaa.tyche.client.menu.Theme;
import dev.lokaa.tyche.core.Argb;
import net.minecraft.client.Minecraft;

/** The look that everything the mod draws over the game shares with its menu. */
final class Hud {

    private Hud() {}

    /** Text sizes: a line, a line that only explains, the name of a panel and a verdict. */
    static final float TEXT = 8.4f, SMALL = Theme.HELP, TITLE = 8.8f, HEAD = 9.8f;
    /** A row of the slayers' meters, and how far the first one is. */
    static final float METERS = 8, PROGRESS = 11.5f;
    /** From a panel's edge to its text. */
    static final float PAD = 7;
    /** Least space between a line and what stands at its right. */
    static final float BETWEEN = 12;
    /** How much of the game the panels beside a menu hide. */
    static final float OPACITY = 0.9f;
    /** Below this much background, text gets a shadow. */
    private static final float SHADED = 0.85f;

    /** The scale to draw at for a size that the player picked. At GUI scale 1 the letters would have too few pixels, as in the menu. */
    static double scale(double picked) {
        return picked * (gui() < 2 ? 1.2 : 1);
    }

    /** Screen pixels in one unit of something drawn at this scale. */
    static float density(double scale) {
        return (float) (scale * gui());
    }

    private static double gui() {
        return Minecraft.getInstance().getWindow().getGuiScale();
    }

    /** The colour to draw a line in. {@link Overlay#INDIGO} stands for the accent that the player picked for the menu. */
    static int ink(int color) {
        return color == Overlay.INDIGO ? Theme.accentText() : color;
    }

    /** The line around a panel: the menu's, or a colour that means something. */
    static int edge(int color) {
        return color == Overlay.INDIGO ? Theme.EDGE : Argb.alpha(color, 0.6f);
    }

    /** The line around something that the mouse can move: the accent where it is on it, and more of it while it moves it. */
    static int movable(boolean over, boolean dragging, float opacity) {
        return dragging || over ? Argb.alpha(Theme.accentText(), dragging ? 1 : 0.6f) : Argb.fade(Theme.EDGE, opacity);
    }

    static void panel(Canvas c, float w, float h, float opacity, int edge) {
        c.panel(w, h, Theme.windowTop(opacity), Theme.windowBottom(opacity), edge);
    }

    /** The background of what stays on screen while you play. It is darker than a menu's, because it lets the sky through and its colours would look dull. */
    static void onScreen(Canvas c, float w, float h, float radius, float opacity, int edge) {
        c.panel(w, h, radius, Argb.alpha(0xFF0D0F16, opacity), Argb.alpha(0xFF05060A, opacity), edge);
    }

    /** How strong the shadow of text is over a background this opaque. */
    static float shade(float opacity) {
        return Math.clamp((SHADED - opacity) * 2, 0, 1);
    }

    /** Lighter the more of the game shows behind it, or a colour close to the sky's would be lost there. */
    static int ink(int color, float shade) {
        return Argb.lerp(ink(color), 0xFFFFFFFF, 0.45f * shade);
    }

    /** With a real minus, because a hyphen is easy to miss in small letters. */
    static String amount(String text) {
        return text.startsWith("-") ? "\u2212" + text.substring(1) : text;
    }

    /** Behind a line that stands out, with a bar at its left like the page that is open in the menu. */
    static void band(Canvas c, float x, float y, float w, float h, int color) {
        c.fill(x, y, w, h, 3.5f, Argb.alpha(color, 0.17f));
        c.fill(x, y + h * 0.24f, 2, h * 0.52f, 1, color);
    }

    /** A button as in the menu. {@code picked} fills it with the accent. */
    static void button(Canvas c, String label, float x, float y, float w, float h, boolean picked, boolean over, float shade) {
        if (picked) c.fill(x, y, w, h, 3.5f, Argb.lerp(Theme.accent(), 0xFFFFFFFF, over ? 0.12f : 0));
        else {
            c.framed(x, y, w, h, 3.5f, over ? 0x30FFFFFF : 0x1AFFFFFF, 0.7f, Theme.LINE);
        }
        int ink = picked ? Argb.textOn(Theme.accent()) : over ? Theme.TEXT : Theme.SOFT;
        c.shaded(label, x + (w - c.width(label, Theme.CONTROL, true)) / 2, y + h / 2, Theme.CONTROL, true, ink, picked ? 0 : shade);
    }

    /** What a button's text looks like in chat, "[Open]", without the brackets. */
    static String label(String text) {
        return text.startsWith("[") && text.endsWith("]") ? text.substring(1, text.length() - 1) : text;
    }

    /** An outline around a slot whose item is at x and y. */
    static void slot(Canvas c, float x, float y, float width, int color) {
        c.outline(x - width, y - width, 16 + width * 2, 16 + width * 2, 1 + width, width, color);
    }
}
