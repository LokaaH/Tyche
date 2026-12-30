package dev.lokaa.tyche.core;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ChestCostsTest {

    private static final LootTables.Floor F6 = LootTables.floor("F6");
    private static final String RECOMB = "RECOMBOBULATOR_3000", SKULL = "FEL_SKULL";

    private static LootItem drop(String tag) {
        return F6.items().stream().filter(i -> i.tag().equals(tag)).findFirst().orElseThrow();
    }

    private static final double BASE = F6.cost(List.of()), DEAREST = F6.cost(List.of(drop(RECOMB), drop(SKULL))), ALL = F6.cost(List.of(drop(RECOMB), drop(SKULL)), true);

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

    @Test
    void itTakesTwoDifferentChestsToChangeTheRule() {
        ChestCosts costs = new ChestCosts();
        assertFalse(costs.addUp());
        assertTrue(costs.see(F6, chest(ALL, RECOMB, SKULL)));
        assertFalse(costs.see(F6, chest(ALL, RECOMB, SKULL)), "the same chest again");
        assertFalse(costs.addUp());
        assertTrue(costs.see(F6, chest(ALL, RECOMB, SKULL, "GIANT_TOOTH")));
        assertTrue(costs.addUp());
        costs.see(F6, chest(DEAREST, RECOMB, SKULL));
        costs.see(F6, chest(DEAREST, RECOMB, SKULL, "GIANT_TOOTH"));
        assertFalse(costs.addUp(), "as many the other way");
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
        assertFalse(costs.addUp());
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
        s.chestCosts.allTogether = 2;
        assertEquals(DEAREST, before);
        assertEquals(ALL, ChestEvaluator.evaluate(F6, s, prices, unread).cost());
        assertTrue(KismetCalculator.compute(m7, s, prices).fresh().gainOver(-1e12) < average, "a fresh chest gets dearer too");
        assertEquals(false, ChestDiscount.seen(F6, chest(ALL, RECOMB, SKULL), true), "a full price isn't taken for something else");
    }
}
