package dev.lokaa.tyche.core;

import dev.lokaa.tyche.core.LootItem.Market;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class KuudraKeyTest {

    private final Settings s = new Settings();
    private final PriceBook book = new PriceBook();

    private void live(String tag, double buy) {
        book.put(tag, new PriceBook.Entry(buy, buy / 2, 0, Market.BZ, "Live", 1));
    }

    private double cost(String tier) {
        return KuudraKey.cost(KuudraTables.tier(tier), s, book);
    }

    private void livePrices() {
        live(KuudraKey.MYCELIUM, 2_000);
        live(KuudraKey.RED_SAND, 1_000);
        live(KuudraKey.STAR, 10_000);
    }

    /** The Emissaries' prices from the wiki, with Mycelium and Red Sand averaging 1,500. */
    @Test
    void everyTierAddsCoinsMaterialAndStars() {
        livePrices();
        assertEquals(200_000 + 2 * 1_500 + 20_000, cost("BASIC"), 1e-6);
        assertEquals(380_000 + 4 * 1_500 + 20_000, cost("HOT"), 1e-6);
        assertEquals(675_000 + 16 * 1_500 + 20_000, cost("BURNING"), 1e-6);
        assertEquals(1_275_000 + 40 * 1_500 + 20_000, cost("FIERY"), 1e-6);
        assertEquals(2_400_000 + 80 * 1_500 + 20_000, cost("INFERNAL"), 1e-6);
    }

    @Test
    void yourOwnPricesWin() {
        livePrices();
        s.manualPrices.put(KuudraKey.RED_SAND, 4_000.0);
        assertEquals(2_400_000 + 80 * 3_000 + 20_000, cost("INFERNAL"), 1e-6);
        s.kuudraKeyCost.put("INFERNAL", 0.0);
        assertEquals(0, cost("INFERNAL"));
    }

    /** The Infernal key's lore as Lokaa saw it on 27 December 2026: 20% off for reputation, then 3% for the Seal of the Family. */
    private static final List<String> LORE = List.of("Used to unlock the reward chest in", "the Infernal Tier of the Kuudra fight.", "",
            "* Co-op Soulbound *", "LEGENDARY", "", "Cost", "2,328,000 Coins", "Enchanted Red Sand x80", "Nether Star x2", "", "Click to trade!");

    @Test
    void theShopsOwnPriceReplacesTheWikis() {
        livePrices();
        KuudraTables.Tier infernal = KuudraKey.tier("Infernal Kuudra Key");
        assertEquals("INFERNAL", infernal.id());
        assertEquals(2_328_000, infernal.key().shopCoins(LORE));
        s.kuudraShopCoins.put("INFERNAL", 2_328_000.0);
        assertEquals(2_328_000 + 80 * 1_500 + 20_000, cost("INFERNAL"), 1e-6);
        assertEquals(1_275_000 + 40 * 1_500 + 20_000, cost("FIERY"), 1e-6);
    }

    /** The shop's own lines, and the tab list's on the Crimson Isle. */
    @Test
    void yourFactionsMaterialCounts() {
        assertEquals(false, KuudraKey.mageShop(LORE));
        assertEquals(true, KuudraKey.mageShop(List.of("Cost", "2,328,000 Coins", "Enchanted Mycelium x80", "Nether Star x2")));
        assertNull(KuudraKey.mageShop(List.of("Cost", "2,328,000 Coins")));
        assertEquals(true, KuudraKey.mage(List.of("Area: Crimson Isle", "", "\u00a75\u00a7lMage Reputation:", " 12,000")));
        assertEquals(false, KuudraKey.mage(List.of("Barbarian Reputation:")));
        assertNull(KuudraKey.mage(List.of("Area: Hub", "Reputation", "Dana: Mage Reputation: 5")));
        livePrices();
        s.boosts.mage = true;
        assertEquals(2_400_000 + 80 * 2_000 + 20_000, cost("INFERNAL"), 1e-6);
        s.boosts.mage = false;
        assertEquals(2_400_000 + 80 * 1_000 + 20_000, cost("INFERNAL"), 1e-6);
        assertEquals(false, s.boosts.unreadMaxed().mage, "It stays when the unread boosts are counted");
    }

    @Test
    void onlyOneKeysCoinsAreTaken() {
        assertEquals("BASIC", KuudraKey.tier("Kuudra Key").id());
        assertNull(KuudraKey.tier("Open Reward Chest"));
        KuudraKey key = KuudraTables.tier("INFERNAL").key();
        assertNull(key.shopCoins(List.of("Cost", "11,640,000 Coins"))); // five keys
        assertNull(key.shopCoins(List.of("2,328,000 Coins"))); // not a cost
        assertNull(key.shopCoins(List.of("Cost", "Infernal Kuudra Key")));
    }

    @Test
    void aMaterialWithoutAPriceIsNotFree() {
        double fallback = cost("INFERNAL");
        assertTrue(fallback > 2_500_000 && fallback < 2_700_000, "" + fallback);
        for (String tag : KuudraKey.TAGS) live(tag, 0);
        assertEquals(fallback, cost("INFERNAL"));
    }

    @Test
    void theChestPaysForTheCalculatedKey() {
        livePrices();
        ChestReading chest = new ChestReading("Paid Chest", List.of(), null, false, true, false, false, List.of());
        KuudraCalculator.Result r = KuudraCalculator.evaluate(KuudraTables.tier("INFERNAL"), s, book, chest);
        assertEquals(2_540_000, r.keyCost(), 1e-6);
        assertEquals(r.guaranteed() - 2_540_000, r.current(), 1e-6);
    }
}
