package dev.lokaa.tyche.core;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BreakdownTest {

    private static final LootTables.Floor F6 = LootTables.chest("F6", "Bedrock");
    private final Settings s = new Settings().normalise();
    private final PriceBook prices = new PriceBook();
    private final RunChests run = new RunChests();

    BreakdownTest() {
        s.manualPrices.put("RECOMBOBULATOR_3000", 20_000_000.0);
        s.manualPrices.put(RunChests.KEY, 400_000.0);
        s.kismetManualPrice = 1_400_000.0;
    }

    private RunChests.Judgement look(String name, double cost, String... tags) {
        List<ChestReading.ChestItem> loot = new ArrayList<>();
        for (String tag : tags) loot.add(new ChestReading.ChestItem(tag, tag, List.of(), 1));
        LootTables.Floor floor = LootTables.chest("F6", name);
        ChestReading c = new ChestReading(name, loot, cost, false, true, false, false, List.of());
        run.see(floor, c);
        return run.judge(floor, c, s, prices);
    }

    private List<Breakdown.Row> rows(RunChests.Judgement j, boolean scoreNamed) {
        return Breakdown.dungeon(new FloorPicker.Pick(F6, "from Croesus"), j, true, scoreNamed, s, prices);
    }

    /** The rows of a group added up, as the player reads them. */
    private static double sum(List<Breakdown.Row> rows, String heading) {
        double sum = 0;
        boolean in = false;
        for (Breakdown.Row r : rows) {
            if (r.kind() == Breakdown.Kind.HEADING) in = r.label().equals(heading);
            else if (in && r.kind() == Breakdown.Kind.AMOUNT) sum += coins(r.amount());
        }
        return sum;
    }

    private static double coins(String amount) {
        double unit = switch (amount.charAt(amount.length() - 1)) {
            case 'B' -> 1e9;
            case 'M' -> 1e6;
            case 'K' -> 1e3;
            default -> 1;
        };
        return Double.parseDouble(unit == 1 ? amount : amount.substring(0, amount.length() - 1)) * unit;
    }

    private List<Breakdown.Row> assertAddsUp(RunChests.Judgement j) {
        List<Breakdown.Row> rows = rows(j, false);
        // Each row is rounded to 10K at the most.
        assertEquals(j.profit(), sum(rows, "This chest"), 25_000, rows.toString());
        assertEquals(j.verdict().delta(), sum(rows, "Rerolling"), 25_000, rows.toString());
        return rows;
    }

    private static String line(List<Breakdown.Row> rows, String label) {
        return rows.stream().filter(r -> r.label().equals(label)).findFirst().map(Breakdown.Row::toString).orElse(null);
    }

    @Test
    void theRowsAddUpToTheProfitAndTheNetEv() {
        assertNull(line(assertAddsUp(look("Bedrock", 2_000_000)), "Giving up this chest"));
        assertTrue(line(assertAddsUp(look("Bedrock", 2_000_000, "RECOMBOBULATOR_3000")), "Giving up this chest").contains("-"));
    }

    /** A fresh chest that makes less than the key stays closed too, so it isn't worth its average less the key. */
    @Test
    void aKeyCountsForTheFreshChestToo() {
        look("Obsidian", 1_000_000);
        run.bought("Obsidian");
        List<Breakdown.Row> rows = assertAddsUp(look("Bedrock", 2_000_000));
        assertEquals("Dungeon Chest Key: -400.0K", line(rows, "Dungeon Chest Key"));
        assertTrue(line(rows, "Average fresh chest").endsWith("(after a key for 400.0K)"), rows.toString());
        assertAddsUp(look("Bedrock", 2_000_000, "RECOMBOBULATOR_3000"));
        s.manualPrices.remove(RunChests.KEY);
        assertEquals("Average fresh chest: 0 (no price for a key)", line(rows(look("Bedrock", 2_000_000), false), "Average fresh chest"));
        run.bought("Emerald");
        assertEquals("Average fresh chest: 0 (no chest left to claim)", line(rows(look("Bedrock", 2_000_000), false), "Average fresh chest"));
        s.manualPrices.put(RunChests.KEY, 400_000.0);
        assertEquals("Average fresh chest: 0 (no chest left to claim)", line(rows(look("Bedrock", 2_000_000), false), "Average fresh chest"));
    }

    @Test
    void anotherChestCountsAgainstBoth() {
        s.manualPrices.put(RunChests.KEY, 60_000_000.0);
        look("Obsidian", 15_000_000, "RECOMBOBULATOR_3000");
        List<Breakdown.Row> rows = assertAddsUp(look("Bedrock", 2_000_000));
        assertTrue(line(rows, "Average fresh chest").contains("(above your other chest's "), rows.toString());
        assertAddsUp(look("Bedrock", 2_000_000, "RECOMBOBULATOR_3000"));
    }

    @Test
    void theScoreIsNamedOnce() {
        RunChests.Judgement j = look("Bedrock", 2_000_000);
        assertTrue(rows(j, false).toString().contains("Score: not seen, counted as S+"));
        assertFalse(rows(j, true).toString().contains("Score"));
        run.graded("S");
        assertTrue(rows(look("Bedrock", 2_000_000), false).toString().contains("Score: S, without the S+ bonus"));
    }

    @Test
    void aSourceSharedByTheDropsStandsOnce() {
        long now = System.currentTimeMillis();
        for (String tag : List.of("ENCHANTMENT_REJUVENATE_3", "ENCHANTMENT_WISDOM_2")) prices.put(tag, new PriceBook.Entry(90_000, 80_000, 0, LootItem.Market.BZ, "Live", now));
        List<Breakdown.Row> rows = assertAddsUp(look("Bedrock", 2_000_000, "ENCHANTMENT_REJUVENATE_3", "ENCHANTMENT_WISDOM_2", "RECOMBOBULATOR_3000"));
        assertTrue(line(rows, "This chest").startsWith("This chest (Bazaar"), rows.toString());
        assertEquals(1, rows.stream().filter(r -> r.toString().contains("Bazaar")).count(), rows.toString());
        assertTrue(rows.stream().anyMatch(r -> "your price".equals(r.note()) && r.label().contains("Recombobulator")), rows.toString());
    }

    @Test
    void kuudraAddsUpToo() {
        KuudraTables.Tier infernal = KuudraTables.tier("INFERNAL");
        s.kuudraKeyCost.put("INFERNAL", 1_000_000.0);
        ChestReading paid = new ChestReading(ChestDetector.PAID, List.of(new ChestReading.ChestItem("RECOMBOBULATOR_3000", "Recombobulator 3000", List.of(), 1)),
                null, false, true, false, false, List.of("Infernal Kuudra Key"));
        for (double drop : new double[]{0, 20_000_000}) {
            s.manualPrices.put("RECOMBOBULATOR_3000", drop);
            KuudraCalculator.Result r = KuudraCalculator.evaluate(infernal, s, prices, paid, null);
            List<Breakdown.Row> rows = Breakdown.kuudra(new KuudraCalculator.TierPick(infernal, "from the key"), r, true, false, s, prices);
            assertEquals(r.current(), sum(rows, "This chest"), 25_000, rows.toString());
            assertEquals(r.delta(), sum(rows, "Rerolling"), 25_000, rows.toString());
        }
    }
}
