package dev.lokaa.tyche.core;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * What the High Class Archfiend Helmet did to the chest bought last. Worn, it doubles or deletes each item, and Hypixel says which in a
 * chat line of its own: "JACKPOT! You just DOUBLED a Necron's Handle!" or "WOMP WOMP! You just DELETED a Enchanted Book (Rejuvenate I)!". It does the
 * same to the drops of mobs and other things, so a line counts only right around the purchase and with the name of something in the chest.
 *
 * <p>The lines come before or after the one about the chest, so both are waited for.
 */
final class DoubleOrNothing {

    /** How long before and after the purchase its lines can come. */
    static final long NEAR_MS = 1_000;
    private static final Pattern LINE = Pattern.compile("(?:JACKPOT|WOMP WOMP)! You just (DOUBLED|DELETED) (?:an? )?(.+?)!", Pattern.CASE_INSENSITIVE);
    private static final Pattern AMOUNT = Pattern.compile("^\\d+x\\s+|\\s+x\\d+$");

    /** One of an item's ids and how many there are. Salvaged armor has several. */
    record Part(String tag, double count) {}

    private record Item(ChestReading.ChestItem shown, List<Part> parts) {}

    private record Hit(String name, boolean doubled, long at) {}

    private final TrackerCounts counts;
    private final StackedLines lines = new StackedLines();
    private final List<Hit> hits = new ArrayList<>();
    private List<Item> chest = null;
    private String key;
    private long boughtAt;

    /** @param counts what it corrects */
    DoubleOrNothing(TrackerCounts counts) {
        this.counts = counts;
    }

    /** One line of Hypixel's chat. */
    void chat(String line, long now) {
        if (!line.contains("You just ")) return;
        Matcher m = LINE.matcher(StackedLines.without(line));
        if (!m.matches()) return;
        for (int i = lines.news(line); i > 0; i--) hits.add(new Hit(name(m.group(2)), m.group(1).equalsIgnoreCase("DOUBLED"), now));
    }

    /** Whether two moments are close, in either order. The computer's clock can be set back, and then nothing may wait until it has caught up. */
    private static boolean near(long a, long b) {
        return Math.abs(a - b) <= NEAR_MS;
    }

    /** A chest is bought, and {@link #add} tells what was in it. */
    void bought(String key, long now) {
        settle();
        hits.removeIf(h -> !near(now, h.at));
        chest = new ArrayList<>();
        this.key = key;
        boughtAt = now;
    }

    void add(ChestReading.ChestItem shown, List<Part> parts) {
        chest.add(new Item(shown, parts));
    }

    /** Call it now and then. It corrects the sums once no more lines can come, and returns whether it did. */
    boolean tick(long now) {
        if (chest == null) {
            hits.removeIf(h -> !near(now, h.at));
            return false;
        }
        return !near(now, boughtAt) && settle();
    }

    /** Corrects the sums by the lines that are here, without waiting for more. Returns whether it did. */
    boolean settle() {
        if (chest == null) return false;
        Map<String, int[]> byName = new LinkedHashMap<>();
        for (Hit h : hits) if (near(h.at, boughtAt)) byName.computeIfAbsent(h.name, k -> new int[2])[h.doubled ? 0 : 1]++;
        boolean changed = false;
        for (Map.Entry<String, int[]> e : byName.entrySet()) {
            List<Item> same = chest.stream().filter(i -> isCalled(i.shown, e.getKey())).toList();
            if (same.isEmpty()) continue; // a mob's drop, or some other thing
            // The others may be about a chest whose own line is still to come.
            hits.removeIf(h -> near(h.at, boughtAt) && h.name.equals(e.getKey()));
            int doubled = e.getValue()[0], told = doubled + e.getValue()[1];
            // Two books can have one name. Unless the same happened to all of them, nothing says which was which.
            boolean alike = same.stream().allMatch(i -> i.parts.equals(same.get(0).parts)), all = told == same.size() && (doubled == 0 || doubled == told);
            changed = true;
            if (told > same.size() || !alike && !all) {
                counts.missing(key);
                continue;
            }
            for (int i = 0; i < told; i++) for (Part p : same.get(i).parts) counts.again(key, p.tag, p.count, i < doubled, boughtAt - NEAR_MS);
        }
        chest = null;
        return changed;
    }

    private static boolean isCalled(ChestReading.ChestItem item, String name) {
        // A book's own name is in its lore. The line has both, as "Enchanted Book (Rejuvenate I)".
        String label = ChestEvaluator.label(item), book = label.equals(item.name()) ? "" : label.substring(item.name().length() + 2, label.length() - 1);
        return name(item.name()).equals(name) || !book.isEmpty() && (name(book).equals(name) || name(label).equals(name));
    }

    /** Without colours and amount, to compare. */
    private static String name(String text) {
        return AMOUNT.matcher(ChestDetector.plain(text == null ? "" : text).trim()).replaceAll("").toLowerCase(Locale.ROOT);
    }
}
