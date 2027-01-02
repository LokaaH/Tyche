package dev.lokaa.tyche.core;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Reads the items of Croesus's menus: the runs in his list, and the chests of one run, whose lore lists what is in them.
 * The wording comes from other mods (SkyHanni, Odin, NoammAddons and Skyblocker agree on it). Lokaa's screenshots show the same.
 */
public final class CroesusReader {

    private CroesusReader() {}

    /** How many of a run's chests were opened: none, one so that another costs a key, or all you can. Kuudra has no second one. */
    public enum RunState { UNOPENED, OPENED, DONE }

    private static final Pattern BOOK = Pattern.compile("Enchanted Book \\((.+)\\)");
    /** A shiny drop has the id of the plain one. */
    private static final Pattern SHINY = Pattern.compile("^Shiny ");

    /** "Opened Chest: Wood". SkyHanni knows it with a small c too. */
    static final Pattern OPENED = Pattern.compile("Opened [Cc]hest:(.*)");

    private static final Pattern AMOUNT = Pattern.compile("^\\d+x ");

    /** Ids by the names of every drop in the tables. */
    private static final Map<String, String> IDS = new HashMap<>(), KUUDRA_IDS = new HashMap<>();

    static {
        for (LootTables.Floor f : LootTables.tables()) {
            for (LootItem it : f.items()) {
                // Both Spirit Pets have one name, so the chest's own table has to tell which it is.
                if (it.market() == LootItem.Market.NONE || it.tag().startsWith("PET_")) continue;
                IDS.putIfAbsent(ChestEvaluator.norm(it.name()), it.tag());
                for (String alias : it.aliases()) IDS.putIfAbsent(ChestEvaluator.norm(alias), it.tag());
            }
        }
        for (KuudraTables.Tier tier : KuudraTables.all().values()) {
            for (List<KuudraTables.SlotItem> slot : List.of(tier.slot1(), tier.slot2(), tier.dyes())) {
                for (KuudraTables.SlotItem it : slot) {
                    if (it.tag().isEmpty()) continue;
                    KUUDRA_IDS.putIfAbsent(ChestEvaluator.norm(AMOUNT.matcher(it.name()).replaceFirst("")), it.tag());
                    for (String alias : it.aliases()) KUUDRA_IDS.putIfAbsent(ChestEvaluator.norm(alias), it.tag());
                }
            }
        }
    }

    /**
     * The state of a run in Croesus's list, or null when the item isn't a run.
     *
     * @param name plain name: "The Catacombs", "Master Mode The Catacombs" or "Kuudra's Hollow"
     * @param lore plain lore lines
     */
    public static RunState state(String name, List<String> lore) {
        if (name.startsWith("Kuudra")) {
            // It has no line for a run without an opened chest.
            boolean done = lore.stream().anyMatch(l -> OPENED.matcher(l).matches() || l.equals("No more chests to open!"));
            return done ? RunState.DONE : RunState.UNOPENED;
        }
        RunState state = null;
        for (String line : lore) {
            if (line.equals("No more chests to open!")) return RunState.DONE;
            if (OPENED.matcher(line).matches()) state = RunState.OPENED;
            else if (state == null && line.equals("No chests opened yet!")) state = RunState.UNOPENED;
        }
        return state;
    }

    /**
     * A reward chest in a run's menu, or null when the item is something else or doesn't list its contents yet. An opened
     * chest may no longer list any.
     *
     * @param name plain name, "Bedrock"
     * @param lore plain lore lines: "Contents", a line for each item, a blank one, and the cost
     */
    public static ChestReading chest(String name, List<String> lore) {
        String chest = TrackerText.chest(name);
        return chest == null ? null : read(chest, lore, IDS);
    }

    /** The same for a Kuudra run's menu, whose chests are "Free Chest" and "Paid Chest". */
    public static ChestReading kuudraChest(String name, List<String> lore) {
        if (!TrackerText.isKuudraChest(name)) return null;
        boolean paid = ChestDetector.plain(name).toLowerCase(Locale.ROOT).startsWith("paid");
        return read(paid ? ChestDetector.PAID : "Free Chest", lore, KUUDRA_IDS);
    }

    private static ChestReading read(String chest, List<String> lore, Map<String, String> ids) {
        OpenCost cost = OpenCost.read(lore);
        List<ChestReading.ChestItem> items = new ArrayList<>();
        int at = lore.indexOf("Contents");
        if (at >= 0) {
            for (String line : lore.subList(at + 1, lore.size())) {
                if (line.isBlank() || line.equals("Cost")) break;
                items.add(item(line, ids));
            }
        }
        if (items.isEmpty() && !cost.opened()) return null;
        return new ChestReading(chest, items, cost.coins(), cost.key(), false, false, cost.opened(), lore, false, cost.tooLow());
    }

    /** An item as the chest itself would show it, from its line in the lore. */
    private static ChestReading.ChestItem item(String line, Map<String, String> ids) {
        String name = SHINY.matcher(line).replaceFirst("");
        Matcher book = BOOK.matcher(name);
        if (book.matches()) return new ChestReading.ChestItem(ids.get(ChestEvaluator.norm(book.group(1))), "Enchanted Book", List.of(book.group(1)), 1);
        return new ChestReading.ChestItem(ids.get(ChestEvaluator.norm(name)), name, List.of(), 1);
    }
}
