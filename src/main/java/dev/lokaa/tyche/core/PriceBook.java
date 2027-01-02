package dev.lokaa.tyche.core;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Live prices keyed by SkyBlock item id, and what each item counts at. An item without a price has no entry: nothing is
 * made up for it. {@link PriceState} says why one is missing.
 */
public class PriceBook {

    /**
     * What an item counts at.
     *
     * @param sellOffer Bazaar: what a sell offer gets (the insta-buy price); AH: what a listing gets, see {@link Basis}
     * @param instaSell Bazaar: insta-sell price (highest buy order)
     * @param soldAverage AH: the week's sold median, 0 when it is unknown or says too little
     * @param fetchedAt when the price was true, so for an item that is no longer listed, when it last was
     */
    public record Entry(double sellOffer, double instaSell, double soldAverage, LootItem.Market market,
                        String source, long fetchedAt) {}

    /**
     * What a Kismet Feather cost on the Bazaar.
     *
     * @param buyOrder what a buy order pays for one
     * @param at       when that was, which can be in an earlier session
     */
    public record KismetPrice(double instaBuy, double buyOrder, long at) {}

    /** Where the price an item counts at comes from. */
    public enum Basis {
        YOURS("your price"),
        BAZAAR("Bazaar"),
        BAZAAR_SELL("Bazaar insta-sell"),
        /** The offer now is above it. */
        BAZAAR_MEDIAN("Bazaar, 7-day median"),
        LISTING("lowest BIN"),
        /** Nothing is listed, or the player chose it. */
        SOLD_MEDIAN("7-day sold median"),
        /** The same for a dye that too few people bought in a week. */
        MONTH_MEDIAN("30-day sold median"),
        /** Nothing is listed and too few sold, so the cheapest listing the mod last saw. */
        OLD_LISTING("last seen BIN, none listed now"),
        /** No listing is known, and all there is are one or two sales. */
        FEW_SALES("one or two sales this week"),
        NONE("no price");

        public final String text;

        Basis(String text) {
            this.text = text;
        }
    }

    /** A median of fewer sales than this is as good as a single one of them, and one friend's price would move it. */
    public static final int ENOUGH_SALES = 3;
    /** An item with this many sales in one week has enough of them in the next, so that its median hardly jumps. */
    public static final int MANY_SALES = 10;
    /**
     * What an item sold for up to a week ago says about how much it can count at most, and never what it counts at. Its listing would
     * have to ask for more than this many times as much to prove it wrong.
     */
    public static final double MOST_TIMES_SOLD = 3;
    /** The source of an average that is made of a month's sales. */
    public static final String MONTH = "Month";
    /** Sell offers below this aren't held against anything. */
    public static final double CHECK_FROM = 100_000;
    /** A sold median older than this is no longer about the week that ends today. */
    public static final long MEDIAN_MS = 24 * 60 * 60_000L;

    /** A listing or Kismet price from an earlier session that is older than this says nothing any more. */
    static final long LISTING_MS = 7 * 24 * 60 * 60_000L;

    /**
     * What the Auction House said about an item.
     *
     * @param lowest     the cheapest listing last seen, 0 for never
     * @param seenAt     when that was
     * @param listed     whether the last answer had a listing
     * @param answeredAt when the last answer came, 0 when every lookup failed
     */
    private record Auction(double lowest, long seenAt, boolean listed, long answeredAt) {}

    /**
     * What is worth keeping of an item's price for when the game is started again. The Bazaar's prices all come in one request,
     * so there is no need to keep those.
     *
     * @param median   the week's median, or 0 without one. {@code instaSell} is the Bazaar's other side
     * @param bazaar   whether that is of Bazaar prices, not of sales on the Auction House
     * @param sales    how many sales it is made of, or null when that isn't known
     * @param listing  the cheapest listing last seen, 0 for none
     * @param month    whether the median is of a month's sales
     * @param gone     whether nobody listed it any more when the Auction House was last asked
     */
    public record Kept(double median, double instaSell, boolean bazaar, Integer sales, long medianAt, double listing, long listedAt, boolean month, boolean gone) {}

    private static final Auction NO_ANSWER = new Auction(0, 0, false, 0);

    private final Map<String, Entry> entries = new ConcurrentHashMap<>();
    /** What {@link #entries} for auction items are worked out from. Only used under this book's lock, like the next two. */
    private final Map<String, Auction> auctions = new HashMap<>();
    private final Map<String, Basis> auctionBasis = new ConcurrentHashMap<>();
    /** Prices averaged over the last week, for the drops of the RNG meters and to check current prices against. */
    private final Map<String, Entry> averages = new ConcurrentHashMap<>();
    /** How many sales an auction item's average is made of, where that is known. */
    private final Map<String, Integer> sales = new ConcurrentHashMap<>();
    /** Sold medians of earlier sessions that are too old to count. They only tell what an item can hardly be worth now. */
    private final Map<String, Kept> before = new HashMap<>();
    private volatile KismetPrice kismet = null;
    /** Whether Hypixel's election data has the perk that makes chests cheaper, or null before it was read. */
    private volatile Boolean discountElected = null;
    /** The same as the last reward chest's own cost showed it, or null. */
    private volatile Boolean discountSeen = null;
    private volatile long discountSeenAt = 0;
    /** Whether Hypixel's election data has the perk that raises taxes. */
    private volatile boolean taxesRaised = false;
    /** A cost seen longer ago than this no longer beats the election data. */
    static final long SEEN_MS = 30 * 60_000L;

    /** How long ago that was, as "just now", "6m ago" or "2h ago". */
    public static String age(long at) {
        long min = Math.max(0, System.currentTimeMillis() - at) / 60_000;
        return min == 0 ? "just now" : min < 120 ? min + "m ago" : min / 60 + "h ago";
    }

    /** Sets an item's price. One on the Auction House counts as listed at it. */
    public synchronized void put(String tag, Entry e) {
        entries.put(tag, e);
        if (e.market() == LootItem.Market.BZ) {
            auctions.remove(tag);
            auctionBasis.remove(tag);
        } else {
            auctions.put(tag, new Auction(e.sellOffer(), e.fetchedAt(), true, e.fetchedAt()));
            auctionBasis.put(tag, Basis.LISTING);
        }
    }

    /**
     * The Auction House's answer about an item: its cheapest listing, or 0 when nobody sells it. The last listing seen is
     * kept then, with its age. An item the Bazaar sells keeps its Bazaar price.
     *
     * @param soldAverage the week's sold median, or null to leave it as it was
     */
    public synchronized void putAh(String tag, double lbin, Double soldAverage, long now) {
        if (soldAverage != null) {
            averages.put(tag, new Entry(soldAverage, soldAverage, soldAverage, LootItem.Market.AH, "Week", now));
            sales.remove(tag);
        }
        Auction old = auctions.get(tag);
        auctions.put(tag, lbin > 0 ? new Auction(lbin, now, true, now)
                : new Auction(old == null ? 0 : old.lowest(), old == null ? 0 : old.seenAt(), false, now));
        settle(tag, now);
    }

    /** The Auction House couldn't be asked about an item. What it said before still holds, and without that an average will do. */
    public synchronized void ahFailed(String tag, long now) {
        auctions.putIfAbsent(tag, NO_ANSWER);
        settle(tag, now);
    }

    public Entry get(String tag) {
        return entries.get(tag);
    }

    /** An average made of an unknown number of prices, which is taken as enough. */
    public void putAverage(String tag, Entry e) {
        putAverage(tag, e, null);
    }

    /** @param sold how many sales an auction item's average is made of, or null when that isn't known */
    public synchronized void putAverage(String tag, Entry e, Integer sold) {
        averages.put(tag, e);
        if (sold == null) sales.remove(tag);
        else sales.put(tag, sold);
        settle(tag, e.fetchedAt());
    }

    /** Nobody bought the item in the last week, so an earlier average no longer holds. */
    public synchronized void noAverage(String tag, long now) {
        averages.remove(tag);
        sales.remove(tag);
        before.remove(tag);
        settle(tag, now);
    }

    public Entry average(String tag) {
        return averages.get(tag);
    }

    /**
     * Works out what an auction item counts at: its cheapest listing, whatever it sold for. {@link #unit} takes the median instead when the
     * player wants that. With nothing listed the median counts, then the last listing.
     */
    private void settle(String tag, long now) {
        Entry current = entries.get(tag);
        if (current != null && current.market() == LootItem.Market.BZ) return;
        Auction a = auctions.get(tag);
        Entry week = averages.get(tag);
        // Until the Auction House or the Bazaar was asked, an average is only an average.
        if (a == null) return;
        if (week != null && week.market() != LootItem.Market.AH) week = null;
        double median = soldMedian(tag, Math.max(now, a.answeredAt()));
        if (a.listed() && a.lowest() > 0) {
            set(tag, a.lowest(), median, a.seenAt(), Basis.LISTING);
        } else if (median > 0) {
            set(tag, median, median, Math.max(a.answeredAt(), week.fetchedAt()), medianOf(week));
        } else if (a.lowest() > 0) {
            set(tag, a.lowest(), 0, a.seenAt(), Basis.OLD_LISTING);
        } else if (week != null && week.sellOffer() > 0) {
            set(tag, week.sellOffer(), 0, week.fetchedAt(), Basis.FEW_SALES);
        } else {
            entries.remove(tag);
            auctionBasis.put(tag, Basis.NONE);
        }
    }

    private static Basis medianOf(Entry average) {
        return average.source().equals(MONTH) ? Basis.MONTH_MEDIAN : Basis.SOLD_MEDIAN;
    }

    /** The week's sold median of an auction item, or 0 when it is unknown, too old or of too few sales to go by. */
    public synchronized double soldMedian(String tag, long now) {
        Entry week = averages.get(tag);
        return week != null && week.market() == LootItem.Market.AH && soldEnough(tag) && now - week.fetchedAt() <= MEDIAN_MS ? week.sellOffer() : 0;
    }

    /**
     * What an auction item that sells often went for in the last seven days, however old that is, or 0. Never a price for a
     * verdict: {@link #soldMedian} is.
     */
    public synchronized double soldBefore(String tag, long now) {
        Entry week = averages.get(tag);
        Kept k = before.get(tag);
        double median = week != null ? week.market() == LootItem.Market.AH ? week.sellOffer() : 0 : k == null ? 0 : k.median();
        Integer sold = week != null ? sales.get(tag) : k == null ? null : k.sales();
        long at = week != null ? week.fetchedAt() : k == null ? 0 : k.medianAt();
        return sold != null && sold >= MANY_SALES && now - at <= LISTING_MS ? median : 0;
    }

    /** What to keep of every price that another session can still use. */
    public synchronized Map<String, Kept> keep() {
        Map<String, Kept> out = new TreeMap<>();
        Set<String> tags = new HashSet<>(averages.keySet());
        tags.addAll(auctions.keySet());
        tags.addAll(before.keySet());
        for (String tag : tags) {
            Entry week = averages.get(tag);
            Auction a = auctions.getOrDefault(tag, NO_ANSWER);
            Kept old = before.get(tag);
            boolean gone = a.lowest() > 0 && !a.listed();
            if (week == null && old != null) {
                out.put(tag, new Kept(old.median(), old.instaSell(), false, old.sales(), old.medianAt(), a.lowest(), a.seenAt(), old.month(), gone));
                continue;
            }
            if (week == null && a.lowest() <= 0) continue;
            out.put(tag, new Kept(week == null ? 0 : week.sellOffer(), week == null ? 0 : week.instaSell(),
                    week != null && week.market() == LootItem.Market.BZ, sales.get(tag), week == null ? 0 : week.fetchedAt(), a.lowest(), a.seenAt(),
                    week != null && week.source().equals(MONTH), gone));
        }
        return out;
    }

    /**
     * Takes prices from an earlier session, each with its age, so that they count for no more than they would have if the game
     * had stayed open. What this session already knows stays.
     */
    public synchronized void restore(Map<String, Kept> kept, long now) {
        kept.forEach((tag, k) -> {
            if (k == null) return;
            if (k.median() > 0 && k.instaSell() >= 0 && k.medianAt() <= now && now - k.medianAt() <= MEDIAN_MS && !averages.containsKey(tag)) {
                LootItem.Market market = k.bazaar() ? LootItem.Market.BZ : LootItem.Market.AH;
                averages.put(tag, new Entry(k.median(), k.instaSell(), k.bazaar() ? 0 : k.median(), market, k.month() ? MONTH : "Week", k.medianAt()));
                if (k.sales() != null) sales.put(tag, k.sales());
            } else if (k.median() > 0 && !k.bazaar() && k.medianAt() <= now && now - k.medianAt() <= LISTING_MS && !averages.containsKey(tag)) {
                before.put(tag, k);
            }
            if (k.listing() > 0 && k.listedAt() <= now && now - k.listedAt() <= LISTING_MS && !entries.containsKey(tag) && !auctions.containsKey(tag)) {
                // This session hasn't been told so yet, and somebody can sell one by now.
                auctions.put(tag, new Auction(k.listing(), k.listedAt(), !k.gone(), k.gone() ? 0 : k.listedAt()));
                settle(tag, now);
            }
        });
    }

    private void set(String tag, double price, double median, long at, Basis basis) {
        entries.put(tag, new Entry(price, price, median, LootItem.Market.AH, "Live", at));
        auctionBasis.put(tag, basis);
    }

    private boolean soldEnough(String tag) {
        return averages.containsKey(tag) && sales.getOrDefault(tag, ENOUGH_SALES) >= ENOUGH_SALES;
    }

    /** Whether the Auction House was asked about an item, with or without an answer. */
    public synchronized boolean askedAh(String tag) {
        return auctions.containsKey(tag);
    }

    /** Whether the Auction House's last answer about an item was that nobody sells it. */
    public synchronized boolean notListed(String tag) {
        Auction a = auctions.get(tag);
        return a != null && !a.listed() && a.answeredAt() > 0;
    }

    /** An auction item's cheapest listing by the last answer, before it is held against the week's sales, or 0 for none. */
    public synchronized double listing(String tag) {
        Auction a = auctions.get(tag);
        return a != null && a.listed() ? a.lowest() : 0;
    }

    /** What an item counts at before tax, or null when there is no price: yours, else the live one by your selling settings. */
    public Double unit(String tag, Settings s) {
        Double yours = s.manualPrices.get(tag);
        if (yours != null) return yours;
        Entry e = get(tag);
        if (e == null) return null;
        if (e.market() == LootItem.Market.AH) return s.useAhSoldAverage && e.soldAverage() > 0 ? e.soldAverage() : e.sellOffer();
        return s.sellMode == Settings.SellMode.INSTA_SELL ? e.instaSell() : sellOffer(tag, e);
    }

    /** Where {@link #unit} comes from. */
    public Basis basis(String tag, Settings s) {
        if (s.manualPrices.containsKey(tag)) return Basis.YOURS;
        Entry e = get(tag);
        if (e == null) return Basis.NONE;
        if (e.market() == LootItem.Market.BZ) {
            return s.sellMode == Settings.SellMode.INSTA_SELL ? Basis.BAZAAR_SELL : capped(tag, e) ? Basis.BAZAAR_MEDIAN : Basis.BAZAAR;
        }
        if (!s.useAhSoldAverage || e.soldAverage() <= 0) return auctionBasis.getOrDefault(tag, Basis.LISTING);
        Entry week = average(tag);
        return week != null ? medianOf(week) : Basis.SOLD_MEDIAN;
    }

    /**
     * These prices with the week's averages in place of the current ones, for choices that take many runs to pay off.
     * An item without an average keeps its current price.
     */
    public PriceBook averaged() {
        PriceBook current = this;
        return new PriceBook() {
            @Override
            public Entry get(String tag) {
                Entry e = current.average(tag);
                return e != null ? e : current.get(tag);
            }

            @Override
            public Boolean discount() {
                return current.discount();
            }

            /** A mayor stays for a few days only. */
            @Override
            public boolean mayorTaxes() {
                return false;
            }

            @Override
            public KismetPrice kismet() {
                return current.kismet();
            }
        };
    }

    /**
     * What a sell offer gets for an item. On the Bazaar that is the best offer now, but never more than the week's median:
     * a single offer far above it says nothing about what anyone pays. {@code e} is the item's entry, which has the same
     * rule built in for an auction item.
     */
    public double sellOffer(String tag, Entry e) {
        Entry week = average(tag); // once, because a lookup on another thread can take it away in between
        return capped(week, e) ? week.sellOffer() : e.sellOffer();
    }

    /** Whether {@link #sellOffer} counts an item at the week's median because it is on offer for more than that. */
    public boolean capped(String tag, Entry e) {
        return capped(average(tag), e);
    }

    private static boolean capped(Entry week, Entry e) {
        return e.market() == LootItem.Market.BZ && week != null && week.market() == LootItem.Market.BZ && week.sellOffer() > 0 && week.sellOffer() < e.sellOffer();
    }

    /** Where an item sells: the market its live price came from, else the one its table names. */
    public LootItem.Market market(String tag, LootItem.Market table) {
        Entry e = get(tag);
        return e != null ? e.market() : table;
    }

    /**
     * Whether an item is one of the Auction House's, as far as the Bazaar's prices tell. Ask it once those are there. Only the Bazaar sells
     * essence, shards and books.
     */
    public boolean soldAtAuction(String tag) {
        Entry e = get(tag);
        return e != null ? e.market() == LootItem.Market.AH : !tag.startsWith("ESSENCE_") && !tag.startsWith("SHARD_") && !tag.startsWith("ENCHANTMENT_");
    }

    public Map<String, Entry> all() {
        return entries;
    }

    public void electedDiscount(boolean on) {
        // Someone else is in office since, so the last chest was from before that.
        if (discountElected != null && discountElected != on) discountSeen = null;
        discountElected = on;
    }

    public void electedTaxes(boolean raised) {
        taxesRaised = raised;
    }

    /** Whether {@link MayorTaxes} are in force. */
    public boolean mayorTaxes() {
        return taxesRaised;
    }

    /** A chest's cost showed whether the discount is on. */
    public void sawDiscount(boolean on, long now) {
        discountSeen = on;
        discountSeenAt = now;
    }

    private boolean discountFromChest() {
        return discountSeen != null && System.currentTimeMillis() - discountSeenAt < SEEN_MS;
    }

    /** Whether dungeon chests are 20% cheaper now, or null when nothing has told. See {@link ChestDiscount}. */
    public Boolean discount() {
        return discountFromChest() ? discountSeen : discountElected;
    }

    String discountSource() {
        return discountFromChest() ? "from a chest's cost" : "from the election";
    }

    /** The last price of a Kismet Feather that the Bazaar had, or null when none was ever seen. Nothing is made up for it. */
    public KismetPrice kismet() {
        return kismet;
    }

    /** Takes the Kismet price of an earlier session, with its age, until the Bazaar answers. */
    public synchronized void restoreKismet(KismetPrice kept, long now) {
        if (kept == null || kismet != null || !(kept.instaBuy() > 0) || !(kept.buyOrder() > 0)) return;
        if (kept.at() <= now && now - kept.at() <= LISTING_MS) kismet = kept;
    }

    public void setKismet(KismetPrice k) {
        this.kismet = k;
    }

    /** The entry for an item, or one of 0 coins when it has no price. */
    public Entry forItem(LootItem it) {
        Entry e = get(it.tag());
        return e != null ? e : new Entry(0, 0, 0, it.market(), "None", 0);
    }
}
