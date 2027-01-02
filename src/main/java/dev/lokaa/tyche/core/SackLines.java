package dev.lokaa.tyche.core;

import java.util.Collection;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * What Hypixel tells of one item in the sacks: in their menu, and in the chat when something went in or out. The chat comes late and sums up
 * the seconds before it.
 */
final class SackLines {

    /** What a message covers when it doesn't say. */
    static final int DEFAULT_WINDOW_S = 30;
    /** A message's seconds are rounded, and it takes a moment to arrive. */
    static final int SLACK_S = 2;

    private static final Pattern STORED = Pattern.compile("Stored: ([\\d,]{1,10}) ?/.*");
    /** "[Sacks] +3 items, -1 item. (Last 30s.)" */
    private static final Pattern CHAT = Pattern.compile("\\[Sacks] .*?(?:\\(Last (\\d{1,4})s\\.?\\).*)?");

    private final String item;
    /** "+3 Kismet Feather (Dungeon Sack)", a line of what that message shows when hovered. */
    private final Pattern change;

    SackLines(String item) {
        this.item = item;
        change = Pattern.compile("([+-])([\\d,]{1,10}) " + item + "(?: \\(.*\\))?");
    }

    /** How many are in the sack, by an item of its menu: its plain name and lore. Null for any other item. */
    Integer stored(String name, List<String> lore) {
        if (!name.equals(item)) return null;
        for (String line : lore) {
            Matcher m = STORED.matcher(line);
            if (m.matches()) return number(m.group(1));
        }
        return null;
    }

    /** @param seconds how long before the message they went in and out */
    record Change(int in, int out, int seconds) {}

    /**
     * What a chat line says, or null when it isn't about the sacks.
     *
     * @param hovers what its parts show when hovered, each only once
     */
    Change change(String line, Collection<String> hovers) {
        Matcher m = CHAT.matcher(ChestDetector.plain(line));
        if (!m.matches()) return null;
        int in = 0, out = 0;
        for (String hover : hovers) {
            for (String l : hover.split("\n")) {
                Matcher c = change.matcher(ChestDetector.plain(l));
                if (!c.matches()) continue;
                if (c.group(1).equals("-")) out += number(c.group(2));
                else in += number(c.group(2));
            }
        }
        return new Change(in, out, m.group(1) == null ? DEFAULT_WINDOW_S : Integer.parseInt(m.group(1)));
    }

    static int number(String digits) {
        String plain = digits.replace(",", "");
        return plain.isEmpty() ? 0 : (int) Math.min(1_000_000, Long.parseLong(plain));
    }
}
