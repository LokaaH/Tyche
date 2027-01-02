package dev.lokaa.tyche.core;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ChestCostsTest {

    private static final LootTables.Floor F6 = LootTables.floor("F6");
    private static final String RECOMB = "RECOMBOBULATOR_3000", SKULL = "FEL_SKULL";

    private static LootItem drop(String tag) {
        return F6.items().stream().filter(i -> i.tag().equals(tag)).findFirst().orElseThrow();
    }

    private static final double BASE = F6.baseCost(), DEAREST = F6.cost(List.of(drop(RECOMB), drop(SKULL)), false), ALL = F6.cost(List.of(drop(RECOMB), drop(SKULL)), true);

    private static ChestReading chest(Double cost, String... tags) {
        return new ChestReading("Bedrock Chest", java.util.Arrays.stream(tags).map(t -> new ChestReading.ChestItem(t, t, List.of(), 1)).toList(),
                cost, false, true, false, false, List.of("Cost"));
    }

    @Test
    void addingUpCountsEveryDropOnce() {
        assertEquals(drop(RECOMB).chestCost() + drop(SKULL).chestCost() - BASE, ALL);
        assertTrue(ALL > DEAREST);
        assertEquals(BASE, F6.cost(List.of(), true));
        assertEquals(drop(SKULL).chestCost(), F6.cost(List.of(drop(SKULL)), true), "one drop costs the same either way");
    }

    @Test
    void aChestWithTwoCostlyDropsTells() {
        assertEquals(false, ChestCosts.all(F6, chest(DEAREST, RECOMB, SKULL)));
        assertEquals(true, ChestCosts.all(F6, chest(ALL, RECOMB, SKULL)));
        assertEquals(true, ChestCosts.all(F6, chest(ALL * 0.8, RECOMB, SKULL, "ESSENCE_WITHER")), "with Paul's discount");
        assertNull(ChestCosts.all(F6, chest(drop(SKULL).chestCost(), SKULL)), "one drop");
        assertNull(ChestCosts.all(F6, chest(ALL, RECOMB, SKULL, "NEW_IN_THE_GAME")), "unknown loot may cost something too");
        assertNull(ChestCosts.all(F6, chest(ALL * 3, RECOMB, SKULL)));
        assertNull(ChestCosts.all(F6, chest(null, RECOMB, SKULL)));
        assertNull(ChestCosts.all(null, chest(ALL, RECOMB, SKULL)));
    }

    /** The one of Lokaa's 666 logged chests (M5 Obsidian, 1 January 2027) that had two costly drops. */
    @Test
    void lokaasChestAskedForBoth() {
        LootTables.Floor obsidian = LootTables.chest("M5", "Obsidian");
        ChestReading chest = CroesusReader.chest("Obsidian", List.of("Contents", "Shadow Assassin Boots", "Shadow Assassin Helmet", "Wither Essence x65",
                "Undead Essence x87", "", "Cost", "2,500,000 Coins"));
        assertEquals(true, ChestCosts.all(obsidian, chest));
        assertEquals(2_500_000, obsidian.cost(List.of(obsidian.item("SHADOW_ASSASSIN_BOOTS"), obsidian.item("SHADOW_ASSASSIN_HELMET")), true));
    }

    @Test
    void itTakesTwoDifferentChestsToChangeTheRule() {
        ChestCosts costs = new ChestCosts();
        assertTrue(costs.addUp());
        assertTrue(costs.see(F6, chest(DEAREST, RECOMB, SKULL)));
        assertFalse(costs.see(F6, chest(DEAREST, RECOMB, SKULL)), "the same chest again");
        assertTrue(costs.addUp());
        assertTrue(costs.see(F6, chest(DEAREST, RECOMB, SKULL, "GIANT_TOOTH")));
        assertFalse(costs.addUp());
        costs.see(F6, chest(ALL, RECOMB, SKULL));
        costs.see(F6, chest(ALL, RECOMB, SKULL, "GIANT_TOOTH"));
        assertTrue(costs.addUp(), "as many the other way");
    }

    /** So nobody has to ask what the other drops add there. Lokaa remembers them as adding nothing (2 January 2027). */
    @Test
    void nothingCostlyFitsBesideAHandleOrAScroll() {
        List<String> alone = List.of("NECRON_HANDLE", "IMPLOSION_SCROLL", "SHADOW_WARP_SCROLL", "WITHER_SHIELD_SCROLL", "DARK_CLAYMORE");
        for (LootTables.Floor f : List.of(LootTables.floor("F7"), LootTables.floor("M7"))) {
            ChestRolls.Outcomes chests = ChestRolls.outcomes(f.table(), ChestQuality.maxQuality(f.table()));
            int seen = 0;
            for (long set : chests.sets()) {
                List<LootItem> drops = new ArrayList<>();
                for (int i = 0; i < chests.keys().size(); i++) if ((set >> i & 1) != 0) drops.add(f.item(chests.keys().get(i)));
                if (drops.stream().noneMatch(it -> alone.contains(it.tag()))) continue;
                seen++;
                assertEquals(1, drops.stream().filter(it -> it.chestCost() > f.baseCost()).count(), drops.toString());
            }
            assertTrue(seen > 0);
        }
    }

    @Test
    void theStatusSaysWhatTheChestsAskedFor() {
        ChestCosts costs = new ChestCosts();
        assertEquals("every drop adds to it, not checked by a chest of yours yet", costs.describe());
        costs.allTogether = 1;
        assertEquals("every drop adds to it, as in 1 of 1 chest of yours with several costly drops", costs.describe());
        costs.allTogether = 0;
        costs.dearestOnly = 1;
        assertEquals("every drop adds to it, but not in 1 chest of yours with several costly drops. One more like that switches the rule", costs.describe());
        costs.dearestOnly = 3;
        costs.allTogether = 2;
        assertEquals("only the dearest drop adds to it, as in 3 of 5 chests of yours with several costly drops", costs.describe());
    }

    /** With the costs in the tables right, no chest that asks for its dearest drop alone can look like one that asks for all of them. */
    @Test
    void theDearestDropAloneIsNeverTakenForAllOfThem() {
        for (LootTables.Floor f : LootTables.tables()) {
            for (LootItem a : f.items()) {
                for (LootItem b : f.items()) {
                    if (a == b) continue;
                    double dearest = f.cost(List.of(a, b), false);
                    for (double shown : new double[]{dearest, dearest * ChestDiscount.FACTOR}) {
                        if (shown > 0) assertNotEquals(true, ChestCosts.all(f, chest(shown, a.tag(), b.tag())), f.table() + " " + a.key() + " " + b.key());
                    }
                }
            }
        }
    }

    /** Croesus's menu leaves out "Shiny", and the two may differ in their order and in what else they list. */
    @Test
    void aChestSeenAtCroesusAndThenOpenedCountsOnce() {
        LootTables.Floor m7 = LootTables.floor("M7");
        double all = m7.cost(m7.items().stream().filter(i -> List.of("NECRON_HANDLE", RECOMB).contains(i.tag())).toList(), true);
        ChestReading atCroesus = CroesusReader.chest("Bedrock", List.of("Contents", "Shiny Necron's Handle", "Recombobulator 3000", "", "Cost",
                String.format(java.util.Locale.ROOT, "%,.0f Coins", all)));
        ChestReading open = new ChestReading("Bedrock Chest", List.of(new ChestReading.ChestItem("ESSENCE_WITHER", "Wither Essence", List.of(), 40),
                new ChestReading.ChestItem(RECOMB, "Recombobulator 3000", List.of(), 1),
                new ChestReading.ChestItem("NECRON_HANDLE", "Shiny Necron's Handle", List.of(), 1)), all, false, true, false, false, List.of("Cost"));
        ChestCosts costs = new ChestCosts();
        assertTrue(costs.see(m7, atCroesus));
        assertFalse(costs.see(m7, open));
        assertEquals(1, costs.allTogether);
    }

    @Test
    void theRuleReachesTheVerdict() {
        Settings s = new Settings().normalise();
        PriceBook prices = new PriceBook();
        ChestReading unread = chest(null, RECOMB, SKULL);
        double before = ChestEvaluator.evaluate(F6, s, prices, unread).cost();
        // Every chest of M7, so that none is left closed.
        LootTables.Floor m7 = LootTables.floor("M7");
        double average = KismetCalculator.compute(m7, s, prices).fresh().gainOver(-1e12);
        s.chestCosts.dearestOnly = 2;
        assertEquals(ALL, before);
        assertEquals(DEAREST, ChestEvaluator.evaluate(F6, s, prices, unread).cost());
        assertTrue(KismetCalculator.compute(m7, s, prices).fresh().gainOver(-1e12) > average, "a fresh chest gets cheaper too");
        assertEquals(false, ChestDiscount.seen(F6, chest(ALL, RECOMB, SKULL), true), "a full price isn't taken for something else");
    }
}
