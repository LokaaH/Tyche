package dev.lokaa.tyche.core;

import dev.lokaa.tyche.core.GuaranteedLoot.Shown;
import dev.lokaa.tyche.core.LootItem.Market;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class GuaranteedLootTest {

    private static final LootTables.Floor M7 = LootTables.floor("M7");

    private final Settings s = new Settings().normalise();
    private final PriceBook book = new PriceBook();

    @BeforeEach
    void prices() {
        s.bzTaxPct = 0;
        s.auctionFees = false;
        price("ESSENCE_UNDEAD", 400);
        price("ESSENCE_WITHER", 2000);
        price("SHARD_APEX_DRAGON", 300_000);
        price("SHARD_POWER_DRAGON", 500_000);
        price("ESSENCE_CRIMSON", 1000);
        price("SHARD_KRAKEN", 200_000);
        price("KUUDRA_TEETH", 20_000);
    }

    private void price(String tag, double coins) {
        book.put(tag, new PriceBook.Entry(coins, coins / 2, 0, Market.BZ, "Live", 1));
    }

    private static ChestReading.ChestItem item(String id, String name, int count) {
        return new ChestReading.ChestItem(id, name, List.of(), count);
    }

    private static ChestReading chest(String title, Double cost, ChestReading.ChestItem... items) {
        return new ChestReading(title, List.of(items), cost, false, true, false, false, List.of());
    }

    private ChestEvaluator.Evaluation m7(double cost, ChestReading.ChestItem... items) {
        return ChestEvaluator.evaluate(M7, s, book, chest("Bedrock", cost, items));
    }

    /** The wiki's averages of single Wither Essence, without bonuses and with all of them, for an S+ run. */
    @Test
    void rolledEssenceMatchesTheWiki() {
        Map<String, double[]> wiki = Map.of("F1", new double[]{2.98334, 3.257817}, "F7", new double[]{1.831039, 1.802356},
                "M4", new double[]{4.070744, 4.713364}, "M7", new double[]{2.139573, 1.799627});
        wiki.forEach((floor, average) -> {
            assertEquals(average[0], ChestRolls.chances(floor, ChestRolls.floor(floor).plainQuality()).get(ChestRolls.WITHER_ESSENCE), 1e-3, floor);
            assertEquals(average[1], ChestRolls.chances(floor, ChestQuality.maxQuality(floor)).get(ChestRolls.WITHER_ESSENCE), 1e-3, floor);
        });
    }

    @Test
    void thisChestCountsTheEssenceAndShardItShows() {
        ChestReading.ChestItem[] loot = {item(null, "Undead Essence x130", 1), item(null, "Wither Essence x100", 1),
                item("ATTRIBUTE_SHARD", "Apex Dragon Shard", 1)};
        assertEquals(130 * 400 + 100 * 2000 + 300_000, m7(0, loot).guaranteedValue(), 1e-6);
        assertEquals(552_000, m7(0, loot).currentProfit(), 1e-6);
        // Against the chest's cost first, then never below 0.
        assertEquals(52_000, m7(500_000, loot).currentProfit(), 1e-6);
        assertEquals(0, m7(2_000_000, loot).currentProfit(), 1e-6);

        s.countEssence = false;
        assertEquals(300_000, m7(0, loot).guaranteedValue(), 1e-6);
    }

    @Test
    void whatTheChestDoesNotShowIsTakenAsAverage() {
        double shard = m7(0, item(null, "Undead Essence x130", 1), item(null, "Wither Essence x100", 1)).guaranteedValue() - 130 * 400 - 100 * 2000;
        assertEquals(400_000, shard, 1e-6);
        assertEquals(GuaranteedLoot.value(M7, s, book), m7(0).guaranteedValue(), 1e-6);
    }

    /** Loot outside the table counts too, and neither adds essence again nor on one side only. */
    @Test
    void otherLootDoesNotCountEssenceTwice() {
        price("ROTTEN_FLESH", 10);
        ChestReading.ChestItem essence = item(null, "Undead Essence x130", 1), shard = item("ATTRIBUTE_SHARD", "Power Dragon Shard", 1);
        assertEquals(m7(0, essence, shard).currentProfit() + 30, m7(0, essence, shard, item("ROTTEN_FLESH", "Rotten Flesh", 3)).currentProfit(), 1e-6);
    }

    @Test
    void aFreshChestCountsThemByTheSameRule() {
        UsualPrices.add(book, "M7");
        double all = KismetCalculator.compute(M7, s, book).evFresh();
        s.countEssence = false;
        double shardOnly = KismetCalculator.compute(M7, s, book).evFresh();
        price("SHARD_APEX_DRAGON", 0);
        price("SHARD_POWER_DRAGON", 0);
        double none = KismetCalculator.compute(M7, s, book).evFresh();
        assertTrue(none < shardOnly && shardOnly < all, none + " " + shardOnly + " " + all);
        // Most M7 chests lose more than the guaranteed drops are worth, so those add much less than their full value.
        assertTrue(shardOnly - none < 200_000, "added " + (shardOnly - none));
    }

    /** Without it the key would cost more than any chest holds, so every chest would look like a loss. */
    @Test
    void kuudraCountsEssenceWhateverTheToggleSays() {
        KuudraTables.Tier t = KuudraTables.tier("INFERNAL");
        ChestReading chest = chest("Paid Chest", null, item(null, "Crimson Essence x500", 1), item(null, "Crimson Essence x2000", 1),
                item("KUUDRA_TEETH", "Kuudra Teeth", 3), item("ATTRIBUTE_SHARD", "Kraken Shard", 2));
        KuudraCalculator.Result on = KuudraCalculator.evaluate(t, s, book, chest);
        assertEquals(500_000, on.slot2().value(), 1e-6);
        assertEquals(2_000_000 + 60_000 + 400_000, on.guaranteed(), 1e-6);
        s.countEssence = false;
        assertEquals(on, KuudraCalculator.evaluate(t, s, book, chest));
        // An unread chest falls back to the table.
        assertEquals(2_000_000 + 1.5 * 200_000 + 3.5 * 20_000, KuudraCalculator.evaluate(t, s, book, chest("Paid Chest", null)).guaranteed(), 1e-6);
    }

    /** Plain pieces at about the calculator's 600K, instead of tens of millions for prestiged ones. */
    @Test
    void anAverageInfernalChestIsWorthAFewMillion() {
        List<Double> ev = new ArrayList<>();
        UsualPrices.add(book, "INFERNAL");
        for (double armor : new double[]{600_000, 1_200_000}) {
            for (KuudraTables.SlotItem it : KuudraTables.tier("INFERNAL").slot1()) {
                if (it.defaultPrice() == 600_000) book.putAh(it.tag(), armor, null, 1);
            }
            ev.add(KuudraCalculator.evaluate(KuudraTables.tier("INFERNAL"), s, book, chest("Paid Chest", null)).rerollEv());
        }
        assertTrue(ev.get(0) > 500_000 && ev.get(1) < 10_000_000, ev.toString());
    }

    /** Each kind for itself: one that the menu didn't show counts as on average, and none of those it showed counts again. */
    @Test
    void aKindTheChestDoesNotShowDoesNotGoMissing() {
        ChestReading.ChestItem undead = item(null, "Undead Essence x130", 1), wither = item(null, "Wither Essence x100", 1), shard = item("ATTRIBUTE_SHARD", "Apex Dragon Shard", 1);
        double usualUndead = GuaranteedLoot.essence(GuaranteedLoot.UNDEAD, M7, s, book), usualWither = GuaranteedLoot.essence(GuaranteedLoot.WITHER, M7, s, book);
        assertEquals(GuaranteedLoot.essence(M7, s, book), usualUndead + usualWither, 1e-6);
        assertTrue(usualUndead > 400 * GuaranteedLoot.floor("M7").undead() && usualWither > 2000 * GuaranteedLoot.floor("M7").wither());
        assertEquals(usualUndead + 200_000 + 300_000, m7(0, wither, shard).guaranteedValue(), 1e-6);
        assertEquals(52_000 + usualWither + 300_000, m7(0, undead, shard).guaranteedValue(), 1e-6);
        assertEquals(52_000 + 200_000 + 400_000, m7(0, undead, wither).guaranteedValue(), 1e-6);
        for (ChestEvaluator.Evaluation ev : List.of(m7(0, wither, shard), m7(0, undead, shard), m7(0, undead, wither))) assertEquals(Shown.PARTLY, ev.guaranteedShown());
        assertEquals(Shown.ALL, m7(0, undead, wither, shard).guaranteedShown());
        assertEquals(Shown.NOTHING, m7(0).guaranteedShown());
        // An amount nobody expects counts as it is, also in two stacks.
        assertEquals(400 + 200_000 + 300_000, m7(0, item(null, "Undead Essence x1", 1), wither, shard).guaranteedValue(), 1e-6);
        assertEquals(2 * 52_000 + 200_000 + 300_000, m7(0, undead, undead, wither, shard).guaranteedValue(), 1e-6);
        // Essence that doesn't count isn't missed either.
        s.countEssence = false;
        assertEquals(300_000, m7(0, shard).guaranteedValue(), 1e-6);
        assertEquals(Shown.ALL, m7(0, shard).guaranteedShown());
    }

    /** Infernal's three, each missing in turn. What isn't shown counts as on average, in this chest and in a fresh one. */
    @Test
    void kuudraFillsInOnlyWhatIsMissing() {
        KuudraTables.Tier t = KuudraTables.tier("INFERNAL");
        List<ChestReading.ChestItem> loot = List.of(item(null, "Crimson Essence x1900", 1), item("KUUDRA_TEETH", "Kuudra Teeth", 4), item("ATTRIBUTE_SHARD", "Kraken Shard", 2));
        double[] shown = {1_900_000, 80_000, 400_000}, usual = {2_000_000, 70_000, 300_000};
        for (int gone = 0; gone < 8; gone++) {
            List<ChestReading.ChestItem> left = new ArrayList<>();
            double here = 0, fresh = 0;
            for (int i = 0; i < 3; i++) {
                boolean there = (gone >> i & 1) == 0;
                if (there) left.add(loot.get(i));
                here += there ? shown[i] : usual[i];
                // The essence is the same in every chest, so what this one shows is right for a fresh one too.
                fresh += there && i == 0 ? shown[i] : usual[i];
            }
            KuudraCalculator.Result r = KuudraCalculator.evaluate(t, s, book, chest("Paid Chest", null, left.toArray(ChestReading.ChestItem[]::new)));
            assertEquals(here, r.guaranteed(), 1e-6, "without " + gone);
            assertEquals(fresh, r.freshGuaranteed(), 1e-6, "without " + gone);
            assertEquals(gone == 0 ? Shown.ALL : gone == 7 ? Shown.NOTHING : Shown.PARTLY, r.guaranteedShown());
            assertEquals(List.of("its rolled drops"), r.unknown());
        }
    }

    /** The wiki doesn't say what the other tiers' chests all have, so nothing is made up there. Without its essence a chest isn't judged. */
    @Test
    void anotherTiersChestWithoutEssenceIsIncomplete() {
        KuudraTables.Tier t = KuudraTables.tier("BURNING");
        ChestReading.ChestItem teeth = item("KUUDRA_TEETH", "Kuudra Teeth", 2);
        KuudraCalculator.Result r = KuudraCalculator.evaluate(t, s, book, chest("Paid Chest", null, teeth));
        assertEquals(40_000, r.guaranteed(), 1e-6);
        assertTrue(r.unknown().contains("its Crimson Essence"));
        r = KuudraCalculator.evaluate(t, s, book, chest("Paid Chest", null, teeth, item(null, "Crimson Essence x300", 1)));
        assertEquals(340_000, r.guaranteed(), 1e-6);
        assertEquals(Shown.ALL, r.guaranteedShown());
        assertEquals(List.of("its rolled drops"), r.unknown());
    }
}
