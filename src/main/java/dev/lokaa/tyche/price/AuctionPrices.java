package dev.lokaa.tyche.price;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import dev.lokaa.tyche.core.DropWeight;
import dev.lokaa.tyche.core.PriceBook;
import dev.lokaa.tyche.core.PriceState;
import dev.lokaa.tyche.core.Settings;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.function.BiConsumer;
import java.util.function.Consumer;

/**
 * Auction House lowest BIN: Coflnet {@code /auctions/tag/{tag}/active/bin}, the source the calculator page uses, one request
 * per item.
 */
final class AuctionPrices {

    final LookupQueue queue;
    private final PriceBook book;
    private final Coflnet coflnet;
    private final BiConsumer<Settings, String> toCheck;

    /** @param toCheck gets every item that can't be priced by a listing after its lookup, because there is none */
    AuctionPrices(PriceBook book, Coflnet coflnet, BiConsumer<Settings, String> toCheck, Consumer<String> log) {
        this.book = book;
        this.coflnet = coflnet;
        this.toCheck = toCheck;
        queue = new LookupQueue("Tyche-auctions", coflnet, coflnet::shutOut, null, this::weight, this::look, (s, tag, ex) -> {
            if (!(ex instanceof Coflnet.ShutOut)) log.accept("AH price fetch failed for " + tag + ": " + ex);
            book.ahFailed(tag, System.currentTimeMillis());
            if (book.listing(tag) == 0) toCheck.accept(s, tag);
        });
    }

    /** How much an item matters while its price isn't known. */
    double weight(String tag) {
        return DropWeight.of(tag, most(tag, PriceState.OUTDATED_MS, false));
    }

    /**
     * About the most an auction item can count at once its lookups are done. While its listing isn't in, that goes by what it sold for.
     *
     * @param youngMs a listing seen this long ago still holds
     * @param atSold  the item counts at its sold median, and not at the listing
     */
    double most(String tag, long youngMs, boolean atSold) {
        long now = System.currentTimeMillis();
        double median = book.soldMedian(tag, now);
        // Neither a listing nor its absence changes that.
        if (atSold && median > 0) return median;
        PriceBook.Entry e = book.get(tag);
        double seen = e == null ? 0 : e.sellOffer();
        if (!atSold && book.listing(tag) > 0 && e != null && now - e.fetchedAt() <= youngMs) return seen;
        double before = book.soldBefore(tag, now);
        return before > 0 ? Math.max(seen, before * PriceBook.MOST_TIMES_SOLD) : DropWeight.most(tag, seen);
    }

    private boolean look(Settings s, String tag) throws Exception {
        String rarity = Coflnet.rarity(tag), filter = Coflnet.filter(tag);
        double min = lowestBin(coflnet.ask(s.coflBaseUrl + "/auctions/tag/" + Coflnet.id(tag) + "/active/bin"
                + (filter.isEmpty() ? "" : "?" + filter), () -> queue.need(tag)), rarity);
        book.putAh(tag, min, null, System.currentTimeMillis());
        if (min == 0) toCheck.accept(s, tag);
        return true;
    }

    /** With at least this many other listings, one that is far below all of them is a mistake or bait. */
    private static final int ENOUGH_OTHERS = 3;

    /**
     * The cheapest of Coflnet's auctions in this rarity (null for any), or 0 when there is none. A single one far below all others is
     * left out: it sells at once, and would make a costly drop look worthless.
     */
    static double lowestBin(JsonElement response, String rarity) {
        JsonArray list = response.isJsonArray() ? response.getAsJsonArray()
                : response.isJsonObject() && response.getAsJsonObject().get("data") instanceof JsonArray data ? data : null;
        // Anything else is no answer. Taken for an empty list, it would say that nobody sells the item.
        if (list == null) throw new IllegalStateException("no auctions in response");
        List<Double> bids = new ArrayList<>();
        for (JsonElement a : list) {
            if (!a.isJsonObject()) continue;
            JsonObject auction = a.getAsJsonObject();
            JsonElement tier = auction.get("tier");
            if (rarity != null && (tier == null || !tier.isJsonPrimitive() || !rarity.equals(tier.getAsString()))) continue;
            double p = Site.num(auction, "startingBid");
            if (p <= 0) p = Site.num(auction, "price");
            if (p > 0) bids.add(p);
        }
        if (bids.isEmpty()) return 0;
        Collections.sort(bids);
        boolean alone = bids.size() > ENOUGH_OTHERS && bids.get(0) * PriceBook.MOST_TIMES_SOLD < bids.get(1);
        return bids.get(alone ? 1 : 0);
    }
}
