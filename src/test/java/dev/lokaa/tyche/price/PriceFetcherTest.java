package dev.lokaa.tyche.price;

import com.google.gson.JsonParser;
import com.sun.net.httpserver.HttpServer;
import dev.lokaa.tyche.core.LootItem;
import dev.lokaa.tyche.core.PriceBook;
import dev.lokaa.tyche.core.Settings;
import dev.lokaa.tyche.price.BazaarPrices.Quote;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.io.StringReader;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.http.HttpTimeoutException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Semaphore;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import java.util.zip.GZIPOutputStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PriceFetcherTest {

    private static final String BAZAAR = """
            {"success": true, "lastUpdated": 1, "products": {
              "KISMET_FEATHER": {"product_id": "KISMET_FEATHER",
                "sell_summary": [{"amount": 3, "pricePerUnit": 1630000.5, "orders": 1}, {"amount": 9, "pricePerUnit": 1600000}], "buy_summary": [],
                "quick_status": {"productId": "KISMET_FEATHER", "sellPrice": 1530000.5, "sellVolume": 7, "buyPrice": 1.71E6}},
              "NO_STATUS": {"product_id": "NO_STATUS"},
              "NULLS": {"quick_status": {"sellPrice": null, "buyPrice": 5}},
              "NULL_STATUS": {"quick_status": null}
            }, "extra": [1, {"a": 2}]}""";

    private static final Map<String, Quote> EXPECTED =
            Map.of("KISMET_FEATHER", new Quote(1_710_000, 1_630_000.5), "NULLS", new Quote(5, 0));

    /** The best open order counts, and the average in quick_status only when there is none. */
    @Test
    void readsOnlyThePricesFromTheBazaar() throws Exception {
        assertEquals(EXPECTED, BazaarPrices.readBazaar(new StringReader(BAZAAR)));
    }

    @Test
    void unpacksGzipAndTakesPlainText() throws Exception {
        byte[] plain = BAZAAR.getBytes(StandardCharsets.UTF_8);
        ByteArrayOutputStream packed = new ByteArrayOutputStream();
        try (GZIPOutputStream gz = new GZIPOutputStream(packed)) {
            gz.write(plain);
        }
        assertEquals(EXPECTED, BazaarPrices.readBazaar(Site.body(packed.toByteArray(), "gzip")));
        assertEquals(EXPECTED, BazaarPrices.readBazaar(Site.body(plain, "")));
    }

    @Test
    void anAnswerWithoutProductsIsAnError() {
        assertThrows(IllegalStateException.class, () -> BazaarPrices.readBazaar(new StringReader("{\"success\": false}")));
    }

    /** Stands in for both price sites. A path without an answer gets HTTP 500. */
    private static HttpServer site(Map<String, String> answers) throws Exception {
        return site(answers, path -> {});
    }

    /** @param before called with every request's path, and can hold the answer back */
    private static HttpServer site(Map<String, String> answers, Consumer<String> before) throws Exception {
        HttpServer server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        server.createContext("/", exchange -> {
            before.accept(exchange.getRequestURI().toString());
            String answer = answers.get(exchange.getRequestURI().toString());
            byte[] body = answer == null ? new byte[0] : answer.getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(answer == null ? 500 : 200, body.length == 0 ? -1 : body.length);
            exchange.getResponseBody().write(body);
            exchange.close();
        });
        server.start();
        return server;
    }

    private static Settings settings(HttpServer server) {
        Settings s = new Settings();
        String base = "http://127.0.0.1:" + server.getAddress().getPort();
        s.bazaarUrl = base + "/bazaar";
        s.coflBaseUrl = base;
        s.electionUrl = base + "/election";
        return s;
    }

    private static void await(BooleanSupplier done) throws Exception {
        for (int i = 0; i < 500 && !done.getAsBoolean(); i++) Thread.sleep(10);
        assertTrue(done.getAsBoolean(), "Nothing happened in 5 seconds");
    }

    @Test
    void aFailedBazaarFetchIsReportedUntilOneWorks() throws Exception {
        Map<String, String> answers = new ConcurrentHashMap<>();
        HttpServer server = site(answers);
        try {
            Settings s = settings(server);
            PriceFetcher prices = new PriceFetcher(new PriceBook());
            assertEquals("Loading live prices...", prices.problem(s, List.of()));
            prices.refreshIfStale(s, null, null, true);
            await(prices::bazaarFailed);
            assertFalse(prices.bazaarLoaded());
            assertEquals("Prices: Bazaar fetch failed, none loaded yet", prices.problem(s, List.of()));

            answers.put("/bazaar", BAZAAR);
            await(() -> {
                prices.refreshIfStale(s, null, null, true);
                return prices.bazaarLoaded();
            });
            await(() -> prices.problem(s, List.of("KISMET_FEATHER")) == null);

            answers.clear();
            await(() -> {
                prices.refreshIfStale(s, null, null, true);
                return prices.bazaarFailed();
            });
            assertTrue(prices.bazaarLoaded());
            assertEquals("Prices: Bazaar fetch failed, using prices from just now", prices.problem(s, List.of()));
        } finally {
            server.stop(0);
        }
    }

    /** A drop's median is asked for before the rest of the table's, only where it matters, and caps what the drop counts for. */
    @Test
    void anOverpricedOfferCountsAtTheWeeksMedian() throws Exception {
        // The answers come when the test is ready for them, however slow the machine is.
        Semaphore own = new Semaphore(0), rest = new Semaphore(0);
        String offer = "{\"buy_summary\": [{\"pricePerUnit\": %d}], \"sell_summary\": [{\"pricePerUnit\": 700000}], \"quick_status\": {}}";
        String bazaar = "{\"products\": {\"SPIKE\": " + offer.formatted(5_000_000) + ", \"OTHER\": " + offer.formatted(900_000)
                + ", \"BROKEN\": " + offer.formatted(800_000) + ", \"CHEAP\": " + offer.formatted(90_000) + "}}";
        HttpServer server = site(Map.of("/bazaar", bazaar, "/bazaar/SPIKE/history/week", "[{\"buy\": 800000, \"sell\": 700000}]",
                "/bazaar/OTHER/history/week", "[{\"buy\": 1000000, \"sell\": 700000}]"), path -> {
            if (path.endsWith("/history/week")) (path.contains("/SPIKE/") ? own : rest).acquireUninterruptibly();
        });
        try {
            Settings s = settings(server);
            s.kismetManualPrice = 1e6;
            PriceBook book = new PriceBook();
            PriceFetcher prices = new PriceFetcher(book);
            prices.refreshIfStale(s, null, null, true);
            await(prices::bazaarLoaded);
            List<String> table = List.of("OTHER", "BROKEN", "CHEAP", "SPIKE");
            prices.refreshMedians(s, List.of("SPIKE"), table);
            assertTrue(prices.medianLoading(s, "SPIKE"));
            assertFalse(prices.medianLoading(s, "CHEAP"));
            assertEquals("Checking 3 prices, may change...", prices.problem(s, table));
            own.release();
            await(() -> !prices.medianLoading(s, "SPIKE"));
            assertTrue(prices.medianLoading(s, "BROKEN"), "The chest's own drop goes first");
            assertNull(prices.medianProblem(s, List.of("SPIKE")), "Enough for a firm DON'T KISMET");
            assertEquals(800_000, book.sellOffer("SPIKE", book.get("SPIKE")));
            rest.release(2);
            await(() -> !prices.medianLoading(s, "BROKEN") && !prices.medianLoading(s, "OTHER"));
            assertEquals(900_000, book.sellOffer("OTHER", book.get("OTHER")), "Below the median the offer counts");
            assertEquals("1 price couldn't be checked for a spike", prices.problem(s, table));
            s.sellMode = Settings.SellMode.INSTA_SELL;
            assertNull(prices.problem(s, table), "Buy orders are real money");
        } finally {
            own.release();
            rest.release(2);
            server.stop(0);
        }
    }

    @Test
    void readsTheActivePerksOfMayorAndMinister() throws Exception {
        String paul = "{\"mayor\": {\"name\": \"Paul\", \"perks\": [{\"name\": \"EZPZ\"}%s]%s}}";
        String marauder = "{\"name\": \"Marauder\"}";
        assertEquals(Set.of("EZPZ"), ElectionPerks.activePerks(JsonParser.parseString(paul.formatted("", ""))));
        assertEquals(Set.of("EZPZ", "Marauder"), ElectionPerks.activePerks(JsonParser.parseString(paul.formatted(", " + marauder, ""))));
        assertEquals(Set.of("EZPZ", "Marauder"), ElectionPerks.activePerks(JsonParser.parseString(
                paul.formatted("", ", \"minister\": {\"name\": \"Paul\", \"perk\": " + marauder + "}"))));

        Map<String, String> answers = new ConcurrentHashMap<>(Map.of("/bazaar", BAZAAR));
        HttpServer server = site(answers);
        try {
            Settings s = settings(server);
            PriceBook book = new PriceBook();
            PriceFetcher prices = new PriceFetcher(book);
            prices.retryMs = 50;
            prices.refreshIfStale(s, null, null, true);
            await(prices::bazaarLoaded);
            assertNull(book.discount());
            answers.put("/election", paul.formatted(", " + marauder, ""));
            await(() -> {
                prices.refreshIfStale(s, null, null, false);
                return Boolean.TRUE.equals(book.discount());
            });
        } finally {
            server.stop(0);
        }
    }

    @Test
    void auctionPricesAreReportedWhileLoadingAndWhenTheyFail() throws Exception {
        HttpServer server = site(Map.of("/bazaar", BAZAAR, "/auctions/tag/SOLD/active/bin", "[{\"startingBid\": 5}]",
                "/auctions/tag/UNSOLD/active/bin", "[]"));
        try {
            Settings s = settings(server);
            PriceFetcher prices = new PriceFetcher(new PriceBook());
            prices.refreshIfStale(s, null, null, true);
            await(prices::bazaarLoaded);

            List<String> tags = List.of("SOLD", "UNSOLD", "BROKEN");
            prices.refreshIfStale(s, null, tags, false);
            // Lookups are spaced 400 ms apart, so none has landed yet.
            assertEquals("Loading 3 auction prices, may change...", prices.problem(s, tags));
            assertNull(prices.problem(s, List.of("KISMET_FEATHER")), "Other chests' prices don't matter");
            s.manualPrices.put("SOLD", 1.0);
            assertEquals("Loading 2 auction prices, may change...", prices.problem(s, tags));

            // Without a listing it also asks what the item sold for, which fails here.
            await(() -> !prices.problem(s, tags).startsWith("Loading"));
            s.manualPrices.clear();
            // Nobody selling an item is an answer. A lookup that failed is not.
            assertEquals("1 auction price failed to load", prices.problem(s, tags));
            assertNull(prices.problem(s, List.of("SOLD", "UNSOLD")));
        } finally {
            server.stop(0);
        }
    }

    @Test
    void oldPricesAreNotTrustedWhileNewOnesLoad() throws Exception {
        HttpServer server = site(Map.of("/bazaar", BAZAAR, "/auctions/tag/SOLD/active/bin", "[{\"startingBid\": 5}]"));
        try {
            Settings s = settings(server);
            PriceBook book = new PriceBook();
            PriceFetcher prices = new PriceFetcher(book);
            prices.refreshIfStale(s, null, null, true);
            await(prices::bazaarLoaded);
            book.putAh("SOLD", 4, null, System.currentTimeMillis() - prices.outdatedMs - 1);
            assertNull(prices.problem(s, List.of("SOLD")), "Nothing newer is coming, so this is as good as it gets");
            prices.refreshIfStale(s, null, List.of("SOLD"), false);
            assertEquals("Loading 1 auction price, may change...", prices.problem(s, List.of("SOLD")));
            await(() -> prices.ahPending() == 0);
            assertNull(prices.problem(s, List.of("SOLD")));
            assertEquals(5, book.get("SOLD").sellOffer());
        } finally {
            server.stop(0);
        }
    }

    @Test
    void theOpenChestsDropsAreLookedUpFirstAndFailuresAgainSoon() throws Exception {
        List<String> asked = new CopyOnWriteArrayList<>();
        HttpServer server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        server.createContext("/auctions/", exchange -> {
            asked.add(exchange.getRequestURI().getPath().split("/")[3]);
            exchange.sendResponseHeaders(500, -1);
            exchange.close();
        });
        server.start();
        try {
            Settings s = settings(server);
            PriceFetcher prices = new PriceFetcher(new PriceBook());
            prices.retryMs = 300;
            prices.refreshIfStale(s, null, List.of("A", "B", "C"), false);
            assertTrue(prices.loading("C"));
            prices.first(List.of("C", "NOT_WAITING"));
            await(() -> asked.size() == 3);
            assertTrue(asked.indexOf("C") < asked.indexOf("B"), "Asked in the order " + asked);
            await(() -> prices.ahPending() == 0);
            await(() -> {
                prices.refreshIfStale(s, null, List.of("A", "B", "C"), false);
                return asked.size() > 3;
            });
            assertFalse(prices.loading("C"), "A new try after a failure isn't waited for");
        } finally {
            server.stop(0);
        }
    }

    /** What was loaded during a run is there at once, and an opened chest doesn't wait behind what was only asked for ahead. */
    @Test
    void anOpenChestGoesBeforePricesLoadedAhead() throws Exception {
        List<String> asked = new CopyOnWriteArrayList<>();
        HttpServer server = site(Map.of("/bazaar", BAZAAR));
        server.createContext("/auctions/", exchange -> {
            asked.add(exchange.getRequestURI().getPath().split("/")[3]);
            byte[] body = "[{\"startingBid\": 5}]".getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(200, body.length);
            exchange.getResponseBody().write(body);
            exchange.close();
        });
        try {
            Settings s = settings(server);
            PriceBook book = new PriceBook();
            PriceFetcher prices = new PriceFetcher(book);
            List<String> ahead = IntStream.range(0, 4).mapToObj(i -> "AHEAD_" + i).toList();
            prices.loadAhead(s, ahead, Set.of());
            await(() -> book.get("AHEAD_0") != null);
            assertFalse(prices.loading("AHEAD_0"));
            prices.refreshIfStale(s, null, List.of("AHEAD_3", "NEW"), false);
            await(() -> book.get("AHEAD_3") != null && book.get("NEW") != null);
            assertFalse(asked.contains("AHEAD_1"), "Asked in the order " + asked);
            await(() -> prices.ahPending() == 0);
            assertEquals(5, asked.size());
            prices.loadAhead(s, ahead, Set.of());
            assertEquals(0, prices.ahPending(), "Asked again for fresh prices");
        } finally {
            server.stop(0);
        }
    }

    /** What the colours of Croesus's list hang on comes at the pace of an open chest, and the rest of it slowly. */
    @Test
    void theOpenListGetsTheDropsThatMatterFirst() throws Exception {
        List<String> asked = new CopyOnWriteArrayList<>();
        HttpServer server = site(Map.of("/bazaar", BAZAAR));
        server.createContext("/auctions/", exchange -> {
            asked.add(exchange.getRequestURI().getPath().split("/")[3]);
            byte[] body = "[{\"startingBid\": 5}]".getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(200, body.length);
            exchange.getResponseBody().write(body);
            exchange.close();
        });
        try {
            Settings s = settings(server);
            PriceBook book = new PriceBook();
            PriceFetcher prices = new PriceFetcher(book);
            List<String> drops = List.of("SHADOW_FURY", "LAST_BREATH", "LIVID_DAGGER", "SHADOW_ASSASSIN_CHESTPLATE", "AOTE_STONE"), none = List.of("NO_DROP_1", "NO_DROP_2");
            List<String> all = new ArrayList<>(none);
            all.addAll(drops);
            await(() -> {
                prices.refreshBazaar(s);
                return prices.bazaarLoaded();
            });
            long start = System.currentTimeMillis();
            await(() -> {
                prices.loadShown(s, all);
                return drops.stream().allMatch(tag -> book.get(tag) != null);
            });
            // The first one can have started before it was known to matter.
            assertTrue(System.currentTimeMillis() - start < 2_500, "Took " + (System.currentTimeMillis() - start) + " ms");
            assertTrue(asked.stream().filter(none::contains).count() <= 1, "Asked in the order " + asked);
        } finally {
            server.stop(0);
        }
    }

    /** As in the hub with many runs at Croesus. An open chest must not make what is only loaded ahead use up the limit. */
    @Test
    void aSecondChestDoesNotWaitForPricesLoadedAhead() throws Exception {
        List<String> asked = new CopyOnWriteArrayList<>();
        HttpServer server = site(Map.of("/bazaar", BAZAAR));
        server.createContext("/auctions/", exchange -> {
            asked.add(exchange.getRequestURI().getPath().split("/")[3]);
            byte[] body = "[{\"startingBid\": 5}]".getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(200, body.length);
            exchange.getResponseBody().write(body);
            exchange.close();
        });
        try {
            Settings s = settings(server);
            PriceFetcher prices = new PriceFetcher(new PriceBook());
            prices.loadAhead(s, IntStream.range(0, 44).mapToObj(i -> "AHEAD_" + i).toList(), Set.of());
            for (String chest : List.of("FIRST_", "SECOND_")) {
                List<String> tags = IntStream.range(0, 10).mapToObj(i -> chest + i).toList();
                long opened = System.currentTimeMillis();
                // Asked for several times a second, as the panel does, for as long as the chest stays open.
                while (System.currentTimeMillis() - opened < 2_500) {
                    prices.refreshIfStale(s, null, tags, false);
                    if (System.currentTimeMillis() - opened > 1_700) {
                        assertTrue(tags.stream().noneMatch(prices::loading), chest + " still loads, asked in the order " + asked);
                    }
                    Thread.sleep(100);
                }
            }
            long ahead = asked.stream().filter(t -> t.startsWith("AHEAD_")).count();
            assertTrue(ahead <= 5, ahead + " lookups ahead of time in 5 seconds");
        } finally {
            server.stop(0);
        }
    }

    @Test
    void aLongRefusalHoldsBackTheLookupsAfterItToo() throws Exception {
        AtomicInteger asked = new AtomicInteger();
        HttpServer server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        server.createContext("/auctions/", exchange -> {
            asked.incrementAndGet();
            exchange.getResponseHeaders().add("Retry-After", "40");
            exchange.sendResponseHeaders(429, -1);
            exchange.close();
        });
        server.start();
        try {
            PriceFetcher prices = new PriceFetcher(new PriceBook());
            prices.refreshIfStale(settings(server), null, List.of("A", "B"), false);
            await(() -> prices.failed("A"));
            assertTrue(prices.coflnetDelay() > 35_000, "Only held back for " + prices.coflnetDelay() + " ms");
            Thread.sleep(300);
            assertEquals(1, asked.get());
        } finally {
            server.stop(0);
        }
    }

    /** Coflnet answers 403 to an address that it has blocked. All the other lookups fail at once then, so that no panel waits for them. */
    @Test
    void asksForNothingMoreOnceItIsShutOut() throws Exception {
        AtomicInteger asked = new AtomicInteger();
        HttpServer server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        server.createContext("/", exchange -> {
            asked.incrementAndGet();
            exchange.sendResponseHeaders(403, -1);
            exchange.close();
        });
        server.start();
        try {
            List<String> tags = IntStream.range(0, 40).mapToObj(i -> "ITEM_" + i).toList(), log = new CopyOnWriteArrayList<>();
            PriceFetcher prices = new PriceFetcher(new PriceBook());
            prices.setLogger(log::add);
            prices.refreshIfStale(settings(server), null, tags, false);
            await(() -> tags.stream().allMatch(prices::failed));
            // The two queues can each have had one more on its way.
            assertTrue(asked.get() <= 7, "Asked " + asked.get() + " times");
            assertTrue(log.stream().filter(l -> l.contains("price")).count() <= 8, log.toString());
        } finally {
            server.stop(0);
        }
    }

    /** That can be about the item, so the others are still looked up. */
    @Test
    void oneForbiddenItemDoesntHoldUpTheOthers() throws Exception {
        HttpServer server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        server.createContext("/", exchange -> {
            byte[] body = "[{\"startingBid\": 5}]".getBytes(StandardCharsets.UTF_8);
            boolean no = exchange.getRequestURI().getPath().contains("/BAD");
            exchange.sendResponseHeaders(no ? 403 : 200, no ? -1 : body.length);
            if (!no) exchange.getResponseBody().write(body);
            exchange.close();
        });
        server.start();
        try {
            PriceBook book = new PriceBook();
            PriceFetcher prices = new PriceFetcher(book);
            List<String> good = List.of("GOOD_1", "GOOD_2", "GOOD_3", "GOOD_4");
            prices.refreshIfStale(settings(server), null, List.of("GOOD_1", "BAD_1", "GOOD_2", "GOOD_3", "BAD_2", "GOOD_4"), false);
            await(() -> good.stream().allMatch(tag -> book.get(tag) != null) && prices.failed("BAD_1") && prices.failed("BAD_2"));
        } finally {
            server.stop(0);
        }
    }

    /** Two items that Coflnet refuses are asked for twice each, their listing and their median, and that can come in a row. */
    @Test
    void twoForbiddenItemsDontLookLikeAShutOut() throws Exception {
        HttpServer server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        server.createContext("/", exchange -> {
            exchange.sendResponseHeaders(403, -1);
            exchange.close();
        });
        server.start();
        try {
            Coflnet coflnet = new Coflnet(new Site());
            String url = "http://127.0.0.1:" + server.getAddress().getPort() + "/";
            for (int i = 0; i < 4; i++) assertThrows(IllegalStateException.class, () -> coflnet.ask(url, () -> Need.NOW));
            assertFalse(coflnet.shutOut());
            assertThrows(IllegalStateException.class, () -> coflnet.ask(url, () -> Need.NOW));
            assertTrue(coflnet.shutOut());
        } finally {
            server.stop(0);
        }
    }

    /** It answers those that it lets in with other errors too. */
    @Test
    void otherErrorsShowThatItIsNotShutOut() throws Exception {
        AtomicInteger asked = new AtomicInteger();
        HttpServer server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        server.createContext("/", exchange -> {
            exchange.sendResponseHeaders(asked.getAndIncrement() % 2 == 0 ? 403 : 404, -1);
            exchange.close();
        });
        server.start();
        try {
            Coflnet coflnet = new Coflnet(new Site());
            String url = "http://127.0.0.1:" + server.getAddress().getPort() + "/";
            for (int i = 0; i < 8; i++) assertThrows(IllegalStateException.class, () -> coflnet.ask(url, () -> Need.NOW));
            assertEquals(8, asked.get());
            assertFalse(coflnet.shutOut());
        } finally {
            server.stop(0);
        }
    }

    @Test
    void aRefusedLookupIsTriedOnceMore() throws Exception {
        List<Long> asked = new CopyOnWriteArrayList<>();
        HttpServer server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        server.createContext("/auctions/", exchange -> {
            asked.add(System.currentTimeMillis());
            byte[] body = "[{\"startingBid\": 5}]".getBytes(StandardCharsets.UTF_8);
            if (asked.size() == 1) exchange.getResponseHeaders().add("Retry-After", "1");
            exchange.sendResponseHeaders(asked.size() == 1 ? 429 : 200, body.length);
            exchange.getResponseBody().write(body);
            exchange.close();
        });
        server.start();
        try {
            PriceBook book = new PriceBook();
            PriceFetcher prices = new PriceFetcher(book);
            prices.refreshIfStale(settings(server), null, List.of("BUSY"), false);
            await(() -> book.get("BUSY") != null);
            assertEquals(2, asked.size());
            assertTrue(asked.get(1) - asked.get(0) >= 900, "Didn't wait as told");
            assertFalse(prices.failed("BUSY"));
        } finally {
            server.stop(0);
        }
    }

    /** The trackers leave out an old price, and that nobody trades a book is news each time the Bazaar says it. */
    @Test
    void aBookNobodyTradesStaysFresh() throws Exception {
        HttpServer server = site(Map.of("/bazaar", """
                {"products": {"LIVE": {"quick_status": {"sellPrice": 4, "buyPrice": 5}, "buy_summary": [], "sell_summary": []},
                "DEAD": {"quick_status": {"sellPrice": 0, "buyPrice": 0}, "buy_summary": [], "sell_summary": []}}}"""));
        try {
            PriceBook book = new PriceBook();
            PriceFetcher prices = new PriceFetcher(book);
            Settings s = settings(server);
            long old = System.currentTimeMillis() - 40 * 60_000L;
            book.put("DEAD", new PriceBook.Entry(0, 0, 0, LootItem.Market.BZ, "Live", old));
            book.put("LIVE", new PriceBook.Entry(3, 3, 0, LootItem.Market.BZ, "Live", old));
            prices.refreshIfStale(s, null, null, true);
            await(prices::bazaarLoaded);
            assertTrue(book.get("LIVE").fetchedAt() > old);
            assertTrue(book.get("DEAD").fetchedAt() > old);
        } finally {
            server.stop(0);
        }
    }

    /** Some books have no buy orders, or no offers at all. */
    @Test
    void nobodyToSellToMeansNoCoins() throws Exception {
        HttpServer server = site(Map.of("/bazaar", """
                {"products": {"ONE_SIDED": {"quick_status": {"sellPrice": 0, "buyPrice": 5}, "buy_summary": [{"pricePerUnit": 4}], "sell_summary": []},
                "DEAD": {"quick_status": {"sellPrice": 0, "buyPrice": 0}, "buy_summary": [], "sell_summary": []}}}"""));
        try {
            PriceBook book = new PriceBook();
            PriceFetcher prices = new PriceFetcher(book);
            Settings s = settings(server);
            prices.refreshIfStale(s, null, null, true);
            await(prices::bazaarLoaded);
            assertEquals(4, book.get("ONE_SIDED").sellOffer());
            assertEquals(0, book.get("ONE_SIDED").instaSell());
            assertEquals(0, book.get("DEAD").sellOffer());
            assertNull(book.kismet(), "Nothing is made up for a Kismet that nobody sells");
            assertNull(prices.problem(s, List.of()));
            // The last one seen does, and is named with its age.
            long old = System.currentTimeMillis() - 3 * 60 * 60_000L;
            book.restoreKismet(new PriceBook.KismetPrice(1_450_000, 1_400_000, old), System.currentTimeMillis());
            assertEquals("No Kismets on the Bazaar, using their price from 3h ago", prices.problem(s, List.of()));
            assertFalse(prices.firm(s, List.of(), List.of(), false, null));
            s.kismetManualPrice = 1.0;
            assertNull(prices.problem(s, List.of()));
        } finally {
            server.stop(0);
        }
    }

    @Test
    void theBazaarDoesNotWaitForAuctionLookups() throws Exception {
        HttpServer server = site(Map.of("/bazaar", BAZAAR));
        try {
            Settings s = settings(server);
            PriceFetcher prices = new PriceFetcher(new PriceBook());
            List<String> tags = IntStream.range(0, 20).mapToObj(i -> "ITEM_" + i).toList();
            prices.refreshIfStale(s, null, tags, true);
            await(prices::bazaarLoaded);
            s.bazaarUrl += "-gone";
            await(() -> {
                prices.refreshIfStale(s, null, null, true);
                return prices.bazaarFailed();
            });
            assertTrue(prices.ahPending() > 0, "The Bazaar waited for every auction lookup");
        } finally {
            server.stop(0);
        }
    }

    /** Java's own timeout ends with the headers of an answer, and a queue would then wait for the rest of it for good. */
    @Test
    void anAnswerThatStopsHalfwayFails() throws Exception {
        CountDownLatch done = new CountDownLatch(1);
        HttpServer server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        server.createContext("/", exchange -> {
            exchange.sendResponseHeaders(200, 100);
            exchange.getResponseBody().write('[');
            exchange.getResponseBody().flush();
            try {
                done.await();
            } catch (InterruptedException ex) {
                Thread.currentThread().interrupt();
            }
            exchange.close();
        });
        server.start();
        try {
            Site site = new Site(Duration.ofMillis(300));
            String url = "http://127.0.0.1:" + server.getAddress().getPort() + "/";
            assertTimeoutPreemptively(Duration.ofSeconds(5), () -> assertThrows(HttpTimeoutException.class, () -> site.json(url)));
        } finally {
            done.countDown();
            server.stop(0);
        }
    }

    /** Someone who leaves a digit out sells at once, and that price says nothing about what the next one gets. */
    @Test
    void oneListingFarBelowAllOthersIsLeftOut() {
        assertEquals(420, lowest(42, 420, 425, 430), "A lone mistake");
        assertEquals(420, lowest(430, 420, 42, 425), "In any order");
        assertEquals(42, lowest(42, 43, 420, 425), "Two of them can be a crash");
        assertEquals(42, lowest(42, 420, 430), "Too few others to go by");
        assertEquals(150, lowest(150, 420, 425, 430), "Not far enough below");
    }

    private static double lowest(int... bids) {
        return AuctionPrices.lowestBin(JsonParser.parseString(IntStream.of(bids).mapToObj(b -> "{\"startingBid\": " + b + "}").toList().toString()), null);
    }

    /** As Coflnet answers: the ten cheapest Spirit Pets of any rarity are all epic. */
    @Test
    void aPetIsPricedInTheRarityTheChestDrops() {
        String auctions = """
                [{"tag": "PET_SPIRIT", "tier": "EPIC", "startingBid": 3400000}, {"tag": "PET_SPIRIT", "tier": "LEGENDARY", "startingBid": 4800000},
                 {"tag": "PET_SPIRIT", "startingBid": 3300000}, {"tag": "PET_SPIRIT", "tier": "LEGENDARY", "startingBid": 4750000}]""";
        assertEquals(4_750_000, AuctionPrices.lowestBin(JsonParser.parseString(auctions), "LEGENDARY"));
        assertEquals(3_300_000, AuctionPrices.lowestBin(JsonParser.parseString(auctions), null));
        assertEquals(0, AuctionPrices.lowestBin(JsonParser.parseString("[]"), "LEGENDARY"));
    }

    @Test
    void theSpiritPetLookupAsksForTheRightRarity() throws Exception {
        String path = "/auctions/tag/PET_SPIRIT/active/bin";
        HttpServer server = site(Map.of("/bazaar", BAZAAR, path, "[{\"tier\": \"EPIC\", \"startingBid\": 3400000}]",
                path + "?Rarity=LEGENDARY", "[{\"tier\": \"LEGENDARY\", \"startingBid\": 4750000}]",
                path + "?Rarity=EPIC", "[{\"tier\": \"EPIC\", \"startingBid\": 3300000}]",
                "/auctions/tag/SPIRIT_MASK/active/bin", "[{\"tier\": \"EPIC\", \"startingBid\": 5}]"));
        try {
            PriceBook book = new PriceBook();
            PriceFetcher prices = new PriceFetcher(book);
            prices.refreshIfStale(settings(server), null, List.of("PET_SPIRIT", "PET_SPIRIT_EPIC", "SPIRIT_MASK"), true);
            await(() -> prices.ahPending() == 0);
            assertEquals(4_750_000, book.get("PET_SPIRIT").sellOffer());
            assertEquals(3_300_000, book.get("PET_SPIRIT_EPIC").sellOffer());
            assertEquals(5, book.get("SPIRIT_MASK").sellOffer());
        } finally {
            server.stop(0);
        }
    }

    /** One spike to a hundred times the price, one empty order book: neither moves the middle of the week. */
    @Test
    void theBazaarAverageIgnoresSpikes() {
        String week = """
                [{"timestamp": "2026-12-20T00:00:00", "buy": 11, "sell": 9}, {"buy": 1100, "sell": 1}, {"buy": 0, "sell": 0},
                 {"buy": 10, "sell": 8}, {"buy": 12, "sell": 10}, {"buy": 11, "sell": null}]""";
        assertEquals(new Quote(11, 8.5), AveragePrices.readHistory(JsonParser.parseString(week)));
        assertEquals(new Quote(0, 0), AveragePrices.readHistory(JsonParser.parseString("[]")));
    }

    private static LootItem drop(String tag, LootItem.Market market) {
        return new LootItem(tag, tag, tag, market, 0, 0, 1, 0, List.of());
    }

    private static List<LootItem> auctionDrops(String... tags) {
        return Stream.of(tags).map(t -> drop(t, LootItem.Market.AH)).toList();
    }

    /** The meter's advice waits only for the drops that can be the best one, wherever they are in the table. */
    @Test
    void theLikeliestBestDropsAreAveragedFirst() throws Exception {
        List<String> asked = new CopyOnWriteArrayList<>();
        HttpServer server = site(Map.of("/bazaar", BAZAAR));
        server.createContext("/item/price/", exchange -> {
            asked.add(exchange.getRequestURI().getPath().split("/")[3]);
            byte[] body = "{\"medianPrice\": 5}".getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(200, body.length);
            exchange.getResponseBody().write(body);
            exchange.close();
        });
        try {
            Settings s = settings(server);
            PriceFetcher prices = new PriceFetcher(new PriceBook());
            List<LootItem> all = auctionDrops("A", "B", "C", "D", "E", "F"), likeliest = auctionDrops("F", "D");
            // Asked for again and again, as the meter's menu does.
            await(() -> {
                prices.refreshAverages(s, likeliest, all);
                return prices.averagesLoading(s, all) == 0;
            });
            assertEquals(List.of("F", "D", "A", "B", "C", "E"), asked);
        } finally {
            server.stop(0);
        }
    }

    /** A dye sells so seldom that a month tells more than a week does. Everything else goes by the week. */
    @Test
    void aDyeWithFewSalesGoesByTheMonth() throws Exception {
        String few = "{\"totalSales\": 2, \"medianPrice\": 5}", month = "[{\"avg\": 900, \"volume\": 1}, {\"avg\": 700, \"volume\": 2.0}, {\"avg\": 3, \"volume\": 0}, {\"avg\": 800, \"volume\": 1}]";
        List<String> asked = new CopyOnWriteArrayList<>();
        HttpServer server = site(Map.of("/bazaar", BAZAAR,
                "/item/price/TENTACLE_DYE/analysis?Clean=yes", few, "/item/price/TENTACLE_DYE/history/month", month,
                "/item/price/DYE_NECRON/analysis?Clean=yes", few, "/item/price/HANDLE/analysis?Clean=yes", few,
                "/item/price/DYE_LIVID/analysis?Clean=yes", "{\"totalSales\": 3, \"medianPrice\": 6}"), asked::add);
        try {
            Settings s = settings(server);
            PriceBook book = new PriceBook();
            PriceFetcher prices = new PriceFetcher(book);
            List<LootItem> drops = auctionDrops("TENTACLE_DYE", "DYE_NECRON", "DYE_LIVID", "HANDLE");
            await(() -> {
                prices.refreshAverages(s, drops, List.of());
                return prices.averagesLoading(s, drops) == 0;
            });
            assertEquals(700, book.average("TENTACLE_DYE").sellOffer(), "the middle of 700, 700, 800 and 900, or the one below it");
            assertEquals(PriceBook.MONTH, book.average("TENTACLE_DYE").source());
            assertEquals(5, book.average("DYE_NECRON").sellOffer(), "The month couldn't be read, so the week's few sales have to do");
            assertEquals(6, book.average("DYE_LIVID").sellOffer());
            assertEquals(5, book.average("HANDLE").sellOffer());
            assertEquals(1, asked.stream().filter(p -> p.equals("/item/price/DYE_NECRON/history/month")).count());
            assertEquals(2, asked.stream().filter(p -> p.endsWith("/month")).count());
        } finally {
            server.stop(0);
        }
    }

    @Test
    void averagesComeFromTheMarketAnItemSellsOn() throws Exception {
        HttpServer server = site(Map.of("/bazaar", BAZAAR,
                "/bazaar/KISMET_FEATHER/history/week", "[{\"buy\": 30, \"sell\": 20}]",
                "/item/price/HANDLE/analysis?Clean=yes", "{\"totalSales\": 9, \"avgPrice\": 900, \"medianPrice\": 600}",
                "/item/price/PET_SPIRIT/analysis?Rarity=LEGENDARY&Clean=yes", "{\"totalSales\": 0, \"medianPrice\": 0}",
                "/item/price/PET_SPIRIT/analysis?Rarity=LEGENDARY", "{\"totalSales\": 1, \"medianPrice\": 5}",
                "/item/price/UNSOLD/analysis?Clean=yes", "{\"totalSales\": 0}", "/item/price/UNSOLD/analysis", "{\"totalSales\": 0}",
                "/auctions/tag/UNSOLD/active/bin", "[{\"startingBid\": 7}]"));
        try {
            Settings s = settings(server);
            PriceBook book = new PriceBook();
            PriceFetcher prices = new PriceFetcher(book);
            // The loot table names the wrong market for two of these.
            List<LootItem> drops = List.of(drop("KISMET_FEATHER", LootItem.Market.AH), drop("HANDLE", LootItem.Market.BZ),
                    drop("PET_SPIRIT", LootItem.Market.AH), drop("UNSOLD", LootItem.Market.AH));
            assertEquals(4, prices.averagesLoading(s, drops));
            await(() -> {
                prices.refreshAverages(s, drops, List.of());
                return prices.averagesLoading(s, drops) == 0;
            });
            assertEquals(30, book.average("KISMET_FEATHER").sellOffer());
            assertEquals(20, book.average("KISMET_FEATHER").instaSell());
            assertEquals(LootItem.Market.BZ, book.average("KISMET_FEATHER").market());
            assertEquals(600, book.average("HANDLE").sellOffer());
            assertEquals(5, book.average("PET_SPIRIT").sellOffer());
            assertNull(book.average("UNSOLD"));
            assertEquals(7, book.averaged().get("UNSOLD").sellOffer(), "Nobody bought one, so its current price counts");
            assertNull(book.get("HANDLE"), "An average is no current price");
        } finally {
            server.stop(0);
        }
    }

    /** As Coflnet answered on 2 January 2027: merged Bite Runes sell for more, and none of any level counts as clean. */
    @Test
    void aRuneIsPricedAtTheLevelThatDrops() throws Exception {
        String sold = "/item/price/RUNE_BITE/analysis", listed = "/auctions/tag/RUNE_BITE/active/bin";
        List<String> asked = new CopyOnWriteArrayList<>();
        HttpServer server = site(Map.of("/bazaar", BAZAAR,
                sold, "{\"totalSales\": 64, \"medianPrice\": 75000}", sold + "?RUNE_BITE=1", "{\"totalSales\": 37, \"medianPrice\": 37499}",
                listed, "[{\"itemName\": \"Bite Rune III\", \"startingBid\": 7}]", listed + "?RUNE_BITE=1", "[{\"itemName\": \"Bite Rune I\", \"startingBid\": 49999}]"), asked::add);
        try {
            Settings s = settings(server);
            PriceBook book = new PriceBook();
            PriceFetcher prices = new PriceFetcher(book);
            List<LootItem> drops = List.of(drop("RUNE_BITE", LootItem.Market.AH));
            await(() -> {
                prices.refreshAverages(s, drops, List.of());
                return prices.averagesLoading(s, drops) == 0;
            });
            assertEquals(37_499, book.average("RUNE_BITE").sellOffer());
            assertEquals(List.of(sold + "?RUNE_BITE=1"), asked.stream().filter(p -> p.startsWith(sold)).toList(), "One request is enough");
            prices.refreshIfStale(s, null, List.of("RUNE_BITE"), true);
            await(() -> prices.ahPending() == 0);
            assertEquals(49_999, book.get("RUNE_BITE").sellOffer());
        } finally {
            server.stop(0);
        }
    }

    @Test
    void givesUpOnAveragesWhenTheSiteIsDown() throws Exception {
        HttpServer server = site(Map.of("/bazaar", BAZAAR));
        try {
            Settings s = settings(server);
            PriceFetcher prices = new PriceFetcher(new PriceBook());
            List<String> failed = new CopyOnWriteArrayList<>();
            prices.setLogger(failed::add);
            List<LootItem> drops = auctionDrops(IntStream.range(0, 30).mapToObj(i -> "ITEM_" + i).toArray(String[]::new));
            await(() -> {
                prices.refreshAverages(s, drops, List.of());
                return prices.averagesLoading(s, drops) == 0;
            });
            assertEquals(3, failed.stream().filter(m -> m.startsWith("Average price")).count(), failed.toString());
        } finally {
            server.stop(0);
        }
    }

    @Test
    void pricesThatFailedAreReportedAndLoadAfterThePause() throws Exception {
        Map<String, String> answers = new ConcurrentHashMap<>(Map.of("/bazaar", BAZAAR));
        HttpServer server = site(answers);
        try {
            Settings s = settings(server);
            PriceBook book = new PriceBook();
            PriceFetcher prices = new PriceFetcher(book);
            prices.retryMs = 1_500;
            List<LootItem> drops = new ArrayList<>(auctionDrops("A", "B", "C", "D", "UNSOLD"));
            drops.add(drop("KISMET_FEATHER", LootItem.Market.BZ));
            BooleanSupplier loaded = () -> {
                prices.refreshAverages(s, drops, List.of());
                return prices.averagesLoading(s, drops) == 0;
            };
            await(loaded);
            assertEquals(5, prices.pricesFailed(s, drops), "The feather still has its Bazaar price");

            for (String tag : List.of("A", "B", "C", "D")) answers.put("/item/price/" + tag + "/analysis?Clean=yes", "{\"medianPrice\": 6}");
            for (String filter : List.of("?Clean=yes", "")) answers.put("/item/price/UNSOLD/analysis" + filter, "{\"medianPrice\": 0}");
            answers.put("/auctions/tag/UNSOLD/active/bin", "[]");
            answers.put("/bazaar/KISMET_FEATHER/history/week", "[{\"buy\": 30, \"sell\": 20}]");
            // Once it is known that none sold, what it is on offer for is looked up for the first time, and that is waited for.
            List<LootItem> tried = drops.stream().filter(it -> !it.tag().equals("UNSOLD")).toList();
            for (int i = 0; i < 3 && prices.pricesFailed(s, drops) > 0; i++) {
                for (int j = 0; j < 400 && prices.pricesFailed(s, drops) > 0; j++) {
                    prices.refreshAverages(s, drops, List.of());
                    assertEquals(0, prices.averagesLoading(s, tried), "Trying again isn't waited for");
                    Thread.sleep(10);
                }
            }
            assertEquals(0, prices.pricesFailed(s, drops), "Nobody selling an item is an answer");
            for (String tag : List.of("A", "B", "C", "D")) assertEquals(6, book.average(tag).sellOffer());
            await(() -> loaded.getAsBoolean() && book.average("KISMET_FEATHER") != null);
        } finally {
            server.stop(0);
        }
    }
}
