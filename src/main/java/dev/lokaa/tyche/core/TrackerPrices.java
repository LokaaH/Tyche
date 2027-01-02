package dev.lokaa.tyche.core;

import java.util.Collection;
import java.util.TreeSet;
import java.util.function.Predicate;

/**
 * What the profit tracker counts things at: the mod's live prices, taxes and settings, but never a fallback price
 * or one that is out of date.
 */
final class TrackerPrices {

    static final String CHEST_KEY = "DUNGEON_CHEST_KEY", KISMET = "KISMET_FEATHER", WHEEL = "WHEEL_OF_FATE";

    /** A price older than this says too little about now. The mod's own refreshes are far more frequent. */
    static final long MAX_AGE_MS = 30 * 60_000L;

    /** What one of something counts at in a tracker, for each way to sell it. The same for both unless the Bazaar buys it. */
    record Coins(double offer, double insta) {
        private static Coins of(Double both) {
            return both == null ? null : new Coins(both, both);
        }
    }

    private TrackerPrices() {}

    private static boolean current(PriceBook.Entry e, Settings s, long now) {
        return e != null && current(e.fetchedAt(), s, now);
    }

    private static boolean current(long at, Settings s, long now) {
        // Someone who refreshes less often than that wants older prices.
        return now - at <= Math.max(MAX_AGE_MS, (s.priceCacheMinutes + 5) * 60_000L);
    }

    /**
     * Coins for one of it, or null when there is no real price (yet). How the player sells loot now makes no difference to it.
     *
     * @param medianLoading whether what the item usually sells for is still on its way. An odd Bazaar offer counts at no more than that
     */
    static Coins unit(TrackerStats.Kind kind, String tag, Settings s, PriceBook book, Predicate<String> medianLoading, long now) {
        return switch (kind) {
            case KISMET -> {
                if (s.kismetManualPrice != null) yield Coins.of(s.kismetManualPrice);
                PriceBook.KismetPrice k = book.kismet();
                if (k == null || !current(k.at(), s, now)) yield null;
                double v = KismetCalculator.kismetCost(s, book);
                yield v > 0 ? Coins.of(v) : null;
            }
            case KEY -> {
                Double manual = s.manualPrices.get(tag);
                PriceBook.Entry e = book.get(tag);
                if (manual != null) yield Coins.of(manual);
                if (!current(e, s, now)) yield null;
                // Bought the way you buy Kismets.
                double v = s.kismetMode == Settings.KismetMode.INSTA_BUY ? e.sellOffer() : e.instaSell();
                yield v > 0 ? Coins.of(v) : null;
            }
            case WHEEL -> bought(tag, s, book, now);
            case LOOT -> GuaranteedLoot.isEssence(tag) && !s.countEssence ? Coins.of(0.0) : loot(tag, s, book, medianLoading, now);
        };
    }

    /**
     * The same for a Kuudra chest, as {@link KuudraCalculator} counts it: essence always, and a key at what it costs you.
     *
     * @param tag for a key, its tier
     */
    static Coins kuudraUnit(TrackerStats.Kind kind, String tag, Settings s, PriceBook book, Predicate<String> medianLoading, long now) {
        return switch (kind) {
            case KISMET, WHEEL -> unit(kind, tag, s, book, medianLoading, now);
            case KEY -> {
                Double own = s.kuudraKeyCost.get(tag);
                if (own != null) yield Coins.of(own);
                for (String part : KuudraKey.TAGS) {
                    if (s.manualPrices.containsKey(part)) continue;
                    PriceBook.Entry e = book.get(part);
                    if (!current(e, s, now) || e.sellOffer() <= 0) yield null;
                }
                yield Coins.of(KuudraKey.calculated(KuudraTables.tier(tag), s, book));
            }
            case LOOT -> loot(tag, s, book, medianLoading, now);
        };
    }

    /** What one costs on the market, at once and without tax. */
    private static Coins bought(String tag, Settings s, PriceBook book, long now) {
        Double manual = s.manualPrices.get(tag);
        if (manual != null) return Coins.of(manual);
        PriceBook.Entry e = book.get(tag);
        return current(e, s, now) && e.sellOffer() > 0 ? Coins.of(e.sellOffer()) : null;
    }

    private static Coins loot(String tag, Settings s, PriceBook book, Predicate<String> medianLoading, long now) {
        if (medianLoading.test(tag)) return null;
        boolean manual = s.manualPrices.containsKey(tag);
        PriceBook.Entry e = book.get(tag); // once, because prices come and go on another thread
        if (!manual && !current(e, s, now)) return null;
        double offer = ChestEvaluator.extraUnitAfterTax(tag, s.selling(Settings.SellMode.SELL_OFFER), book);
        double insta = ChestEvaluator.extraUnitAfterTax(tag, s.selling(Settings.SellMode.INSTA_SELL), book);
        // The Bazaar knows it and has no price: it is a book or the like that nobody trades, so it is worth nothing.
        return offer > 0 || manual || e.market() == LootItem.Market.BZ ? new Coins(offer, insta) : null;
    }

    /**
     * The ones of these ids that the Auction House has the price of. None until the Bazaar has loaded, which has most of them.
     *
     * @param bazaarLoaded whether all of its prices are in the book. They come one by one, so the first ones there say nothing about the rest
     */
    static TreeSet<String> onlyAuctions(Collection<String> tags, PriceBook book, boolean bazaarLoaded) {
        if (!bazaarLoaded) return new TreeSet<>();
        TreeSet<String> out = new TreeSet<>(tags);
        out.removeIf(tag -> !book.soldAtAuction(tag));
        return out;
    }

    /**
     * The id a drop is priced by, or null when it can't be told. A pet's id doesn't say its rarity, so a Spirit Pet counts
     * only in the chests known to drop the Legendary one.
     */
    static String tag(ChestReading.ChestItem item, String floor, String chest) {
        LootTables.Floor table = LootTables.chest(floor, chest);
        LootItem known = table == null || !table.chestName().equals(chest) ? null : ChestEvaluator.identify(table, item);
        if (known != null) return known.tag();
        String tag = ChestEvaluator.extraTag(item);
        return "PET".equals(tag) ? null : tag;
    }
}
