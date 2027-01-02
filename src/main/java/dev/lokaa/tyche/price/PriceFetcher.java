package dev.lokaa.tyche.price;

import dev.lokaa.tyche.core.ChestDiscount;
import dev.lokaa.tyche.core.CostlyDrops;
import dev.lokaa.tyche.core.KuudraCalculator;
import dev.lokaa.tyche.core.KuudraTables;
import dev.lokaa.tyche.core.LootItem;
import dev.lokaa.tyche.core.LootTables;
import dev.lokaa.tyche.core.PriceBook;
import dev.lokaa.tyche.core.PriceBook.Basis;
import dev.lokaa.tyche.core.PriceRange;
import dev.lokaa.tyche.core.PriceState;
import dev.lokaa.tyche.core.PriceState.Kind;
import dev.lokaa.tyche.core.PricesAhead;
import dev.lokaa.tyche.core.Settings;

import java.nio.file.Path;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.function.Consumer;

/**
 * Keeps the {@link PriceBook} filled from public endpoints in the background, and tells how each item's price stands:
 * {@link #state}. Read-only GET requests, no API key.
 * <ul>
 *   <li>{@link BazaarPrices}: every Bazaar item and the Kismet Feather, in one request to Hypixel.</li>
 *   <li>{@link AuctionPrices}: the lowest BIN of an auction item, one request each to Coflnet.</li>
 *   <li>{@link AveragePrices}: the week's median of an item, one or two requests each to Coflnet.</li>
 *   <li>{@link ElectionPerks}: the mayor's perks, for {@link ChestDiscount}.</li>
 * </ul>
 * Everything asked of Coflnet shares one {@link RateLimit}.
 */
public final class PriceFetcher {

    private static final long SAVE_AFTER_MS = 10_000;
    /** How {@link #problem(Settings, Collection, PriceRange)} ends when all that is missing can't change the verdict. */
    public static final String STANDS = " still loading, the verdict stands";

    private final PriceBook book;
    private final Coflnet coflnet;
    private final BazaarPrices bazaar;
    private final ElectionPerks election;
    private final AuctionPrices auctions;
    private final AveragePrices averages;
    private final LastFloors lastFloors = new LastFloors();
    /** How long failed lookups on the Auction House and of averages wait for another try. Shorter in tests. */
    long retryMs = 60_000;
    /** Prices older than this aren't used for a verdict while newer ones are on their way. */
    long outdatedMs = PriceState.OUTDATED_MS;
    private volatile Consumer<String> log = msg -> {};
    private volatile SavedPrices saved = null;

    public PriceFetcher(PriceBook book) {
        this.book = book;
        Site site = new Site();
        Consumer<String> logger = msg -> log.accept(msg);
        // Its own thread, so that the Bazaar never waits behind a queue of spaced-out auction lookups.
        ExecutorService hypixel = LookupQueue.worker("Tyche-bazaar");
        coflnet = new Coflnet(site);
        bazaar = new BazaarPrices(book, site, hypixel, logger);
        election = new ElectionPerks(book, site, hypixel, logger);
        // Each fills in for the other: without a listing the week's sales are the price, and without sales the listing is.
        auctions = new AuctionPrices(book, coflnet, this::askWhatItSoldFor, logger);
        averages = new AveragePrices(book, coflnet, auctions.queue, () -> retryMs, this::askForListing, logger);
    }

    /** Starts with the prices of the last session, and keeps those of this one for the next. */
    public void remember(Path file) {
        remember(file, SAVE_AFTER_MS);
    }

    void remember(Path file, long afterMs) {
        SavedPrices saved = new SavedPrices(book, lastFloors, file, afterMs);
        auctions.queue.changed = averages.queue.changed = bazaar.changed = lastFloors.changed = saved::changed;
        this.saved = saved;
    }

    /** For when the game closes: has what is new saved without waiting for more. */
    public void saveNow() {
        if (saved != null) saved.saveNow();
    }

    private void askWhatItSoldFor(Settings s, String tag) {
        averages.refreshNeeded(s, List.of(tag));
        Need need = auctions.queue.need(tag);
        if (need == Need.NOW) averages.first(List.of(tag));
        else averages.queue.need(tag, need);
    }

    private void askForListing(Settings s, String tag) {
        auctions.queue.addIfOlder(s, tag, auctions.queue.failed(tag) ? retryMs : cacheMs(s));
        auctions.queue.need(tag, averages.queue.need(tag));
    }

    private static long cacheMs(Settings s) {
        return s.priceCacheMinutes * 60_000L;
    }

    public void setLogger(Consumer<String> log) {
        this.log = log;
    }

    public String status() {
        return bazaar.status();
    }

    // ---- how prices stand ----

    /**
     * How an item's price stands. It says what is known, and asks for nothing: {@link #refreshIfStale} or
     * {@link #refreshKuudra} and then {@link #refreshMedians} do that, as often as you like.
     */
    public PriceState state(Settings s, String tag) {
        Basis basis = book.basis(tag, s);
        Double unit = book.unit(tag, s);
        PriceBook.Entry e = book.get(tag);
        double price = unit == null ? 0 : unit;
        return new PriceState(kind(s, tag, e), basis, price, basis == Basis.YOURS || e == null ? 0 : e.fetchedAt(), checked(s, tag, basis, e),
                basis == Basis.LISTING && price >= PriceBook.CHECK_FROM ? book.soldMedian(tag, System.currentTimeMillis()) : 0);
    }

    private Kind kind(Settings s, String tag, PriceBook.Entry e) {
        if (s.manualPrices.containsKey(tag)) return Kind.PRICED;
        if (averages.loading(s, tag) || renewing(tag)) return Kind.WAITING;
        if (e != null && e.market() == LootItem.Market.BZ) return bazaar.failed() ? Kind.FAILED : Kind.PRICED;
        if (failed(tag)) return Kind.FAILED;
        if (book.notListed(tag)) return Kind.NOT_LISTED;
        if (e != null) return Kind.PRICED;
        // Not asked for on the Auction House, because the Bazaar may have it.
        return bazaar.failed() && !bazaar.loaded() && !auctions.queue.queued(tag) ? Kind.FAILED : Kind.WAITING;
    }

    private boolean checked(Settings s, String tag, Basis basis, PriceBook.Entry e) {
        return switch (basis) {
            case LISTING -> e.soldAverage() > 0 || !averages.needed(s, tag);
            case BAZAAR -> book.average(tag) != null || !averages.needed(s, tag);
            default -> true;
        };
    }

    /** Whether a first answer about this item's Auction House price is on its way. Another try after a failure doesn't count. */
    public boolean loading(String tag) {
        return auctions.queue.loading(tag);
    }

    /** Whether the last lookup of this item's Auction House price failed, as opposed to nobody selling it. */
    public boolean failed(String tag) {
        return auctions.queue.failed(tag);
    }

    /** Whether a first answer about the median an item needs is on its way, or a newer price in place of one too old for a verdict. */
    public boolean medianLoading(Settings s, String tag) {
        return !s.manualPrices.containsKey(tag) && (averages.loading(s, tag) || renewing(tag));
    }

    /** One that nobody sells keeps its old price, so there is nothing to wait for. */
    private boolean renewing(String tag) {
        PriceBook.Entry e = book.get(tag);
        return e != null && !current(e) && auctions.queue.loading(tag) && !book.notListed(tag);
    }

    private boolean current(PriceBook.Entry e) {
        return e.market() == LootItem.Market.BZ || System.currentTimeMillis() - e.fetchedAt() <= outdatedMs;
    }

    /** Whether a price of these, or a median that one needs, is on its way. */
    public boolean waiting(Settings s, Collection<String> tags) {
        return tags.stream().anyMatch(tag -> pending(s, tag));
    }

    /** Whether what an item counts at can still change because a lookup that it needs isn't done. */
    private boolean pending(Settings s, String tag) {
        if (s.manualPrices.containsKey(tag)) return false;
        PriceBook.Entry e = book.get(tag);
        // Nobody sold it a few minutes ago. Another look is no reason to expect anyone now.
        boolean known = e != null && current(e) || book.notListed(tag) && auctions.queue.triedWithin(tag, outdatedMs);
        return !known && auctions.queue.queued(tag) || averages.loading(s, tag);
    }

    /**
     * The least and most that the prices still on their way can turn out to be, or null when there are none or it can't be told:
     * the Bazaar or something in the chest is still missing.
     *
     * @param inChest what the chests you can take hold
     * @param tags    everything that the verdict hangs on
     */
    public PriceRange range(Settings s, Collection<String> inChest, Collection<String> tags) {
        if (bazaarProblem(s) != null) return null;
        Map<String, Double> most = new HashMap<>();
        for (String tag : tags) if (pending(s, tag)) most.put(tag, most(s, tag));
        return most.isEmpty() || inChest.stream().anyMatch(most::containsKey) ? null : new PriceRange(book, most);
    }

    double most(Settings s, String tag) {
        PriceBook.Entry e = book.get(tag);
        if (e != null && e.market() == LootItem.Market.BZ) return e.sellOffer();
        return auctions.most(tag, outdatedMs, s.useAhSoldAverage);
    }

    /** Auction House lookups still waiting or running. */
    public int ahPending() {
        return auctions.queue.size();
    }

    /** Whether the Bazaar has answered at least once, so its prices are real, if perhaps a little old. */
    public boolean bazaarLoaded() {
        return bazaar.loaded();
    }

    /** Whether the last Bazaar fetch failed. */
    public boolean bazaarFailed() {
        return bazaar.failed();
    }

    /** How long the next lookup that somebody waits for is held back. */
    long coflnetDelay() {
        return coflnet.delay(Need.NOW);
    }

    /**
     * What is wrong with the prices of these items, in one line, or null when they are all as good as they get.
     * An item with a price from the last half hour or one you set yourself isn't waited for.
     */
    public String problem(Settings s, Collection<String> tags) {
        return problem(s, tags, null);
    }

    /** @param settled the prices still on their way, when the verdict is the same whatever they turn out to be, or null */
    public String problem(Settings s, Collection<String> tags, PriceRange settled) {
        if (settled == null) return problem(s, tags, true);
        String other = problem(s, tags, false);
        return other != null ? other : count(settled.size(), "price") + STANDS;
    }

    /**
     * Whether prices are good enough for a verdict to be firm. A median that is missing from the table can only make a fresh
     * chest worth less.
     *
     * @param inChest what the chests you can take hold
     * @param first   the verdict says to reroll another chest first, which hangs on the medians of the whole tables
     * @param settled see {@link #problem(Settings, Collection, PriceRange)}
     */
    public boolean firm(Settings s, Collection<String> inChest, Collection<String> tags, boolean first, PriceRange settled) {
        String problem = problem(s, tags, settled == null);
        return problem == null || problem.equals(medianProblem(s, tags, settled == null)) && medianProblem(s, first ? tags : inChest, settled == null) == null;
    }

    private String bazaarProblem(Settings s) {
        if (bazaar.failed()) return status();
        if (!bazaar.loaded()) return "Loading live prices...";
        if (bazaar.updating(outdatedMs)) return "Updating prices from " + bazaar.age() + "...";
        PriceBook.KismetPrice kismet = book.kismet();
        // Nobody offers one now, so the last one seen has to do. Without any there is no verdict, which says so itself.
        if (s.kismetManualPrice == null && kismet != null && kismet.at() < bazaar.fetchedAt()) return "No Kismets on the Bazaar, using their price from " + PriceBook.age(kismet.at());
        return null;
    }

    private String problem(Settings s, Collection<String> tags, boolean countLoading) {
        String bazaarProblem = bazaarProblem(s);
        if (bazaarProblem != null) return bazaarProblem;
        long now = System.currentTimeMillis();
        int loading = 0, failed = 0, costly = 0, old = 0, few = 0;
        long oldest = now;
        for (String tag : new LinkedHashSet<>(tags)) {
            if (s.manualPrices.containsKey(tag)) continue;
            PriceBook.Entry e = book.get(tag);
            boolean current = e != null && current(e);
            // What only checks a price that is there already is said by medianProblem.
            boolean checks = current && !averages.decides(s, tag);
            if (!checks && pending(s, tag)) {
                if (countLoading) loading++;
            } else if (!current && failed(tag)) {
                failed++;
            } else if (e == null) {
                // Cheap drops that nobody sells are common, and count as what they bring: nothing.
                if (book.notListed(tag) && CostlyDrops.contains(tag)) costly++;
            } else if (e.sellOffer() >= AveragePrices.CHECK_FROM) {
                Basis basis = book.basis(tag, s);
                if (basis == Basis.FEW_SALES) few++;
                if (basis != Basis.OLD_LISTING || current) continue;
                old++;
                oldest = Math.min(oldest, e.fetchedAt());
            }
        }
        if (loading > 0) return "Loading " + count(loading, "auction price") + ", may change...";
        if (failed > 0) return count(failed, "auction price") + " failed to load";
        if (costly > 0) return "No price for " + count(costly, "costly drop") + ", so this may be far off";
        if (old > 0) return count(old, "drop") + (old > 1 ? " aren't" : " isn't") + " listed now, using " + (old > 1 ? "prices from up to " : "the price from ") + PriceBook.age(oldest);
        if (few > 0) return count(few, "drop") + (few > 1 ? " aren't" : " isn't") + " listed and rarely sold" + (few > 1 ? ", so their prices are guesses" : ", so the price is a guess");
        return medianProblem(s, tags, countLoading);
    }

    /** What is wrong with only the medians that cap these drops' prices, or null. A cap can lower a price, never raise it. */
    public String medianProblem(Settings s, Collection<String> tags) {
        return medianProblem(s, tags, true);
    }

    private String medianProblem(Settings s, Collection<String> tags, boolean countLoading) {
        int loading = 0, unchecked = 0, unsold = 0;
        for (String tag : new LinkedHashSet<>(tags)) {
            if (!averages.needed(s, tag)) continue;
            boolean decides = averages.decides(s, tag);
            if (averages.loading(s, tag)) {
                if (!decides && countLoading) loading++;
            } else if (decides) {
                PriceBook.Entry e = book.get(tag);
                if (s.useAhSoldAverage && e != null && e.soldAverage() <= 0 && e.sellOffer() >= AveragePrices.CHECK_FROM) unsold++;
            } else if (book.average(tag) == null && averages.queue.failed(tag)) {
                unchecked++;
            }
        }
        if (loading > 0) return "Checking " + count(loading, "price") + ", may change...";
        if (unsold > 0) return "No sold average for " + count(unsold, "drop") + ", using the lowest BIN";
        if (unchecked > 0) return count(unchecked, "price") + " couldn't be checked for a spike";
        return null;
    }

    private static String count(int n, String what) {
        return n + " " + what + (n > 1 ? "s" : "");
    }

    /** How many of these drops wait for a first answer about their average price. Another try after a failure isn't waited for. */
    public int averagesLoading(Settings s, Collection<LootItem> drops) {
        int n = 0;
        for (LootItem it : drops) {
            String tag = it.tag();
            if (book.average(tag) != null || s.manualPrices.containsKey(tag)) continue;
            if (!averages.queue.tried(tag) || averages.queue.loading(tag) || auctions.queue.loading(tag) && (book.get(tag) == null || renewing(tag))) n++;
        }
        return n;
    }

    /** How many of these drops have no price at all because looking it up failed. One that nobody sells isn't counted. */
    public int pricesFailed(Settings s, Collection<LootItem> drops) {
        int n = 0;
        for (LootItem it : drops) {
            String tag = it.tag();
            if (book.average(tag) != null || book.get(tag) != null || s.manualPrices.containsKey(tag)) continue;
            if (failed(tag) || averages.queue.failed(tag) && !auctions.queue.tried(tag)
                    || bazaar.failed() && it.market() == LootItem.Market.BZ) n++;
        }
        return n;
    }

    // ---- asking for them ----

    /**
     * Has the Bazaar's prices ready before anything needs them, the Kismet's above all. Call it as often as you like: it asks for nothing
     * that is fresh enough for a verdict.
     */
    public void refreshBazaar(Settings s) {
        bazaar.refresh(s, false, Math.max(cacheMs(s), outdatedMs / 2));
    }

    /** Looks these up before everything else that waits, the first one first, because the open chest holds them. */
    public void first(Collection<String> tags) {
        auctions.queue.first(tags);
    }

    /** Refreshes Bazaar prices and the AH prices for a floor's table (plus extra tags) when they are stale. */
    public void refreshIfStale(Settings s, LootTables.Floor floor, Collection<String> extraAhTags, boolean force) {
        Set<String> ah = new LinkedHashSet<>();
        Set<String> bz = new LinkedHashSet<>();
        if (floor != null) {
            for (LootItem it : floor.items()) {
                if (it.market() == LootItem.Market.AH) ah.add(it.tag());
                else if (it.market() == LootItem.Market.BZ) bz.add(it.tag());
            }
        }
        if (extraAhTags != null) ah.addAll(extraAhTags);
        wanted(s, ah, bz, force);
    }

    /** Same for a Kuudra tier's paid chest. */
    public void refreshKuudra(Settings s, KuudraTables.Tier tier, boolean force) {
        if (tier == null) return;
        Set<String> ah = new LinkedHashSet<>(KuudraCalculator.tags(tier, LootItem.Market.AH, s));
        Set<String> bz = new LinkedHashSet<>(KuudraCalculator.tags(tier, LootItem.Market.BZ, s));
        for (KuudraTables.Guaranteed g : tier.guaranteed()) bz.add(g.tag());
        wanted(s, ah, bz, force);
    }

    /** A chest of this floor or Kuudra tier is open, so its prices load first the next time the game is started. */
    public void opened(String floor) {
        lastFloors.opened(floor, System.currentTimeMillis());
    }

    /**
     * Has the prices ready of the floors and Kuudra tiers whose chests may be opened next, and after those of the ones you
     * opened last before the game was started. Call it about once a second while on SkyBlock.
     */
    public void loadAhead(Settings s, Set<String> floors) {
        if (!floors.isEmpty()) {
            Set<String> ah = PricesAhead.tags(floors, LootItem.Market.AH, s), bz = PricesAhead.tags(floors, LootItem.Market.BZ, s);
            loadAhead(s, ah, bz);
            if (!bazaar.loaded() || waiting(s, ah) || waiting(s, bz)) return;
        }
        String last = lastFloors.next();
        if (last == null) return;
        // It tells which market an item sells on, and with that how much there is still to know of it.
        if (!bazaar.loaded()) {
            loadAhead(s, List.of(), List.of());
            return;
        }
        Set<String> ah = PricesAhead.tags(Set.of(last), LootItem.Market.AH, s), bz = PricesAhead.tags(Set.of(last), LootItem.Market.BZ, s);
        List<String> some = lastFloors.some(() -> {
            // Worked out once each, because prices can come in while this sorts.
            Map<String, Double> weights = new HashMap<>();
            for (String tag : ah) weights.put(tag, auctions.weight(tag));
            for (String tag : bz) weights.put(tag, averages.sellsOnBazaar(tag) ? averages.weight(tag) : auctions.weight(tag));
            return weights.keySet().stream().sorted(Comparator.comparingDouble((String tag) -> weights.get(tag)).reversed()).toList();
        });
        loadAhead(s, some.stream().filter(ah::contains).toList(), some.stream().filter(bz::contains).toList());
        if (!waiting(s, some)) lastFloors.loaded(some.stream().anyMatch(tag -> failed(tag) || averages.missing(s, tag)), System.currentTimeMillis());
    }

    /**
     * Loads prices that will be needed soon, slowly, so that they are there when a chest opens. Nothing starts for the
     * medians before the current prices are in, so this has to be called again. It leaves prices alone for longer than an
     * open chest does, but not until they are too old for a verdict.
     */
    public void loadAhead(Settings s, Collection<String> ah, Collection<String> bz) {
        refresh(s, new LinkedHashSet<>(ah), new LinkedHashSet<>(bz), false, Math.max(cacheMs(s), outdatedMs / 2));
        averages.refreshNeeded(s, bz);
        averages.refreshNeeded(s, ah);
    }

    /**
     * The same for what the open list of runs shows a colour by. What can move that and has no price yet, or one too old, comes before what nobody
     * waits for, as if a chest of those floors was open.
     */
    public void loadShown(Settings s, Collection<String> tags) {
        loadAhead(s, List.of(), tags);
        for (String tag : tags) {
            PriceBook.Entry e = book.get(tag);
            if ((e == null || !current(e)) && auctions.weight(tag) >= AveragePrices.MATTERS) auctions.queue.need(tag, Need.SOON);
        }
        averages.soon(tags);
    }

    /** Looks up what somebody waits for now, before anything that {@link #loadAhead} still has in the queue. */
    private void wanted(Settings s, Set<String> ah, Set<String> bz, boolean force) {
        refresh(s, ah, bz, force, cacheMs(s));
        for (String tag : ah) auctions.queue.need(tag, Need.SOON);
    }

    /**
     * Bazaar first (one request for everything), then one lowest-BIN lookup per AH item. An item listed as
     * Bazaar that the Bazaar turns out not to sell is looked up on the AH instead.
     */
    private void refresh(Settings s, Set<String> ah, Set<String> bz, boolean force, long ttl) {
        bazaar.refresh(s, force, ttl);
        election.refresh(s, retryMs);
        if (bazaar.loaded()) {
            for (String tag : bz) if (!averages.sellsOnBazaar(tag)) ah.add(tag);
        }
        for (String tag : ah) {
            if (force) auctions.queue.add(s, tag);
            else auctions.queue.addIfOlder(s, tag, auctions.queue.failed(tag) ? retryMs : ttl);
        }
    }

    /**
     * Looks up the week's average price of these drops where it is missing or old, those in {@code first} first. An auction item without one, because
     * none sold or the lookup failed, gets its lowest BIN looked up instead; Bazaar items have a current price anyway.
     */
    public void refreshAverages(Settings s, Collection<LootItem> first, Collection<LootItem> rest) {
        wanted(s, new LinkedHashSet<>(), Set.of(), false);
        if (!bazaar.loaded() && !bazaar.failed()) return; // it tells which market an item sells on
        Map<String, LootItem> drops = new LinkedHashMap<>();
        for (LootItem it : first) drops.putIfAbsent(it.tag(), it);
        for (LootItem it : rest) drops.putIfAbsent(it.tag(), it);
        for (LootItem it : drops.values()) {
            averages.refresh(s, it.tag(), bazaar.loaded() ? averages.sellsOnBazaar(it.tag()) : it.market() == LootItem.Market.BZ,
                    book.average(it.tag()) != null ? AveragePrices.TTL_MS : cacheMs(s));
        }
        averages.first(drops.keySet());
    }

    /**
     * Looks up the week's median of the drops that need one, where it is missing or old, those in {@code first} first. It caps
     * what a Bazaar drop counts at, and is the price of an auction item that nobody sells now. For the auction items in {@code first} it also
     * tells whether their lowest BIN is far off, which nothing waits for. The rest go by how much they can move what a
     * fresh chest is worth, and those that hardly do are spread out like {@link #loadAhead}.
     */
    public void refreshMedians(Settings s, Collection<String> first, Collection<String> rest) {
        Set<String> all = new LinkedHashSet<>(first);
        all.addAll(rest);
        averages.refreshNeeded(s, all);
        averages.refreshToWarn(s, first);
        // The chest's own drops are judged by what they go for now.
        auctions.queue.first(first.stream().filter(this::renewing).toList());
        averages.first(first);
        averages.soon(rest);
    }
}
