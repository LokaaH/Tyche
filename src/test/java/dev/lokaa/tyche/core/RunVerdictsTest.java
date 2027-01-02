package dev.lokaa.tyche.core;

import com.google.gson.Gson;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.function.Predicate;

import static dev.lokaa.tyche.core.CroesusRuns.Second.NOT_WORTH_KEY;
import static dev.lokaa.tyche.core.CroesusRuns.Second.UNKNOWN;
import static dev.lokaa.tyche.core.CroesusRuns.Second.WORTH_KEY;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The colours of Croesus's list come early and stay while prices get newer. */
class RunVerdictsTest {

    private static final long NOW = 1_800_000_000_000L, HOUR = 3_600_000;
    private static final String RECOMB = "RECOMBOBULATOR_3000";
    private static final Predicate<String> NONE = tag -> false, ALL = tag -> true;

    private final CroesusRuns runs = new CroesusRuns();
    private final Settings s = new Settings();
    private final PriceBook prices = new PriceBook();
    private CroesusRuns.Run run;

    /** An M7 run with its Bedrock chest claimed and a Recombobulator in the Obsidian one. */
    @BeforeEach
    void claim() {
        s.countEssence = false;
        s.manualPrices.put("DUNGEON_CHEST_KEY", 1_000_000.0);
        price(10_000_000);
        runs.finished("M7", 300, "S+", NOW);
        run = runs.runs().get(0);
        runs.saw("M7", recomb("Bedrock", "2,000,000 Coins"));
        runs.saw("M7", recomb("Obsidian", "4,000,000 Coins"));
        runs.bought("Bedrock");
    }

    private static ChestReading recomb(String chest, String cost) {
        return CroesusReader.chest(chest, List.of("Contents", "Recombobulator 3000", "", "Cost", cost));
    }

    private void price(double coins) {
        prices.put(RECOMB, new PriceBook.Entry(coins, coins, 0, LootItem.Market.BZ, "Bazaar", NOW));
    }

    private CroesusRuns.Second strict(Predicate<String> loading, Predicate<String> unchecked) {
        return CroesusRuns.second(run, s, prices, loading, NONE, unchecked);
    }

    private CroesusRuns.Second show(Predicate<String> loading, Predicate<String> unchecked, long now) {
        return RunVerdicts.of(run, strict(loading, unchecked), s, prices, true, null, loading, NONE, unchecked, now);
    }

    /** What made the red ones go out every few seconds: a price that is known is looked up again. */
    @Test
    void aPriceThatOnlyGetsNewerTakesNoColourAway() {
        s.keyMinProfit = 1e9;
        s.manualPrices.put(RECOMB, 10_000_000.0);
        // Nothing was shown before, as when the list opens for the first time.
        assertEquals(UNKNOWN, strict(RECOMB::equals, NONE), "the price is looked up again");
        assertEquals(NOT_WORTH_KEY, show(RECOMB::equals, NONE, NOW));
        s.manualPrices.remove(RECOMB);
        assertEquals(UNKNOWN, strict(RECOMB::equals, NONE));
        assertEquals(NOT_WORTH_KEY, show(RECOMB::equals, NONE, NOW));
    }

    @Test
    void aColourStaysUntilTheNewPricesSaySomethingElse() {
        s.keyMinProfit = 1e9;
        assertEquals(NOT_WORTH_KEY, show(NONE, NONE, NOW));
        assertEquals(UNKNOWN, strict(NONE, ALL));
        assertEquals(NOT_WORTH_KEY, show(NONE, ALL, NOW + 1000));
        assertEquals(NOT_WORTH_KEY, show(ALL, ALL, NOW + 2000));
        // The list was closed and opens again before any price is there, such as the Bazaar's.
        assertEquals(NOT_WORTH_KEY, RunVerdicts.of(run, UNKNOWN, s, prices, false, null, ALL, NONE, ALL, NOW + 3000));
        // The new price makes it worth a key.
        s.keyMinProfit = 20_000_000;
        assertEquals(NOT_WORTH_KEY, show(NONE, NONE, NOW + 4000));
        price(50_000_000);
        assertEquals(WORTH_KEY, show(NONE, NONE, NOW + 5000));
        assertEquals(WORTH_KEY, show(NONE, ALL, NOW + 6000));
        price(1_000);
        assertEquals(NOT_WORTH_KEY, show(NONE, NONE, NOW + 7000));
    }

    /** Without an answer before, there is nothing to keep, and a price that never came isn't made up. */
    @Test
    void whatWasNeverKnownGetsNoColour() {
        assertEquals(UNKNOWN, show(NONE, ALL, NOW));
        PriceBook empty = new PriceBook();
        assertEquals(UNKNOWN, RunVerdicts.of(run, UNKNOWN, s, empty, true, null, RECOMB::equals, NONE, NONE, NOW));
        // Nobody sells it and nothing is on its way, so waiting brings no answer either.
        s.keyMinProfit = 1e9;
        assertEquals(NOT_WORTH_KEY, show(NONE, NONE, NOW));
        assertEquals(UNKNOWN, RunVerdicts.of(run, UNKNOWN, s, empty, true, null, NONE, NONE, NONE, NOW));
        assertEquals(UNKNOWN, show(NONE, ALL, NOW), "that was the last answer");
    }

    /** As the client saves the runs. What a colour hangs on has to come out the same. */
    @Test
    void aColourIsThereAgainAfterARestart() {
        s.keyMinProfit = 1e9;
        assertEquals(NOT_WORTH_KEY, show(NONE, NONE, NOW));
        run = new Gson().fromJson(new Gson().toJson(runs), CroesusRuns.class).normalise().runs().get(0);
        assertEquals(NOT_WORTH_KEY, RunVerdicts.of(run, UNKNOWN, s, new PriceBook(), false, null, ALL, NONE, ALL, NOW + HOUR));
        assertEquals(UNKNOWN, strict(NONE, ALL), "whoever acts on it waits for the prices of now");
        s.keyMinProfit = 0;
        assertEquals(UNKNOWN, show(NONE, ALL, NOW + HOUR));

        // A file of an older version has none, and a broken one no answer.
        run = new Gson().fromJson("{\"runs\": [{\"floor\": \"M7\", \"state\": \"OPENED\", \"shown\": {\"at\": 5}}]}", CroesusRuns.class).normalise().runs().get(0);
        assertNull(run.shown());
    }

    /** It is saved when the answer changes, and now and then, but not each second. */
    @Test
    void aColourIsNotedOnlyWhenThatSaysSomethingNew() {
        s.keyMinProfit = 1e9;
        show(NONE, NONE, NOW);
        CroesusRuns.Verdict noted = run.shown();
        show(NONE, NONE, NOW + 1000);
        show(NONE, ALL, NOW + 2000);
        assertSame(noted, run.shown());
        show(NONE, NONE, NOW + RunVerdicts.NOTED_MS);
        assertEquals(NOW + RunVerdicts.NOTED_MS, run.shown().at());
    }

    /** Most of a fresh chest's worth hangs on a few drops. */
    @Test
    void aRunIsRedOnceTheMissingPricesCannotChangeThat() {
        String rest = "WITHER_CLOAK";
        price(1_000);
        prices.setKismet(new PriceBook.KismetPrice(1_460_000, 1_400_000, NOW));
        assertTrue(CroesusRuns.tables(run).contains(rest));
        assertEquals(UNKNOWN, strict(rest::equals, NONE));
        assertEquals(NOT_WORTH_KEY, ranged(prices, Map.of(rest, 1_000_000.0)));
        run.shown = null;
        assertEquals(UNKNOWN, ranged(prices, Map.of(rest, 1e12)));
        prices.put(rest, new PriceBook.Entry(1e12, 1e12, 0, LootItem.Market.AH, "Live", NOW));
        assertEquals(WORTH_KEY, strict(NONE, NONE), "and it does when the Cloak goes for that");
    }

    private CroesusRuns.Second ranged(PriceBook book, Map<String, Double> most) {
        return RunVerdicts.of(run, UNKNOWN, s, book, true, new PriceRange(book, most), most::containsKey, NONE, NONE, NOW);
    }

    /** With any prices, a run that is called red early is still red once they are in. */
    @Test
    void anEarlyRedIsNeverWrong() {
        Random random = new Random(69);
        List<String> table = List.copyOf(CroesusRuns.tables(run));
        int early = 0, blue = 0;
        for (int round = 0; round < 600; round++) {
            Map<String, Double> most = new HashMap<>(), real = new HashMap<>();
            PriceBook book = new PriceBook();
            book.setKismet(new PriceBook.KismetPrice(1_460_000, 1_400_000, NOW));
            double scale = Math.pow(10, 4 + 3.5 * random.nextDouble());
            for (String tag : table) {
                double coins = scale * Math.pow(10, 2 * random.nextDouble() - 1);
                real.put(tag, coins);
                // What the chests hold is known.
                if (!tag.equals(RECOMB) && random.nextInt(3) == 0) most.put(tag, coins * (1 + 2 * random.nextDouble()));
                else book.put(tag, new PriceBook.Entry(coins, coins, 0, LootItem.Market.AH, "Live", NOW));
            }
            run.shown = null;
            CroesusRuns.Second before = ranged(book, most);
            real.forEach((tag, coins) -> book.put(tag, new PriceBook.Entry(coins, coins, 0, LootItem.Market.AH, "Live", NOW)));
            CroesusRuns.Second after = CroesusRuns.second(run, s, book, NONE, NONE, NONE);
            if (after == WORTH_KEY) blue++;
            if (before == UNKNOWN) continue;
            early++;
            assertEquals(after, before, "round " + round);
        }
        assertTrue(early > 50 && blue > 50, early + " early and " + blue + " blue ones prove little");
    }

    /** A colour is never that of something else: other loot, a reroll, other limits, another run or prices of long ago. */
    @Test
    void aChangedRunLosesItsOldColour() {
        s.keyMinProfit = 1e9;
        assertEquals(NOT_WORTH_KEY, show(NONE, NONE, NOW));
        assertEquals(NOT_WORTH_KEY, show(NONE, ALL, NOW + RunVerdicts.KEPT_MS - 1));
        assertEquals(UNKNOWN, show(NONE, ALL, NOW + RunVerdicts.KEPT_MS));

        assertEquals(NOT_WORTH_KEY, show(NONE, NONE, NOW));
        s.keyMinProfit = 0;
        assertEquals(UNKNOWN, show(NONE, ALL, NOW));

        assertEquals(WORTH_KEY, show(NONE, NONE, NOW));
        runs.saw("M7", recomb("Emerald", "1,000,000 Coins"));
        assertEquals(UNKNOWN, show(NONE, ALL, NOW));

        assertEquals(WORTH_KEY, show(NONE, NONE, NOW));
        runs.rerolled("Obsidian");
        assertEquals(UNKNOWN, show(NONE, ALL, NOW));

        CroesusRuns.Run first = run;
        runs.finished("M7", 300, "S+", NOW);
        run = runs.runs().get(0);
        runs.saw("M7", recomb("Obsidian", "4,000,000 Coins"));
        runs.bought("Bedrock");
        assertEquals(UNKNOWN, show(NONE, ALL, NOW));
        assertTrue(first != run);
    }
}
