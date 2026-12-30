package dev.lokaa.tyche.core;

/**
 * The heights at which the mod's font is drawn, in screen pixels. Each has a font definition of its own, so that a letter's pixels fall
 * on the screen's pixels and stay sharp.
 */
public final class TextSizes {

    public static final int SMALLEST = 8, LARGEST = 64;
    /** Up to here there is one for every pixel, and beyond for every second one: a pixel more or less no longer shows there. */
    private static final int EVERY = 32;

    private TextSizes() {
    }

    /** The one nearest to a wanted height. */
    public static int nearest(float pixels) {
        if (pixels > EVERY) return Math.min(LARGEST, Math.round(pixels / 2) * 2);
        return Math.max(SMALLEST, Math.round(pixels));
    }

    /**
     * How much letters of the nearest height are enlarged to get to the wanted one. That is 1, so not at all, unless the wanted height
     * is too small or too large to have one near it.
     */
    public static float enlarged(float pixels) {
        if (pixels < SMALLEST - 0.5f) return pixels / SMALLEST;
        return pixels > LARGEST + 1 ? pixels / LARGEST : 1;
    }

    /** Whether the font has this letter. Others come from the game's own font. */
    public static boolean has(int letter) {
        if (letter < 0x180) return letter >= 0x20 && letter < 0x7F || letter >= 0xA0 && letter != 0xAD && letter != 0x149;
        return switch (letter) {
            case 0x2013, 0x2014, 0x2018, 0x2019, 0x201C, 0x201D, 0x2022, 0x2026, 0x20AC, 0x2190, 0x2191, 0x2192, 0x2193, 0x2212 -> true;
            default -> false;
        };
    }
}
