package dev.lokaa.tyche.core;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ChestDiscountTest {

    private static final LootTables.Floor F6 = LootTables.floor("F6");

    private static ChestReading chest(Double cost, String... ids) {
        return new ChestReading("Bedrock", Stream.of(ids).map(id -> new ChestReading.ChestItem(id, "", List.of(), 1)).toList(),
                cost, false, true, false, false, List.of());
    }

    @Test
    void theChestsOwnCostTells() {
        assertEquals(false, ChestDiscount.seen(F6, chest(2e6, "ENCHANTMENT_REJUVENATE_3"), false));
        assertEquals(true, ChestDiscount.seen(F6, chest(1.6e6, "ENCHANTMENT_REJUVENATE_3"), false));
        assertEquals(false, ChestDiscount.seen(F6, chest(6e6, "RECOMBOBULATOR_3000", "ENCHANTMENT_REJUVENATE_3"), false));
        assertEquals(true, ChestDiscount.seen(F6, chest(4.8e6, "RECOMBOBULATOR_3000", "ENCHANTMENT_REJUVENATE_3"), false));
        // Only the dearer of these two sets the cost, or both do.
        assertEquals(false, ChestDiscount.seen(F6, chest(6e6, "RECOMBOBULATOR_3000", "NECROMANCER_LORD_BOOTS"), false));
        assertEquals(true, ChestDiscount.seen(F6, chest(4.8e6, "RECOMBOBULATOR_3000", "NECROMANCER_LORD_BOOTS"), false));
        double both = F6.cost(Stream.of("RECOMBOBULATOR_3000", "NECROMANCER_LORD_BOOTS").map(F6::item).toList(), true);
        assertEquals(false, ChestDiscount.seen(F6, chest(both, "RECOMBOBULATOR_3000", "NECROMANCER_LORD_BOOTS"), true));
        assertEquals(true, ChestDiscount.seen(F6, chest(both * 0.8, "RECOMBOBULATOR_3000", "NECROMANCER_LORD_BOOTS"), true));
        assertNull(ChestDiscount.seen(F6, chest(3e6, "ENCHANTMENT_REJUVENATE_3"), false), "Fits neither");
        assertNull(ChestDiscount.seen(F6, chest(null, "RECOMBOBULATOR_3000"), false));
        assertNull(ChestDiscount.seen(LootTables.chest("F6", "Wood"), chest(0.0), false), "A free chest");
    }

    /** On M6, 8M is the full price of a chest with a Fuming Potato Book and Paul's price of one with a drop for 10M. */
    @Test
    void aDropTheModDoesNotKnowIsNoProofAgainstPaul() {
        LootTables.Floor m6 = LootTables.floor("M6");
        String dear = costing(m6, 10e6), cheaper = costing(m6, 8e6);
        assertEquals(false, ChestDiscount.seen(m6, chest(8e6, cheaper), false));
        assertEquals(false, ChestDiscount.seen(m6, chest(8e6, cheaper, "ESSENCE_WITHER", "ESSENCE_UNDEAD"), false), "Essence costs nothing");
        assertEquals(true, ChestDiscount.seen(m6, chest(8e6, cheaper, dear), false));
        assertNull(ChestDiscount.seen(m6, chest(8e6, cheaper, "NEW_IN_THE_GAME"), false));
        assertNull(ChestDiscount.seen(m6, chest(8e6), false), "Nothing could be read");
        assertEquals(true, ChestDiscount.seen(m6, chest(6.4e6, cheaper, "NEW_IN_THE_GAME"), false), "Only Paul makes it this cheap");

        // So the election decides, and with it down the discount stays off.
        PriceBook book = new PriceBook();
        assertFalse(ChestDiscount.active(new Settings(), book));
        book.electedDiscount(true);
        assertTrue(ChestDiscount.active(new Settings(), book));
    }

    private static String costing(LootTables.Floor floor, double cost) {
        return floor.items().stream().filter(it -> it.rngEligible() && it.chestCost() == cost).findFirst().orElseThrow().tag();
    }

    /** Hypixel's data can be 15 minutes old, or not there at all. */
    @Test
    void aChestIsBelievedUntilTheElectionDataSaysSomethingNew() {
        Settings s = new Settings();
        long now = System.currentTimeMillis();
        PriceBook down = new PriceBook();
        down.sawDiscount(true, now);
        assertTrue(ChestDiscount.active(s, down), "The election data never came");
        down.electedDiscount(false);
        assertTrue(ChestDiscount.active(s, down), "Paul came in, and the data doesn't have it yet");

        PriceBook paulLeft = new PriceBook();
        paulLeft.electedDiscount(true);
        paulLeft.sawDiscount(true, now);
        paulLeft.electedDiscount(true);
        assertEquals("on, from a chest's cost", ChestDiscount.describe(s, paulLeft));
        paulLeft.electedDiscount(false);
        assertEquals("off, from the election", ChestDiscount.describe(s, paulLeft), "That chest was from before he left");
        paulLeft.sawDiscount(false, now);
        paulLeft.electedDiscount(true);
        assertTrue(ChestDiscount.active(s, paulLeft), "He is back");
    }

    @Test
    void theChestBeatsTheElectionAndYourChoiceBeatsBoth() {
        Settings s = new Settings();
        PriceBook book = new PriceBook();
        assertFalse(ChestDiscount.active(s, book));
        book.electedDiscount(ChestDiscount.among(Set.of("EZPZ", "Marauder")));
        assertTrue(ChestDiscount.active(s, book));
        assertTrue(ChestDiscount.active(s, book.averaged()));
        assertEquals("on, from the election", ChestDiscount.describe(s, book));
        long now = System.currentTimeMillis();
        book.sawDiscount(false, now);
        assertEquals("off, from a chest's cost", ChestDiscount.describe(s, book));
        book.sawDiscount(false, now - PriceBook.SEEN_MS);
        assertTrue(ChestDiscount.active(s, book), "Too long ago");
        s.paulDiscount = Settings.PaulDiscount.OFF;
        assertEquals("off, set by you", ChestDiscount.describe(s, book));
    }

    /** What Lokaa saw on F6: KISMET, +182.8K, from a discount left on, a full meter and nothing else. */
    @Test
    void anF6ChestIsNotWorthAKismet() {
        Settings s = new Settings().normalise();
        s.unreadMaxed = true; // as it was then
        s.floor("F6").rngTarget = "RECOMBOBULATOR_3000";
        s.floor("F6").rngPct = 100;
        PriceBook book = new PriceBook();
        put(book, "RECOMBOBULATOR_3000", LootItem.Market.BZ, 10_661_360);
        put(book, "FUMING_POTATO_BOOK", LootItem.Market.BZ, 1_580_256);
        put(book, "GIANTS_SWORD", LootItem.Market.AH, 51_999_000);
        put(book, "ENCHANTMENT_ULTIMATE_SWARM_1", LootItem.Market.BZ, 5_000_000);
        book.putAverage("ENCHANTMENT_ULTIMATE_SWARM_1", new PriceBook.Entry(775_243, 600_000, 0, LootItem.Market.BZ, "Week", 0));
        book.setKismet(new PriceBook.KismetPrice(1_495_424, 1_423_377, 0));
        double[] net = new double[2];
        for (int i = 0; i < 2; i++) {
            s.paulDiscount = Settings.PaulDiscount.values()[i];
            KismetCalculator.Metrics m = KismetCalculator.compute(F6, s, book);
            net[i] = m.evFresh() - m.kismetCost();
        }
        assertEquals(-992_000, net[0], 10_000);
        assertEquals(-860_000, net[1], 10_000);
        List<String> debug = Breakdown.debug("DON'T KISMET", new FloorPicker.Pick(F6, "from Croesus"),
                new RunChests().judge(F6, chest(2e6, "ENCHANTMENT_REJUVENATE_3"), s, book), s, book);
        assertTrue(debug.contains("Paul's chest discount: on, set by you"), debug.toString());
        assertTrue(debug.contains("RNG meter: RECOMBOBULATOR_3000 at 100%"), debug.toString());
        assertTrue(debug.stream().anyMatch(l -> l.startsWith("- ") && l.contains("Recombobulator 3000: 8.90% of 10.53M")), debug.toString());
    }

    /** The meter raises the odds up to 3x, but getting the drop early empties it, which costs what the progress was worth. */
    @Test
    void aNearlyFullMeterIsNoReasonToReroll() {
        // By how much each fill changes what the drop adds: a rare drop, then a common one.
        assertMeter("M7", "NECRON_HANDLE", 1.14, 1.08, 0.30);
        // A run's Obsidian Chest can hold the common one too, so a guaranteed one is worth a little less than its price.
        assertMeter("M6", "RECOMBOBULATOR_3000", 1.14, 1.17, 0.60);
        // Without the score the drop needs, the filled share is all there is to go by.
        Settings s = new Settings().normalise();
        s.unreadMaxed = true;
        s.floor("M7").rngTarget = "NECRON_HANDLE";
        assertEquals(0.28, meterGain(s, "M7", "NECRON_HANDLE", 90), 0.001);
    }

    private static void assertMeter(String floor, String tag, double at25, double at50, double at90) {
        Settings s = new Settings().normalise();
        s.unreadMaxed = true;
        s.floor(floor).rngTarget = tag;
        s.floor(floor).rngRequired = new RngMeterState().required(floor, tag);
        assertEquals(at25, meterGain(s, floor, tag, 25), 0.03, floor + " at 25%");
        assertEquals(at50, meterGain(s, floor, tag, 50), 0.03, floor + " at 50%");
        assertEquals(at90, meterGain(s, floor, tag, 90), 0.03, floor + " at 90%");
        assertEquals(1, meterGain(s, floor, tag, 100), 1e-9, floor + " full");
    }

    private static double meterGain(Settings s, String floor, String tag, int pct) {
        PriceBook book = new PriceBook();
        put(book, tag, LootItem.Market.BZ, 500_000_000);
        LootTables.Floor f = LootTables.floor(floor);
        return KismetCalculator.compute(f, s, book, pct).row(tag).evContrib() / KismetCalculator.compute(f, s, book, 0).row(tag).evContrib();
    }

    @Test
    void aSpikeCountsAtTheMedianInTheChestToo() {
        Settings s = new Settings().normalise();
        PriceBook book = new PriceBook();
        put(book, "ENCHANTMENT_ULTIMATE_SWARM_1", LootItem.Market.BZ, 5_000_000);
        ChestReading c = chest(2e6, "ENCHANTMENT_ULTIMATE_SWARM_1");
        assertEquals(4_937_500, ChestEvaluator.evaluate(F6, s, book, c).tableValue(), 1);
        book.putAverage("ENCHANTMENT_ULTIMATE_SWARM_1", new PriceBook.Entry(800_000, 600_000, 0, LootItem.Market.BZ, "Week", 0));
        assertEquals(790_000, ChestEvaluator.evaluate(F6, s, book, c).tableValue(), 1);
        assertEquals("Bazaar, 7-day median", KismetCalculator.priceSource("ENCHANTMENT_ULTIMATE_SWARM_1", s, book));
        s.manualPrices.put("ENCHANTMENT_ULTIMATE_SWARM_1", 3_000_000.0);
        assertEquals(2_962_500, ChestEvaluator.evaluate(F6, s, book, c).tableValue(), 1);
    }

    private static void put(PriceBook book, String tag, LootItem.Market market, double price) {
        book.put(tag, new PriceBook.Entry(price, price, 0, market, "Live", System.currentTimeMillis()));
    }
}
