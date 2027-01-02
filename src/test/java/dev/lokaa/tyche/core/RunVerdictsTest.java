package dev.lokaa.tyche.core;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.function.Predicate;

import static dev.lokaa.tyche.core.CroesusRuns.Second.NOT_WORTH_KEY;
import static dev.lokaa.tyche.core.CroesusRuns.Second.UNKNOWN;
import static dev.lokaa.tyche.core.CroesusRuns.Second.WORTH_KEY;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The colours of Croesus's list stay while prices get newer. */
class RunVerdictsTest {

    private static final long NOW = 1_800_000_000_000L;
    private static final String RECOMB = "RECOMBOBULATOR_3000";
    private static final Predicate<String> NONE = tag -> false, ALL = tag -> true;

    private final CroesusRuns runs = new CroesusRuns();
    private final Settings s = new Settings();
    private final PriceBook prices = new PriceBook();
    private final RunVerdicts verdicts = new RunVerdicts();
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

    private RunVerdicts.Verdict show(Predicate<String> loading, Predicate<String> unchecked, long now) {
        return verdicts.of(run, strict(loading, unchecked), s, prices, true, loading, NONE, unchecked, now);
    }

    /** What made the red ones go out every few seconds: a price that is known is looked up again. */
    @Test
    void aPriceThatOnlyGetsNewerTakesNoColourAway() {
        s.keyMinProfit = 1e9;
        s.manualPrices.put(RECOMB, 10_000_000.0);
        // Nothing was shown before, as when the list opens for the first time.
        assertEquals(UNKNOWN, strict(RECOMB::equals, NONE), "the price is looked up again");
        assertEquals(NOT_WORTH_KEY, show(RECOMB::equals, NONE, NOW).second());
        s.manualPrices.remove(RECOMB);
        assertEquals(UNKNOWN, strict(RECOMB::equals, NONE));
        assertEquals(NOT_WORTH_KEY, show(RECOMB::equals, NONE, NOW).second());
    }

    @Test
    void aColourStaysUntilTheNewPricesSaySomethingElse() {
        s.keyMinProfit = 1e9;
        assertEquals(NOT_WORTH_KEY, show(NONE, NONE, NOW).second());
        assertEquals(UNKNOWN, strict(NONE, ALL));
        assertEquals(NOT_WORTH_KEY, show(NONE, ALL, NOW + 1000).second());
        assertEquals(NOT_WORTH_KEY, show(ALL, ALL, NOW + 2000).second());
        // The list was closed and opens again before any price is there, such as the Bazaar's.
        assertEquals(NOT_WORTH_KEY, verdicts.of(run, UNKNOWN, s, prices, false, ALL, NONE, ALL, NOW + 3000).second());
        // The new price makes it worth a key.
        s.keyMinProfit = 20_000_000;
        assertEquals(NOT_WORTH_KEY, show(NONE, NONE, NOW + 4000).second());
        price(50_000_000);
        assertEquals(WORTH_KEY, show(NONE, NONE, NOW + 5000).second());
        assertEquals(WORTH_KEY, show(NONE, ALL, NOW + 6000).second());
        price(1_000);
        assertEquals(NOT_WORTH_KEY, show(NONE, NONE, NOW + 7000).second());
    }

    @Test
    void aBigProfitStaysToo() {
        s.bigProfitMin = 1_000_000;
        assertTrue(show(NONE, NONE, NOW).big());
        assertFalse(CroesusRuns.bigProfit(run, s, prices, NONE, NONE, ALL));
        assertTrue(show(NONE, ALL, NOW + 1000).big());
        assertTrue(verdicts.of(run, null, s, prices, false, NONE, NONE, NONE, NOW + 2000).big());
        price(1_000);
        assertFalse(show(NONE, NONE, NOW + 3000).big());
        assertFalse(show(NONE, ALL, NOW + 4000).big());
    }

    /** Without an answer before, there is nothing to keep, and a price that never came isn't made up. */
    @Test
    void whatWasNeverKnownGetsNoColour() {
        assertEquals(UNKNOWN, show(NONE, ALL, NOW).second());
        assertFalse(show(NONE, ALL, NOW).big());
        PriceBook empty = new PriceBook();
        assertEquals(UNKNOWN, verdicts.of(run, UNKNOWN, s, empty, true, RECOMB::equals, NONE, NONE, NOW).second());
        // Nobody sells it and nothing is on its way, so waiting brings no answer either.
        s.keyMinProfit = 1e9;
        assertEquals(NOT_WORTH_KEY, show(NONE, NONE, NOW).second());
        assertEquals(UNKNOWN, verdicts.of(run, UNKNOWN, s, empty, true, NONE, NONE, NONE, NOW).second());
        assertEquals(UNKNOWN, show(NONE, ALL, NOW).second(), "that was the last answer");
    }

    /** A colour is never that of something else: other loot, a reroll, other limits, another run or prices of long ago. */
    @Test
    void aChangedRunLosesItsOldColour() {
        s.keyMinProfit = 1e9;
        assertEquals(NOT_WORTH_KEY, show(NONE, NONE, NOW).second());
        assertEquals(NOT_WORTH_KEY, show(NONE, ALL, NOW + RunVerdicts.KEPT_MS - 1).second());
        assertEquals(UNKNOWN, show(NONE, ALL, NOW + RunVerdicts.KEPT_MS).second());

        assertEquals(NOT_WORTH_KEY, show(NONE, NONE, NOW).second());
        s.keyMinProfit = 0;
        assertEquals(UNKNOWN, show(NONE, ALL, NOW).second());

        assertEquals(WORTH_KEY, show(NONE, NONE, NOW).second());
        runs.saw("M7", recomb("Emerald", "1,000,000 Coins"));
        assertEquals(UNKNOWN, show(NONE, ALL, NOW).second());

        assertEquals(WORTH_KEY, show(NONE, NONE, NOW).second());
        runs.rerolled("Obsidian");
        assertEquals(UNKNOWN, show(NONE, ALL, NOW).second());

        CroesusRuns.Run first = run;
        runs.finished("M7", 300, "S+", NOW);
        run = runs.runs().get(0);
        runs.saw("M7", recomb("Obsidian", "4,000,000 Coins"));
        runs.bought("Bedrock");
        assertEquals(UNKNOWN, show(NONE, ALL, NOW).second());
        assertTrue(first != run);
    }
}
