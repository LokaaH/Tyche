package dev.lokaa.tyche.client;

import dev.lokaa.tyche.core.Argb;

/** The colours that the player picked for the marks on slots, in Menu and Colours. */
final class Marks {

    private Marks() {}

    /** How strongly a colour covers what is behind it: a run in Croesus's list, a chest to open and its line in the panel. */
    static final int RUN = 0x90, CHEST = 0xC0, ROW = 0x50, OUTLINE = 0xFF;

    static int open(int strength) {
        return color(KismetClient.settings().markOpen, strength);
    }

    static int opened(int strength) {
        return color(KismetClient.settings().markOpened, strength);
    }

    static int done(int strength) {
        return color(KismetClient.settings().markDone, strength);
    }

    static int key(int strength) {
        return color(KismetClient.settings().markKey, strength);
    }

    /** Gold, for the chest to reroll first. It comes before anything is opened, so it stands out from the others. */
    static int reroll(int strength) {
        return strength << 24 | 0xFFAA00;
    }

    /** The settings only ever hold colours that can be read. */
    private static int color(String saved, int strength) {
        return strength << 24 | Argb.parse(saved) & 0xFFFFFF;
    }
}
