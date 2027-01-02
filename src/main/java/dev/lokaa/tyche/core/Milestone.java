package dev.lokaa.tyche.core;

import java.util.Locale;

/**
 * The class milestone that a run's reward chests take. Below it the game shows them all the same, with what is in them and even the
 * feather, but opens none. The milestone is reached in the run, so nothing changes that afterwards.
 */
public final class Milestone {

    private Milestone() {}

    /** What the panel says of such a chest. */
    public static final String TOO_LOW = "Can't open: class milestone too low";

    /** What the chest's lore says below its cost. */
    private static final String LORE = "class milestone too low";
    /** What a click on it is answered with. */
    private static final String REFUSED = "The class milestone you reached in the dungeon is too low to be qualified for rewards!";

    /** Whether this plain line of a chest's lore says that it can't be opened. */
    static boolean inLore(String line) {
        return line.toLowerCase(Locale.ROOT).contains(LORE);
    }

    /** Whether this chat line says it. Players' own messages start with their name, so they never match. */
    public static boolean refused(String line) {
        return StackedLines.without(line).equals(REFUSED);
    }
}
