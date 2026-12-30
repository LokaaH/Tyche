package dev.lokaa.tyche.client.menu;

import dev.lokaa.tyche.client.draw.Icon;
import dev.lokaa.tyche.core.Argb;

import java.util.function.Consumer;

/** Picks a colour: from a square of shades, a bar of hues, a row of ready ones or by typing it. */
final class ColorPicker implements MenuScreen.Popup {

    private static final float W = 156, PAD = 8, SHADES = 74, BAR = 8;
    /** Red, yellow, green, cyan, blue, magenta and red again. Between two of them the hue changes evenly. */
    private static final int[] HUES = {0xFFFF0000, 0xFFFFFF00, 0xFF00FF00, 0xFF00FFFF, 0xFF0000FF, 0xFFFF00FF, 0xFFFF0000};
    /** Ready colours. Most are from the Okabe-Ito set, which stays apart for people who mix up red and green. */
    private static final int[] READY = {0xFF22C55E, 0xFF009E73, 0xFF56B4E9, 0xFF0072B2, 0xFF8E5CF2, 0xFFCC79A7, 0xFFDC2626, 0xFFD55E00, 0xFFE69F00, 0xFFF0E442};

    private final MenuScreen m;
    private final String id;
    private final int start;
    private final float right, anchorY, anchorH;
    private final Consumer<Integer> set;
    private final Runnable save;
    private float hue, saturation, value;

    /**
     * @param start where the reset button goes back to
     * @param right the right edge and {@code anchorY} and {@code anchorH} the height of what it belongs to
     * @param set   called for every new colour, {@code save} when the player lets go
     */
    ColorPicker(MenuScreen m, String id, int color, int start, float right, float anchorY, float anchorH, Consumer<Integer> set, Runnable save) {
        this.m = m;
        this.id = id;
        this.start = start;
        this.right = right;
        this.anchorY = anchorY;
        this.anchorH = anchorH;
        this.set = set;
        this.save = save;
        show(color);
    }

    private void show(int color) {
        float[] hsv = Argb.toHsv(color);
        // Grey and black have no hue, so the last one stays.
        if (hsv[1] > 0 && hsv[2] > 0) hue = hsv[0];
        if (hsv[2] > 0) saturation = hsv[1];
        value = hsv[2];
    }

    private int color() {
        return Argb.hsv(hue, saturation, value);
    }

    private void pick(int color) {
        show(color);
        set.accept(color);
        save.run();
    }

    @Override
    public void draw() {
        var c = m.c;
        float h = PAD * 2 + SHADES + 7 + BAR + 7 + MenuScreen.CONTROL_H + 7 + 11;
        float below = anchorY + anchorH + 3, y = Math.clamp(below + h <= m.winH - 4 ? below : anchorY - 3 - h, 4, Math.max(4, m.winH - h - 4));
        // Where it has no room above or below, it opens at the left of what it belongs to.
        boolean beside = y < anchorY + anchorH && y + h > anchorY;
        float x = Math.clamp(right - W - (beside ? 68 : 0), 6, m.winW - W - 6);
        c.push(0, 0, 1, m.motion.fade(id + ":list", true, 0.1f));
        m.pickerPanel(x, y, W, h);
        float ix = x + PAD, iy = y + PAD, iw = W - PAD * 2;

        c.gradient(ix, iy, iw, SHADES, 3, false, 0xFFFFFFFF, Argb.hsv(hue, 1, 1));
        c.gradient(ix, iy, iw, SHADES, 3, true, 0, 0xFF000000);
        float kx = ix + iw * saturation, ky = iy + SHADES * (1 - value);
        c.fill(kx - 4, ky - 4, 8, 8, 4, 0xFFFFFFFF);
        c.fill(kx - 2.8f, ky - 2.8f, 5.6f, 5.6f, 2.8f, color());
        float sx = ix, sy = iy;
        m.click(id + ":shade", ix, iy, iw, SHADES, () -> m.hold(id + ":shade", () -> {
            saturation = Math.clamp((m.mx - sx) / iw, 0, 1);
            value = 1 - Math.clamp((m.my - sy) / SHADES, 0, 1);
            set.accept(color());
        }, save));

        iy += SHADES + 7;
        c.gradient(ix, iy, iw, BAR, BAR / 2, false, HUES);
        float hx = ix + iw * hue;
        c.fill(hx - 3, iy - 1.5f, 6, BAR + 3, 3, 0xFFFFFFFF);
        c.fill(hx - 1.8f, iy - 0.3f, 3.6f, BAR + 0.6f, 1.8f, Argb.hsv(hue, 1, 1));
        m.click(id + ":hue", ix - 3, iy - 3, iw + 6, BAR + 6, () -> m.hold(id + ":hue", () -> {
            hue = Math.clamp((m.mx - sx) / iw, 0, 0.9999f);
            set.accept(color());
        }, save));

        iy += BAR + 7;
        float middle = iy + MenuScreen.CONTROL_H / 2;
        c.fill(ix, iy, MenuScreen.CONTROL_H, MenuScreen.CONTROL_H, 4, color());
        String hex = Argb.hex(color());
        m.field(id + ":hex", hex, hex, "", ix + MenuScreen.CONTROL_H + 5, middle, iw - MenuScreen.CONTROL_H * 2 - 10, false, text -> {
            Integer typed = Argb.parse(text);
            if (typed == null) return "Use a colour such as #22C55E.";
            pick(typed);
            return null;
        });
        m.iconButton(id + ":start", Icon.RESET, ix + iw - MenuScreen.CONTROL_H, iy, MenuScreen.CONTROL_H, "Back to " + Argb.hex(start), () -> pick(start));

        iy += MenuScreen.CONTROL_H + 7;
        float step = (iw - 11) / (READY.length - 1);
        for (int i = 0; i < READY.length; i++) {
            int ready = READY[i];
            float at = ix + step * i;
            boolean over = m.over(at, iy, 11, 11);
            if (over) c.fill(at - 1.2f, iy - 1.2f, 13.4f, 13.4f, 4, 0xFFFFFFFF);
            c.fill(at, iy, 11, 11, 3, ready);
            m.click(id + ":ready" + i, at, iy, 11, 11, () -> pick(ready));
        }
        c.pop();
    }
}
