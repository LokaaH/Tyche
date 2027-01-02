package dev.lokaa.tyche.price;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import dev.lokaa.tyche.core.CostlyDrops;
import dev.lokaa.tyche.core.DropWeight;
import dev.lokaa.tyche.core.LootItem;
import dev.lokaa.tyche.core.PriceBook;
import dev.lokaa.tyche.core.Settings;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.LongSupplier;
import java.util.function.Supplier;

/**
 * The median prices of the last week, for the RNG meter and to hold current prices against: Coflnet
 * {@code /item/price/{tag}/analysis} for what auction items sold for, and {@code /bazaar/{tag}/history/week} for Bazaar items.
 * On a thread apart from the current prices: a meter menu shouldn't wait for all prices of a chest that was opened before it.
 */
final class AveragePrices {

    /** Bazaar drops on offer for less than this many coins count at that price, without a look at the week's median. */
    static final double CHECK_FROM = PriceBook.CHECK_FROM;
    /** A median that can move what a fresh chest is worth by less than this many coins isn't worth a place before others. */
    static final double MATTERS = 5_000;
    /** A week's average hardly moves in this time. */
    static final long TTL_MS = 6 * 60 * 60_000L;

    final LookupQueue queue;
    private final PriceBook book;
    private final Coflnet coflnet;
    private final LongSupplier retryMs;
    private final BiConsumer<Settings, String> notSold;
    private final Consumer<String> log;
    /** The market each queued item is looked up on: true for the Bazaar. */
    private final Map<String, Boolean> onBazaar = new ConcurrentHashMap<>();
    /**
     * Failed lookups in a row, and when there were three of them. The rest is skipped for a while then: without this the meter
     * menu would wait minutes for its advice while Coflnet is down. Only this queue's thread sets them.
     */
    private int failures = 0;
    private volatile long pausedAt = 0;

    /**
     * @param listings the lookups of current prices, which are of more use than what only checks them
     * @param retryMs how long a failed lookup waits for another try
     * @param notSold gets every auction item without an average, because none sold or the lookup failed
     */
    AveragePrices(PriceBook book, Coflnet coflnet, LookupQueue listings, LongSupplier retryMs, BiConsumer<Settings, String> notSold,
                  Consumer<String> log) {
        this.book = book;
        this.coflnet = coflnet;
        this.retryMs = retryMs;
        this.notSold = notSold;
        this.log = log;
        queue = new LookupQueue("Tyche-averages", coflnet, () -> paused() || coflnet.shutOut(), listings, this::weight, this::look, (s, tag, ex) -> {
            if (!(ex instanceof Coflnet.ShutOut)) log.accept("Average price fetch failed for " + tag + ": " + ex);
            boolean bazaar = Boolean.TRUE.equals(onBazaar.get(tag));
            if (++failures >= 3) {
                failures = 0;
                pausedAt = System.currentTimeMillis();
            } else if (!bazaar) {
                notSold.accept(s, tag);
            }
        });
    }

    /** A median can lower a price as far as to nothing. */
    double weight(String tag) {
        PriceBook.Entry e = book.get(tag);
        return DropWeight.of(tag, e == null ? DropWeight.most(tag, 0) : e.sellOffer());
    }

    private boolean paused() {
        return LookupQueue.within(pausedAt, retryMs.getAsLong());
    }

    /** Looks an item's average up when the last one is older than this. A failed lookup is tried again sooner, or later while the site is down. */
    void refresh(Settings s, String tag, boolean bazaar, long ttl) {
        boolean failed = queue.failed(tag);
        if (failed && paused() || queue.queued(tag)) return;
        // One from before the game was started counts too.
        PriceBook.Entry week = book.average(tag);
        if (!failed && week != null && LookupQueue.within(week.fetchedAt(), ttl)) return;
        onBazaar.put(tag, bazaar);
        queue.addIfOlder(s, tag, failed ? retryMs.getAsLong() : ttl);
    }

    /** Looks these up next, the first one before the rest. One that is known already and only gets newer isn't as urgent. */
    void first(Collection<String> tags) {
        queue.first(tags.stream().filter(tag -> !known(tag)).toList());
        for (String tag : tags) queue.need(tag, Need.SOON);
    }

    /** The open chest could have held these. One whose median hardly matters, or is known already, is looked up when nothing else waits. */
    void soon(Collection<String> tags) {
        for (String tag : tags) if (!known(tag) && weight(tag) >= MATTERS) queue.need(tag, Need.SOON);
    }

    /** Whether an item needs a median that couldn't be looked up. */
    boolean missing(Settings s, String tag) {
        return needed(s, tag) && !known(tag) && queue.failed(tag);
    }

    /** Whether there is an average young enough to hold a price against. */
    private boolean known(String tag) {
        PriceBook.Entry week = book.average(tag);
        return week != null && System.currentTimeMillis() - week.fetchedAt() <= PriceBook.MEDIAN_MS;
    }

    /**
     * Whether an item needs the week's median next to its current price, which one overpriced offer can set. Not when it
     * is cheap, because then the offer hardly matters.
     */
    boolean needed(Settings s, String tag) {
        // A Kismet is bought, not sold, so a high price for it is a real cost.
        if (s.manualPrices.containsKey(tag) || tag.equals("KISMET_FEATHER")) return false;
        PriceBook.Entry e = book.get(tag);
        if (e != null && e.market() == LootItem.Market.BZ) return s.sellMode == Settings.SellMode.SELL_OFFER && e.sellOffer() >= CHECK_FROM;
        return decides(s, tag);
    }

    /**
     * Whether the median is an auction item's price: nobody sells the item now, or the player
     * wants the sold average.
     */
    boolean decides(Settings s, String tag) {
        PriceBook.Entry e = book.get(tag);
        if (e != null && e.market() == LootItem.Market.BZ || !book.askedAh(tag) || s.manualPrices.containsKey(tag)) return false;
        return s.useAhSoldAverage || book.listing(tag) == 0;
    }

    /** Looks up the median of the items that need one, where it is missing or old. */
    void refreshNeeded(Settings s, Collection<String> tags) {
        for (String tag : new LinkedHashSet<>(tags)) if (needed(s, tag)) refresh(s, tag, sellsOnBazaar(tag), TTL_MS);
    }

    /** Looks up the median of the auction items that count at a listing, to warn when that is far off. Not of cheap ones, which hardly matter. */
    void refreshToWarn(Settings s, Collection<String> tags) {
        for (String tag : tags) if (!s.manualPrices.containsKey(tag) && !needed(s, tag) && book.listing(tag) >= CHECK_FROM) refresh(s, tag, false, TTL_MS);
    }

    /** Whether a first answer about a median that an item needs is on its way. */
    boolean loading(Settings s, String tag) {
        return needed(s, tag) && !known(tag) && !queue.failed(tag) && (queue.queued(tag) || !queue.tried(tag));
    }

    boolean sellsOnBazaar(String tag) {
        PriceBook.Entry e = book.get(tag);
        return e != null && e.market() == LootItem.Market.BZ;
    }

    private boolean look(Settings s, String tag) throws Exception {
        if (paused()) return false;
        long now = System.currentTimeMillis();
        if (Boolean.TRUE.equals(onBazaar.get(tag))) {
            BazaarPrices.Quote q = readHistory(coflnet.ask(s.coflBaseUrl + "/bazaar/" + Site.encode(tag) + "/history/week", () -> queue.need(tag)));
            if (q.buy() > 0 || q.sell() > 0) {
                book.putAverage(tag, new PriceBook.Entry(q.buy() > 0 ? q.buy() : q.sell(), q.sell() > 0 ? q.sell() : q.buy(), 0,
                        LootItem.Market.BZ, "Week", now));
            } else {
                book.noAverage(tag, now);
            }
        } else {
            Sold sold = sold(s, tag);
            if (sold.median() > 0) {
                book.putAverage(tag, new PriceBook.Entry(sold.median(), sold.median(), sold.median(), LootItem.Market.AH, sold.month() ? PriceBook.MONTH : "Week", now), sold.sales());
            } else {
                book.noAverage(tag, now);
                notSold.accept(s, tag);
            }
        }
        failures = 0;
        return true;
    }

    /** Looks at sales of clean items first: chests don't drop ones with stars or enchantments, which sell for more. */
    private Sold sold(Settings s, String tag) throws Exception {
        String filter = Coflnet.filter(tag);
        Supplier<Need> need = () -> queue.need(tag);
        String url = s.coflBaseUrl + "/item/price/" + Coflnet.id(tag) + "/analysis";
        // A rune's level is the kind of thing that Coflnet's clean items don't have.
        if (tag.startsWith("RUNE_")) return readSold(coflnet.ask(url + "?" + filter, need));
        Sold clean = readSold(coflnet.ask(url + "?" + (filter.isEmpty() ? "" : filter + "&") + "Clean=yes", need));
        if (clean.median() > 0 && !tooFew(tag, clean)) return clean;
        if (CostlyDrops.dye(tag)) {
            // Few people drop one, and one or two sales in a week can be a gift or a mistake.
            coflnet.await(need);
            try {
                Sold month = readMonth(coflnet.ask(s.coflBaseUrl + "/item/price/" + Coflnet.id(tag) + "/history/month", need));
                if (month.median() > 0 && !tooFew(tag, month)) return month;
            } catch (InterruptedException e) {
                throw e;
            } catch (Exception e) {
                // The week's few sales still say something.
                log.accept("Month of sales failed for " + tag + ": " + e);
            }
            if (clean.median() > 0) return clean;
        }
        coflnet.await(need);
        Sold all = readSold(coflnet.ask(url + (filter.isEmpty() ? "" : "?" + filter), need));
        // As soon as a clean one sells, only that one counts, so these say nothing about what it can count at next week.
        return new Sold(all.median(), all.sales() == null ? null : Math.min(all.sales(), PriceBook.MANY_SALES - 1), false);
    }

    private static boolean tooFew(String tag, Sold sold) {
        return CostlyDrops.dye(tag) && sold.sales() != null && sold.sales() < PriceBook.ENOUGH_SALES;
    }

    /**
     * @param median the middle price an item sold for, 0 when none did
     * @param sales  how many were sold, or null when the answer doesn't say
     * @param month  whether these are a month's sales, not a week's
     */
    record Sold(double median, Integer sales, boolean month) {}

    /** Coflnet's analysis of the sales of the last 7 days. */
    static Sold readSold(JsonElement analysis) {
        // Without this, an answer that isn't one would say that none sold.
        if (!(analysis instanceof JsonObject o) || !o.has("medianPrice") && !o.has("totalSales")) throw new IllegalStateException("no sales in response");
        int sales = (int) Site.num(o, "totalSales");
        return new Sold(Site.num(o, "medianPrice"), sales > 0 ? sales : null, false);
    }

    /** Coflnet's sales of the last 30 days: how many there were at a time, and their average. The middle sale's price counts. */
    static Sold readMonth(JsonElement points) {
        if (!points.isJsonArray()) throw new IllegalStateException("no month of sales in response");
        TreeMap<Double, Integer> sold = new TreeMap<>();
        int sales = 0;
        for (JsonElement p : points.getAsJsonArray()) {
            if (!(p instanceof JsonObject o)) continue;
            double average = Site.num(o, "avg");
            int volume = (int) Site.num(o, "volume");
            if (average <= 0 || volume <= 0) continue;
            sold.merge(average, volume, Integer::sum);
            sales += volume;
        }
        int before = 0;
        for (Map.Entry<Double, Integer> e : sold.entrySet()) {
            before += e.getValue();
            // With an even number of sales the lower of the middle two, so that a price is never made up.
            if (before * 2 >= sales) return new Sold(e.getKey(), Math.min(sales, PriceBook.MANY_SALES - 1), true);
        }
        return new Sold(0, null, true);
    }

    /**
     * The median prices in Coflnet's Bazaar history, or 0 for a side without any. The middle one of a week's prices,
     * unlike their mean, isn't moved by a spike or crash that lasts less than half of it.
     */
    static BazaarPrices.Quote readHistory(JsonElement points) {
        List<Double> buy = new ArrayList<>(), sell = new ArrayList<>();
        for (JsonElement p : points.getAsJsonArray()) {
            if (!p.isJsonObject()) continue;
            double b = Site.num(p.getAsJsonObject(), "buy"), s = Site.num(p.getAsJsonObject(), "sell");
            if (b > 0) buy.add(b);
            if (s > 0) sell.add(s);
        }
        return new BazaarPrices.Quote(median(buy), median(sell));
    }

    private static double median(List<Double> values) {
        if (values.isEmpty()) return 0;
        Collections.sort(values);
        int n = values.size();
        return (values.get((n - 1) / 2) + values.get(n / 2)) / 2;
    }
}
