package dev.lokaa.tyche.core;

import java.util.HashMap;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * How often a chat line that is new really happened. Chat mods write repeated lines as one with a count, such as "(x3)", "[3]" or "x3".
 * Such a count goes on from the line it takes the place of, so only what it adds is new: a line, then the same one with "(2)" and with
 * "(3)", happened three times and not six. The mod usually hears Hypixel's lines before those mods do, without any count.
 *
 * <p>Each listener needs one of its own and has to give it every line.
 */
final class StackedLines {

    /** Croesus keeps no more runs than this. A count that adds more at once is no count of chests or Kismets. */
    static final int MOST = CroesusRuns.LIMIT;
    /** One to six digits, so not "(x0)", "(x-2)" or a number that doesn't fit. */
    private static final Pattern COUNT = Pattern.compile("(.*\\S) ?(?:\\((?:[x×] ?)?(\\d{1,6})[x×]?\\)|\\[(?:[x×] ?)?(\\d{1,6})[x×]?]| [x×](\\d{1,6}))", Pattern.CASE_INSENSITIVE);

    /** The last count of each line, by its text without it. */
    private final Map<String, Integer> counts = new HashMap<>();

    /** A line without the count that a chat mod put behind it, as a player reads it. */
    static String without(String line) {
        String plain = ChestDetector.plain(line);
        if (!endsLikeCount(plain)) return plain;
        Matcher m = COUNT.matcher(plain);
        return m.matches() && count(m) > 0 ? m.group(1).trim() : plain;
    }

    /** Whether the last character fits {@link #COUNT}. In most chat lines it doesn't, and every line is asked for several times. */
    private static boolean endsLikeCount(String plain) {
        char last = plain.isEmpty() ? ' ' : plain.charAt(plain.length() - 1);
        return last == ')' || last == ']' || last >= '0' && last <= '9';
    }

    private static int count(Matcher m) {
        for (int i = 2; i <= m.groupCount(); i++) if (m.group(i) != null) return Integer.parseInt(m.group(i));
        return 0;
    }

    /**
     * How many times the line happened since it was last told, usually 1. It is 0 for the same line with the same count again, and for
     * a count that can't be right.
     */
    int news(String line) {
        String plain = ChestDetector.plain(line), text = without(plain);
        if (text.equals(plain)) {
            counts.put(text, 1);
            return 1;
        }
        Matcher m = COUNT.matcher(plain);
        int count = m.matches() ? count(m) : 0, before = counts.getOrDefault(text, 0);
        // A lower count than before began anew.
        int news = count >= before ? count - before : count;
        if (news > MOST) return 0;
        counts.put(text, count);
        return news;
    }
}
