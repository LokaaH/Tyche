package dev.lokaa.tyche.core;

import com.google.gson.Gson;
import dev.lokaa.tyche.config.LineFile;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ChestLogTest {

    private static final long NOW = 1_800_000_000_000L;

    private final Settings s = new Settings().normalise();
    private final PriceBook prices = new PriceBook();
    private final CroesusRuns runs = new CroesusRuns();
    private final List<String> file = new ArrayList<>();
    private boolean meterRead = true;
    private final ChestLog log = new ChestLog(() -> s.chestLog, f -> meterRead, file::add);

    @BeforeEach
    void aRunJustEnded() {
        runs.finished("M7", 305, "S+", NOW);
    }

    private static ChestReading.ChestItem item(String id, String name) {
        return new ChestReading.ChestItem(id, name, List.of(), 1);
    }

    private static ChestReading chest(String title, Double cost, boolean rerolled, ChestReading.ChestItem... loot) {
        return new ChestReading(title, List.of(loot), cost, false, true, rerolled, false, List.of("Open Reward Chest"));
    }

    private static final ChestReading.ChestItem RECOMB = item("RECOMBOBULATOR_3000", "Recombobulator 3000");

    /** The cost the loot table gives for these drops. */
    private static double cost(String... tags) {
        LootTables.Floor bedrock = LootTables.chest("M7", "Bedrock");
        return bedrock.cost(bedrock.items().stream().filter(i -> List.of(tags).contains(i.tag())).toList());
    }

    private boolean close() {
        return log.close(s, prices, NOW, ZoneOffset.UTC);
    }

    private String cell(String line, String column) {
        return line.split(",", -1)[List.of(ChestLog.HEADER.split(",")).indexOf(column)];
    }

    // ---- off unless the player turns it on ----

    @Test
    void itIsOffForNewAndForExistingPlayers() {
        assertFalse(new Settings().chestLog);
        assertFalse(new Settings().normalise().chestLog);
        assertFalse(new Gson().fromJson("{\"enabled\": true, \"countEssence\": false}", Settings.class).normalise().chestLog, "a config from before the log");
    }

    @Test
    void whileItIsOffNothingIsRecordedAndThereIsNoFile(@TempDir Path dir) throws Exception {
        Path csv = dir.resolve("tyche-chests.csv");
        LineFile lines = new LineFile(csv, ChestLog.HEADER);
        ChestLog real = new ChestLog(() -> s.chestLog, f -> meterRead, lines::add);
        String before = new Gson().toJson(runs);
        real.finished(runs.open(), s);
        for (boolean rerolled : new boolean[]{false, true}) {
            real.see(runs.open(), chest("Bedrock", 2_000_000.0, rerolled, RECOMB));
            assertFalse(real.close(s, prices, NOW, ZoneOffset.UTC));
        }
        assertTrue(lines.flush());
        assertEquals(before, new Gson().toJson(runs), "nothing is noted with the run either");
        assertTrue(lines.read().isEmpty());
        try (var files = Files.list(dir)) {
            assertEquals(0, files.count());
        }

        // Chests seen while it was off stay out of it once it is on, and one seen just before it was turned off as well.
        s.chestLog = true;
        assertFalse(real.close(s, prices, NOW, ZoneOffset.UTC));
        real.see(runs.open(), chest("Bedrock", 2_000_000.0, false, RECOMB));
        s.chestLog = false;
        assertFalse(real.close(s, prices, NOW, ZoneOffset.UTC));
        s.chestLog = true;
        assertFalse(real.close(s, prices, NOW, ZoneOffset.UTC));
        assertTrue(lines.flush());
        assertFalse(Files.exists(csv));

        real.see(runs.open(), chest("Bedrock", 2_000_000.0, false, RECOMB));
        assertTrue(real.close(s, prices, NOW, ZoneOffset.UTC));
        assertEquals(2, lines.read().size(), "the header and the chest");
    }

    // ---- what is written ----

    @Test
    void aLineHasTheRunTheBoostsTheLootAndTheCost() {
        s.chestLog = true;
        s.boosts.treasurePct = 10;
        s.boosts.bossLuckTier = 4;
        s.boosts.catacombsBox = s.boosts.echoOfBoxes = s.boosts.echoOfEchoes = 0;
        s.floor("M7").rngTarget = "NECRON_HANDLE";
        s.floor("M7").rngPct = 40;
        log.finished(runs.open(), s);
        s.floor("M7").rngPct = 55; // the run's own score is added after its chests were decided
        log.see(runs.open(), chest("Bedrock", null, false, RECOMB)); // the button's cost comes a moment later
        double cost = cost("RECOMBOBULATOR_3000");
        log.see(runs.open(), chest("Bedrock", cost, false, RECOMB, new ChestReading.ChestItem("ESSENCE_WITHER", "Wither Essence", List.of(), 90)));
        assertTrue(file.isEmpty(), "it waits until the menu closes");
        assertTrue(close());
        assertEquals(1, file.size());
        String line = file.get(0);
        assertEquals("2027-01-15T08:00:00Z", cell(line, "time"));
        assertEquals("M7", cell(line, "floor"));
        assertEquals("Bedrock", cell(line, "chest"));
        assertEquals("305", cell(line, "score"));
        assertEquals("S+", cell(line, "grade"));
        assertEquals("no", cell(line, "rerolled"));
        assertEquals(String.valueOf(ChestQuality.quality("M7", s.boosts, true)), cell(line, "quality"));
        assertEquals("10", cell(line, "treasure_pct"));
        assertEquals("4", cell(line, "boss_luck"));
        assertEquals("NECRON_HANDLE", cell(line, "meter_drop"));
        assertEquals("40", cell(line, "meter_pct"));
        assertTrue(cell(line, "loot").startsWith("Recombobulator 3000; Wither Essence x90"), line);
        assertEquals(String.format("%.0f", cost), cell(line, "cost"));
        assertEquals("fits", cell(line, "cost_rule"));
        assertEquals(ChestLog.HEADER.split(",").length, line.split(",", -1).length);
    }

    @Test
    void whatIsNotKnownStaysEmpty() {
        s.chestLog = true;
        runs.finished("M7", null, null, NOW);
        meterRead = false;
        log.finished(runs.open(), s);
        log.see(runs.open(), chest("Bedrock", 2_000_000.0, false, RECOMB));
        close();
        for (String column : List.of("score", "grade", "quality", "treasure_pct", "boss_luck", "catacombs_box", "meter_drop", "meter_pct"))
            assertEquals("", cell(file.get(0), column), column);
    }

    @Test
    void eachChestIsWrittenOnceAndOnceMoreAfterItsReroll() {
        s.chestLog = true;
        for (int look = 0; look < 3; look++) {
            log.see(runs.open(), chest("Bedrock", 2_000_000.0, false, RECOMB));
            log.see(runs.open(), chest("Obsidian", 1_000_000.0, false, RECOMB));
            close();
        }
        assertEquals(2, file.size());
        // The game saves and loads the runs in between.
        CroesusRuns loaded = new Gson().fromJson(new Gson().toJson(runs), CroesusRuns.class).normalise();
        loaded.open(loaded.runs().get(0));
        log.see(loaded.open(), chest("Bedrock", 2_000_000.0, false, RECOMB));
        assertFalse(close());

        runs.rerolled("Bedrock");
        log.see(runs.open(), chest("Bedrock", 2_000_000.0, true, item("NECRON_HANDLE", "Necron's Handle")));
        close();
        log.see(runs.open(), chest("Bedrock", 2_000_000.0, true, item("NECRON_HANDLE", "Necron's Handle")));
        assertFalse(close());
        assertEquals(3, file.size());
        assertEquals("yes", cell(file.get(2), "rerolled"));

        // Another run's chests are new.
        runs.finished("M7", 300, "S+", NOW);
        log.see(runs.open(), chest("Bedrock", 2_000_000.0, false, RECOMB));
        assertTrue(close());
    }

    @Test
    void aChestOfAnUnknownRunOrWithoutLootIsLeftOut() {
        s.chestLog = true;
        log.see(null, chest("Bedrock", 2_000_000.0, false, RECOMB));
        log.see(runs.open(), chest("Bedrock", 2_000_000.0, false));
        log.see(runs.open(), new ChestReading("Bedrock", List.of(RECOMB), null, false, false, false, true, List.of("Already opened")));
        assertFalse(close());
        assertTrue(file.isEmpty());
    }

    @Test
    void aNameWithACommaOrAQuoteStaysOneCell() {
        s.chestLog = true;
        log.see(runs.open(), chest("Bedrock", 2_000_000.0, false, item("ODD", "A \"rare\", odd thing")));
        close();
        assertTrue(file.get(0).contains("\"A \"\"rare\"\", odd thing\""), file.get(0));
    }

    // ---- the rule for the cost ----

    @Test
    void theCostIsHeldAgainstEachRule() {
        LootTables.Floor bedrock = LootTables.chest("M7", "Bedrock");
        double base = bedrock.cost(List.of());
        List<LootItem> dear = bedrock.items().stream().filter(i -> i.chestCost() > base && ChestEvaluator.identify(bedrock, item(i.tag(), i.name())) == i).limit(2).toList();
        ChestReading.ChestItem a = item(dear.get(0).tag(), dear.get(0).name()), b = item(dear.get(1).tag(), dear.get(1).name());
        double most = Math.max(dear.get(0).chestCost(), dear.get(1).chestCost()), sum = dear.get(0).chestCost() + dear.get(1).chestCost() - base;
        assertEquals("fits", rule(bedrock, base, null));
        assertEquals("fits", rule(bedrock, dear.get(0).chestCost(), null, a));
        assertEquals("dearest drop only", rule(bedrock, most, null, a, b));
        assertEquals("all drops added up", rule(bedrock, sum, null, a, b));
        // 20% off with Mayor Paul, whether the mod knows about him or not.
        assertEquals("dearest drop only", rule(bedrock, most * 0.8, true, a, b));
        assertEquals("all drops added up", rule(bedrock, sum * 0.8, null, a, b));
        assertEquals("no rule explains it", rule(bedrock, most * 1.5 + 123_456, false, a, b));
        assertEquals("unknown loot", rule(bedrock, most * 1.5 + 123_456, false, a, b, item("NEW_THING", "New Thing")));
        assertEquals("no rule explains it", rule(bedrock, base * 1.5, false, item("ESSENCE_WITHER", "Wither Essence")), "essence costs nothing");
    }

    private static String rule(LootTables.Floor table, double cost, Boolean discount, ChestReading.ChestItem... loot) {
        return ChestLog.rule(table, chest(table.chestName(), cost, false, loot), discount).text;
    }

    @Test
    void theSummaryPointsOutCostsThatNothingExplains() {
        assertEquals("0 chests logged.", ChestLog.summary(List.of()));
        assertEquals("1 chest logged.", ChestLog.summary(List.of(ChestLog.HEADER, "x,fits")));
        assertEquals("4 chests logged. Of 2 with several costly drops, 1 asked for the dearest only and 1 for all. No rule explains the cost of 1.",
                ChestLog.summary(List.of(ChestLog.HEADER, "x,fits", "x,dearest drop only", "x,all drops added up", "x,no rule explains it")));
    }

    private static ChestReading reroll(boolean rerolled, String id) {
        return new ChestReading("Gold", List.of(new ChestReading.ChestItem(id, id, List.of(), 1)), 100_000.0, false, true, rerolled, false, List.of("Open Reward Chest"));
    }

    /** The chat tells of a reroll while the menu still shows the old items. */
    @Test
    void theRerolledLineHasTheNewLoot() {
        Settings s = new Settings().normalise();
        s.chestLog = true;
        PriceBook prices = new PriceBook();
        CroesusRuns runs = new CroesusRuns();
        runs.finished("F6", 305, "S+", 1_800_000_000_000L);
        List<String> file = new ArrayList<>();
        ChestLog log = new ChestLog(() -> true, f -> true, file::add);
        ChestReading before = reroll(false, "FEL_SKULL"), after = reroll(true, "RECOMBOBULATOR_3000");
        log.see(runs.open(), before);
        log.close(s, prices, 0, ZoneOffset.UTC);          // the click on the feather
        runs.rerolled("Gold");                             // "You used a Kismet Feather!" (CroesusWatcher)
        log.see(runs.open(), before);                      // the same chat line, or the next tick (TrackerWatcher.look)
        log.close(s, prices, 0, ZoneOffset.UTC);          // the menu opens anew, so the old screen is removed
        log.see(runs.open(), after);
        log.close(s, prices, 0, ZoneOffset.UTC);          // bought
        assertEquals(2, file.size(), file::toString);
        assertTrue(file.get(1).contains("RECOMBOBULATOR_3000,100000"), file::toString);
    }
}
