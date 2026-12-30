package dev.lokaa.tyche.price;

import com.sun.net.httpserver.HttpServer;
import dev.lokaa.tyche.core.ChestReading;
import dev.lokaa.tyche.core.KuudraCalculator;
import dev.lokaa.tyche.core.KuudraTables;
import dev.lokaa.tyche.core.LootItem;
import dev.lokaa.tyche.core.LootTables;
import dev.lokaa.tyche.core.PriceBook;
import dev.lokaa.tyche.core.PriceRange;
import dev.lokaa.tyche.core.PriceState;
import dev.lokaa.tyche.core.PricesAhead;
import dev.lokaa.tyche.core.RunChests;
import dev.lokaa.tyche.core.Settings;
import org.junit.jupiter.api.Test;

import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.TreeSet;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** What an earlier session's prices do for the first chest after starting the game. */
class FirstChestTest {

    private static final long DAY = 24 * 60 * 60_000L;

    /** How a week can end, and how often the verdict that stood was wrong. */
    private record Weeks(int settled, int flips) {}

    /**
     * Opens chests while part of the table is still loading, a few days after the prices were saved, and compares the verdict
     * that the panel says stands with every one after it, while the rest loads in any order.
     *
     * @param most how far what an item goes for can move in a week, up or down
     */
    private static Weeks weeks(int rounds, double most) {
        Random random = new Random(69);
        List<String> ids = List.of("F7", "M4", "M5", "M6", "M7", "INFERNAL", "BURNING");
        int settled = 0, flips = 0;
        for (int round = 0; round < rounds; round++) {
            Settings s = new Settings().normalise();
            s.useAhSoldAverage = round / ids.size() % 2 == 1;
            LootTables.Floor floor = LootTables.floor(ids.get(round % ids.size()));
            KuudraTables.Tier tier = KuudraTables.all().get(ids.get(round % ids.size()));
            Set<String> auctions = new TreeSet<>(PricesAhead.tags(Set.of(ids.get(round % ids.size())), LootItem.Market.AH, s));
            List<String> table = new ArrayList<>();
            if (floor != null) floor.items().stream().filter(LootItem::rngEligible).forEach(it -> table.add(it.tag()));
            else table.addAll(auctions);
            String own = table.get(random.nextInt(table.size()));
            long now = System.currentTimeMillis();
            Map<String, PriceBook.Kept> kept = new HashMap<>();
            Map<String, double[]> today = new HashMap<>();
            for (String tag : auctions) {
                double before = Math.pow(10, 4.5 + 4 * random.nextDouble()), listed = before * (random.nextInt(8) == 0 ? 20 : 0.8 + 0.5 * random.nextDouble());
                long at = now - DAY - (long) (6 * DAY * random.nextDouble());
                kept.put(tag, new PriceBook.Kept(before, before, false, 10 + random.nextInt(90), at, listed, at, false, false));
                double median = before * Math.pow(most, 2 * random.nextDouble() - 1);
                // Now and then nobody sells one, or somebody asks far too much.
                today.put(tag, new double[]{switch (random.nextInt(8)) {
                    case 0 -> before * most;
                    case 1 -> 0;
                    default -> Math.min(median * (0.7 + 0.8 * random.nextDouble()), before * most);
                }, median});
            }
            PriceBook book = new PriceBook();
            book.restore(kept, now);
            book.setKismet(new PriceBook.KismetPrice(1_460_000, 1_400_000, now));
            for (String tag : PricesAhead.tags(Set.of(ids.get(round % ids.size())), LootItem.Market.BZ, s)) {
                double price = Math.pow(10, 3 + 4 * random.nextDouble());
                book.put(tag, new PriceBook.Entry(price, price * 0.9, 0, LootItem.Market.BZ, "Live", now));
            }
            PriceFetcher prices = new PriceFetcher(book);
            Map<String, Double> open = new HashMap<>();
            List<Runnable> rest = new ArrayList<>();
            for (String tag : auctions) {
                double median = today.get(tag)[1];
                Runnable listing = () -> book.putAh(tag, today.get(tag)[0], null, now);
                Runnable sales = () -> book.putAverage(tag, new PriceBook.Entry(median, median, median, LootItem.Market.AH, "Week", now), 20);
                int known = tag.equals(own) ? 2 : random.nextInt(3);
                if (known > 0) listing.run();
                else rest.add(listing);
                // It is asked for once the listing is in.
                if (known == 2) sales.run();
                else rest.add(random.nextInt(rest.isEmpty() ? 1 : rest.size() + 1), known == 1 ? sales : () -> {
                    listing.run();
                    sales.run();
                });
                if (known < 2) open.put(tag, prices.most(s, tag));
            }
            ChestReading chest = new ChestReading(floor != null ? floor.chestName() : "Paid Chest", List.of(new ChestReading.ChestItem(own, own, List.of(), 1)),
                    null, false, true, false, false, List.of());
            PriceRange range = new PriceRange(book, open);
            // Seen or not, the Free Chest counts.
            ChestReading free = random.nextBoolean() ? null : new ChestReading("Free Chest", List.of(new ChestReading.ChestItem("ESSENCE_CRIMSON", "Crimson Essence", List.of(), 1_500)),
                    null, false, true, false, false, List.of());
            Supplier<Object> verdict = () -> floor != null ? new RunChests().judge(floor, chest, s, book).verdict().kind() : KuudraCalculator.evaluate(tier, s, book, chest, free).kind();
            if (!(floor != null ? new RunChests().settled(floor, chest, s, range) : range.settles(tier, chest, free, s))) continue;
            settled++;
            Object shown = verdict.get();
            boolean flipped = false;
            for (Runnable next : rest) {
                next.run();
                flipped |= !verdict.get().equals(shown);
            }
            if (flipped) flips++;
        }
        return new Weeks(settled, flips);
    }

    @Test
    void aVerdictThatStandsNeverFlipsWithinAWeek() {
        Weeks w = weeks(2_100, PriceBook.MOST_TIMES_SOLD);
        assertEquals(0, w.flips());
        assertTrue(w.settled() > 400, "Only " + w.settled() + " verdicts stood, so this proves little");
        assertTrue(weeks(2_100, 60).flips() > 0, "The test can't see a flip");
    }

    /** One that sells rarely can go for anything by now. */
    @Test
    void onlyManySalesMakeAnOldPriceALimit() {
        long now = System.currentTimeMillis();
        PriceBook book = new PriceBook();
        PriceFetcher prices = new PriceFetcher(book);
        Settings s = new Settings();
        book.restore(Map.of("OFTEN", new PriceBook.Kept(1_000_000, 0, false, 30, now - 3 * DAY, 0, 0, false, false),
                "SPIKED", new PriceBook.Kept(1_000_000, 0, false, 30, now - 3 * DAY, 18_000_000, now - 3 * DAY, false, false),
                "RARELY", new PriceBook.Kept(1_000_000, 0, false, 4, now - 3 * DAY, 0, 0, false, false)), now);
        assertEquals(3_000_000, prices.most(s, "OFTEN"));
        assertNull(book.get("OFTEN"), "It is no price");
        assertEquals(18_000_000, prices.most(s, "SPIKED"), "It was listed for that and still can be");
        assertEquals(Double.POSITIVE_INFINITY, prices.most(s, "RARELY"));
        book.putAh("OFTEN", 2_000_000, null, now);
        assertEquals(2_000_000, prices.most(s, "OFTEN"));
        assertEquals(2_000_000, book.unit("OFTEN", s));
    }

    /** Coflnet can be down for a moment when you join. */
    @Test
    void theLastFloorsKeepTryingUntilTheirSalesAreIn() throws Exception {
        AtomicBoolean down = new AtomicBoolean(true);
        HttpServer server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        server.createContext("/", exchange -> {
            String path = exchange.getRequestURI().toString();
            boolean sales = path.contains("/analysis");
            byte[] body = (path.equals("/bazaar") ? "{\"products\": {\"KISMET_FEATHER\": {\"quick_status\": {\"sellPrice\": 1, \"buyPrice\": 2}}}}"
                    : path.equals("/election") ? "{\"mayor\": {}}" : !sales ? "[{\"startingBid\": 500000}]"
                    : path.contains("Clean=yes") ? "{\"totalSales\": 0, \"medianPrice\": 0}" : "{\"totalSales\": 50, \"medianPrice\": 400000}").getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(sales && down.get() ? 500 : 200, sales && down.get() ? -1 : body.length);
            if (!sales || !down.get()) exchange.getResponseBody().write(body);
            exchange.close();
        });
        server.start();
        try {
            Settings s = settings(server);
            Path file = Files.createTempDirectory("kismet").resolve("prices.json");
            Files.writeString(file, "{\"prices\": {}, \"floors\": {\"F1\": " + System.currentTimeMillis() + "}}");
            PriceBook book = new PriceBook();
            PriceFetcher prices = new PriceFetcher(book);
            prices.retryMs = 200;
            s.useAhSoldAverage = true;
            prices.remember(file, 50);
            List<String> tags = new ArrayList<>(PricesAhead.tags(Set.of("F1"), LootItem.Market.AH, s));
            tags.addAll(PricesAhead.tags(Set.of("F1"), LootItem.Market.BZ, s));
            await(() -> {
                prices.loadAhead(s, Set.of());
                // Hurried along, or this would take half a minute.
                prices.refreshIfStale(s, null, tags, false);
                prices.refreshMedians(s, List.of(), tags);
                return !prices.waiting(s, tags) && tags.stream().allMatch(tag -> book.listing(tag) > 0);
            });
            for (int i = 0; i < 20; i++) prices.loadAhead(s, Set.of());
            assertTrue(tags.stream().allMatch(tag -> book.soldMedian(tag, System.currentTimeMillis()) == 0));
            down.set(false);
            await(() -> {
                prices.loadAhead(s, Set.of());
                return tags.stream().anyMatch(tag -> book.soldMedian(tag, System.currentTimeMillis()) == 400_000);
            });
            for (String tag : tags) {
                assertEquals(0, book.soldBefore(tag, System.currentTimeMillis()), "Only starred ones sold, so one clean sale would count alone next week");
            }
        } finally {
            server.stop(0);
        }
    }

    private static Settings settings(HttpServer server) {
        Settings s = new Settings();
        s.coflBaseUrl = "http://127.0.0.1:" + server.getAddress().getPort();
        s.bazaarUrl = s.coflBaseUrl + "/bazaar";
        s.electionUrl = s.coflBaseUrl + "/election";
        return s;
    }

    private static void await(BooleanSupplier done) throws Exception {
        long end = System.currentTimeMillis() + 15_000;
        while (!done.getAsBoolean()) {
            assertTrue(System.currentTimeMillis() < end, "Timed out");
            Thread.sleep(10);
        }
    }

    @Test
    void theFloorsOpenedLastLoadOnceAfterARestart() throws Exception {
        List<String> asked = new CopyOnWriteArrayList<>();
        HttpServer server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        server.setExecutor(Executors.newCachedThreadPool());
        server.createContext("/", exchange -> {
            String path = exchange.getRequestURI().getPath();
            if (path.startsWith("/auctions/")) asked.add(path.split("/")[3]);
            byte[] body = (path.equals("/bazaar") ? "{\"products\": {\"KISMET_FEATHER\": {\"quick_status\": {\"sellPrice\": 1, \"buyPrice\": 2}}}}"
                    : path.equals("/election") ? "{\"mayor\": {}}" : "[{\"startingBid\": 5}]").getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(200, body.length);
            exchange.getResponseBody().write(body);
            exchange.close();
        });
        server.start();
        Path file = Files.createTempDirectory("kismet").resolve("prices.json");
        try {
            Settings s = settings(server);
            PriceFetcher first = new PriceFetcher(new PriceBook());
            first.remember(file, 50);
            first.loadAhead(s, Set.of());
            Thread.sleep(200);
            assertFalse(first.bazaarLoaded(), "Nothing was ever opened, so nothing is asked for");
            first.refreshIfStale(s, LootTables.floor("F1"), null, false);
            first.opened("F1");
            await(() -> first.ahPending() == 0 && Files.exists(file) && read(file).contains("\"F1\""));
            // Without a price of it there is something to load again.
            Path next = file.resolveSibling("next.json");
            Files.writeString(next, "{\"prices\": {}, \"floors\": {\"F1\": " + System.currentTimeMillis() + "}}");

            asked.clear();
            PriceFetcher second = new PriceFetcher(new PriceBook());
            second.remember(next, 50);
            Set<String> f1 = PricesAhead.tags(Set.of("F1"), LootItem.Market.AH, s);
            long start = System.currentTimeMillis();
            await(() -> {
                second.loadAhead(s, Set.of());
                return !asked.isEmpty();
            });
            assertTrue(f1.contains(asked.getFirst()) || PricesAhead.tags(Set.of("F1"), LootItem.Market.BZ, s).contains(asked.getFirst()), asked.toString());
            while (System.currentTimeMillis() - start < 3_500) {
                second.loadAhead(s, Set.of());
                Thread.sleep(50);
            }
            assertTrue(asked.size() <= 4, "Loads at the pace of what nobody waits for: " + asked);
        } finally {
            server.stop(0);
        }
    }

    private static String read(Path file) {
        try {
            return Files.readString(file);
        } catch (java.io.IOException e) {
            return "";
        }
    }

    @Test
    void theLastThreeFloorsComeNewestFirst() {
        long now = System.currentTimeMillis();
        LastFloors before = new LastFloors();
        int[] saves = new int[1];
        before.changed = () -> saves[0]++;
        for (int i = 0; i < 100; i++) before.opened("M7", now + i);
        assertEquals(1, saves[0]);
        for (String floor : List.of("F5", "M4", "M6", "M7")) before.opened(floor, now + 200 + saves[0]);
        LastFloors again = new LastFloors();
        again.restore(before.keep(), now + 1_000);
        assertEquals(List.of("M7", "M6", "M4"), order(again), "Opened again within the hour, and last");

        LastFloors last = new LastFloors();
        assertNull(last.next());
        last.restore(Map.of("F1", now - 8 * DAY, "F5", now - 4 * DAY, "M4", now - 3 * DAY, "INFERNAL", now - DAY, "M7", now), now);
        // The open chest is only one of several of a floor, so the rest of it still loads.
        last.opened("INFERNAL", now);
        assertFalse(last.keep().containsKey("F1"));
        assertEquals(List.of("M7", "INFERNAL", "M4"), order(last), "F5 is the fourth");
    }

    private static List<String> order(LastFloors last) {
        List<String> order = new ArrayList<>();
        while (last.next() != null) {
            order.add(last.next());
            last.some(() -> List.of("A"));
            last.loaded(false, 1);
        }
        return order;
    }

    @Test
    void aFloorIsLoadedAFewItemsAtATimeAndFailuresAreTriedAgain() {
        LastFloors last = new LastFloors();
        last.restore(Map.of("M7", 1L, "F5", 0L), 1);
        List<String> all = List.of("A", "B", "C", "D", "E", "F", "G", "H");
        assertEquals(all.subList(0, 6), last.some(() -> all));
        last.loaded(true, 1_000);
        last.loaded(true, 1_000 + LastFloors.GIVE_UP_MS - 1);
        assertEquals(all.subList(0, 6), last.some(() -> null));
        last.loaded(true, 1_000 + LastFloors.GIVE_UP_MS);
        assertEquals(List.of("G", "H"), last.some(() -> null));
        assertEquals("M7", last.next());
        last.loaded(false, 0);
        assertEquals("F5", last.next());
        assertEquals(List.of(), last.some(List::of));
        last.loaded(false, 0);
        assertNull(last.next());
    }
}
