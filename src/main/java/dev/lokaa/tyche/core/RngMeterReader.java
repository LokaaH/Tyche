package dev.lokaa.tyche.core;

import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Reads RNG meter menus and the chat lines around a dungeon run. Text only, no Minecraft types.
 * Known wording: "Dungeon Score: 489,850/75,000" and "SELECTED" on drops, "Catacombs (F1)" and
 * "You don't have an RNG drop" on the floor list, "RNG METER! Reselected the X for Catacombs - Floor 1!"
 * ("Floor 1 (Master Mode)!" on M1), "You set your Catacombs (M5) RNG Meter to drop X!", "You reset your selected drop for your
 * Catacombs (M5) RNG Meter!" and "Team Score: 305 (S+)" in chat.
 */
public final class RngMeterReader {

    private RngMeterReader() {}

    private static final String NUM = "([\\d,]+(?:\\.\\d+)?[kKmM]?)";
    private static final Pattern SCORE = Pattern.compile("Dungeon Score:?\\s*" + NUM + "\\s*(?:/\\s*" + NUM + ")?", Pattern.CASE_INSENSITIVE);
    private static final Pattern FRACTION = Pattern.compile("(?:^|\\s)" + NUM + "\\s*/\\s*" + NUM + "\\s*$");
    private static final Pattern FLOOR_LINE = Pattern.compile("^Catacombs \\(([FM][1-7])\\)$");
    private static final Pattern FLOOR_MENU = Pattern.compile("Catacombs \\(([FM][1-7])\\) RNG Meter");
    private static final Pattern PAGE = Pattern.compile("\\((\\d)/(\\d)\\)");

    private static final Pattern RUN_TITLE = Pattern.compile("^\\s*(?:Master Mode )?(?:The )?Catacombs - Floor [IVX\\d]+\\s*$");
    private static final Pattern STATS_TITLE = Pattern.compile("^\\s*(?:Master Mode )?(?:The )?Catacombs - .+ Stats\\s*$");
    private static final Pattern TEAM_SCORE = Pattern.compile("^\\s*Team Score: (\\d+) \\((.{1,2})\\)\\s*(?:\\(NEW RECORD!\\))?\\s*$");
    private static final Pattern RESELECTED = Pattern.compile("^\\s*RNG METER! Reselected the (.+) for ((?:Master Mode )?(?:The )?Catacombs - Floor [IVX\\d]+(?: \\(Master Mode\\))?)!.*$");
    private static final Pattern CHOSE = Pattern.compile("^\\s*You set your Catacombs \\(([FM][1-7])\\) RNG Meter to drop (.+)!\\s*$");
    private static final Pattern DESELECTED = Pattern.compile("^\\s*You reset your selected drop for your Catacombs \\(([FM][1-7])\\) RNG Meter!\\s*$");
    private static final Pattern PROFILE = Pattern.compile("^Profile ID: ([0-9a-fA-F-]{32,36})$");

    /** @param unit what one step of the last digit is worth when the menu shortened it, so 100 for "12.3k", else 0 */
    record Amount(double value, double unit) {
        boolean approx() {
            return unit > 0;
        }
    }

    /**
     * One floor as a menu showed it.
     *
     * @param stored   stored score, or null when the menu didn't show it
     * @param selected calculator key, NONE, "?" for a drop outside the loot table, or null when not shown
     * @param page     the page of the floor's menu that was read, from 1
     * @param pages    how many it has
     */
    public record FloorReading(String floor, Double stored, boolean approx, String selected, String selectedName,
                               Map<String, Double> required, int page, int pages) {

        FloorReading withoutSelection() {
            return new FloorReading(floor, stored, approx, null, null, required, page, pages);
        }
    }

    public record RunEnd(String floor, int score, String grade) {}

    public record Reselected(String floor, String item) {}

    /** A drop the player selected in a floor's menu. @param item its name, or null when they deselected it */
    public record Chosen(String floor, String item) {}

    public static String clean(String s) {
        return s == null ? "" : ChestDetector.withoutCodes(s).trim();
    }

    /** "Catacombs RNG Meter", the list of floors. */
    public static boolean isFloorList(String title) {
        return clean(title).equals("Catacombs RNG Meter");
    }

    /** The floor of a "Catacombs (M7) RNG Meter" menu, or null. */
    public static String floorOfMenu(String title) {
        Matcher m = FLOOR_MENU.matcher(clean(title));
        return m.find() ? m.group(1) : null;
    }

    public static boolean isMeterMenu(String title) {
        return isFloorList(title) || floorOfMenu(title) != null;
    }

    /** The button in a floor's menu that deselects its drop, on either page. */
    public static boolean isReset(String name) {
        return clean(name).equalsIgnoreCase("Reset RNG Drop");
    }

    static Amount amount(String text) {
        String t = text.replace(",", "").toLowerCase(Locale.ROOT);
        double mult = t.endsWith("k") ? 1e3 : t.endsWith("m") ? 1e6 : 1;
        if (mult > 1) t = t.substring(0, t.length() - 1);
        int decimals = t.contains(".") ? t.length() - t.indexOf('.') - 1 : 0;
        return new Amount(Double.parseDouble(t) * mult, mult > 1 ? mult / Math.pow(10, decimals) : 0);
    }

    /** The menu shortens what a drop needs, as in "1,309/8k". That says nothing new where it fits the exact number already known. */
    private static boolean news(Amount need, LootTables.Floor floor, String drop, RngMeterState before) {
        if (need == null) return false;
        double known = need.approx() ? (before == null ? new RngMeterState() : before).required(floor.id(), drop) : 0;
        return known <= 0 || Math.abs(known - need.value()) > need.unit();
    }

    /** Reads one floor's menu. Returns null until its drops have arrived. */
    public static FloorReading readFloorMenu(String title, List<ChestReading.ChestItem> items, RngMeterState before) {
        LootTables.Floor floor = LootTables.floor(floorOfMenu(title));
        if (floor == null) return null;
        Amount stored = null;
        String selected = null, selectedName = null;
        Matcher numbered = PAGE.matcher(clean(title));
        boolean next = false, previous = false, sawOldSelection = false;
        Map<String, Double> required = new HashMap<>();
        int drops = 0;
        for (ChestReading.ChestItem ci : items) {
            String name = clean(ci.name());
            if (name.equalsIgnoreCase("Next Page")) next = true;
            if (name.equalsIgnoreCase("Previous Page")) previous = true;
            Amount need = null;
            boolean marked = false;
            for (String line : ci.lore()) {
                String l = clean(line);
                if (l.equals("SELECTED")) marked = true;
                Matcher m = SCORE.matcher(l);
                if (!m.find()) continue;
                Amount a = amount(m.group(1));
                if (stored == null || stored.approx() && !a.approx()) stored = a;
                if (m.group(2) != null) need = amount(m.group(2));
            }
            if (need == null && !marked) continue;
            drops++;
            LootItem it = ChestEvaluator.identify(floor, ci);
            String drop = it == null ? name : it.tag();
            if ((it != null || marked) && news(need, floor, drop, before)) required.put(drop, need.value());
            if (marked) {
                selected = it == null ? "?" : it.key();
                selectedName = it == null ? name : it.name();
            } else if (before != null && before.hasSelection() && (it != null ? it.key() : name).equals(before.chosen())) {
                sawOldSelection = true;
            }
        }
        if (drops == 0) return null;
        // Without a SELECTED drop nothing is selected, unless it could be on the menu's other page.
        int page = previous ? 2 : 1, pages = next || previous ? 2 : 1;
        if (numbered.find()) {
            page = Integer.parseInt(numbered.group(1));
            pages = Integer.parseInt(numbered.group(2));
        }
        if (selected == null && (pages < 2 || sawOldSelection)) selected = "NONE";
        return new FloorReading(floor.id(), stored == null ? null : stored.value(), stored != null && stored.approx(),
                selected, selectedName, required, page, pages);
    }

    /** Reads one entry of the floor list, or null when the item isn't a floor's meter. */
    public static FloorReading readFloorListItem(ChestReading.ChestItem ci) {
        LootTables.Floor floor = null;
        Amount stored = null;
        String selected = null, selectedName = null;
        boolean nextIsDrop = false;
        for (String line : ci.lore()) {
            String l = clean(line);
            Matcher f = FLOOR_LINE.matcher(l);
            if (f.matches()) {
                floor = LootTables.floor(f.group(1));
                continue;
            }
            if (floor == null) continue;
            if (l.startsWith("You don't have an RNG drop")) selected = "NONE";
            if (nextIsDrop && !l.isEmpty()) {
                nextIsDrop = false;
                LootItem it = ChestEvaluator.identify(floor, new ChestReading.ChestItem(null, l, List.of(), 1));
                selected = it == null ? "?" : it.key();
                selectedName = it == null ? l : it.name();
                continue;
            }
            if (l.equals("Selected Drop") || l.equals("Selected Drop:")) nextIsDrop = true;
            Matcher m = SCORE.matcher(l);
            boolean found = m.find();
            if (!found) {
                m = FRACTION.matcher(l);
                found = m.find();
            }
            if (found) {
                Amount a = amount(m.group(1));
                if (stored == null || stored.approx() && !a.approx()) stored = a;
            }
        }
        if (floor == null || stored == null && selected == null) return null;
        return new FloorReading(floor.id(), stored == null ? null : stored.value(), stored != null && stored.approx(),
                selected, selectedName, Map.of(), 1, 1);
    }

    /** Puts a menu reading into the saved state. Returns true when something changed. */
    public static boolean apply(FloorReading r, RngMeterState st) {
        boolean changed = false;
        if (r.stored() != null) {
            // A shortened number ("12.3k") must not replace a more exact one that agrees with it.
            boolean agrees = r.approx() && st.stored > 0 && Math.abs(st.stored - r.stored()) <= Math.max(100, r.stored() * 0.01);
            if (!agrees && st.stored != r.stored()) {
                st.stored = r.stored();
                changed = true;
            }
            if (st.runsSinceMenu != 0) {
                st.runsSinceMenu = 0;
                changed = true;
            }
            if (!st.readSinceRun) {
                st.readSinceRun = true;
                changed = true;
            }
        }
        // A menu with pages says that nothing is selected once none of them shows a selected drop.
        if (r.selected() == null && r.pages() > 1) st.pagesWithout.add(r.page());
        String selected = r.selected() == null && st.selected == null && r.pages() > 1 && st.pagesWithout.size() >= r.pages() ? "NONE" : r.selected();
        if (selected != null && !(selected.equals(st.selected) && java.util.Objects.equals(r.selectedName(), st.selectedName))) {
            st.selected = selected;
            st.selectedName = r.selectedName();
            changed = true;
        }
        if (st.hasSelection() && !java.util.Objects.equals(st.chosen(), st.lastSelected)) {
            st.lastSelected = st.chosen();
            changed = true;
        }
        for (Map.Entry<String, Double> e : r.required().entrySet()) {
            if (!e.getValue().equals(st.required.put(e.getKey(), e.getValue()))) changed = true;
        }
        return changed;
    }

    /** The profile id Hypixel sends in chat when you join SkyBlock, or null. */
    public static String profileId(String message) {
        Matcher m = PROFILE.matcher(clean(message));
        return m.matches() ? m.group(1) : null;
    }

    public static Reselected reselected(String message) {
        Matcher m = RESELECTED.matcher(clean(message));
        // The floor comes from the end of the line only: drop names such as "Fifth Master Star" contain "Master".
        return m.matches() ? new Reselected(FloorDetector.fromTitle(m.group(2)), m.group(1)) : null;
    }

    /** What the player selected or deselected, or null when the line says neither. */
    public static Chosen chosen(String message) {
        String l = StackedLines.without(message);
        Matcher m = CHOSE.matcher(l);
        if (m.matches()) return new Chosen(m.group(1), m.group(2));
        m = DESELECTED.matcher(l);
        return m.matches() ? new Chosen(m.group(1), null) : null;
    }

    /** Follows the end-of-run summary: the floor's title line, then its score. */
    public static final class RunWatcher {
        private String floor;

        /** Returns the finished run on its score line, otherwise null. */
        public RunEnd accept(String message) {
            String l = clean(message);
            if (STATS_TITLE.matcher(l).matches()) {
                floor = null; // /showextrastats repeats the score of a run that was already counted
                return null;
            }
            if (RUN_TITLE.matcher(l).matches()) {
                floor = FloorDetector.fromTitle(l);
                return null;
            }
            Matcher m = TEAM_SCORE.matcher(l);
            if (!m.matches() || floor == null) return null;
            RunEnd end = new RunEnd(floor, Integer.parseInt(m.group(1)), m.group(2));
            floor = null;
            return end;
        }
    }
}
