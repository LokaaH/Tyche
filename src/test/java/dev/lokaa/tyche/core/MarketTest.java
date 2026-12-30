package dev.lokaa.tyche.core;

import dev.lokaa.tyche.core.LootItem.Market;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Item ids and markets, checked against the product ids of Hypixel's Bazaar API as of 26 December 2026. */
class MarketTest {

    private static final List<String> TIERS = List.of("BASIC", "HOT", "BURNING", "FIERY", "INFERNAL");

    private static Set<String> bazaar() throws IOException {
        try (InputStream in = MarketTest.class.getResourceAsStream("/bazaar-ids.txt")) {
            return Set.copyOf(new String(in.readAllBytes(), StandardCharsets.UTF_8).lines().toList());
        }
    }

    @Test
    void everyItemIsOnTheMarketItsTableNames() throws IOException {
        Set<String> bazaar = bazaar();
        for (LootTables.Floor f : LootTables.tables()) {
            for (LootItem it : f.items()) {
                if (it.market() != Market.NONE) assertEquals(bazaar.contains(it.tag()), it.market() == Market.BZ, f.id() + " " + it.tag());
            }
            GuaranteedLoot.Entry sure = GuaranteedLoot.floor(f.table());
            for (String shard : sure.shards()) assertTrue(bazaar.contains(shard), shard);
        }
        assertTrue(bazaar.containsAll(List.of(GuaranteedLoot.UNDEAD, GuaranteedLoot.WITHER)));
        assertTrue(bazaar.containsAll(KuudraKey.TAGS));
        for (KuudraTables.Tier t : KuudraTables.all().values()) {
            for (List<KuudraTables.SlotItem> slot : List.of(t.slot1(), t.slot2())) {
                for (KuudraTables.SlotItem it : slot) {
                    assertEquals(bazaar.contains(it.tag()), it.market() == Market.BZ, t.id() + " " + it.tag());
                }
            }
            for (KuudraTables.Guaranteed g : t.guaranteed()) assertTrue(bazaar.contains(g.tag()), g.tag());
        }
    }

    /** Hot to Infernal pieces only come from prestiging, and cost many times more. */
    @Test
    void kuudraChestsHoldPlainArmorOnly() {
        for (KuudraTables.Tier t : KuudraTables.all().values()) {
            int armor = 0;
            for (List<KuudraTables.SlotItem> slot : List.of(t.slot1(), t.slot2())) {
                for (KuudraTables.SlotItem it : slot) {
                    assertFalse(it.tag().matches("(HOT|BURNING|FIERY|INFERNAL)_(CRIMSON|AURORA|TERROR|HOLLOW|FERVOR)_.*"), it.tag());
                    assertFalse(it.name().matches("(Hot|Burning|Fiery|Infernal) (Crimson|Aurora|Terror|Hollow|Fervor) .*"), it.name());
                    if (it.tag().matches("(CRIMSON|AURORA|TERROR|HOLLOW|FERVOR)_(HELMET|CHESTPLATE|LEGGINGS|BOOTS)")) armor++;
                }
            }
            assertEquals(20, armor, t.id());
        }
    }

    /** Both were counted as 0 because of a misspelled id. A chest gives every shard the same id, so the name decides. */
    @Test
    void misspelledShardsHaveAValue() {
        PriceBook book = new PriceBook();
        book.put("SHARD_WITHER_SPECTER", bazaarPrice(15_000, 10_000));
        book.put("SHARD_CINDER_BAT", bazaarPrice(70_000, 30_000));
        Settings s = new Settings().normalise();
        s.bzTaxPct = 0;
        for (String name : List.of("Wither Spectre Shard", "Wither Specter Shard")) assertEquals(15_000, slot(name, s, book));
        for (String name : List.of("Cinderbat Shard", "Cinder Bat Shard")) assertEquals(70_000, slot(name, s, book));
    }

    private static double slot(String name, Settings s, PriceBook book) {
        ChestReading chest = new ChestReading("Paid Chest", List.of(new ChestReading.ChestItem("ATTRIBUTE_SHARD", name, List.of(), 1)),
                null, false, true, false, false, List.of());
        return KuudraCalculator.evaluate(KuudraTables.tier("INFERNAL"), s, book, chest).slot1().value();
    }

    private static PriceBook.Entry bazaarPrice(double buy, double sell) {
        return new PriceBook.Entry(buy, sell, 0, Market.BZ, "Live", 1);
    }

    @Test
    void bazaarDropsFollowTheInstaSellChoiceAndPayBazaarTax() {
        PriceBook book = new PriceBook();
        Settings s = new Settings().normalise();
        s.bzTaxPct = 1;
        s.ahTaxPct = 50;
        for (String[] at : new String[][]{{"F2", "RED_SCARF"}, {"M6", "SADAN_BROOCH"}, {"F1", "NECROMANCER_BROOCH"}, {"M1", "RED_NOSE"}}) {
            book.put(at[1], bazaarPrice(1000, 600));
            LootItem it = LootTables.floor(at[0]).item(at[1]);
            s.sellMode = Settings.SellMode.SELL_OFFER;
            assertEquals(990, KismetCalculator.afterTax(it, s, book), 1e-6, at[1]);
            s.sellMode = Settings.SellMode.INSTA_SELL;
            assertEquals(594, KismetCalculator.afterTax(it, s, book), 1e-6, at[1]);
        }
        book.put("MANDRAA", bazaarPrice(1000, 600));
        for (KuudraTables.SlotItem it : KuudraTables.tier("INFERNAL").slot1()) {
            if (it.tag().equals("MANDRAA")) assertEquals(594, KuudraCalculator.value(it, s, book), 1e-6);
        }
    }

    /** The wiki's BIN fees: 1% below 10M, 2% to 100M, 2.5% above, and 1% more on collecting. */
    @Test
    void auctionFeesGrowWithThePrice() {
        Settings s = new Settings().normalise();
        assertEquals(500_000 * 0.99, KismetCalculator.afterTax(500_000, Market.AH, s, new PriceBook()), 1e-3, "collecting is free up to 1M");
        assertEquals(990_000, KismetCalculator.afterTax(1_000_000, Market.AH, s, new PriceBook()), 1e-3);
        assertEquals(1_005_000 * 0.99 - 5_000, KismetCalculator.afterTax(1_005_000, Market.AH, s, new PriceBook()), 1e-3, "collecting leaves 1M");
        assertEquals(2_000_000 * 0.98, KismetCalculator.afterTax(2_000_000, Market.AH, s, new PriceBook()), 1e-3);
        assertEquals(9_000_000 * 0.98, KismetCalculator.afterTax(9_000_000, Market.AH, s, new PriceBook()), 1e-3);
        assertEquals(10_000_000 * 0.97, KismetCalculator.afterTax(10_000_000, Market.AH, s, new PriceBook()), 1e-3);
        assertEquals(100_000_000 * 0.97, KismetCalculator.afterTax(100_000_000, Market.AH, s, new PriceBook()), 1e-3);
        assertEquals(600_000_000 * 0.965, KismetCalculator.afterTax(600_000_000, Market.AH, s, new PriceBook()), 1e-3);
        assertEquals(600_000_000 * 0.9875, KismetCalculator.afterTax(600_000_000, Market.BZ, s, new PriceBook()), 1e-3);
        s.ahTaxPct = 0.5;
        assertEquals(500_000, KismetCalculator.afterTax(500_000, Market.AH, s, new PriceBook()), 1e-3);
        s.ahTaxPct = 0;
        assertEquals(600_000_000, KismetCalculator.afterTax(600_000_000, Market.AH, s, new PriceBook()), 1e-3, "0 means no tax at all");
    }

    /** Hypixel moves items between markets; the live price then knows better than the table. */
    @Test
    void theMarketAPriceCameFromDecidesTheTax() {
        PriceBook book = new PriceBook();
        Settings s = new Settings().normalise();
        s.bzTaxPct = 1;
        s.ahTaxPct = 50;
        LootItem blood = LootTables.floor("M7").item("WITHER_BLOOD");
        book.putAh("WITHER_BLOOD", 1000, null, 1);
        assertEquals(510, KismetCalculator.afterTax(blood, s, book), 1e-6);
        LootItem handle = LootTables.floor("M7").item("NECRON_HANDLE");
        book.put("NECRON_HANDLE", bazaarPrice(1000, 600));
        book.putAh("NECRON_HANDLE", 5000, null, 1); // a late auction lookup doesn't replace the Bazaar price
        s.sellMode = Settings.SellMode.INSTA_SELL;
        assertEquals(594, KismetCalculator.afterTax(handle, s, book), 1e-6);
    }
}
