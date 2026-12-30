package dev.lokaa.tyche.core;

import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Works out the dungeon floor from text: screen titles, such as the Croesus run screen, and the sidebar. */
public final class FloorDetector {

    private FloorDetector() {}

    // "Master Mode The Catacombs - Floor VII", "Master Catacombs - Flo VII", "Catacombs - Floor 6", "(M7)"
    private static final Pattern FLOOR = Pattern.compile("\\bF(?:loor|lo|l)?\\.?\\s*([IVX]+|\\d)\\b", Pattern.CASE_INSENSITIVE);
    private static final Pattern SHORT = Pattern.compile("\\b([MF])([1-7])\\b");

    /** The sidebar's location while you are in a dungeon: "The Catacombs (F6)". */
    private static final Pattern SIDEBAR = Pattern.compile("Catacombs \\(([MF][1-7])\\)");

    /** The floor of the dungeon you are in, e.g. "F6", or null when no line of the sidebar names one. */
    public static String fromSidebar(List<String> lines) {
        for (String line : lines) {
            Matcher m = SIDEBAR.matcher(ChestDetector.plain(line));
            if (m.find()) return m.group(1);
        }
        return null;
    }

    /** Returns e.g. "M7" or "F6", or null when the title names no floor. */
    public static String fromTitle(String title) {
        if (title == null) return null;
        String t = title.trim();
        Matcher sm = SHORT.matcher(t);
        if (sm.find()) return sm.group(1).toUpperCase(Locale.ROOT) + sm.group(2);
        if (!t.toLowerCase(Locale.ROOT).contains("catacombs") && !t.toLowerCase(Locale.ROOT).contains("floor")) return null;
        Matcher m = FLOOR.matcher(t);
        if (!m.find()) return null;
        int n = parseNumber(m.group(1));
        if (n < 1 || n > 7) return null;
        boolean master = t.toLowerCase(Locale.ROOT).contains("master");
        return (master ? "M" : "F") + n;
    }

    static int parseNumber(String s) {
        if (s.chars().allMatch(Character::isDigit)) return Integer.parseInt(s);
        int total = 0, prev = 0;
        String u = s.toUpperCase(Locale.ROOT);
        for (int i = u.length() - 1; i >= 0; i--) {
            int v = switch (u.charAt(i)) {
                case 'I' -> 1;
                case 'V' -> 5;
                case 'X' -> 10;
                default -> 0;
            };
            if (v < prev) total -= v;
            else { total += v; prev = v; }
        }
        return total;
    }
}
