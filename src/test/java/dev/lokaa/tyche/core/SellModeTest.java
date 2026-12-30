package dev.lokaa.tyche.core;

import dev.lokaa.tyche.core.ChestReading.ChestItem;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.function.Supplier;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** "How you sell loot" decides what everything that sells on the Bazaar counts at. Here an insta-sell pays 40% of a sell offer. */
class SellModeTest {

    private static final double PART = 0.4;
    private final Settings s = new Settings().normalise();
    private final PriceBook book = new PriceBook();

    @BeforeEach
    void everythingSellsOnTheBazaar() {
        for (LootTables.Floor f : LootTables.all().values()) {
            for (LootTables.Floor table : new LootTables.Floor[]{f, LootTables.chest(f.id(), "Obsidian")}) {
                if (table == null) continue;
                for (LootItem it : table.items()) if (it.market() != LootItem.Market.NONE) price(it.tag());
                GuaranteedLoot.floor(table.table()).shards().forEach(this::price);
            }
        }
        for (KuudraTables.Tier t : KuudraTables.all().values()) {
            t.slot1().forEach(it -> price(it.tag()));
            t.slot2().forEach(it -> price(it.tag()));
            t.guaranteed().forEach(it -> price(it.tag()));
            // Only what is sold matters here.
            s.kuudraKeyCost.put(t.id(), 0.0);
        }
        for (String tag : List.of("ESSENCE_UNDEAD", "ESSENCE_WITHER", "ESSENCE_CRIMSON", "SADAN_BROOCH", "ENCHANTMENT_REJUVENATE_3")) price(tag);
        book.setKismet(new PriceBook.KismetPrice(1_500_000, 1_400_000, System.currentTimeMillis()));
    }

    private void price(String tag) {
        book.put(tag, new PriceBook.Entry(1_000_000, 1_000_000 * PART, 0, LootItem.Market.BZ, "Live", System.currentTimeMillis()));
    }

    /** What it counts at follows the choice in full, so nothing in it is priced another way. */
    private void follows(String what, Supplier<Double> value) {
        s.sellMode = Settings.SellMode.SELL_OFFER;
        double offer = value.get();
        s.sellMode = Settings.SellMode.INSTA_SELL;
        double insta = value.get();
        assertTrue(offer > 0, what + " counts at nothing");
        assertEquals(PART, insta / offer, 1e-9, what);
    }

    private static ChestReading chest(String title, ChestItem... items) {
        return new ChestReading(title, List.of(items), 0.0, false, true, false, false, List.of());
    }

    private static ChestItem item(String id, String name, int count) {
        return new ChestItem(id, name, List.of(), count);
    }

    @Test
    void aFreshDungeonChest() {
        for (LootTables.Floor f : LootTables.all().values()) {
            follows(f.id() + "'s drops", () -> KismetCalculator.compute(f, s, book).rows().stream().mapToDouble(KismetCalculator.Row::rawPrice).sum());
            follows(f.id() + "'s essence", () -> GuaranteedLoot.essence(f, s, book));
            if (!GuaranteedLoot.floor(f.table()).shards().isEmpty()) follows(f.id() + "'s shard", () -> GuaranteedLoot.shard(f, s, book));
            s.sellMode = Settings.SellMode.SELL_OFFER;
            double offer = KismetCalculator.compute(f, s, book).evFresh();
            s.sellMode = Settings.SellMode.INSTA_SELL;
            assertTrue(KismetCalculator.compute(f, s, book).evFresh() <= offer, f.id());
        }
    }

    @Test
    void anOpenDungeonChest() {
        LootTables.Floor m7 = LootTables.floor("M7");
        String shard = GuaranteedLoot.floor(m7.table()).shards().getFirst();
        ChestReading chest = chest("Bedrock", item("RECOMBOBULATOR_3000", "Recombobulator 3000", 1), item(shard, "Shard", 1),
                item(null, "Wither Essence x40", 1), item(null, "Undead Essence x60", 1), item("SADAN_BROOCH", "Sadan's Brooch", 1));
        follows("table drops", () -> ChestEvaluator.evaluate(m7, s, book, chest).tableValue());
        follows("essence and shard", () -> ChestEvaluator.evaluate(m7, s, book, chest).guaranteedValue());
        follows("other loot", () -> ChestEvaluator.evaluate(m7, s, book, chest).extraValue());
        follows("the profit", () -> ChestEvaluator.evaluate(m7, s, book, chest).net());
        follows("the profit at Croesus", () -> CroesusProfits.of("M7", List.of(new CroesusProfits.Seen(11, chest)), s, book,
                t -> false, t -> false, t -> false).rows().getFirst().profit());
    }

    @Test
    void kuudraChests() {
        ChestReading paid = chest(ChestDetector.PAID, item(null, "Crimson Essence x1500", 1), item("KUUDRA_TEETH", "Kuudra Teeth", 3),
                item("SHARD_KRAKEN", "Kraken Shard", 2), item("MANDRAA", "Mandraa", 1));
        for (KuudraTables.Tier t : KuudraTables.all().values()) {
            follows(t.id() + ", an average chest", () -> KuudraCalculator.evaluate(t, s, book, chest(ChestDetector.PAID)).rerollEv());
            if (!t.guaranteed().isEmpty()) follows(t.id() + ", what every chest has", () -> KuudraCalculator.evaluate(t, s, book, chest(ChestDetector.PAID)).guaranteed());
            follows(t.id() + ", an open chest", () -> KuudraCalculator.evaluate(t, s, book, paid).current());
            follows(t.id() + " at Croesus", () -> KuudraProfits.of(t, List.of(new CroesusProfits.Seen(11, paid)), s, book,
                    x -> false, x -> false, x -> false).rows().getFirst().profit());
        }
    }

    @Test
    void theProfitTracker() {
        for (String tag : List.of("ESSENCE_WITHER", "ESSENCE_CRIMSON", "SHARD_KRAKEN", "KUUDRA_TEETH", "ENCHANTMENT_REJUVENATE_3", "RECOMBOBULATOR_3000")) {
            follows(tag, () -> {
                TrackerPrices.Coins unit = TrackerPrices.unit(TrackerStats.Kind.LOOT, tag, s, book, t -> false, System.currentTimeMillis());
                return s.sellMode == Settings.SellMode.INSTA_SELL ? unit.insta() : unit.offer();
            });
        }
    }
}
