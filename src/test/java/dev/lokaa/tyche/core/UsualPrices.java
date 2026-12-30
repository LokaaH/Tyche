package dev.lokaa.tyche.core;

/** Live prices for tests that need believable ones: what the drops of a table usually go for, by the calculator page. */
final class UsualPrices {

    private UsualPrices() {}

    static PriceBook of(String id) {
        PriceBook book = new PriceBook();
        add(book, id);
        return book;
    }

    /** Fills in every drop of a floor or Kuudra tier that the calculator page had a price for. */
    static void add(PriceBook book, String id) {
        LootTables.Floor floor = LootTables.floor(id);
        if (floor != null) for (LootItem it : floor.items()) add(book, it.tag(), it.market(), it.defaultPrice());
        KuudraTables.Tier tier = KuudraTables.tier(id);
        if (tier == null) return;
        for (KuudraTables.SlotItem it : tier.slot1()) add(book, it.tag(), it.market(), it.defaultPrice() / it.count());
        for (KuudraTables.SlotItem it : tier.slot2()) add(book, it.tag(), it.market(), it.defaultPrice() / it.count());
    }

    private static void add(PriceBook book, String tag, LootItem.Market market, double price) {
        if (price <= 0 || book.get(tag) != null) return;
        book.put(tag, new PriceBook.Entry(price, Math.round(price * 0.96), 0, market, "Test", 1));
    }
}
