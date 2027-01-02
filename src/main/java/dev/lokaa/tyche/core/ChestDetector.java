package dev.lokaa.tyche.core;

import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.function.Supplier;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Decides whether an open chest menu is a reward chest there are odds for, from its title and the names of its items.
 * It is asked again while the menu is open, so a title or contents that arrive late still count.
 */
public final class ChestDetector {

    public static final String BEDROCK = "Bedrock", PAID = "Paid Chest";

    public enum State {
        /** A chest to judge. */
        SUPPORTED,
        /** The title fits, but the items aren't here yet. */
        WAITING,
        /** It has a reward chest's button, but nothing says which chest it is. */
        UNKNOWN,
        /** Anything else. */
        OTHER
    }

    /**
     * @param chest a dungeon chest from "Wood" to "Bedrock", or {@link #PAID}, or null when it isn't one of them
     * @param why   what decided it, for /tyche debug
     */
    public record Result(State state, String chest, String why) {
        public boolean supported() {
            return state == State.SUPPORTED;
        }
    }

    /** Hypixel's dungeon titles are only "Bedrock"; other mods also look for "Bedrock Chest". Kuudra's is "Paid Chest". */
    private static final String WORDS = "wood|gold|diamond|emerald|obsidian|bedrock|paid";
    private static final Pattern EXACT = Pattern.compile("(" + WORDS + ")(?: chest)?", Pattern.CASE_INSENSITIVE);
    private static final Pattern NAMED = Pattern.compile("\\b(" + WORDS + ")\\b", Pattern.CASE_INSENSITIVE);
    /** Kuudra's other chest, which costs nothing and can't be rerolled. */
    private static final Pattern FREE = Pattern.compile("\\bfree\\b", Pattern.CASE_INSENSITIVE);
    /** Titles that nothing but a reward chest has. "Gold" or "Diamond" could be any menu. */
    private static final Set<String> RARE = Set.of("Obsidian", BEDROCK, PAID);

    private ChestDetector() {}

    /** Text as a player reads it: no colour codes or invisible characters, single spaces. */
    public static String plain(String s) {
        if (s == null) return "";
        String t = withoutCodes(s);
        if (isPlain(t)) return t;
        StringBuilder out = new StringBuilder(t.length());
        boolean space = false;
        for (int i = 0, c; i < t.length(); i += Character.charCount(c)) {
            c = t.codePointAt(i);
            if (c <= ' ' || c > '~') {
                int type = Character.getType(c);
                // Invisible formatting characters, and the private ones resource packs draw pictures with.
                if (type == Character.FORMAT || type == Character.PRIVATE_USE) continue;
                if (c >= '\t' && c <= '\r' || type == Character.SPACE_SEPARATOR || type == Character.LINE_SEPARATOR || type == Character.PARAGRAPH_SEPARATOR) {
                    if (!space) out.append(' ');
                    space = true;
                    continue;
                }
            }
            out.appendCodePoint(c);
            space = false;
        }
        return out.toString().trim();
    }

    /** Text without its colour codes: each § and the character after it, unless that begins a new line. */
    static String withoutCodes(String s) {
        int at = s.indexOf('§'), from = 0;
        if (at < 0) return s;
        StringBuilder out = new StringBuilder(s.length());
        while (at >= 0 && at + 1 < s.length()) {
            int code = s.codePointAt(at + 1);
            if (code == '\n' || code == '\r' || code == '\u0085' || code == '\u2028' || code == '\u2029') {
                at = s.indexOf('§', at + 1);
                continue;
            }
            out.append(s, from, at);
            from = at + 1 + Character.charCount(code);
            at = s.indexOf('§', from);
        }
        return out.append(s, from, s.length()).toString();
    }

    /**
     * Whether a text is only printable ASCII with single spaces inside, so that {@link #plain} has nothing to change. Most are,
     * and every name and line of lore in a menu is asked for a few times a second.
     */
    private static boolean isPlain(String s) {
        boolean space = true; // none at the start
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c < ' ' || c > '~' || c == ' ' && space) return false;
            space = c == ' ';
        }
        return !space || s.isEmpty();
    }

    /** Whether an item with this plain name is the button that buys the chest. */
    public static boolean isOpenButton(String name) {
        return name.toLowerCase(Locale.ROOT).contains("open reward chest");
    }

    /**
     * Whether this is the button that takes a Wheel of Fate to reroll the Attribute Shard in one of Kuudra's chests. It has the id of a
     * wheel, which is a drop of these chests too, so only the name tells the two apart. It is there without a wheel in the inventory as well
     * (Lokaa's screenshot, 2 January 2027).
     */
    public static boolean isShardReroll(String name) {
        return plain(name).equalsIgnoreCase("Reroll Shard");
    }

    /**
     * @param title    the screen's title as it is
     * @param names    plain names of the items in the chest part of the menu, "" for one with a blank name
     * @param openLore lore of the "Open Reward Chest" button, read only when the title doesn't settle it
     */
    public static Result detect(String title, List<String> names, Supplier<List<String>> openLore) {
        String t = plain(title);
        Matcher exact = EXACT.matcher(t);
        if (exact.matches()) {
            String chest = chest(exact.group(1));
            if (names.isEmpty()) return new Result(State.WAITING, chest, "the title fits, but the chest is still empty");
            // Any chest can be renamed "Obsidian". Hypixel's menus have buttons or blank panes, a player's storage has neither.
            if (names.stream().anyMatch(n -> isRewardItem(n) || RARE.contains(chest) && isMenuItem(n))) {
                return new Result(State.SUPPORTED, chest, "the title and the menu's buttons fit");
            }
            return new Result(State.OTHER, null, "the title fits, but it has none of a reward chest's buttons");
        }
        if (names.stream().noneMatch(ChestDetector::isOpenButton)) {
            return new Result(State.OTHER, null, "neither the title nor an Open Reward Chest button says reward chest");
        }
        Matcher named = NAMED.matcher(t);
        if (named.find()) return new Result(State.SUPPORTED, chest(named.group(1)), "it has an Open Reward Chest button and the title mentions the chest");
        if (FREE.matcher(t).find()) return new Result(State.OTHER, null, "the free Kuudra chest can't be rerolled");
        if (KuudraKey.asked(openLore.get())) {
            return new Result(State.SUPPORTED, PAID, "it has an Open Reward Chest button that costs a Kuudra Key");
        }
        return new Result(State.UNKNOWN, null, "it has an Open Reward Chest button, but the title names no known chest");
    }

    /** Something only a reward chest has. */
    private static boolean isRewardItem(String name) {
        String n = name.toLowerCase(Locale.ROOT);
        return n.contains("reroll") || isOpenButton(n);
    }

    /** Something every Hypixel menu has and a player's storage doesn't. */
    private static boolean isMenuItem(String name) {
        String n = name.toLowerCase(Locale.ROOT);
        return n.isEmpty() || n.equals("close") || n.equals("go back");
    }

    private static String chest(String word) {
        String w = word.toLowerCase(Locale.ROOT);
        return w.equals("paid") ? PAID : Character.toUpperCase(w.charAt(0)) + w.substring(1);
    }
}
