package dev.lokaa.tyche.core;

import com.google.gson.Gson;
import dev.lokaa.tyche.config.JsonFile;
import dev.lokaa.tyche.core.ChestReading.ChestItem;
import dev.lokaa.tyche.core.TrackerStats.Bucket;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ProfitTrackerTest {

    private static final String KISMET_LINE = "You used a Kismet Feather!";
    private static final Gson GSON = new Gson();

    @TempDir
    Path dir;
    private final Settings settings = new Settings();
    private final PriceBook book = new PriceBook();
    private long now = 1_000_000;
    private final Set<String> medianLoading = new HashSet<>();
    private ProfitTracker tracker;

    @BeforeEach
    void setUp() {
        settings.bzTaxPct = 0;
        settings.ahTaxPct = 0;
        price("RECOMBOBULATOR_3000", 10_000_000);
        price("HOT_POTATO_BOOK", 100_000);
        price("ESSENCE_WITHER", 1_000);
        price("DUNGEON_CHEST_KEY", 400_000);
        price("KISMET_FEATHER", 1_500_000);
        book.setKismet(new PriceBook.KismetPrice(1_500_000, 1_400_000, 0));
        tracker = start(new TrackerStats());
    }

    private ProfitTracker start(TrackerStats stats) {
        return new ProfitTracker(stats, () -> settings, book, medianLoading::contains, () -> now, () -> JsonFile.writeNow(file(), GSON, tracker.stats()));
    }

    private Path file() {
        return dir.resolve("tracker.json");
    }

    private ProfitTracker restart() {
        TrackerStats s = JsonFile.read(file(), GSON, TrackerStats.class, TrackerStats::check);
        return tracker = start(s == null ? new TrackerStats() : s);
    }

    private void price(String tag, double coins) {
        book.put(tag, new PriceBook.Entry(coins, coins, 0, LootItem.Market.BZ, "Live", now));
    }

    private static ChestItem item(String id) {
        return new ChestItem(id, id, List.of(), 1);
    }

    private static ChestReading chest(Double cost, boolean rerolled, ChestItem... items) {
        return new ChestReading("", List.of(items), cost, false, true, rerolled, false, List.of("Cost"));
    }

    private static final ChestReading GOOD = chest(2e6, false, item("RECOMBOBULATOR_3000"));
    private static final ChestReading BAD = chest(1e6, true, item("HOT_POTATO_BOOK"));

    private void buy(String chest, ChestReading reading) {
        tracker.look(chest, reading, new Object());
        tracker.chat("  " + chest.toUpperCase() + " CHEST REWARDS");
    }

    private void visitCroesus(String floor) {
        tracker.croesus();
        tracker.croesusRun(floor);
    }

    private Bucket view(Settings.TrackerPeriod period, String floor) {
        settings.trackerPeriod = period;
        settings.trackerFloor = floor == null ? "ALL" : floor.substring(1);
        settings.trackerMaster = floor != null && floor.startsWith("M");
        return tracker.view();
    }

    private Bucket session() {
        return view(Settings.TrackerPeriod.SESSION, null);
    }

    private Bucket lifetime() {
        return view(Settings.TrackerPeriod.LIFETIME, null);
    }

    private static void expect(Bucket b, int runs, int chests, int rerolls, double profit) {
        assertEquals(runs + " runs, " + chests + " chests, " + rerolls + " rerolls, " + profit + ", 0 missing",
                b.runs + " runs, " + b.chests + " chests, " + b.rerolls + " rerolls, " + b.profit() + ", " + b.missing + " missing");
    }

    @Test
    void afterARunLastsUntilYouLeaveItsLobby() {
        assertFalse(tracker.afterRun());
        tracker.sidebar(new TrackerText.Area("F6", "m1A"));
        tracker.runStarted();
        assertFalse(tracker.afterRun());
        tracker.runEnded("F6");
        assertTrue(tracker.afterRun());
        // Chests, and a sidebar that says nothing, change nothing.
        buy("Bedrock", GOOD);
        tracker.sidebar(new TrackerText.Area(null, null));
        assertTrue(tracker.afterRun());
        tracker.worldChanged();
        assertFalse(tracker.afterRun());
        // Neither does the old run show in the next one, or after a restart.
        tracker.sidebar(new TrackerText.Area("F6", "m2B"));
        assertFalse(tracker.afterRun());
        tracker.runEnded("F6");
        assertTrue(tracker.afterRun());
        assertFalse(restart().afterRun());
    }

    @Test
    void lookingCountsNothingAndBuyingCountsOnce() {
        tracker.runEnded("F6");
        Object menu = new Object();
        for (int i = 0; i < 50; i++) tracker.look("Bedrock", GOOD, menu);
        tracker.look("Bedrock", GOOD, new Object());
        expect(session(), 0, 0, 0, 0);
        tracker.chat("  BEDROCK CHEST REWARDS");
        expect(session(), 1, 1, 0, 8e6);
        // The menu is still open, opened again, and says so; or the line comes twice.
        tracker.look("Bedrock", GOOD, menu);
        tracker.look("Bedrock", new ChestReading("", GOOD.items(), 2e6, false, true, false, true, List.of("Already opened!")), new Object());
        tracker.chat("BEDROCK CHEST REWARDS");
        expect(session(), 1, 1, 0, 8e6);
        expect(lifetime(), 1, 1, 0, 8e6);
    }

    @Test
    void theSameLineTwiceWithoutAnotherMenuIsOneChest() {
        tracker.runEnded("F6");
        buy("Gold", GOOD);
        tracker.chat("GOLD CHEST REWARDS (2)");
        expect(session(), 1, 1, 0, 8e6);
    }

    @Test
    void moreChestsAreOneRunAndTheKeyIsACost() {
        tracker.runEnded("M7");
        buy("Wood", chest(0.0, false, item("HOT_POTATO_BOOK")));
        ChestReading second = new ChestReading("", GOOD.items(), 2e6, true, true, false, false, List.of("Cost"));
        buy("Bedrock", second);
        expect(session(), 1, 2, 0, 100_000 + 8e6 - 400_000);
        tracker.runEnded("M7");
        buy("Bedrock", GOOD);
        expect(session(), 2, 3, 0, 100_000 + 8e6 - 400_000 + 8e6);
    }

    @Test
    void rapidChestsAllCount() {
        tracker.runEnded("F7");
        for (String c : List.of("Wood", "Gold", "Diamond", "Emerald", "Obsidian", "Bedrock")) buy(c, GOOD);
        expect(session(), 1, 6, 0, 48e6);
    }

    @Test
    void aRunWithoutAChestIsNotCounted() {
        tracker.sidebar(new TrackerText.Area("F7", "m1A"));
        tracker.runStarted();
        tracker.runEnded("F7");
        tracker.look("Bedrock", GOOD, new Object());
        tracker.worldChanged();
        expect(session(), 0, 0, 0, 0);
    }

    @Test
    void aWorseRerollCostsItsKismetAndOnlyTheLastLootCounts() {
        tracker.runEnded("F6");
        Object menu = new Object();
        tracker.look("Bedrock", GOOD, menu);
        tracker.chat(KISMET_LINE);
        tracker.look("Bedrock", GOOD, menu); // the new items aren't here yet
        tracker.look("Bedrock", BAD, menu);
        expect(session(), 0, 0, 1, -1.5e6);
        // The other chest's feather now says it too: "You already rerolled a chest!"
        tracker.look("Obsidian", chest(1e6, true, item("HOT_POTATO_BOOK")), new Object());
        expect(session(), 0, 0, 1, -1.5e6);
        tracker.look("Bedrock", BAD, menu);
        tracker.chat("  BEDROCK CHEST REWARDS");
        expect(session(), 1, 1, 1, 100_000 - 1e6 - 1.5e6);
        assertEquals(1.5e6, session().kismets);
    }

    @Test
    void theFeatherAloneTellsOfARerollAndTheChatLineAfterItAddsNothing() {
        tracker.runEnded("F6");
        Object menu = new Object();
        tracker.look("Bedrock", GOOD, menu);
        tracker.look("Bedrock", BAD, menu);
        expect(session(), 0, 0, 1, -1.5e6);
        tracker.chat(KISMET_LINE);
        expect(session(), 0, 0, 1, -1.5e6);
        tracker.look("Bedrock", BAD, menu);
        tracker.chat("BEDROCK CHEST REWARDS");
        expect(session(), 1, 1, 1, 100_000 - 1e6 - 1.5e6);
    }

    @Test
    void aChestRerolledBeforeTheTrackerSawItCostsNothingNow() {
        visitCroesus("M5");
        buy("Bedrock", BAD);
        expect(session(), 1, 1, 0, -900_000);
    }

    @Test
    void oldLootIsNotTakenForTheRerolledOne() {
        tracker.runEnded("F6");
        tracker.look("Bedrock", GOOD, new Object());
        tracker.chat(KISMET_LINE);
        tracker.chat("BEDROCK CHEST REWARDS");
        assertEquals(1, session().chests);
        assertEquals(1, session().missing);
        assertEquals(0, session().loot);
    }

    @Test
    void croesusChestsCountTheirRunOnce() {
        tracker.worldChanged();
        visitCroesus("M6");
        buy("Bedrock", GOOD);
        tracker.croesusRun("M6"); // back to the run
        buy("Obsidian", GOOD);
        tracker.chat("OBSIDIAN CHEST REWARDS");
        expect(session(), 1, 2, 0, 16e6);
        // Another run of the same floor.
        visitCroesus("M6");
        buy("Bedrock", GOOD);
        expect(session(), 2, 3, 0, 24e6);
        // Rerolled and left there: the Kismet is gone all the same. Bought later, it isn't charged again.
        visitCroesus("M6");
        Object menu = new Object();
        tracker.look("Bedrock", GOOD, menu);
        tracker.chat(KISMET_LINE);
        tracker.look("Bedrock", BAD, menu);
        expect(session(), 2, 3, 1, 22.5e6);
        visitCroesus("M6");
        buy("Bedrock", BAD);
        expect(session(), 3, 4, 1, 22.5e6 - 900_000);
        expect(view(Settings.TrackerPeriod.SESSION, "M6"), 3, 4, 1, 22.5e6 - 900_000);
    }

    @Test
    void croesusRightAfterARunIsNotThatRun() {
        tracker.sidebar(new TrackerText.Area("F7", "m1A"));
        tracker.runEnded("F7");
        buy("Bedrock", GOOD);
        tracker.worldChanged();
        visitCroesus("M4");
        buy("Obsidian", GOOD);
        assertEquals(2, session().runs);
        expect(view(Settings.TrackerPeriod.SESSION, "F7"), 1, 1, 0, 8e6);
        expect(view(Settings.TrackerPeriod.SESSION, "M4"), 1, 1, 0, 8e6);
    }

    /** Bought after the run or on an earlier visit, the first chest makes the next one ask for a key. */
    @Test
    void aSecondChestAtCroesusIsNotAnotherRun() {
        ChestReading key = new ChestReading("", GOOD.items(), 2e6, true, true, false, false, List.of("Cost"));
        tracker.sidebar(new TrackerText.Area("F7", "m1A"));
        tracker.runEnded("F7");
        buy("Bedrock", GOOD);
        restart();
        tracker.worldChanged();
        visitCroesus("F7");
        buy("Obsidian", key);
        expect(lifetime(), 1, 2, 0, 16e6 - 400_000);
        visitCroesus("F6");
        buy("Wood", GOOD);
        expect(lifetime(), 2, 3, 0, 24e6 - 400_000);
        // Hypixel's Wood chest asks for nothing else then. Its button may change before the chat line comes.
        visitCroesus("F6");
        Object menu = new Object();
        tracker.look("Wood", new ChestReading("", BAD.items(), null, true, true, true, false, List.of("Cost", "Dungeon Chest Key")), menu);
        tracker.look("Wood", new ChestReading("", BAD.items(), null, false, true, true, false, List.of("Open")), menu);
        tracker.chat("  WOOD CHEST REWARDS");
        expect(lifetime(), 2, 4, 0, 24e6 - 800_000 + 100_000);
    }

    @Test
    void aBookNobodyTradesIsWorthNothing() {
        price("ENCHANTMENT_FEATHER_FALLING_6", 0);
        tracker.runEnded("F6");
        buy("Wood", chest(0.0, false, item("ENCHANTMENT_FEATHER_FALLING_6"), item("HOT_POTATO_BOOK")));
        expect(session(), 1, 1, 0, 100_000);
        assertFalse(tracker.waiting());
    }

    @Test
    void anUnknownFloorIsOnlyInAllFloors() {
        tracker.worldChanged();
        visitCroesus(null);
        buy("Bedrock", GOOD);
        expect(session(), 1, 1, 0, 8e6);
        for (String f : LootTables.all().keySet()) expect(view(Settings.TrackerPeriod.SESSION, f), 0, 0, 0, 0);
        // The list names the floor when the title is cut off.
        tracker.croesus();
        tracker.croesusPick("M7");
        tracker.croesusRun(null);
        buy("Bedrock", GOOD);
        expect(view(Settings.TrackerPeriod.SESSION, "M7"), 1, 1, 0, 8e6);
    }

    @Test
    void kuudraIsLeftOut() {
        tracker.runEnded("F7");
        tracker.look("Bedrock", GOOD, new Object());
        tracker.kuudraChest();
        tracker.chat(KISMET_LINE);
        tracker.chat("  PAID CHEST REWARDS");
        tracker.chat("  FREE CHEST REWARDS");
        expect(session(), 0, 0, 0, 0);
    }

    @Test
    void playersCantFakeALine() {
        tracker.runEnded("F7");
        tracker.look("Bedrock", GOOD, new Object());
        tracker.chat("[MVP+] Someone: BEDROCK CHEST REWARDS");
        tracker.chat("Party > Someone: You used a Kismet Feather!");
        tracker.chat("RARE REWARD! Someone found a Recombobulator 3000 in their Bedrock Chest!");
        expect(session(), 0, 0, 0, 0);
    }

    @Test
    void everyFilterShowsItsOwnAndChangesNothing() {
        tracker.runEnded("F6");
        buy("Bedrock", GOOD);
        restart();
        tracker.runEnded("M6");
        buy("Bedrock", BAD);
        String saved = GSON.toJson(tracker.stats());
        expect(view(Settings.TrackerPeriod.SESSION, "F6"), 0, 0, 0, 0);
        expect(view(Settings.TrackerPeriod.SESSION, "M6"), 1, 1, 0, -900_000);
        expect(view(Settings.TrackerPeriod.LIFETIME, "F6"), 1, 1, 0, 8e6);
        expect(view(Settings.TrackerPeriod.LIFETIME, "M6"), 1, 1, 0, -900_000);
        expect(session(), 1, 1, 0, -900_000);
        expect(lifetime(), 2, 2, 0, 7.1e6);
        assertEquals(saved, GSON.toJson(tracker.stats()));
    }

    @Test
    void pickedFloorsAddUp() {
        for (String floor : List.of("M1", "M2", "M3", "M7", "F1", "F3")) {
            visitCroesus(floor);
            buy("Bedrock", GOOD);
        }
        settings.trackerMaster = true;
        for (int n : new int[]{7, 1, 3}) settings.toggleTrackedFloor(n);
        assertEquals("M1/3/7", settings.trackedFloor());
        expect(tracker.view(), 3, 3, 0, 24e6);
        // The other mode keeps the picked floors.
        settings.trackerMaster = false;
        assertEquals("F1/3/7", settings.trackedFloor());
        expect(tracker.view(), 2, 2, 0, 16e6);
        settings.toggleTrackedFloor(3);
        settings.toggleTrackedFloor(1);
        assertEquals("F7", settings.trackedFloor());
        // Without any left it is all of them.
        settings.toggleTrackedFloor(7);
        assertNull(settings.trackedFloor());
        expect(tracker.view(), 6, 6, 0, 48e6);
        for (int n = 1; n <= 7; n++) settings.toggleTrackedFloor(n);
        assertEquals("F1-7", settings.trackedFloor());
        assertEquals("1/2/3/4/5/6/7", settings.normalise().trackerFloor);
        expect(tracker.view(), 2, 2, 0, 16e6);
    }

    @Test
    void typedFloors() {
        for (String typed : List.of("m1/3/7", "M7, M3, M1", "M1 3 7 7")) {
            settings.trackerFloor = "ALL";
            settings.trackerMaster = false;
            assertTrue(settings.trackFloors(typed), typed);
            assertEquals("M1/3/7", settings.trackedFloor(), typed);
        }
        for (String typed : List.of("", "M8", "7", "M1/F3", "F17", "Bedrock")) assertFalse(settings.trackFloors(typed), typed);
        assertEquals("M1/3/7", settings.trackedFloor());
        assertTrue(settings.trackFloors("all"));
        assertNull(settings.trackedFloor());
        // From the file, where it was a single floor before.
        settings.trackerFloor = "7";
        assertEquals("M7", settings.normalise().trackedFloor());
        settings.trackerFloor = "9";
        assertNull(settings.normalise().trackedFloor());
    }

    @Test
    void rejoiningOrRestartingInTheSameRunDoesntCountItAgain() {
        TrackerText.Area here = new TrackerText.Area("M7", "m1A");
        tracker.sidebar(here);
        tracker.runStarted();
        tracker.runEnded("M7");
        buy("Bedrock", GOOD);
        tracker.worldChanged();
        tracker.sidebar(here);
        buy("Obsidian", GOOD);
        expect(lifetime(), 1, 2, 0, 16e6);
        restart();
        tracker.sidebar(here);
        buy("Gold", GOOD);
        expect(lifetime(), 1, 3, 0, 24e6);
        expect(session(), 1, 1, 0, 8e6);
        // The next one, on the same server.
        tracker.runStarted();
        tracker.runEnded("M7");
        buy("Bedrock", GOOD);
        expect(lifetime(), 2, 4, 0, 32e6);
    }

    @Test
    void aRunWhoseBeginningWasMissedIsStillAnother() {
        tracker.runEnded("F5");
        buy("Bedrock", GOOD);
        buy("Bedrock", GOOD);
        expect(session(), 2, 2, 0, 16e6);
    }

    @Test
    void aMissingKismetPriceIsSaidAndFilledInLater() {
        book.setKismet(null);
        tracker.runEnded("F6");
        Object menu = new Object();
        tracker.look("Bedrock", GOOD, menu);
        tracker.chat(KISMET_LINE);
        assertEquals(1, session().rerolls);
        assertEquals(1, session().missing);
        assertEquals(0, session().kismets);
        tracker.fillPrices();
        assertTrue(tracker.waiting());
        book.setKismet(new PriceBook.KismetPrice(1_600_000, 1_400_000, now));
        tracker.fillPrices();
        assertFalse(tracker.waiting());
        expect(session(), 0, 0, 1, -1.6e6);
        expect(lifetime(), 0, 0, 1, -1.6e6);
    }

    /** Without the star, a chest with a dear drop that has no price looks like a loss. */
    @Test
    void aProfitThatLeavesSomethingOutSaysSo() {
        tracker.runEnded("F6");
        buy("Wood", chest(0.0, false, item("HOT_POTATO_BOOK")));
        assertEquals("+100.0K", session().profitText());
        assertNull(session().leftOut());
        buy("Bedrock", chest(2.1e6, false, item("GIANTS_SWORD")));
        assertEquals("-2.00M*", session().profitText());
        assertEquals("* Leaves out 1 thing", session().leftOut());
        buy("Gold", chest(0.0, false, item("SHADOW_FURY"), item("HOT_POTATO_BOOK")));
        assertEquals("-1.90M*", session().profitText());
        assertEquals("* Leaves out 2 things", session().leftOut());
        // Only the floors that are shown.
        assertNull(view(Settings.TrackerPeriod.SESSION, "F7").leftOut());
        // The prices come, one of them after a restart, and each counts once.
        book.putAh("GIANTS_SWORD", 60e6, null, now);
        tracker.fillPrices();
        tracker.fillPrices();
        assertEquals("+58.10M*", session().profitText());
        restart();
        book.putAh("SHADOW_FURY", 10e6, null, now);
        tracker.fillPrices();
        tracker.fillPrices();
        assertEquals("+68.10M", lifetime().profitText());
        assertNull(lifetime().leftOut());
        restart();
        tracker.fillPrices();
        assertEquals("+68.10M", lifetime().profitText());
    }

    @Test
    void countedCoinsDontMoveWithPrices() {
        tracker.runEnded("F6");
        tracker.look("Bedrock", GOOD, new Object());
        tracker.chat(KISMET_LINE);
        tracker.look("Bedrock", BAD, new Object());
        tracker.chat("BEDROCK CHEST REWARDS");
        double before = session().profit();
        price("HOT_POTATO_BOOK", 9e9);
        book.setKismet(new PriceBook.KismetPrice(9e9, 9e9, 0));
        settings.kismetManualPrice = 5.0;
        tracker.fillPrices();
        assertEquals(before, session().profit());
        assertEquals(before, lifetime().profit());
    }

    @Test
    void aDropWithoutAPriceStaysMissingWhenItNeverLoads() {
        tracker.runEnded("F6");
        tracker.look("Bedrock", chest(2e6, false, item("GIANTS_SWORD")), new Object());
        assertEquals(Set.of("GIANTS_SWORD"), tracker.auctionTags(true));
        tracker.chat("BEDROCK CHEST REWARDS");
        assertEquals(Set.of("GIANTS_SWORD"), tracker.auctionTags(true));
        now += TrackerCounts.PRICE_WAIT_MS + 1;
        book.putAh("GIANTS_SWORD", 60e6, null, now);
        tracker.fillPrices();
        assertFalse(tracker.waiting());
        assertEquals(1, session().missing);
        assertEquals(-2e6, session().profit());
    }

    /** Every other number of the mod has its commas on any system. */
    @Test
    void whatIsLeftOutIsWrittenTheSameOnEverySystem() {
        Locale before = Locale.getDefault();
        Locale.setDefault(Locale.GERMANY);
        try {
            TrackerStats.Bucket b = new TrackerStats.Bucket();
            b.missing = 1234;
            assertEquals("* Leaves out 1,234 things", b.leftOut());
        } finally {
            Locale.setDefault(before);
        }
    }

    /** At the sold average, a drop isn't counted at its listing first. */
    @Test
    void aDropWaitsForWhatItUsuallySellsFor() {
        settings.useAhSoldAverage = true;
        book.putAh("BONZO_MASK", 18e6, null, now);
        medianLoading.add("BONZO_MASK");
        visitCroesus("F1");
        buy("Gold", chest(0.0, false, item("BONZO_MASK")));
        assertTrue(tracker.lootTags().contains("BONZO_MASK"));
        assertEquals(1, session().missing);
        book.putAverage("BONZO_MASK", new PriceBook.Entry(900_000, 900_000, 900_000, LootItem.Market.AH, "Week", now), 50);
        medianLoading.clear();
        tracker.fillPrices();
        expect(session(), 1, 1, 0, 900_000);
    }

    @Test
    void anUnsoldDropOnlyLoadsPricesForHalfAnHour() {
        tracker.runEnded("F6");
        buy("Bedrock", chest(2e6, false, item("GIANTS_SWORD")));
        now += TrackerCounts.ASK_MS;
        assertTrue(tracker.waiting());
        now += 1;
        assertFalse(tracker.waiting());
        // Prices that load for another reason still fill it in.
        assertEquals(Set.of("GIANTS_SWORD"), tracker.auctionTags(true));
        now += 5 * TrackerCounts.ASK_MS;
        book.putAh("GIANTS_SWORD", 60e6, null, now);
        tracker.fillPrices();
        expect(session(), 1, 1, 0, 58e6);
    }

    @Test
    void anUnreadCostIsSaid() {
        tracker.runEnded("F6");
        buy("Bedrock", chest(null, false, item("RECOMBOBULATOR_3000")));
        assertEquals(1, session().missing);
    }

    @Test
    void essenceFollowsItsSettingAndTheAmountInItsName() {
        tracker.runEnded("F6");
        ChestReading essence = chest(0.0, false, new ChestItem(null, "Wither Essence x40", List.of(), 1));
        buy("Wood", essence);
        assertEquals(40_000, session().loot);
        settings.countEssence = false;
        buy("Gold", essence);
        assertEquals(40_000, session().loot);
        assertEquals(0, session().missing);
    }

    @Test
    void resetsAreApart() {
        tracker.runEnded("F6");
        buy("Bedrock", GOOD);
        tracker.resetSession();
        expect(session(), 0, 0, 0, 0);
        expect(lifetime(), 1, 1, 0, 8e6);
        buy("Obsidian", GOOD);
        expect(session(), 1, 1, 0, 8e6);
        expect(lifetime(), 1, 2, 0, 16e6);
        tracker.resetLifetime();
        expect(session(), 1, 1, 0, 8e6);
        expect(lifetime(), 0, 0, 0, 0);
        restart();
        expect(lifetime(), 0, 0, 0, 0);
    }

    @Test
    void aDamagedFileIsKeptAside() throws Exception {
        for (String bad : List.of("{\"lifetime\": {\"floors\": {\"F7\": {\"runs\": -5}}}}", "{\"lifetime\"", "")) {
            Files.writeString(file(), bad);
            restart();
            expect(lifetime(), 0, 0, 0, 0);
            assertEquals(bad, Files.readString(dir.resolve("tracker.json.broken")));
        }
    }

    @Test
    void anotherRunsLootIsNeverCounted() {
        visitCroesus("M7");
        tracker.look("Bedrock", GOOD, new Object());
        // Bought before its items are there.
        visitCroesus("M4");
        tracker.chat("BEDROCK CHEST REWARDS");
        Bucket m4 = view(Settings.TrackerPeriod.SESSION, "M4");
        assertEquals("1 1 0.0", m4.chests + " " + m4.missing + " " + m4.profit());
        assertEquals(0, view(Settings.TrackerPeriod.SESSION, "M7").chests);
        // The same after a run at the end of another.
        tracker.worldChanged();
        tracker.sidebar(new TrackerText.Area("F6", "m1A"));
        tracker.look("Gold", GOOD, new Object());
        tracker.runStarted();
        tracker.runEnded("F6");
        tracker.runEnded("F5");
        tracker.chat("GOLD CHEST REWARDS");
        assertEquals(1, view(Settings.TrackerPeriod.SESSION, "F5").missing);
    }

    @Test
    void outdatedPricesAreMissingUntilNewOnesLand() {
        now += 31 * 60_000;
        tracker.runEnded("F6");
        Object menu = new Object();
        ChestReading withKey = new ChestReading("", GOOD.items(), 2e6, true, true, false, false, List.of("Cost"));
        tracker.look("Bedrock", GOOD, menu);
        tracker.chat(KISMET_LINE);
        tracker.look("Bedrock", BAD, menu);
        buy("Obsidian", withKey);
        assertEquals(3, session().missing);
        assertEquals(-2e6, session().profit());
        tracker.fillPrices();
        assertEquals(3, session().missing);
        price("RECOMBOBULATOR_3000", 20_000_000);
        price("DUNGEON_CHEST_KEY", 500_000);
        price("KISMET_FEATHER", 1_600_000);
        book.setKismet(new PriceBook.KismetPrice(1_600_000, 1_400_000, now));
        tracker.fillPrices();
        // It took a key, so this run's first chest was bought without the tracker.
        expect(session(), 0, 1, 1, 20e6 - 2e6 - 500_000 - 1_600_000);
    }

    @Test
    void newLootBeforeTheKismetLineIsNotTakenForOld() {
        tracker.runEnded("F6");
        Object menu = new Object();
        tracker.look("Bedrock", GOOD, menu);
        tracker.rerollClicked();
        // The feather doesn't say that it was used.
        tracker.look("Bedrock", chest(1e6, false, item("HOT_POTATO_BOOK")), menu);
        tracker.chat(KISMET_LINE);
        tracker.chat("BEDROCK CHEST REWARDS");
        expect(session(), 1, 1, 1, 100_000 - 1e6 - 1.5e6);
    }

    @Test
    void theEntranceIsLeftOut() {
        tracker.sidebar(TrackerText.area(List.of(" ⏣ The Catacombs (E)")));
        tracker.look("Wood", GOOD, new Object());
        tracker.chat(KISMET_LINE);
        tracker.chat("WOOD CHEST REWARDS");
        tracker.worldChanged();
        visitCroesus(TrackerText.runFloor("Catacombs - Entrance"));
        buy("Wood", GOOD);
        expect(session(), 0, 0, 0, 0);
        expect(lifetime(), 0, 0, 0, 0);
        assertEquals("E", TrackerText.listedFloor("The Catacombs", List.of("Entrance")));
        assertEquals("M7", TrackerText.runFloor("Master Catacombs - Floor VII"));
    }

    @Test
    void wording() {
        assertEquals("Bedrock", TrackerText.chest("Bedrock"));
        assertEquals("Wood", TrackerText.chest("§fWood Chest"));
        assertNull(TrackerText.chest("Paid Chest"));
        assertNull(TrackerText.chest("Large Chest"));
        assertEquals("Diamond", TrackerText.bought("  §r§b§lDIAMOND CHEST REWARDS"));
        assertTrue(TrackerText.usedKismet("§6You used a §9Kismet Feather§6!"));
        assertTrue(TrackerText.isCroesus("(1/3) Croesus"));
        assertTrue(TrackerText.isCroesusRun("Master Catacombs - Floor VII"));
        assertFalse(TrackerText.isCroesusRun("Kuudra - Infernal"));
        assertFalse(TrackerText.isCroesusRun("Catacombs (M7) RNG Meter"));
        assertEquals("M7", TrackerText.listedFloor("Master Mode The Catacombs", List.of("Floor VII", "No chests opened yet!")));
        assertEquals("F4", TrackerText.listedFloor("The Catacombs", List.of("Floor IV")));
        assertNull(TrackerText.listedFloor("Kuudra's Hollow", List.of("Infernal Tier")));
        TrackerText.Area area = TrackerText.area(List.of("§712/26/26 §8m153CG §8830,-420", " §7⏣ §cThe Catacombs §7(F6)"));
        assertEquals(new TrackerText.Area("F6", "m153CG"), area);
        assertFalse(TrackerText.area(List.of("Late Spring 3rd", " ⏣ Dungeon Hub")).inDungeon());
        assertTrue(TrackerText.inDungeonHub(List.of("Late Spring 3rd", " §7⏣ §cDungeon Hub"), List.of()));
        assertTrue(TrackerText.inDungeonHub(List.of(" ⏣ Somewhere"), List.of("§b§lArea: §r§7Dungeon Hub")));
        assertFalse(TrackerText.inDungeonHub(List.of(" ⏣ Village", "Go to the Dungeon Hub"), List.of("Area: Hub", "Dungeon Hub")));
        assertFalse(TrackerText.inDungeonHub(List.of(" ⏣ The Catacombs (F6)"), List.of("Dungeon: Catacombs")));
    }

    // ---- lines that a chat mod put together ----

    @Test
    void threeChestsInOneLineAreThree() {
        for (String count : List.of("(x3)", "(3)", "[x3]", "[3]", "x3", "§7(§ex3§7)§r  ")) {
            tracker = start(new TrackerStats());
            visitCroesus("M7");
            tracker.look("Bedrock", GOOD, new Object());
            tracker.chat("  §6§lBEDROCK CHEST REWARDS " + count);
            assertEquals(3, session().chests, count);
            assertEquals(1, session().runs, count);
            assertEquals(8e6, session().profit(), count + ": only the open chest's loot is known");
            assertEquals(2, session().missing, count + ": and the other two are named as missing");
            assertEquals(1, view(Settings.TrackerPeriod.LIFETIME, "M7").chests, count);
        }
    }

    @Test
    void fiveKismetsInOneLineAreFive() {
        visitCroesus("M7");
        tracker.look("Bedrock", GOOD, new Object());
        tracker.chat("§aYou used a Kismet Feather! §7(x5)");
        assertEquals(5, session().rerolls);
        assertEquals(5 * 1.5e6, session().kismets);
        tracker.look("Bedrock", BAD, new Object());
        assertEquals(5, session().rerolls, "The feather tells of the same ones");
    }

    @Test
    void aCountThatCantBeRightIsIgnored() {
        visitCroesus("M7");
        tracker.look("Bedrock", GOOD, new Object());
        for (String count : List.of("(x0)", "(x-3)", "(x)", "(x3", "(three)", "(x61)", "(x999999)", "(x99999999999999999999)")) {
            tracker.chat("BEDROCK CHEST REWARDS " + count);
            tracker.chat(KISMET_LINE + " " + count);
        }
        expect(session(), 0, 0, 0, 0);
        tracker.chat("BEDROCK CHEST REWARDS");
        expect(session(), 1, 1, 0, 8e6);
    }

    /** These mods write the line anew with a higher count each time it comes. */
    @Test
    void aGrowingCountAddsOnlyWhatIsNew() {
        for (int run = 1; run <= 4; run++) {
            visitCroesus("M7");
            tracker.look("Bedrock", GOOD, new Object());
            String count = run == 1 ? "" : " (" + run + ")";
            tracker.chat(KISMET_LINE + count);
            tracker.look("Bedrock", GOOD, new Object());
            tracker.chat("BEDROCK CHEST REWARDS" + count);
            tracker.chat("BEDROCK CHEST REWARDS" + count);
        }
        expect(session(), 4, 4, 4, 4 * 8e6 - 4 * 1.5e6);
        // The count begins anew.
        visitCroesus("M7");
        buy("Bedrock", GOOD);
        assertEquals(5, session().chests);
    }

    @Test
    void oneChestWhoseLineIsStackedStaysOne() {
        tracker.sidebar(new TrackerText.Area("M7", "m1A"));
        tracker.runEnded("M7");
        buy("Bedrock", GOOD);
        tracker.chat("BEDROCK CHEST REWARDS");
        for (int i : new int[]{2, 2, 3, 4}) tracker.chat("BEDROCK CHEST REWARDS (x" + i + ")");
        expect(session(), 1, 1, 0, 8e6);
    }

    @Test
    void otherLinesAreNoChest() {
        visitCroesus("M7");
        tracker.look("Bedrock", GOOD, new Object());
        for (String line : List.of("[MVP+] Someone: BEDROCK CHEST REWARDS (x3)", "Party > Someone: You used a Kismet Feather!",
                "BEDROCK CHEST REWARDS soon", "RARE DROP! Kismet Feather (+300% Magic Find) (x3)", "You used a Kismet Feather! again")) tracker.chat(line);
        expect(session(), 0, 0, 0, 0);
    }

    // ---- leaving ----

    /** What the watcher does each second. */
    private void second(ServerWatch watch, Object world, String floor, String server) {
        TrackerText.Area area = new TrackerText.Area(floor, server);
        if (watch.world(world)) tracker.worldChanged();
        if (watch.sidebar(area)) tracker.worldChanged();
        tracker.sidebar(area);
    }

    @Test
    void aChestAfterLeavingIsntTheLastRunsWithOrWithoutANewWorld() {
        for (boolean newWorld : new boolean[]{true, false}) {
            tracker = start(new TrackerStats());
            ServerWatch watch = new ServerWatch();
            second(watch, "world", "F7", "m1A");
            tracker.runEnded("F7");
            second(watch, "world", null, null);
            assertTrue(tracker.afterRun(), "An empty sidebar says nothing");
            second(watch, "world", "F7", "m1A");
            assertTrue(tracker.afterRun());
            second(watch, newWorld ? "other" : "world", null, "mini2B");
            assertFalse(tracker.afterRun());
            buy("Bedrock", GOOD);
            assertEquals(0, view(Settings.TrackerPeriod.SESSION, "F7").chests, "new world: " + newWorld);
            assertEquals(1, session().chests);
        }
    }

    /** As after being sent to limbo. */
    @Test
    void aRunIsTheSameOneAfterComingBackToIt() {
        ServerWatch watch = new ServerWatch();
        second(watch, "world", "F7", "m1A");
        tracker.runEnded("F7");
        buy("Gold", GOOD);
        second(watch, "limbo", null, null);
        second(watch, "back", "F7", "m1A");
        tracker.look("Bedrock", chest(null, false, item("HOT_POTATO_BOOK")), new Object());
        tracker.chat("GOLD CHEST REWARDS");
        assertEquals(1, view(Settings.TrackerPeriod.SESSION, "F7").runs);
        assertEquals(1, view(Settings.TrackerPeriod.SESSION, "F7").chests);
    }

    @Test
    void aFastRequeueOnTheSameServerIsAnotherRun() {
        ServerWatch watch = new ServerWatch();
        for (int i = 0; i < 3; i++) {
            second(watch, i, "M7", "m1A");
            tracker.runStarted();
            tracker.runEnded("M7");
            buy("Bedrock", GOOD);
        }
        expect(view(Settings.TrackerPeriod.SESSION, "M7"), 3, 3, 0, 3 * 8e6);
    }

    /** The buttons keep the room of a line that any floor or period has. */
    @Test
    void everythingHasWhatTheChosenFloorsLeaveOut() {
        assertFalse(tracker.everything().usedKismets());
        tracker.runEnded("F7");
        tracker.look("Bedrock", GOOD, new Object());
        tracker.chat("You used a Kismet Feather!");
        settings.trackerFloor = "6";
        assertFalse(tracker.view().usedKismets());
        assertTrue(tracker.everything().usedKismets());
        tracker.resetSession();
        assertTrue(tracker.everything().usedKismets(), "Lifetime still has it");
        tracker.resetLifetime();
        assertFalse(tracker.everything().usedKismets());
    }

    // ---- how loot is sold ----

    /** A price whose insta-sell is lower than its sell offer. */
    private void price(String tag, double offer, double insta) {
        book.put(tag, new PriceBook.Entry(offer, insta, 0, LootItem.Market.BZ, "Live", now));
    }

    private double profit(Settings.SellMode sell) {
        settings.sellMode = sell;
        assertEquals(session().profit(), lifetime().profit());
        return session().profit();
    }

    /** What was counted follows the choice, whichever was on at the time, also after a restart and once the prices have moved. */
    @Test
    void theTotalFollowsHowLootIsSold() {
        price("RECOMBOBULATOR_3000", 10_000_000, 9_000_000);
        settings.sellMode = Settings.SellMode.INSTA_SELL;
        visitCroesus("M7");
        buy("Bedrock", GOOD);
        assertEquals(7_000_000, profit(Settings.SellMode.INSTA_SELL));
        assertEquals(8_000_000, profit(Settings.SellMode.SELL_OFFER));
        visitCroesus("F7");
        buy("Bedrock", GOOD);
        price("RECOMBOBULATOR_3000", 1, 1);
        assertEquals(16_000_000, profit(Settings.SellMode.SELL_OFFER));
        assertEquals(14_000_000, profit(Settings.SellMode.INSTA_SELL));
        // Looking at it one way or the other changes nothing that is saved.
        assertEquals(16_000_000, profit(Settings.SellMode.SELL_OFFER));
        assertEquals(8_000_000, view(Settings.TrackerPeriod.SESSION, "F7").profit());
        restart();
        assertEquals(16_000_000, lifetime().profit());
        settings.sellMode = Settings.SellMode.INSTA_SELL;
        assertEquals(14_000_000, lifetime().profit());
    }

    /** Auction drops, keys, chest costs and Kismets have nothing to do with it. */
    @Test
    void onlyBazaarLootFollowsIt() {
        book.put("RECOMBOBULATOR_3000", new PriceBook.Entry(10_000_000, 10_000_000, 0, LootItem.Market.AH, "Live", now));
        price("DUNGEON_CHEST_KEY", 400_000, 300_000);
        visitCroesus("M7");
        buy("Bedrock", new ChestReading("", GOOD.items(), 2e6, true, true, false, false, List.of("Cost")));
        tracker.chat(KISMET_LINE);
        double offer = profit(Settings.SellMode.SELL_OFFER);
        assertEquals(10_000_000 - 2_000_000 - 400_000 - 1_500_000, offer);
        assertEquals(offer, profit(Settings.SellMode.INSTA_SELL));
    }

    /** A file from before both ways were kept has only the one it was counted at. That stays, and what is added follows the choice. */
    @Test
    void whatWasCountedBeforeStaysAsItWas() throws Exception {
        Files.writeString(file(), """
                {"version": 1, "lifetime": {"floors": {"M7": {"runs": 3, "chests": 4, "rerolls": 1, "loot": 5.0E7, "costs": 8000000.0,
                "kismets": 1500000.0, "missing": 0, "judged": 1, "gained": 700000.0}}}, "pending": [], "swaps": []}""");
        restart();
        price("RECOMBOBULATOR_3000", 10_000_000, 9_000_000);
        for (Settings.SellMode sell : Settings.SellMode.values()) {
            settings.sellMode = sell;
            expect(lifetime(), 3, 4, 1, 40_500_000);
            expectGain(lifetime(), 1, 700_000);
        }
        visitCroesus("M7");
        buy("Bedrock", GOOD);
        expect(lifetime(), 4, 5, 1, 47_500_000);
        settings.sellMode = Settings.SellMode.SELL_OFFER;
        expect(lifetime(), 4, 5, 1, 48_500_000);
        restart();
        expect(lifetime(), 4, 5, 1, 48_500_000);
    }

    @Test
    void aPriceThatComesLaterAndAHelmetKeepBothWays() {
        price("RECOMBOBULATOR_3000", 10_000_000, 9_000_000);
        medianLoading.add("RECOMBOBULATOR_3000");
        visitCroesus("M7");
        buy("Bedrock", GOOD);
        assertEquals(1, session().missing);
        medianLoading.clear();
        tracker.fillPrices();
        assertEquals(0, session().missing);
        assertEquals(8_000_000, profit(Settings.SellMode.SELL_OFFER));
        assertEquals(7_000_000, profit(Settings.SellMode.INSTA_SELL));
        tracker.chat("JACKPOT! You just DOUBLED a RECOMBOBULATOR_3000!");
        now += 5_000;
        tracker.fillPrices();
        assertEquals(16_000_000, profit(Settings.SellMode.INSTA_SELL));
        assertEquals(18_000_000, profit(Settings.SellMode.SELL_OFFER));
    }

    /** A chest can be worth opening with sell offers only, so what a reroll gained is worked out for each. */
    @Test
    void whatARerollGainedFollowsIt() {
        price("RECOMBOBULATOR_3000", 10_000_000, 9_000_000);
        price("HOT_POTATO_BOOK", 2_500_000, 500_000);
        visitCroesus("M7");
        reroll("Bedrock", chest(2e6, false, item("HOT_POTATO_BOOK")), chest(2e6, true, item("RECOMBOBULATOR_3000")));
        settings.sellMode = Settings.SellMode.SELL_OFFER;
        expectGain(session(), 1, 8_000_000 - 500_000 - 1_500_000);
        settings.sellMode = Settings.SellMode.INSTA_SELL;
        expectGain(session(), 1, 7_000_000 - 1_500_000);
        restart();
        expectGain(lifetime(), 1, 5_500_000);
    }

    // ---- what the rerolls gained ----

    private static final ChestReading BETTER = chest(2e6, true, item("RECOMBOBULATOR_3000"), item("HOT_POTATO_BOOK"));

    /** Opens a chest, rerolls it and waits until its new items have settled. */
    private void reroll(String chest, ChestReading before, ChestReading after) {
        Object menu = new Object();
        tracker.look(chest, before, menu);
        tracker.rerollClicked();
        tracker.look(chest, after, menu);
        tracker.chat(KISMET_LINE);
        look(chest, after, menu);
    }

    private void look(String chest, ChestReading reading, Object menu) {
        for (int i = 0; i <= SeenChests.STILL; i++) tracker.look(chest, reading, menu);
    }

    private static void expectGain(Bucket b, int judged, double gained) {
        assertEquals(judged + " judged, " + gained, b.judged + " judged, " + b.gained);
    }

    /** At Croesus a reroll goes back to the run's menu, and the chest itself may stay closed from then on. */
    @Test
    void theRunsMenuShowsWhatARerollGained() {
        visitCroesus("M7");
        ChestReading before = chest(2e6, false, item("HOT_POTATO_BOOK"));
        look("Bedrock", before, new Object());
        assertFalse(tracker.unjudged());
        tracker.rerollClicked();
        tracker.chat(KISMET_LINE);
        assertTrue(tracker.unjudged());
        tracker.croesusRun("M7");
        tracker.listed("Obsidian", BETTER);
        expectGain(session(), 0, 0);
        tracker.listed("Bedrock", BETTER);
        expectGain(session(), 1, 6_600_000);
        assertFalse(tracker.unjudged());
        // Once is enough, also when it is opened after all.
        tracker.listed("Bedrock", BETTER);
        look("Bedrock", BETTER, new Object());
        buy("Bedrock", BETTER);
        expectGain(session(), 1, 6_600_000);
    }

    /** The next run has a chest of the same name, which says nothing about the first one's reroll. */
    @Test
    void anotherRunsMenuJudgesNoReroll() {
        visitCroesus("M7");
        look("Bedrock", chest(2e6, false, item("HOT_POTATO_BOOK")), new Object());
        tracker.rerollClicked();
        tracker.chat(KISMET_LINE);
        visitCroesus("M7");
        tracker.listed("Bedrock", BETTER);
        expectGain(session(), 0, 0);
    }

    @Test
    void aRerollIsWorthWhatTheChestGained() {
        visitCroesus("M7");
        reroll("Bedrock", chest(2e6, false, item("HOT_POTATO_BOOK")), BETTER);
        // The old one would have lost coins, so it counts as left closed. The new one makes 8.1M, and the Kismet cost 1.5M.
        expectGain(session(), 1, 6_600_000);
        expectGain(lifetime(), 1, 6_600_000);
        expectGain(view(Settings.TrackerPeriod.SESSION, "F7"), 0, 0);
        assertEquals("1 reroll", session().judgedText());
        assertEquals("+6.60M", session().gainedText());
        // Buying it or looking again judges nothing twice.
        buy("Bedrock", BETTER);
        expectGain(session(), 1, 6_600_000);
        expectGain(restart().stats().lifetime.view(null), 1, 6_600_000);
    }

    @Test
    void aRerollCanLoseMoreThanItsKismet() {
        visitCroesus("M7");
        reroll("Bedrock", GOOD, BAD);
        expectGain(session(), 1, -8_000_000 - 1_500_000);
    }

    @Test
    void theOrderOfChatFeatherAndMenuDoesNotMatter() {
        ChestReading before = chest(2e6, false, item("HOT_POTATO_BOOK"));
        // The chat first, and the old items still there.
        visitCroesus("M7");
        Object menu = new Object();
        tracker.look("Bedrock", before, menu);
        tracker.rerollClicked();
        tracker.chat(KISMET_LINE);
        look("Bedrock", before, menu);
        expectGain(session(), 0, 0);
        look("Bedrock", BETTER, menu);
        expectGain(session(), 1, 6_600_000);
        // The menu opens anew with the new items, before the chat tells of it, and the feather never says so.
        visitCroesus("M7");
        tracker.look("Bedrock", before, new Object());
        tracker.rerollClicked();
        menu = new Object();
        ChestReading quiet = chest(2e6, false, item("RECOMBOBULATOR_3000"), item("HOT_POTATO_BOOK"));
        tracker.look("Bedrock", quiet, menu);
        tracker.chat(KISMET_LINE);
        look("Bedrock", quiet, menu);
        expectGain(session(), 2, 13_200_000);
        // Its loot counts too, though the menu isn't the one that was clicked.
        double profit = session().profit();
        tracker.chat("  BEDROCK CHEST REWARDS");
        assertEquals(profit + 8_100_000, session().profit());
        assertEquals(0, session().missing);
        // Bought at once, before anything has settled.
        visitCroesus("M7");
        menu = new Object();
        tracker.look("Bedrock", before, menu);
        tracker.rerollClicked();
        tracker.look("Bedrock", BETTER, menu);
        tracker.chat(KISMET_LINE);
        tracker.chat("  BEDROCK CHEST REWARDS");
        expectGain(session(), 3, 19_800_000);
        // No chat line at all.
        visitCroesus("M7");
        menu = new Object();
        tracker.look("Bedrock", before, menu);
        tracker.rerollClicked();
        look("Bedrock", BETTER, menu);
        expectGain(session(), 4, 26_400_000);
        assertEquals(4, session().rerolls);
    }

    @Test
    void aClickWithoutARerollJudgesNothing() {
        visitCroesus("M7");
        Object menu = new Object();
        tracker.look("Bedrock", GOOD, menu);
        tracker.rerollClicked();
        look("Bedrock", GOOD, menu);
        tracker.look("Obsidian", chest(1e6, false, item("HOT_POTATO_BOOK")), new Object());
        visitCroesus("M7");
        expectGain(session(), 0, 0);
        // A reroll whose new items were never seen isn't judged either, and the count says so.
        tracker.look("Bedrock", GOOD, menu = new Object());
        tracker.rerollClicked();
        tracker.chat(KISMET_LINE);
        visitCroesus("M7");
        reroll("Bedrock", GOOD, BAD);
        assertEquals(2, session().rerolls);
        assertEquals("1 of 2 rerolls", session().judgedText());
        assertEquals("-9.50M*", session().gainedText());
    }

    @Test
    void theSameItemsAgainLoseTheKismet() {
        visitCroesus("M7");
        ChestReading one = chest(1e6, false, item("HOT_POTATO_BOOK")), again = chest(1e6, true, item("HOT_POTATO_BOOK"));
        Object menu = new Object();
        tracker.look("Bedrock", one, menu);
        tracker.rerollClicked();
        tracker.look("Bedrock", again, menu);
        tracker.chat(KISMET_LINE);
        // They could still be the old ones.
        expectGain(session(), 0, 0);
        look("Bedrock", again, menu);
        expectGain(session(), 1, -1_500_000);
        // Nothing tells while the feather doesn't say so.
        visitCroesus("M7");
        tracker.look("Bedrock", one, menu = new Object());
        tracker.rerollClicked();
        tracker.chat(KISMET_LINE);
        look("Bedrock", one, menu);
        expectGain(session(), 1, -1_500_000);
        assertEquals(2, session().rerolls);
    }

    @Test
    void aClickedChestIsNotTheOneThatWasRerolled() {
        // The feather of Obsidian is clicked in vain. Then Bedrock is rerolled, and every feather of the run says so.
        visitCroesus("M7");
        tracker.look("Obsidian", chest(1e6, false, item("HOT_POTATO_BOOK")), new Object());
        tracker.rerollClicked();
        Object menu = new Object();
        tracker.look("Bedrock", GOOD, menu);
        tracker.rerollClicked();
        tracker.chat(KISMET_LINE);
        look("Obsidian", chest(1e6, true, item("HOT_POTATO_BOOK")), new Object());
        expectGain(session(), 0, 0);
        look("Bedrock", BAD, new Object());
        expectGain(session(), 1, -9_500_000);
        assertEquals(1, session().rerolls);
    }

    @Test
    void theClockIsPutBackAfterAPurchase() {
        visitCroesus("M7");
        tracker.look("Bedrock", chest(2e6, false, named("RECOMBOBULATOR_3000", "Recombobulator 3000")), new Object());
        tracker.chat("  BEDROCK CHEST REWARDS");
        now -= 60 * 60_000L;
        tracker.fillPrices();
        now += 10 * 60_000L;
        tracker.chat("WOMP WOMP! You just DELETED a Recombobulator 3000!");
        settle();
        expect(session(), 1, 1, 0, 8_000_000);
        // Nor does a line from before it count for a chest bought after it.
        tracker.chat("WOMP WOMP! You just DELETED a Recombobulator 3000!");
        now -= 60 * 60_000L;
        visitCroesus("M7");
        tracker.look("Bedrock", chest(2e6, false, named("RECOMBOBULATOR_3000", "Recombobulator 3000")), new Object());
        tracker.chat("  BEDROCK CHEST REWARDS");
        settle();
        expect(session(), 2, 2, 0, 16_000_000);
    }

    @Test
    void aRerollIsJudgedOnceEverythingHasAPrice() {
        visitCroesus("M7");
        ChestReading odd = chest(1e6, true, item("NEW_THING"));
        reroll("Bedrock", GOOD, odd);
        expectGain(session(), 0, 0);
        assertTrue(tracker.waiting());
        assertTrue(tracker.auctionTags(true).contains("NEW_THING"));
        // Through a restart, after which it is in the lifetime statistics alone.
        restart();
        price("NEW_THING", 20_000_000);
        tracker.fillPrices();
        expectGain(lifetime(), 1, 19_000_000 - 8_000_000 - 1_500_000);
        expectGain(session(), 0, 0);
        assertFalse(tracker.waiting());
        // One that never gets a price is given up.
        visitCroesus("M7");
        reroll("Bedrock", GOOD, chest(1e6, true, item("NOBODY_SELLS_IT")));
        now += TrackerCounts.PRICE_WAIT_MS + 1;
        price("NOBODY_SELLS_IT", 1);
        tracker.fillPrices();
        expectGain(lifetime(), 1, 9_500_000);
    }

    @Test
    void aResetLeavesOutRerollsThatStillWait() {
        visitCroesus("M7");
        reroll("Bedrock", GOOD, chest(1e6, true, item("NEW_THING")));
        tracker.resetSession();
        price("NEW_THING", 20_000_000);
        tracker.fillPrices();
        expectGain(session(), 0, 0);
        expectGain(lifetime(), 1, 9_500_000);
    }

    // ---- the High Class Archfiend Helmet ----

    private static ChestItem named(String id, String name, String... lore) {
        return new ChestItem(id, name, List.of(lore), 1);
    }

    private void settle() {
        tracker.fillPrices();
        now += DoubleOrNothing.NEAR_MS + 1;
        tracker.fillPrices();
    }

    @Test
    void theHelmetDoublesAndDeletes() {
        visitCroesus("M7");
        ChestReading both = chest(2e6, false, named("RECOMBOBULATOR_3000", "Recombobulator 3000"), named("HOT_POTATO_BOOK", "Hot Potato Book"));
        // One line before the chest's and one after it.
        tracker.look("Bedrock", both, new Object());
        tracker.chat("JACKPOT! You just DOUBLED a Recombobulator 3000!");
        tracker.chat("  BEDROCK CHEST REWARDS");
        tracker.chat("WOMP WOMP! You just DELETED a Hot Potato Book!");
        settle();
        expect(session(), 1, 1, 0, 20_000_000 - 2_000_000);
        expect(lifetime(), 1, 1, 0, 18_000_000);
        // Long after, or for something that wasn't in the chest, it is a mob's drop.
        tracker.chat("JACKPOT! You just DOUBLED a Recombobulator 3000!");
        settle();
        visitCroesus("M7");
        tracker.look("Bedrock", both, new Object());
        tracker.chat("  BEDROCK CHEST REWARDS");
        tracker.chat("WOMP WOMP! You just DELETED a Skeleton Master Chestplate!");
        settle();
        expect(session(), 2, 2, 0, 18_000_000 + 8_100_000);
    }

    @Test
    void theHelmetAndAShard() {
        price("SHARD_THORN", 300_000);
        visitCroesus("M4");
        tracker.look("Bedrock", chest(1e6, false, named("ATTRIBUTE_SHARD", "Thorn Shard"), named("RECOMBOBULATOR_3000", "Recombobulator 3000")), new Object());
        double before = 10_300_000 - 1_000_000;
        tracker.chat("  BEDROCK CHEST REWARDS");
        tracker.chat("    RARE REWARD! Recombobulator 3000");
        tracker.chat("    Thorn Shard");
        tracker.chat("");
        tracker.chat("JACKPOT! You just DOUBLED a Thorn Shard!");
        // About someone else, or a dye, for all this line says.
        tracker.chat("Tragically, this item was DELETED by their High Class Archfiend Helmet!");
        settle();
        expect(session(), 1, 1, 0, before + 300_000);
    }

    @Test
    void theHelmetAndLootWithoutAPrice() {
        visitCroesus("M7");
        tracker.look("Bedrock", chest(1e6, false, named("NEW_THING", "New Thing"), named("OTHER_THING", "Other Thing")), new Object());
        tracker.chat("  BEDROCK CHEST REWARDS");
        tracker.chat("WOMP WOMP! You just DELETED a New Thing!");
        tracker.chat("JACKPOT! You just DOUBLED an Other Thing!");
        assertEquals(2, session().missing);
        settle();
        assertEquals(1, session().missing);
        price("NEW_THING", 5_000_000);
        price("OTHER_THING", 3_000_000);
        tracker.fillPrices();
        expect(session(), 1, 1, 0, 6_000_000 - 1_000_000);
    }

    @Test
    void theHelmetAndTwoBooksOfOneName() {
        price("ENCHANTMENT_A_1", 1_000_000);
        price("ENCHANTMENT_B_1", 2_000_000);
        ChestReading books = chest(1e6, false, named("ENCHANTMENT_A_1", "Enchanted Book", "Alpha I"), named("ENCHANTMENT_B_1", "Enchanted Book", "Beta I"));
        // As Hypixel writes it, with the book's own name, each is known.
        visitCroesus("M7");
        tracker.look("Bedrock", books, new Object());
        tracker.chat("  BEDROCK CHEST REWARDS");
        tracker.chat("JACKPOT! You just DOUBLED a Enchanted Book (Beta I)!");
        tracker.chat("WOMP WOMP! You just DELETED a Enchanted Book (Alpha I)!");
        settle();
        expect(session(), 1, 1, 0, 3_000_000);
        // Should a line leave that out, the same for both is still clear.
        visitCroesus("M7");
        tracker.look("Bedrock", books, new Object());
        tracker.chat("  BEDROCK CHEST REWARDS");
        tracker.chat("JACKPOT! You just DOUBLED an Enchanted Book!");
        tracker.chat("JACKPOT! You just DOUBLED an Enchanted Book! (x2)");
        settle();
        expect(session(), 2, 2, 0, 3_000_000 + 5_000_000);
        // One of each could be either, so the profit gets a star and stays as it was.
        visitCroesus("M7");
        tracker.look("Bedrock", books, new Object());
        tracker.chat("  BEDROCK CHEST REWARDS");
        tracker.chat("JACKPOT! You just DOUBLED an Enchanted Book!");
        tracker.chat("WOMP WOMP! You just DELETED an Enchanted Book!");
        settle();
        assertEquals(1, session().missing);
        assertEquals(10_000_000, session().profit());
    }
}
