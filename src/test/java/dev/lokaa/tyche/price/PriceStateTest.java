package dev.lokaa.tyche.price;

import com.google.gson.Gson;
import com.sun.net.httpserver.HttpServer;
import dev.lokaa.tyche.config.JsonFile;
import dev.lokaa.tyche.core.LootItem;
import dev.lokaa.tyche.core.PriceBook;
import dev.lokaa.tyche.core.PriceBook.Basis;
import dev.lokaa.tyche.core.PriceRange;
import dev.lokaa.tyche.core.PriceState;
import dev.lokaa.tyche.core.PriceState.Kind;
import dev.lokaa.tyche.core.Settings;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executors;
import java.util.function.BooleanSupplier;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** How an item's price stands when the price sites are well, slow, down, busy or talking nonsense, with a stand-in for both. */
class PriceStateTest {

    private static final long HOUR = 60 * 60_000L;
    /** A costly drop, and one nobody minds. */
    private static final String HANDLE = "NECRON_HANDLE", FISH = "STORM_THE_FISH";

    /** Both price sites. What isn't set up gets HTTP 500. */
    private static final class Sites implements AutoCloseable {
        final Map<String, String> answers = new ConcurrentHashMap<>();
        final List<String> asked = new CopyOnWriteArrayList<>();
        volatile long delayMs = 0;
        /** Seconds in the Retry-After of a 429 to everything asked of Coflnet, 0 for no refusal. */
        volatile int refuseFor = 0;
        final HttpServer server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        final Settings s = new Settings();
        final PriceBook book = new PriceBook();
        final PriceFetcher prices = new PriceFetcher(book);

        Sites() throws Exception {
            answers.put("/bazaar", "{\"products\": {\"KISMET_FEATHER\": {\"quick_status\": {\"sellPrice\": 1, \"buyPrice\": 2}}}}");
            answers.put("/election", "{\"mayor\": {}}");
            server.setExecutor(Executors.newCachedThreadPool());
            server.createContext("/", exchange -> {
                String path = exchange.getRequestURI().toString();
                boolean coflnet = !path.equals("/bazaar") && !path.equals("/election");
                if (coflnet) {
                    asked.add(path);
                    try {
                        Thread.sleep(delayMs);
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                    }
                }
                String answer = answers.get(path);
                int status = coflnet && refuseFor > 0 ? 429 : answer == null ? 500 : 200;
                if (status == 429) exchange.getResponseHeaders().add("Retry-After", "" + refuseFor);
                byte[] body = status == 200 ? answer.getBytes(StandardCharsets.UTF_8) : new byte[0];
                exchange.sendResponseHeaders(status, body.length == 0 ? -1 : body.length);
                exchange.getResponseBody().write(body);
                exchange.close();
            });
            server.start();
            s.coflBaseUrl = "http://127.0.0.1:" + server.getAddress().getPort();
            s.bazaarUrl = s.coflBaseUrl + "/bazaar";
            s.electionUrl = s.coflBaseUrl + "/election";
            prices.refreshIfStale(s, null, null, true);
            await(() -> prices.bazaarLoaded() && prices.problem(s, List.of()) == null);
        }

        /** The cheapest listing, none for an empty market. */
        void listed(String tag, long... price) {
            StringBuilder list = new StringBuilder("[");
            for (long p : price) list.append(list.length() > 1 ? "," : "").append("{\"startingBid\": ").append(p).append("}");
            answers.put("/auctions/tag/" + tag + "/active/bin", list + "]");
        }

        void sold(String tag, int sales, long median) {
            for (String filter : new String[]{"?Clean=yes", ""}) {
                answers.put("/item/price/" + tag + "/analysis" + filter, "{\"totalSales\": " + sales + ", \"medianPrice\": " + median + "}");
            }
        }

        /** What the panel does four times a second while a chest is open. */
        PriceState look(String tag) {
            prices.refreshIfStale(s, null, List.of(tag), false);
            prices.refreshMedians(s, List.of(tag), List.of());
            return prices.state(s, tag);
        }

        PriceState settled(String tag) throws Exception {
            await(() -> look(tag).kind() != Kind.WAITING);
            return look(tag);
        }

        String problem(String tag) {
            return prices.problem(s, List.of(tag));
        }

        String note(PriceState state) {
            return state.note("it", System.currentTimeMillis());
        }

        @Override
        public void close() {
            server.stop(0);
        }
    }

    private static void await(BooleanSupplier done) throws Exception {
        for (int i = 0; i < 1000 && !done.getAsBoolean(); i++) Thread.sleep(10);
        assertTrue(done.getAsBoolean(), "Nothing happened in 10 seconds");
    }

    private static void expect(Kind kind, Basis basis, double price, PriceState state) {
        assertEquals(kind + " " + basis + " " + price, state.kind() + " " + state.basis() + " " + state.price());
    }

    @Test
    void aListingNearWhatPeoplePayHasNoWarning() throws Exception {
        try (Sites sites = new Sites()) {
            sites.listed(HANDLE, 420_000_000, 400_000_000);
            sites.sold(HANDLE, 9, 380_000_000);
            assertEquals(Kind.WAITING, sites.look(HANDLE).kind());
            assertEquals("Waiting for the price of it...", sites.note(sites.look(HANDLE)));
            PriceState state = sites.settled(HANDLE);
            expect(Kind.PRICED, Basis.LISTING, 400_000_000, state);
            assertTrue(state.checked());
            await(() -> sites.look(HANDLE).sold() > 0);
            assertNull(sites.note(sites.look(HANDLE)));
            assertNull(sites.problem(HANDLE));
        }
    }

    @Test
    void aListingFarOffCountsWithAWarning() throws Exception {
        try (Sites sites = new Sites()) {
            sites.listed("BONZO_MASK", 18_000_000);
            sites.sold("BONZO_MASK", 9, 900_000);
            sites.listed("SPIRIT_MASK", 500_000);
            sites.sold("SPIRIT_MASK", 9, 900_000);
            expect(Kind.PRICED, Basis.LISTING, 18_000_000, sites.settled("BONZO_MASK"));
            await(() -> sites.look("BONZO_MASK").sold() > 0 && sites.look("SPIRIT_MASK").sold() > 0);
            assertEquals("Odd price: it's lowest BIN is 18.00M, but it sells for 900.0K", sites.note(sites.look("BONZO_MASK")));
            assertEquals("Odd price: it's lowest BIN is 500.0K, but it sells for 900.0K", sites.note(sites.look("SPIRIT_MASK")));
            expect(Kind.PRICED, Basis.LISTING, 18_000_000, sites.look("BONZO_MASK"));
            assertNull(sites.problem("BONZO_MASK"));
            // At the sold average there is nothing odd left, and a price of your own is what you meant.
            sites.s.useAhSoldAverage = true;
            expect(Kind.PRICED, Basis.SOLD_MEDIAN, 900_000, sites.look("BONZO_MASK"));
            assertNull(sites.note(sites.look("BONZO_MASK")));
            sites.s.manualPrices.put("BONZO_MASK", 50_000_000.0);
            assertNull(sites.note(sites.look("BONZO_MASK")));
        }
    }

    /** The warning can come later, and a chest needn't wait for it. */
    @Test
    void nothingWaitsForTheWarning() throws Exception {
        try (Sites sites = new Sites()) {
            sites.listed(HANDLE, 400_000_000);
            PriceState state = sites.settled(HANDLE);
            await(() -> {
                sites.look(HANDLE);
                return sites.asked.stream().anyMatch(path -> path.contains("/analysis"));
            });
            expect(Kind.PRICED, Basis.LISTING, 400_000_000, state);
            assertTrue(state.checked());
            assertNull(sites.problem(HANDLE));
            assertFalse(sites.prices.waiting(sites.s, List.of(HANDLE)));
            assertTrue(sites.prices.firm(sites.s, List.of(HANDLE), List.of(HANDLE), true, null));
        }
    }

    @Test
    void twoSalesDecideNothingWhileSomethingIsListed() throws Exception {
        try (Sites sites = new Sites()) {
            sites.listed(HANDLE, 400_000_000);
            sites.sold(HANDLE, 2, 1);
            PriceState state = sites.settled(HANDLE);
            expect(Kind.PRICED, Basis.LISTING, 400_000_000, state);
            assertEquals(0, state.sold());
            assertNull(sites.note(state));
            sites.s.useAhSoldAverage = true;
            state = sites.settled(HANDLE);
            expect(Kind.PRICED, Basis.LISTING, 400_000_000, state);
            assertFalse(state.checked());
            assertEquals("The price of it couldn't be checked against this week's", sites.note(state));
            assertEquals("No sold average for 1 drop, using the lowest BIN", sites.problem(HANDLE));
            sites.answers.put("/item/price/NEW/analysis?Clean=yes", "{\"medianPrice\": 5}");
            sites.listed("NEW", 200_000);
            expect(Kind.PRICED, Basis.SOLD_MEDIAN, 5, sites.settled("NEW"));
        }
    }

    @Test
    void withNothingListedTheWeeksSalesAreThePrice() throws Exception {
        try (Sites sites = new Sites()) {
            sites.listed(HANDLE);
            sites.sold(HANDLE, 5, 410_000_000);
            PriceState state = sites.settled(HANDLE);
            expect(Kind.NOT_LISTED, Basis.SOLD_MEDIAN, 410_000_000, state);
            assertNull(sites.note(state));
            assertNull(sites.problem(HANDLE));

            sites.listed("DYE_NECRON");
            sites.sold("DYE_NECRON", 1, 300_000_000);
            state = sites.settled("DYE_NECRON");
            expect(Kind.NOT_LISTED, Basis.FEW_SALES, 300_000_000, state);
            assertEquals("Few sales of it and none listed, so its price is a guess", sites.note(state));
            assertEquals("1 drop isn't listed and rarely sold, so the price is a guess", sites.problem("DYE_NECRON"));
        }
    }

    /** A fresh M5 or M7 chest is then worth a little more than the panel says. */
    @Test
    void aDyeNobodySellsGivesTheVerdictItsStar() throws Exception {
        try (Sites sites = new Sites()) {
            for (String dye : List.of("DYE_LIVID", "DYE_NECRON")) {
                sites.listed(dye);
                sites.sold(dye, 0, 0);
                expect(Kind.NOT_LISTED, Basis.NONE, 0, sites.settled(dye));
                assertEquals("No price for 1 costly drop, so this may be far off", sites.problem(dye));
            }
        }
    }

    @Test
    void withNoSalesEitherTheLastListingCountsWithItsAge() throws Exception {
        try (Sites sites = new Sites()) {
            sites.listed(HANDLE);
            sites.sold(HANDLE, 0, 0);
            sites.book.putAh(HANDLE, 430_000_000, null, System.currentTimeMillis() - 5 * HOUR);
            await(() -> sites.look(HANDLE).kind() == Kind.NOT_LISTED);
            PriceState state = sites.look(HANDLE);
            expect(Kind.NOT_LISTED, Basis.OLD_LISTING, 430_000_000, state);
            assertTrue(state.outdated(System.currentTimeMillis()));
            assertEquals("Nobody sells it now, using its price from 5h ago", sites.note(state));
            assertEquals("1 drop isn't listed now, using the price from 5h ago", sites.problem(HANDLE));
        }
    }

    @Test
    void aCostlyDropWithoutAnyPriceSaysSo() throws Exception {
        try (Sites sites = new Sites()) {
            for (String tag : List.of(HANDLE, FISH)) {
                sites.listed(tag);
                sites.sold(tag, 0, 0);
                PriceState state = sites.settled(tag);
                expect(Kind.NOT_LISTED, Basis.NONE, 0, state);
                assertFalse(state.hasPrice());
                assertEquals("No price for it: nobody sells it", sites.note(state));
            }
            assertEquals("No price for 1 costly drop, so this may be far off", sites.problem(HANDLE));
            assertNull(sites.problem(FISH));
            // However long the chest stays open, that took one look at the listings and two at the sales of each.
            for (int i = 0; i < 40; i++) {
                sites.look(HANDLE);
                sites.look(FISH);
                Thread.sleep(10);
            }
            assertEquals(6, sites.asked.size(), sites.asked.toString());
        }
    }

    @Test
    void whileASiteIsDownOldPricesStayAndMissingOnesAreCalledThat() throws Exception {
        try (Sites sites = new Sites()) {
            PriceState state = sites.settled(HANDLE);
            expect(Kind.FAILED, Basis.NONE, 0, state);
            assertEquals("No price for it: it failed to load", sites.note(state));
            assertEquals("1 auction price failed to load", sites.problem(HANDLE));

            sites.book.putAh("DARK_CLAYMORE", 100_000_000, null, System.currentTimeMillis() - 5 * HOUR);
            await(() -> sites.look("DARK_CLAYMORE").kind() == Kind.FAILED);
            state = sites.look("DARK_CLAYMORE");
            expect(Kind.FAILED, Basis.LISTING, 100_000_000, state);
            assertEquals("The price of it failed to load, using the one from 5h ago", sites.note(state));
        }
    }

    @Test
    void theSalesFillInWhenOnlyTheListingsFail() throws Exception {
        try (Sites sites = new Sites()) {
            sites.sold(HANDLE, 5, 410_000_000);
            PriceState state = sites.settled(HANDLE);
            expect(Kind.FAILED, Basis.SOLD_MEDIAN, 410_000_000, state);
            assertNull(sites.note(state));
        }
    }

    @Test
    void aSlowSiteIsWaitedFor() throws Exception {
        try (Sites sites = new Sites()) {
            sites.listed(HANDLE, 820_000_000);
            sites.sold(HANDLE, 9, 410_000_000);
            sites.delayMs = 400;
            sites.s.useAhSoldAverage = true;
            long start = System.currentTimeMillis();
            while (sites.look(HANDLE).kind() == Kind.WAITING) {
                assertTrue(System.currentTimeMillis() - start < 5_000, "Still waiting");
                String problem = sites.problem(HANDLE);
                assertTrue(problem == null || problem.endsWith("may change..."), problem);
                Thread.sleep(5);
            }
            assertTrue(System.currentTimeMillis() - start >= 750, "Didn't wait for both answers");
            assertEquals(410_000_000, sites.look(HANDLE).price());
        }
    }

    @Test
    void aBusySiteIsLeftAloneAndCountsAsFailed() throws Exception {
        try (Sites sites = new Sites()) {
            sites.refuseFor = 40;
            await(() -> {
                sites.look(HANDLE);
                return sites.prices.failed(HANDLE);
            });
            Thread.sleep(300);
            sites.look(FISH);
            Thread.sleep(300);
            assertEquals(1, sites.asked.size(), sites.asked.toString());
            assertTrue(sites.prices.coflnetDelay() > 35_000);
            assertFalse(sites.look(HANDLE).hasPrice());
        }
    }

    /** An error page or an error in JSON says nothing about who sells what. */
    @Test
    void nonsenseIsNoAnswer() throws Exception {
        for (String nonsense : List.of("{\"slug\": \"internal_error\"}", "<html>busy</html>", "[{\"startingBid\":", "null", "7")) {
            try (Sites sites = new Sites()) {
                sites.answers.put("/auctions/tag/" + HANDLE + "/active/bin", nonsense);
                sites.answers.put("/item/price/" + HANDLE + "/analysis?Clean=yes", nonsense);
                expect(Kind.FAILED, Basis.NONE, 0, sites.settled(HANDLE));
                sites.listed("SHADOW_FURY", 9_000_000);
                sites.answers.put("/item/price/SHADOW_FURY/analysis?Clean=yes", nonsense);
                PriceState state = sites.settled("SHADOW_FURY");
                expect(Kind.PRICED, Basis.LISTING, 9_000_000, state);
                assertEquals(0, state.sold(), nonsense);
                assertNull(sites.problem("SHADOW_FURY"), "Only the warning is missing");
            }
        }
    }

    /** As while the Bazaar is closed. The prices from before would count as new ones otherwise. */
    @Test
    void anEmptyBazaarIsNoAnswer() throws Exception {
        try (Sites sites = new Sites()) {
            sites.answers.put("/bazaar", "{\"success\": true, \"products\": {}}");
            sites.prices.refreshIfStale(sites.s, null, null, true);
            await(() -> sites.prices.bazaarFailed());
            assertTrue(sites.prices.bazaarLoaded());
        }
    }

    @Test
    void switchingToTheSoldAverageTakesHoldAtOnce() throws Exception {
        try (Sites sites = new Sites()) {
            sites.listed(HANDLE, 400_000_000);
            sites.sold(HANDLE, 9, 410_000_000);
            sites.listed(FISH, 50_000);
            sites.sold(FISH, 9, 60_000);
            sites.listed("DARK_CLAYMORE", 100_000_000);
            sites.sold("DARK_CLAYMORE", 0, 0);
            for (String tag : List.of(HANDLE, FISH, "DARK_CLAYMORE")) expect(Kind.PRICED, Basis.LISTING, sites.settled(tag).price(), sites.settled(tag));
            await(() -> sites.look(HANDLE).sold() > 0 && sites.asked.size() == 6);
            assertEquals(6, sites.asked.size(), "A cheap drop isn't checked: " + sites.asked);

            sites.s.useAhSoldAverage = true;
            expect(Kind.PRICED, Basis.SOLD_MEDIAN, 410_000_000, sites.look(HANDLE));
            assertEquals(Kind.WAITING, sites.look(FISH).kind());
            assertEquals("Loading 1 auction price, may change...", sites.problem(FISH));
            expect(Kind.PRICED, Basis.SOLD_MEDIAN, 60_000, sites.settled(FISH));
            PriceState state = sites.settled("DARK_CLAYMORE");
            expect(Kind.PRICED, Basis.LISTING, 100_000_000, state);
            assertFalse(state.checked());
            assertEquals("No sold average for 1 drop, using the lowest BIN", sites.problem("DARK_CLAYMORE"));
            assertEquals(7, sites.asked.size(), "Only the cheap drop's sales were missing: " + sites.asked);

            sites.s.useAhSoldAverage = false;
            expect(Kind.PRICED, Basis.LISTING, 400_000_000, sites.look(HANDLE));
        }
    }

    /** Checking all that a chest could have held must not use up the limits before the next chest opens. */
    @Test
    void whatOnlyTheTableHoldsIsCheckedSlowlyAndAfterTheListings() throws Exception {
        try (Sites sites = new Sites()) {
            sites.s.useAhSoldAverage = true;
            List<String> table = List.of("A", "B", "C", "D", "E", "F", "G", "H");
            for (String tag : table) {
                sites.listed(tag, 900_000);
                sites.sold(tag, 9, 800_000);
            }
            long start = System.currentTimeMillis();
            long[] checked = new long[1];
            while (System.currentTimeMillis() - start < 3_000) {
                sites.prices.refreshIfStale(sites.s, null, table, false);
                sites.prices.refreshMedians(sites.s, List.of("D"), table);
                if (checked[0] == 0 && sites.prices.state(sites.s, "D").checked() && sites.book.get("D") != null) checked[0] = System.currentTimeMillis() - start;
                Thread.sleep(20);
            }
            assertTrue(checked[0] > 0 && checked[0] < 1_500, "The chest's own drop took " + checked[0] + " ms");
            assertTrue(table.stream().allMatch(tag -> sites.book.get(tag) != null));
            assertEquals("Loading ", sites.prices.problem(sites.s, table).substring(0, 8));
            long sales = sites.asked.stream().filter(path -> path.contains("/analysis")).count();
            assertTrue(sales >= 2 && sales <= 3, sites.asked.toString());
        }
    }

    @Test
    void yourOwnPriceIsNeverWaitedFor() throws Exception {
        try (Sites sites = new Sites()) {
            sites.s.manualPrices.put(HANDLE, 1.0);
            PriceState state = sites.prices.state(sites.s, HANDLE);
            expect(Kind.PRICED, Basis.YOURS, 1, state);
            assertNull(sites.note(state));
        }
    }

    @Test
    void bazaarItemsHaveAStateToo() throws Exception {
        try (Sites sites = new Sites()) {
            expect(Kind.PRICED, Basis.BAZAAR, 2, sites.prices.state(sites.s, "KISMET_FEATHER"));
            sites.book.put("SCROLL", new PriceBook.Entry(5_000_000, 700_000, 0, LootItem.Market.BZ, "Live", System.currentTimeMillis()));
            sites.answers.put("/bazaar/SCROLL/history/week", "[{\"buy\": 800000, \"sell\": 700000}]");
            assertEquals(Kind.WAITING, sites.prices.state(sites.s, "SCROLL").kind());
            await(() -> {
                sites.prices.refreshMedians(sites.s, List.of("SCROLL"), List.of());
                return sites.prices.state(sites.s, "SCROLL").kind() != Kind.WAITING;
            });
            expect(Kind.PRICED, Basis.BAZAAR_MEDIAN, 800_000, sites.prices.state(sites.s, "SCROLL"));
        }
        PriceFetcher cold = new PriceFetcher(new PriceBook());
        assertEquals(Kind.WAITING, cold.state(new Settings(), "SCROLL").kind());
    }

    /** Nearly all of what an M7 chest is worth hangs on a few of its drops. */
    @Test
    void theDropsThatCanMoveTheVerdictMostComeFirst() throws Exception {
        try (Sites sites = new Sites()) {
            // The first one goes at once, before the others are known. Nothing tells what the Helmet goes for.
            List<String> table = List.of("AUTO_RECOMBOBULATOR", "WITHER_CHESTPLATE", FISH, HANDLE, "WITHER_HELMET");
            for (String tag : table) sites.listed(tag, 50_000);
            sites.prices.refreshIfStale(sites.s, null, table, false);
            await(() -> sites.prices.ahPending() == 0);
            List<String> order = sites.asked.stream().map(path -> path.split("/")[3]).toList();
            assertTrue(order.indexOf("WITHER_HELMET") < order.indexOf(FISH) && order.indexOf(HANDLE) < order.indexOf("WITHER_CHESTPLATE"), order.toString());
        }
    }

    @Test
    void whatIsStillMissingHasALeastAndAMost() throws Exception {
        try (Sites sites = new Sites()) {
            sites.delayMs = 150;
            sites.listed("WITHER_BOOTS", 400_000);
            sites.listed(HANDLE, 400_000_000);
            sites.sold("WITHER_BOOTS", 9, 400_000);
            sites.sold(HANDLE, 9, 300_000_000);
            List<String> own = List.of("WITHER_BOOTS"), all = List.of("WITHER_BOOTS", HANDLE);
            Runnable look = () -> {
                sites.prices.refreshIfStale(sites.s, null, all, false);
                sites.prices.refreshMedians(sites.s, own, all);
            };
            look.run();
            assertNull(sites.prices.range(sites.s, own, all), "The chest's own drop is missing");
            PriceRange[] range = new PriceRange[1];
            await(() -> {
                look.run();
                range[0] = sites.prices.range(sites.s, own, all);
                return range[0] != null;
            });
            assertEquals(1, range[0].size());
            assertTrue(sites.prices.waiting(sites.s, all));
            assertFalse(sites.prices.waiting(sites.s, List.of("WITHER_BOOTS", "ENCHANTMENT_NOBODY_ASKED_FOR")));
            assertEquals("1 price still loading, the verdict stands", sites.prices.problem(sites.s, all, range[0]));
            assertTrue(sites.prices.problem(sites.s, all).endsWith(", may change..."));
            assertTrue(sites.prices.firm(sites.s, own, all, false, range[0]));
            await(() -> {
                look.run();
                return sites.prices.problem(sites.s, all) == null;
            });
            assertNull(sites.prices.range(sites.s, own, all), "Nothing is missing");
            assertFalse(sites.prices.waiting(sites.s, all));
            assertTrue(sites.prices.firm(sites.s, own, all, false, null));
        }
    }

    /** With "Auction sold average" on, a drop can turn out to count for more than its cheapest listing. */
    @Test
    void aListingIsNoLimitWhenTheSoldAverageCounts() throws Exception {
        try (Sites sites = new Sites()) {
            List<String> own = List.of("WITHER_BOOTS"), all = List.of("WITHER_BOOTS", HANDLE);
            sites.book.putAh(HANDLE, 400_000_000, null, System.currentTimeMillis());
            sites.book.putAh("WITHER_BOOTS", 50_000, null, System.currentTimeMillis());
            assertEquals(400_000_000, sites.prices.most(sites.s, HANDLE));
            sites.s.useAhSoldAverage = true;
            assertTrue(sites.prices.most(sites.s, HANDLE) > 1_000_000_000);
            assertNull(sites.prices.range(sites.s, own, all), "The chest's own drop waits for its average too");
            sites.book.putAverage(HANDLE, new PriceBook.Entry(600_000_000, 600_000_000, 600_000_000, LootItem.Market.AH, "Week", System.currentTimeMillis()), 9);
            assertEquals(600_000_000, sites.prices.most(sites.s, HANDLE));
            sites.s.useAhSoldAverage = false;
            assertEquals(400_000_000, sites.prices.most(sites.s, HANDLE), "The listing is in");
        }
    }

    /** Which chest to reroll first hangs on whole tables, so a spike that couldn't be checked matters there, also while other prices load. */
    @Test
    void anotherChestFirstNeedsTheWholeTablesChecked() throws Exception {
        try (Sites sites = new Sites()) {
            List<String> all = List.of("SCROLL", HANDLE);
            sites.book.put("SCROLL", new PriceBook.Entry(5_000_000, 700_000, 0, LootItem.Market.BZ, "Live", System.currentTimeMillis()));
            sites.delayMs = 400;
            await(() -> {
                sites.prices.refreshMedians(sites.s, List.of(), List.of("SCROLL"));
                return !sites.prices.waiting(sites.s, List.of("SCROLL"));
            });
            sites.listed(HANDLE, 400_000_000);
            sites.prices.refreshIfStale(sites.s, null, List.of(HANDLE), false);
            PriceRange open = sites.prices.range(sites.s, List.of(), all);
            assertEquals(1, open.size());
            assertTrue(sites.prices.firm(sites.s, List.of(), all, false, open));
            assertFalse(sites.prices.firm(sites.s, List.of(), all, true, open));
        }
    }

    /** Yesterday's prices only save requests: what the chest holds is judged by today's. */
    @Test
    void theNextSessionStartsWithThisOnesPrices(@TempDir Path dir) throws Exception {
        Path file = dir.resolve("prices.json");
        try (Sites sites = new Sites()) {
            sites.prices.remember(file, 50);
            sites.listed(HANDLE, 500_000_000);
            sites.sold(HANDLE, 9, 300_000_000);
            sites.s.useAhSoldAverage = true;
            expect(Kind.PRICED, Basis.SOLD_MEDIAN, 300_000_000, sites.settled(HANDLE));
            await(() -> Files.exists(file) && read(file).contains("3.0E8"));
            saved(sites.prices, dir);
        }
        long old = System.currentTimeMillis() - 2 * HOUR;
        // Each session has a file of its own, because the one before may still write to its.
        Path second = dir.resolve("second.json"), damaged = dir.resolve("damaged.json");
        Files.writeString(second, read(file).replaceAll("At\": \\d+", "At\": " + old));
        try (Sites sites = new Sites()) {
            sites.prices.remember(second, 50);
            sites.delayMs = 100;
            sites.listed(HANDLE, 200_000_000);
            assertEquals(Kind.WAITING, sites.look(HANDLE).kind());
            assertTrue(sites.prices.medianLoading(sites.s, HANDLE), "Not judged by the old listing");
            expect(Kind.PRICED, Basis.LISTING, 200_000_000, sites.settled(HANDLE));
            assertEquals(List.of("/auctions/tag/" + HANDLE + "/active/bin"), sites.asked);
            saved(sites.prices, dir);
        }
        Files.writeString(damaged, "{\"prices\": {\"" + HANDLE + "\": {\"median\": \"lots\"}}}");
        try (Sites sites = new Sites()) {
            sites.prices.remember(damaged, 50);
            assertNull(sites.book.get(HANDLE));
            sites.listed(HANDLE, 200_000_000);
            sites.sold(HANDLE, 9, 300_000_000);
            expect(Kind.PRICED, Basis.LISTING, 200_000_000, sites.settled(HANDLE));
            saved(sites.prices, dir);
        }
    }

    @Test
    void theKismetPriceIsTheRealOneFromTheFirstMoment(@TempDir Path dir) throws Exception {
        Path file = dir.resolve("prices.json");
        long now = System.currentTimeMillis();
        try (Sites sites = new Sites()) {
            PriceBook book = new PriceBook();
            PriceFetcher prices = new PriceFetcher(book);
            prices.remember(file, 50);
            assertNull(book.kismet(), "none yet, and none made up");
            prices.refreshBazaar(sites.s);
            await(() -> Files.exists(file) && read(file).contains("instaBuy"));
            saved(prices, dir);
            assertEquals(2, book.kismet().instaBuy());

            // The next session has it before the Bazaar answers, with its age, but gives no verdict by it alone.
            Files.writeString(file, read(file).replaceAll("\"at\": \\d+", "\"at\": " + (now - 2 * HOUR)));
            book = new PriceBook();
            prices = new PriceFetcher(book);
            prices.remember(file, 50);
            assertEquals(1, book.kismet().buyOrder());
            assertEquals("2h ago", PriceBook.age(book.kismet().at()));
            assertEquals("Loading live prices...", prices.problem(sites.s, List.of()));
            prices.refreshBazaar(sites.s);
            await(prices::bazaarLoaded);
            assertTrue(book.kismet().at() >= now);
            assertNull(prices.problem(sites.s, List.of()));
            saved(prices, dir);
        }
        // A week later it says nothing any more, and a file from before it was kept is fine too.
        for (String kept : List.of("{\"prices\": {}, \"kismet\": {\"instaBuy\": 2, \"buyOrder\": 1, \"at\": " + (now - 8 * 24 * HOUR) + "}}", "{\"prices\": {}}")) {
            Files.writeString(file, kept);
            PriceBook book = new PriceBook();
            new PriceFetcher(book).remember(file, 50);
            assertNull(book.kismet());
        }
    }

    /** Has everything written that was going to be, so that nothing turns up in the file or the folder later. */
    private static void saved(PriceFetcher prices, Path dir) {
        prices.saveNow();
        // One file is written after the other.
        assertTrue(JsonFile.writeNow(dir.resolve("last.json"), new Gson(), "done"));
    }

    private static String read(Path file) {
        try {
            return Files.readString(file);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
