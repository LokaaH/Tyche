package dev.lokaa.tyche.core;

import java.util.HexFormat;
import java.util.Locale;

/** Colours as 0xAARRGGBB, and as the "#RRGGBB" they are saved as. */
public final class Argb {

    private Argb() {}

    /** Reads "#4ADE80", "4ade80" or the short "#4d8" as an opaque colour, or returns null. */
    public static Integer parse(String text) {
        if (text == null) return null;
        String t = text.trim();
        if (t.startsWith("#")) t = t.substring(1);
        // By hand, because the menu's own colour is read for most of what is drawn.
        int length = t.length(), rgb = 0;
        if (length != 3 && length != 6) return null;
        for (int i = 0; i < length; i++) {
            char c = t.charAt(i);
            if (!HexFormat.isHexDigit(c)) return null;
            int digit = HexFormat.fromHexDigit(c);
            rgb = length == 3 ? rgb << 8 | digit * 17 : rgb << 4 | digit;
        }
        return 0xFF000000 | rgb;
    }

    public static String hex(int argb) {
        return String.format(Locale.ROOT, "#%06X", argb & 0xFFFFFF);
    }

    /** The colour with that share of its own opacity. */
    public static int fade(int argb, float share) {
        return Math.round((argb >>> 24) * Math.clamp(share, 0, 1)) << 24 | argb & 0xFFFFFF;
    }

    /** The colour with this opacity, from 0 to 1, whatever it had. */
    public static int alpha(int argb, float alpha) {
        return Math.round(255 * Math.clamp(alpha, 0, 1)) << 24 | argb & 0xFFFFFF;
    }

    /** From one colour at 0 to the other at 1. */
    public static int lerp(int from, int to, float share) {
        float t = Math.clamp(share, 0, 1);
        int out = 0;
        for (int shift = 0; shift < 32; shift += 8) {
            int a = from >>> shift & 255, b = to >>> shift & 255;
            out |= Math.round(a + (b - a) * t) << shift;
        }
        return out;
    }

    /** @param hue all three from 0 to 1 */
    public static int hsv(float hue, float saturation, float value) {
        float h = (hue - (float) Math.floor(hue)) * 6, f = h - (float) Math.floor(h);
        float p = value * (1 - saturation), q = value * (1 - saturation * f), t = value * (1 - saturation * (1 - f));
        return switch ((int) h) {
            case 0 -> rgb(value, t, p);
            case 1 -> rgb(q, value, p);
            case 2 -> rgb(p, value, t);
            case 3 -> rgb(p, q, value);
            case 4 -> rgb(t, p, value);
            default -> rgb(value, p, q);
        };
    }

    private static int rgb(float r, float g, float b) {
        return 0xFF000000 | Math.round(r * 255) << 16 | Math.round(g * 255) << 8 | Math.round(b * 255);
    }

    /** Hue, saturation and value of a colour, from 0 to 1. Greys have hue 0. */
    public static float[] toHsv(int argb) {
        float r = (argb >> 16 & 255) / 255f, g = (argb >> 8 & 255) / 255f, b = (argb & 255) / 255f;
        float max = Math.max(r, Math.max(g, b)), range = max - Math.min(r, Math.min(g, b));
        float hue = range == 0 ? 0 : max == r ? (g - b) / range : max == g ? 2 + (b - r) / range : 4 + (r - g) / range;
        return new float[]{(hue < 0 ? hue + 6 : hue) / 6, max == 0 ? 0 : range / max, max};
    }

    /** How light a colour looks, from 0 to 1. */
    public static float lightness(int argb) {
        return ((argb >> 16 & 255) * 0.299f + (argb >> 8 & 255) * 0.587f + (argb & 255) * 0.114f) / 255;
    }

    /** White or near black, whichever reads better on this colour. */
    public static int textOn(int argb) {
        return lightness(argb) > 0.62f ? 0xFF11141B : 0xFFFFFFFF;
    }
}
