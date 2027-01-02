package dev.lokaa.tyche.core;

/**
 * The last button that the mod put in the chat, which a click anywhere in the open chat presses. Only one that stands alone in its line and can't
 * throw anything away: with a Yes and a No, or a button that erases statistics, the player has to aim. Works once, and for a minute or less, so that a
 * click much later does nothing unexpected.
 */
public final class ChatButton {

    /** How long a click anywhere presses it, unless its line says otherwise. */
    public static final long LASTS = 60_000;

    private String command = null;
    private long until = 0;

    /**
     * A line with buttons came into the chat. It replaces the one before in any case, since a click is about the newest line.
     *
     * @param buttons how many it has
     * @param command what its button runs, or null when that has to be aimed at
     * @param lasts   for how long a click anywhere presses it, in milliseconds
     */
    public void shown(int buttons, String command, long lasts, long now) {
        if (buttons == 0) return;
        this.command = buttons == 1 ? command : null;
        until = now + lasts;
    }

    /** The command to run for a click on nothing, or null. It is given out once. */
    public String press(long now) {
        String c = now < until ? command : null;
        clear();
        return c;
    }

    /** The player clicked something in the chat themselves. */
    public void clear() {
        command = null;
    }
}
