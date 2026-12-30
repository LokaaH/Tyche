package dev.lokaa.tyche.core;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.Predicate;

/**
 * A table of the reward chests a player sees, one line for each, to test the loot odds and the cost rule against real chests. It is
 * off unless the player turns it on, and then does nothing at all. The lines go to a CSV file on the player's own computer.
 *
 * <p>A chest is looked at again and again while its menu is open, and its loot can arrive late, so the last look before the menu closes
 * is what counts. Each chest of a run is written once, and once more after its reroll.
 */
public final class ChestLog {

    /** The first line of the file. */
    public static final String HEADER = "time,floor,chest,score,grade,rerolled,quality,treasure_pct,boss_luck,catacombs_box,meter_drop,meter_pct,loot,cost,cost_rule";

    /** What the chest asked for. */
    enum CostRule {
        /** The base cost and what its dearest drop adds. The only one for a chest with less than two drops that add something. */
        FITS("fits"),
        /** It has several of those, and only the dearest one counted. */
        DEAREST("dearest drop only"),
        /** They were all added up. */
        SUM("all drops added up"),
        /** Something in it isn't in its loot table, so it may be what the cost is for. */
        UNKNOWN_LOOT("unknown loot"),
        NONE("no rule explains it");

        final String text;

        CostRule(String text) {
            this.text = text;
        }
    }

    /** A chest as it was last seen, and the run it is from. */
    private record Seen(CroesusRuns.Run run, ChestReading reading, String rerolled) {}

    private final BooleanSupplier on;
    /** Whether the RNG meter of this floor was read. */
    private final Predicate<String> meterRead;
    private final Consumer<String> file;
    /** The chests of the open menu, by {@link #name} and whether they were rerolled. */
    private final Map<String, Seen> open = new LinkedHashMap<>();
    /** What each chest of the run seen last held before a reroll, by {@link #name}. */
    private final Map<String, List<ChestReading.ChestItem>> before = new HashMap<>();
    private CroesusRuns.Run beforeRun;

    /**
     * @param meterRead whether the RNG meter of a floor was read, by its id
     * @param file      takes the lines
     */
    public ChestLog(BooleanSupplier on, Predicate<String> meterRead, Consumer<String> file) {
        this.on = on;
        this.meterRead = meterRead;
        this.file = file;
    }

    /** A dungeon run ended. Notes how full its meter was, which decided the odds of its chests. */
    public void finished(CroesusRuns.Run run, Settings s) {
        if (!on.getAsBoolean() || run == null) return;
        run.meter = meter(run.floor, s);
    }

    /**
     * An open chest, or one that a run's menu at Croesus lists.
     *
     * @param run the run it is from, or null when that isn't known. It could have been written down already then, so it is left out
     */
    public void see(CroesusRuns.Run run, ChestReading chest) {
        if (!on.getAsBoolean() || run == null || run.floor == null || chest.alreadyOpened() || chest.items().isEmpty() || chest.openLore().isEmpty()) return;
        String name = name(chest);
        boolean here = chest.alreadyRerolled() || name.equals(run.rerolledChest);
        if (run != beforeRun) {
            before.clear();
            beforeRun = run;
        }
        if (!here) before.put(name, chest.items());
        // The chat tells of a reroll while the menu still shows the old items.
        else if (!chest.alreadyRerolled() && chest.items().equals(before.get(name))) return;
        String key = name + (here ? "+rerolled" : "");
        if (run.logged != null && run.logged.contains(key)) return;
        open.put(key, new Seen(run, chest, here ? "yes" : run.rerolled && run.rerolledChest == null ? "maybe" : "no"));
    }

    /** The menu closed, or a click is about to change it: writes down what was seen in it. Returns whether there was anything new. */
    public boolean close(Settings s, PriceBook prices, long now, ZoneId zone) {
        if (open.isEmpty()) return false;
        Map<String, Seen> seen = new LinkedHashMap<>(open);
        open.clear();
        if (!on.getAsBoolean()) return false;
        seen.forEach((key, c) -> {
            if (c.run().logged == null) c.run().logged = new ArrayList<>();
            c.run().logged.add(key);
            file.accept(line(c, s, prices, now, zone));
        });
        return true;
    }

    /** "Bedrock", and "Paid" for "Paid Chest". */
    private static String name(ChestReading chest) {
        return chest.title().replaceFirst(" Chest$", "");
    }

    private String meter(String floor, Settings s) {
        if (LootTables.floor(floor) == null || !meterRead.test(floor)) return null;
        Settings.FloorSettings fs = s.floor(floor);
        return "NONE".equals(fs.rngTarget) ? "none 0" : fs.rngTarget + " " + fs.rngPct;
    }

    private String line(Seen c, Settings s, PriceBook prices, long now, ZoneId zone) {
        CroesusRuns.Run run = c.run();
        LootTables.Floor table = LootTables.chest(run.floor, name(c.reading()));
        DropBoosts b = s.boosts;
        boolean box = b.catacombsBox != null && b.echoOfBoxes != null && b.echoOfEchoes != null;
        // A reroll goes by the meter as it is now.
        String meter = c.rerolled().equals("yes") ? meter(run.floor, s) : run.meter;
        String[] drop = meter == null ? new String[]{"", ""} : meter.split(" ");
        List<String> cells = new ArrayList<>();
        cells.add(DateTimeFormatter.ISO_OFFSET_DATE_TIME.format(Instant.ofEpochMilli(now).truncatedTo(ChronoUnit.SECONDS).atZone(zone)));
        cells.add(run.floor);
        cells.add(name(c.reading()));
        cells.add(run.score == null ? "" : String.valueOf(run.score));
        cells.add(run.grade == null ? "" : run.grade);
        cells.add(c.rerolled());
        // Only a chest whose score and boosts are all known has a quality to test.
        cells.add(table == null || run.grade == null || !b.qualityKnown() ? "" : String.valueOf(ChestQuality.quality(table.table(), b, run.grade.equals(ChestQuality.S_PLUS))));
        cells.add(b.treasurePct == null || table == null ? "" : String.valueOf(b.treasurePct));
        cells.add(b.bossLuckTier == null || table == null ? "" : String.valueOf(b.bossLuckTier));
        cells.add(!box || table == null ? "" : String.format(Locale.ROOT, "%.2f", b.catacombsBoxQuality()));
        cells.add(drop[0]);
        cells.add(drop[1]);
        cells.add(String.join("; ", c.reading().items().stream().map(i -> loot(table, i)).toList()));
        Double cost = c.reading().shownCost();
        cells.add(cost == null ? "" : String.format(Locale.ROOT, "%.0f", cost));
        CostRule rule = table == null || cost == null ? null : rule(table, c.reading(), prices.discount());
        cells.add(rule == null ? "" : rule.text);
        return String.join(",", cells.stream().map(ChestLog::cell).toList());
    }

    private static String loot(LootTables.Floor table, ChestReading.ChestItem ci) {
        LootItem known = table == null ? null : ChestEvaluator.identify(table, ci);
        int count = ChestEvaluator.count(ci);
        String name = known != null ? known.name() : ChestEvaluator.label(ci).replaceFirst("\\s+x\\d+$", "");
        return name + (count > 1 ? " x" + count : "");
    }

    /**
     * Which rule a chest's cost follows. Nobody knows yet what several drops that each add to it do together.
     *
     * @param discount whether Mayor Paul's 20% off is on, or null when that isn't known. A cost that only fits the other way counts as well
     */
    static CostRule rule(LootTables.Floor table, ChestReading chest, Boolean discount) {
        List<LootItem> known = new ArrayList<>();
        boolean unknown = false;
        for (ChestReading.ChestItem ci : chest.items()) {
            LootItem it = ChestEvaluator.identify(table, ci);
            String tag = ChestEvaluator.extraTag(ci);
            if (it != null) known.add(it);
            else if (tag == null || !GuaranteedLoot.isEssence(tag) && !GuaranteedLoot.floor(table.table()).shards().contains(tag)) unknown = true;
        }
        double base = table.cost(List.of()), dearest = table.cost(known), sum = table.cost(known, true);
        boolean one = known.stream().filter(it -> it.chestCost() > base).count() < 2;
        double usual = Boolean.TRUE.equals(discount) ? ChestDiscount.FACTOR : 1, other = usual == 1 ? ChestDiscount.FACTOR : 1;
        for (double times : new double[]{usual, other}) {
            if (ChestDiscount.near(chest.shownCost(), dearest * times)) return one ? CostRule.FITS : CostRule.DEAREST;
            if (ChestDiscount.near(chest.shownCost(), sum * times)) return CostRule.SUM;
        }
        return unknown ? CostRule.UNKNOWN_LOOT : CostRule.NONE;
    }

    private static String cell(String text) {
        return text.matches("[^\",\n\r]*") ? text : '"' + text.replace("\"", "\"\"").replaceAll("[\r\n]+", " ") + '"';
    }

    /**
     * What a file of these lines adds up to, in a sentence.
     *
     * @param lines all of them, with the header
     */
    public static String summary(List<String> lines) {
        int chests = 0, dearest = 0, sum = 0, none = 0;
        for (String l : lines) {
            if (l.isBlank() || l.equals(HEADER)) continue;
            chests++;
            if (l.endsWith("," + CostRule.DEAREST.text)) dearest++;
            if (l.endsWith("," + CostRule.SUM.text)) sum++;
            if (l.endsWith("," + CostRule.NONE.text)) none++;
        }
        String out = chests + (chests == 1 ? " chest" : " chests") + " logged.";
        if (dearest + sum > 0) out += " Of " + (dearest + sum) + " with several costly drops, " + dearest + " asked for the dearest only and " + sum + " for all.";
        if (none > 0) out += " No rule explains the cost of " + none + ".";
        return out;
    }
}
