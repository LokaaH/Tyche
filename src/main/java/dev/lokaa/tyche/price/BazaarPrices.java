package dev.lokaa.tyche.price;

import com.google.gson.stream.JsonReader;
import com.google.gson.stream.JsonToken;
import dev.lokaa.tyche.core.LootItem;
import dev.lokaa.tyche.core.PriceBook;
import dev.lokaa.tyche.core.Settings;

import java.io.IOException;
import java.io.Reader;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;

/** The Bazaar and the Kismet Feather: Hypixel's public {@code /v2/skyblock/bazaar}, one request for every product. */
final class BazaarPrices {

    private final PriceBook book;
    private final Site site;
    private final ExecutorService worker;
    private final Consumer<String> log;
    private final AtomicBoolean busy = new AtomicBoolean();
    /** When the next fetch is due counts from here. After a failure it is set back, to retry sooner. */
    private volatile long triedAt = 0;
    private volatile boolean loaded = false;
    private volatile boolean failed = false;
    /** When the prices in use were fetched, 0 before the first. */
    private volatile long fetchedAt = 0;
    private volatile int items = 0;
    /** Run after new prices came. */
    volatile Runnable changed = () -> {};

    /** How long a failed request waits for another try. */
    private static final long RETRY_MS = 60_000;

    BazaarPrices(PriceBook book, Site site, ExecutorService worker, Consumer<String> log) {
        this.book = book;
        this.site = site;
        this.worker = worker;
        this.log = log;
    }

    void refresh(Settings s, boolean force, long ttl) {
        if (!force && LookupQueue.within(triedAt, failed ? Math.min(ttl, RETRY_MS) : ttl)) return;
        if (busy.compareAndSet(false, true)) worker.submit(() -> fetch(s));
    }

    /** Whether it has answered at least once, so its prices are real, if perhaps a little old. */
    boolean loaded() {
        return loaded;
    }

    /** Whether the last fetch failed. */
    boolean failed() {
        return failed;
    }

    /** Whether new prices are on their way while the ones in use are older than this. */
    boolean updating(long outdatedMs) {
        return busy.get() && System.currentTimeMillis() - fetchedAt > outdatedMs;
    }

    long fetchedAt() {
        return fetchedAt;
    }

    String age() {
        return PriceBook.age(fetchedAt);
    }

    String status() {
        if (failed) return "Prices: Bazaar fetch failed, " + (loaded ? "using prices from " + age() : "none loaded yet");
        return loaded ? "Prices: live (" + items + " Bazaar items, " + age() + ")" : "Prices: not loaded yet";
    }

    private void fetch(Settings s) {
        try {
            Map<String, Quote> products;
            try (Reader body = site.get(s.bazaarUrl)) {
                products = readBazaar(body);
            }
            long now = System.currentTimeMillis();
            int n = 0;
            for (Map.Entry<String, Quote> e : products.entrySet()) {
                double buy = e.getValue().buy(), sell = e.getValue().sell();
                // With no offers on either side it is worth nothing right now, unless there was a price before.
                PriceBook.Entry before = book.get(e.getKey());
                if (buy <= 0 && sell <= 0 && before != null && before.sellOffer() > 0) continue;
                // Nobody to insta-sell to means 0. A sell offer still has the buy orders to go by.
                book.put(e.getKey(), new PriceBook.Entry(buy > 0 ? buy : sell, sell, 0, LootItem.Market.BZ, "Live", now));
                if ("KISMET_FEATHER".equals(e.getKey()) && (buy > 0 || sell > 0)) {
                    book.setKismet(new PriceBook.KismetPrice(buy > 0 ? buy : sell, sell > 0 ? sell : buy, now));
                }
                n++;
            }
            changed.run();
            triedAt = now;
            loaded = true;
            failed = false;
            fetchedAt = now;
            items = n;
        } catch (Exception ex) {
            log.accept("Bazaar fetch failed: " + ex);
            failed = true;
            triedAt = System.currentTimeMillis();
        } finally {
            busy.set(false);
        }
    }

    /**
     * @param buy  what insta-buying costs (lowest sell offer)
     * @param sell what insta-selling pays (highest buy order)
     */
    record Quote(double buy, double sell) {}

    /**
     * Reads the best sell offer and buy order of every product and skips the rest, which is most of the response, so it
     * is never built in memory as a whole. The two prices in quick_status are only used for a product without open
     * orders: they average the best 2% of all orders, up to 5% off what a single item goes for.
     */
    static Map<String, Quote> readBazaar(Reader body) throws IOException {
        Map<String, Quote> out = null;
        JsonReader in = new JsonReader(body);
        in.beginObject();
        while (in.hasNext()) {
            if (!in.nextName().equals("products")) {
                in.skipValue();
                continue;
            }
            out = new HashMap<>();
            in.beginObject();
            while (in.hasNext()) {
                String id = in.nextName();
                Quote status = null;
                double buy = 0, sell = 0;
                in.beginObject();
                while (in.hasNext()) {
                    switch (in.nextName()) {
                        case "buy_summary" -> buy = readBest(in);
                        case "sell_summary" -> sell = readBest(in);
                        case "quick_status" -> {
                            if (in.peek() == JsonToken.BEGIN_OBJECT) status = readQuote(in);
                            else in.skipValue();
                        }
                        default -> in.skipValue();
                    }
                }
                in.endObject();
                if (status != null) out.put(id, new Quote(buy > 0 ? buy : status.buy(), sell > 0 ? sell : status.sell()));
            }
            in.endObject();
        }
        in.endObject();
        if (out == null || out.isEmpty()) throw new IllegalStateException("no products in response");
        return out;
    }

    /** The price of the first order in a list, which is the best one, or 0 when the list is empty. */
    private static double readBest(JsonReader in) throws IOException {
        if (in.peek() != JsonToken.BEGIN_ARRAY) {
            in.skipValue();
            return 0;
        }
        double best = 0;
        boolean first = true;
        in.beginArray();
        while (in.hasNext()) {
            if (!first || in.peek() != JsonToken.BEGIN_OBJECT) {
                in.skipValue();
                continue;
            }
            first = false;
            in.beginObject();
            while (in.hasNext()) {
                if (in.nextName().equals("pricePerUnit") && in.peek() == JsonToken.NUMBER) best = in.nextDouble();
                else in.skipValue();
            }
            in.endObject();
        }
        in.endArray();
        return best;
    }

    private static Quote readQuote(JsonReader in) throws IOException {
        double buy = 0, sell = 0;
        in.beginObject();
        while (in.hasNext()) {
            String field = in.nextName();
            boolean number = in.peek() == JsonToken.NUMBER;
            if (number && field.equals("buyPrice")) buy = in.nextDouble();
            else if (number && field.equals("sellPrice")) sell = in.nextDouble();
            else in.skipValue();
        }
        in.endObject();
        return new Quote(buy, sell);
    }
}
