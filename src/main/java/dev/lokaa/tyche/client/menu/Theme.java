package dev.lokaa.tyche.client.menu;

import dev.lokaa.tyche.client.TycheClient;
import dev.lokaa.tyche.core.Argb;
import dev.lokaa.tyche.core.Settings;

/** The colours and text sizes of the menu, and of what the mod draws over the game. The ones the player can change are read from the settings every time. */
public final class Theme {

    private Theme() {}

    public static final int TEXT = 0xFFF1F5F9;
    public static final int SOFT = 0xFFCBD5E1;
    public static final int MUTED = 0xFF94A3B8;
    static final int FAINT = 0xFF64748B;
    public static final int GOOD = 0xFF4ADE80;
    public static final int BAD = 0xFFFB7185;
    public static final int WARN = 0xFFFBBF24;

    /** White that is only just there: behind a card, behind a control, for a line and under the mouse. */
    public static final int CARD = 0x0CFFFFFF, WELL = 0x14FFFFFF, LINE = 0x14FFFFFF, EDGE = 0x26FFFFFF, HOVER = 0x0AFFFFFF;
    /** The part of a meter's bar that isn't full yet. */
    public static final int TRACK = 0xFF3A4254;
    /** Lists and boxes that open above the window. */
    static final int POPUP = 0xFF1D2230;
    static final int KNOB = 0xFFFFFFFF;

    public static final float TITLE = 12, NAME = 8.8f, HELP = 7.5f, CONTROL = 7.8f, HEADING = 7.8f;
    /** From one line of help to the next. */
    static final float LINE_STEP = 9.8f;

    public static int accent() {
        Integer c = Argb.parse(TycheClient.settings().menuAccent);
        return c == null ? Argb.parse(Settings.MENU_ACCENT) : c;
    }

    /** The accent for text and thin lines, light enough to read on the dark window. */
    public static int accentText() {
        int c = accent();
        float light = Argb.lightness(c);
        return light >= 0.6f ? c : Argb.lerp(c, 0xFFFFFFFF, (0.6f - light) * 1.4f);
    }

    static int windowTop() {
        return windowTop(TycheClient.settings().menuOpacity / 100f);
    }

    static int windowBottom() {
        return windowBottom(TycheClient.settings().menuOpacity / 100f);
    }

    /** The background's colour at the top, for something with an opacity of its own. */
    public static int windowTop(float opacity) {
        return Argb.alpha(0xFF181C28, opacity);
    }

    public static int windowBottom(float opacity) {
        return Argb.alpha(0xFF10131B, opacity);
    }
}
