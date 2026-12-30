package dev.lokaa.tyche.core;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class ChestEvaluatorTest {

    private static String key(String floor, String name, String... lore) {
        LootItem it = ChestEvaluator.identify(LootTables.floor(floor), new ChestReading.ChestItem(null, name, List.of(lore), 1));
        return it == null ? null : it.key();
    }

    @Test
    void namesIgnoreCasePunctuationAndCounts() {
        assertEquals("necronshandle", ChestEvaluator.norm(" Necron's Handle "));
        assertEquals("witheressence", ChestEvaluator.norm("Wither Essence x40"));
        assertEquals("recombobulator3000", ChestEvaluator.norm("Recombobulator 3000"));
        assertEquals("", ChestEvaluator.norm(null));
    }

    @Test
    void findsItemsByNameAndBooksByLore() {
        assertEquals("RECOMBOBULATOR_3000", key("M7", "Recombobulator 3000"));
        assertEquals("ULTIMATE_REND;1", key("M4", "Enchanted Book", "Rend II", "Some text"));
        assertEquals("ULTIMATE_REND;1", key("M4", "Enchanted Book (Rend II)"));
        assertNull(key("M4", "Enchanted Book", "Sharpness VI"));
        assertNull(key("M4", "Rotten Flesh", "Rend II"));
    }

    @Test
    void theRerollLineHasNoNegativeLimit() {
        assertEquals("Reroll any chest under 1.22M", KismetCalculator.rerollLine(1_220_000));
        assertEquals("Never reroll this chest", KismetCalculator.rerollLine(0));
        assertEquals("Never reroll this chest", KismetCalculator.rerollLine(-1_070_000));
    }

    @Test
    void rerollingEitherGainsCoinsOrItDoesNot() {
        assertEquals(KismetCalculator.Kind.KISMET, emptyChestVerdict(1));
        assertEquals(KismetCalculator.Kind.DONT_KISMET, emptyChestVerdict(0));
        assertEquals(KismetCalculator.Kind.DONT_KISMET, emptyChestVerdict(-1));
        assertEquals(KismetCalculator.Kind.KISMET, emptyChestVerdict(1_000_000));
    }

    /** The verdict on a chest worth nothing, on a floor where the limit to reroll under is this. */
    private static KismetCalculator.Kind emptyChestVerdict(double rerollUnder) {
        double kismet = 1_700_000;
        var m = new KismetCalculator.Metrics(List.of(), new FreshChest(new double[]{kismet + rerollUnder}, new double[]{1}), kismet);
        return KismetCalculator.verdict(LootTables.floor("F7"), new Settings(), m, 0, false).kind();
    }

    @Test
    void anOpenedOrRerolledChestCannotBeRerolled() {
        assertNull(chest(false, false).noRerollReason());
        assertEquals("Already rerolled once.", chest(true, false).noRerollReason());
        assertEquals("Chest already opened.", chest(false, true).noRerollReason());
        assertEquals("Chest already opened.", chest(true, true).noRerollReason());
    }

    private static ChestReading chest(boolean rerolled, boolean opened) {
        return new ChestReading("Bedrock", List.of(), null, false, true, rerolled, opened, List.of());
    }

    /** When the chest's price can't be read, an empty chest still isn't free. */
    @Test
    void anUnreadCostComesFromTheTable() {
        var floor = LootTables.floor("M7");
        var chest = new ChestReading("Bedrock", List.of(), null, false, true, false, false, List.of());
        var ev = ChestEvaluator.evaluate(floor, new Settings(), new PriceBook(), chest);
        assertEquals(floor.items().stream().mapToDouble(LootItem::chestCost).min().orElseThrow(), ev.cost());
        assertEquals(true, ev.cost() > 0 && !ev.costFromChest());
    }

    @Test
    void aLosingChestShowsItsLossButCountsAsZero() {
        var chest = new ChestReading("Bedrock", List.of(), 2_000_000.0, false, true, false, false, List.of());
        var ev = ChestEvaluator.evaluate(LootTables.floor("M7"), new Settings(), new PriceBook(), chest);
        assertEquals(-2_000_000, ev.net());
        assertEquals(0, ev.currentProfit());
    }

    /** As the lookup is defined: the first row with that id or key, else the first with that name. */
    @Test
    void everyDropOfEveryChestIsFound() {
        for (LootTables.Floor f : LootTables.tables()) {
            List<LootItem> sold = f.items().stream().filter(it -> it.market() != LootItem.Market.NONE).toList();
            for (LootItem it : sold) {
                for (String id : List.of(it.tag(), it.key(), it.tag().toLowerCase(java.util.Locale.ROOT))) {
                    LootItem first = sold.stream().filter(o -> o.tag().equalsIgnoreCase(id) || o.key().equalsIgnoreCase(id)).findFirst().orElseThrow();
                    assertEquals(first, ChestEvaluator.identify(f, new ChestReading.ChestItem(id, "?", List.of(), 1)), f.table() + " " + id);
                }
                LootItem first = sold.stream().filter(o -> o.name().equals(it.name())).findFirst().orElseThrow();
                assertEquals(first, ChestEvaluator.identify(f, new ChestReading.ChestItem(null, it.name(), List.of(), 1)), f.table() + " " + it.name());
            }
        }
    }
}
