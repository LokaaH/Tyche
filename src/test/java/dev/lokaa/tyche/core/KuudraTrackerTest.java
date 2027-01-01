package dev.lokaa.tyche.core;

import com.google.gson.Gson;
import dev.lokaa.tyche.config.JsonFile;
import dev.lokaa.tyche.core.ChestReading.ChestItem;
import dev.lokaa.tyche.core.Settings.TrackerPeriod;
import dev.lokaa.tyche.core.TrackerStats.Bucket;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class KuudraTrackerTest {

    private static final String KISMET_LINE = "You used a Kismet Feather!", PAID_LINE = "  PAID CHEST REWARDS", FREE_LINE = "  FREE CHEST REWARDS";
    private static final Gson GSON = new Gson();
    private static final double KEY = 2_000_000, KISMET = 1_500_000;

    @TempDir
    Path dir;
    private final Settings settings = new Settings().normalise();
    private final PriceBook book = new PriceBook();
    private final Set<String> medianLoading = new HashSet<>();
    private long now = 1_000_000;
    private String profile = "me/apple";
    private KuudraTracker tracker;

    @BeforeEach
    void setUp() {
        settings.bzTaxPct = settings.ahTaxPct = 0;
        price("ESSENCE_CRIMSON", 1_000);
        price("KUUDRA_TEETH", 10_000);
        price("SHARD_KRAKEN", 200_000);
        price("AURORA_BOOTS", 500_000);
        price("MANDRAA", 300_000);
        price("ENCHANTMENT_STRONG_MANA_5", 2_500_000);
        for (KuudraTables.Tier t : KuudraTables.all().values()) settings.kuudraKeyCost.put(t.id(), KEY);
        kismet();
        tracker = start(new KuudraTracker.Store());
    }

    private void kismet() {
        book.setKismet(new PriceBook.KismetPrice(KISMET, 1_400_000, now));
    }

    private KuudraTracker start(KuudraTracker.Store store) {
        return new KuudraTracker(store, () -> profile, () -> settings, book, medianLoading::contains, () -> now, () -> JsonFile.writeNow(file(), GSON, tracker.store()));
    }

    private Path file() {
        return dir.resolve("kuudra.json");
    }

    /** The game is closed and started again. */
    private void restart() {
        KuudraTracker.Store s = JsonFile.read(file(), GSON, KuudraTracker.Store.class, KuudraTracker.Store::check);
        tracker = start(s == null ? new KuudraTracker.Store() : s);
    }

    private void price(String tag, double coins) {
        book.put(tag, new PriceBook.Entry(coins, coins, 0, LootItem.Market.BZ, "Live", now));
    }

    private static ChestItem item(String id, int count) {
        return new ChestItem(id, id, List.of(), count);
    }

    private static ChestItem essence(int count) {
        return new ChestItem(null, "Crimson Essence x" + count, List.of(), 1);
    }

    /** What every Infernal chest here has: 2,000 essence, 3 teeth and a shard, so 2.23M. Its rolled drops are added to that. */
    private static ChestReading paid(String tier, boolean rerolled, ChestItem... rolled) {
        List<ChestItem> items = new ArrayList<>(List.of(rolled));
        items.addAll(List.of(essence(2000), item("KUUDRA_TEETH", 3), item("SHARD_KRAKEN", 1)));
        List<String> lore = tier == null ? List.of("Click to open!") : List.of("Cost", (tier.equals("Basic") ? "" : tier + " ") + "Kuudra Key", "", "Click to open!");
        return new ChestReading(ChestDetector.PAID, items, null, false, true, rerolled, false, lore);
    }

    private static final double ALWAYS = 2_230_000;
    private static final ChestReading GOOD = paid("Infernal", false, item("AURORA_BOOTS", 1), item("ENCHANTMENT_STRONG_MANA_5", 1));
    private static final double GOOD_PROFIT = ALWAYS + 3_000_000 - KEY;
    private static final ChestReading REROLLED = paid("Infernal", true, item("MANDRAA", 1), item("AURORA_BOOTS", 1));
    private static final double REROLLED_PROFIT = ALWAYS + 800_000 - KEY;
    private static final ChestReading FREE = new ChestReading("Free Chest", List.of(essence(200)), 0.0, false, false, false, false, List.of("Cost", "FREE"));

    private static ChestReading opened(ChestReading r) {
        return new ChestReading(r.title(), r.items(), null, false, r.rerollButton(), r.alreadyRerolled(), true, List.of("You have already opened a chest!"));
    }

    private void open(String chest, ChestReading reading, Object menu) {
        tracker.opened(true);
        tracker.look(chest, reading, menu);
    }

    private void claim(String chest, ChestReading reading) {
        open(chest, reading, new Object());
        tracker.chat(chest.equals("Paid") ? PAID_LINE : FREE_LINE);
    }

    private void vesuvius(String tier) {
        tracker.list();
        tracker.runMenu(tier);
    }

    private void fight() {
        tracker.worldChanged();
        tracker.sidebar("INFERNAL");
        tracker.chat("                               KUUDRA DOWN!");
    }

    private Bucket view(TrackerPeriod period, String tiers) {
        settings.kuudraTrackerPeriod = period;
        assertTrue(settings.trackTiers(tiers));
        return tracker.view();
    }

    private Bucket session() {
        return view(TrackerPeriod.SESSION, "all");
    }

    private Bucket lifetime() {
        return view(TrackerPeriod.LIFETIME, "all");
    }

    private static String text(Bucket b) {
        return b.runs + " runs, " + b.chests + " chests, " + (b.paid == null ? 0 : b.paid) + " paid, " + b.rerolls + " rerolls, " + Math.round(b.profit()) + ", " + b.missing + " missing";
    }

    private void expect(int runs, int paid, int rerolls, double profit) {
        String expected = runs + " runs, " + runs + " chests, " + paid + " paid, " + rerolls + " rerolls, " + Math.round(profit) + ", 0 missing";
        assertEquals(expected, text(session()));
        assertEquals(expected, text(lifetime()));
    }

    @Test
    void theMenusAndPlacesAreKnown() {
        assertEquals("INFERNAL", TrackerText.kuudraRun("Kuudra - Infernal"));
        assertEquals("BASIC", TrackerText.kuudraRun("\u00a78Kuudra - Basic"));
        for (String other : List.of("Kuudra - Infernal Keys", "Kuudra", "Kuudra - Tier", "Catacombs - Floor VII", "Vesuvius")) assertNull(TrackerText.kuudraRun(other), other);
        assertTrue(TrackerText.inForgottenSkull(List.of("Late Winter 3rd", " \u23e3 Forgotten Skull")));
        assertFalse(TrackerText.inForgottenSkull(List.of(" \u23e3 Kuudra's Hollow (T5)", " \u23e3 Dungeon Hub")));
    }

    // ---- claiming ----

    @Test
    void onlyTheClaimCounts() {
        fight();
        Object menu = new Object();
        for (int i = 0; i < 50; i++) open("Paid", GOOD, menu);
        // Closed without claiming, looked at again, and the other chest too.
        open("Free", FREE, new Object());
        open("Paid", GOOD, new Object());
        expect(0, 0, 0, 0);
        tracker.chat(PAID_LINE);
        expect(1, 1, 0, GOOD_PROFIT);
        assertEquals(KEY, session().costs);
        // The same line again, stacked by another mod, and the chest opened once more.
        tracker.chat(PAID_LINE + " (2)");
        open("Paid", opened(GOOD), new Object());
        tracker.chat(PAID_LINE);
        expect(1, 1, 0, GOOD_PROFIT);
    }

    @Test
    void theFreeChestTakesNoKey() {
        fight();
        open("Paid", GOOD, new Object());
        claim("Free", FREE);
        expect(1, 0, 0, 200_000);
        assertEquals(0, session().costs);
        assertEquals(1, view(TrackerPeriod.SESSION, "T5").runs);
        // The Paid Chest then says that one was opened already.
        open("Paid", opened(GOOD), new Object());
        expect(1, 0, 0, 200_000);
    }

    @Test
    void aFightNobodyClaimsAtCountsNothing() {
        fight();
        open("Paid", GOOD, new Object());
        tracker.worldChanged();
        fight();
        tracker.worldChanged();
        expect(0, 0, 0, 0);
        assertFalse(Files.exists(file()));
    }

    /** What is left at a fight is claimed later, once. */
    @Test
    void aChestLeftBehindCountsWhenItIsClaimed() {
        fight();
        open("Paid", GOOD, new Object());
        tracker.worldChanged();
        vesuvius("INFERNAL");
        claim("Paid", GOOD);
        expect(1, 1, 0, GOOD_PROFIT);
        // Its menu says so from then on.
        vesuvius("INFERNAL");
        open("Paid", opened(GOOD), new Object());
        expect(1, 1, 0, GOOD_PROFIT);
    }

    @Test
    void twoRunsWaitingOfTheSameTier() {
        vesuvius("INFERNAL");
        open("Paid", GOOD, new Object());
        // Back to the run's menu and into the chest again is the same run.
        tracker.runMenu("INFERNAL");
        claim("Paid", GOOD);
        vesuvius("INFERNAL");
        claim("Paid", REROLLED);
        vesuvius("HOT");
        claim("Free", FREE);
        expect(3, 2, 0, GOOD_PROFIT + REROLLED_PROFIT + 200_000);
        assertEquals("2 runs, 2 chests, 2 paid, 0 rerolls, " + Math.round(GOOD_PROFIT + REROLLED_PROFIT) + ", 0 missing", text(view(TrackerPeriod.SESSION, "infernal")));
        assertEquals("1 runs, 1 chests, 0 paid, 0 rerolls, 200000, 0 missing", text(view(TrackerPeriod.SESSION, "T2/3")));
        assertEquals(3, view(TrackerPeriod.LIFETIME, "T2/5").runs);
    }

    /** A run whose menu had a title the mod doesn't know: the chest itself says its tier, and the next one is another run. */
    @Test
    void aRunWithoutItsMenu() {
        tracker.list();
        claim("Paid", paid("Fiery", false, item("MANDRAA", 1), item("AURORA_BOOTS", 1)));
        claim("Paid", paid("Fiery", false, item("MANDRAA", 1), item("AURORA_BOOTS", 1)));
        assertEquals(2, view(TrackerPeriod.SESSION, "Fiery").runs);
        expect(2, 2, 0, 2 * (ALWAYS + 800_000 - KEY));
    }

    /** Only one of a run's two chests can be claimed, so the other one is another run's. */
    @Test
    void theOtherChestIsAnotherRun() {
        vesuvius("FIERY");
        claim("Free", FREE);
        claim("Paid", GOOD);
        assertEquals(1, view(TrackerPeriod.SESSION, "T4").runs);
        assertEquals(1, view(TrackerPeriod.SESSION, "T5").runs);
        expect(2, 1, 0, 200_000 + GOOD_PROFIT);
        fight();
        claim("Paid", GOOD);
        claim("Free", FREE);
        assertEquals(3, view(TrackerPeriod.SESSION, "T5").runs);
        expect(4, 2, 0, 400_000 + 2 * GOOD_PROFIT);
    }

    // ---- rerolling ----

    @Test
    void rerollThenClaim() {
        fight();
        Object menu = new Object();
        open("Paid", GOOD, menu);
        tracker.rerollClicked();
        tracker.chat(KISMET_LINE);
        // The old items are still there for a moment.
        open("Paid", GOOD, menu);
        expect(0, 0, 1, -KISMET);
        open("Paid", REROLLED, menu);
        // The chest may open anew with them.
        open("Paid", REROLLED, new Object());
        expect(0, 0, 1, -KISMET);
        tracker.chat(PAID_LINE);
        expect(1, 1, 1, REROLLED_PROFIT - KISMET);
    }

    /** Vesuvius goes back to the run's menu after a reroll. */
    @Test
    void theRunsMenuShowsWhatARerollGained() {
        vesuvius("INFERNAL");
        open("Paid", GOOD, new Object());
        tracker.rerollClicked();
        tracker.chat(KISMET_LINE);
        assertTrue(tracker.unjudged());
        tracker.runMenu("INFERNAL");
        tracker.listedPaid(REROLLED);
        assertFalse(tracker.unjudged());
        assertEquals(1, session().judged);
    }

    /** The feather changes and no line comes, or the line comes late. */
    @Test
    void theFeatherAloneTellsOfAReroll() {
        fight();
        Object menu = new Object();
        open("Paid", GOOD, menu);
        tracker.rerollClicked();
        open("Paid", REROLLED, menu);
        expect(0, 0, 1, -KISMET);
        tracker.chat(KISMET_LINE);
        expect(0, 0, 1, -KISMET);
        tracker.chat(PAID_LINE);
        expect(1, 1, 1, REROLLED_PROFIT - KISMET);
    }

    @Test
    void rerollThenLeaveAndClaimLater() {
        fight();
        Object menu = new Object();
        open("Paid", GOOD, menu);
        tracker.chat(KISMET_LINE);
        open("Paid", REROLLED, menu);
        // Disconnected, with the game closed in between.
        restart();
        assertEquals("0 runs, 0 chests, 0 paid, 0 rerolls, 0, 0 missing", text(session()));
        assertEquals("0 runs, 0 chests, 0 paid, 1 rerolls, " + Math.round(-KISMET) + ", 0 missing", text(lifetime()));
        vesuvius("INFERNAL");
        open("Paid", REROLLED, new Object());
        claim("Paid", REROLLED);
        assertEquals("1 runs, 1 chests, 1 paid, 1 rerolls, " + Math.round(REROLLED_PROFIT - KISMET) + ", 0 missing", text(lifetime()));
        restart();
        assertEquals(1, lifetime().runs);
        assertEquals(0, session().runs);
    }

    /** Rerolled, and then the free one after all. The Kismet is gone either way. */
    @Test
    void rerollThenTheFreeChest() {
        fight();
        Object menu = new Object();
        open("Paid", GOOD, menu);
        tracker.chat(KISMET_LINE);
        open("Paid", REROLLED, menu);
        claim("Free", FREE);
        expect(1, 0, 1, 200_000 - KISMET);
    }

    /** Claimed so fast after the reroll that the new items were never seen: the old ones mustn't count. */
    @Test
    void itemsFromBeforeTheRerollNeverCount() {
        fight();
        open("Paid", GOOD, new Object());
        tracker.chat(KISMET_LINE);
        tracker.chat(PAID_LINE);
        assertEquals("1 runs, 1 chests, 1 paid, 1 rerolls, " + Math.round(-KISMET - KEY) + ", 1 missing", text(session()));
    }

    /** The line of a Kismet is the same in dungeons. */
    @Test
    void aKismetInADungeonChestIsNotOurs() {
        fight();
        open("Paid", GOOD, new Object());
        tracker.opened(false);
        tracker.chat(KISMET_LINE);
        tracker.chat("  BEDROCK CHEST REWARDS");
        tracker.list();
        tracker.chat(KISMET_LINE);
        expect(0, 0, 0, 0);
    }

    // ---- tiers ----

    @Test
    void theTierComesFromTheChestThenTheMenuThenTheFight() {
        vesuvius("BASIC");
        claim("Paid", paid("Infernal", false, item("MANDRAA", 1), item("AURORA_BOOTS", 1)));
        assertEquals(1, view(TrackerPeriod.SESSION, "T5").paid);
        vesuvius("BASIC");
        claim("Paid", paid(null, false, item("MANDRAA", 1), item("AURORA_BOOTS", 1)));
        assertEquals(1, view(TrackerPeriod.SESSION, "T1").paid);
        tracker.worldChanged();
        tracker.sidebar("BURNING");
        tracker.sidebar(null); // the sidebar is redrawn now and then
        claim("Paid", paid(null, false, item("MANDRAA", 1), item("AURORA_BOOTS", 1)));
        assertEquals(1, view(TrackerPeriod.SESSION, "T3").paid);
    }

    /** Nothing says which key it took, so the profit has a star, and only All has the chest. */
    @Test
    void anUnknownTier() {
        claim("Paid", paid(null, false, item("MANDRAA", 1), item("AURORA_BOOTS", 1)));
        assertEquals("1 runs, 1 chests, 1 paid, 0 rerolls, " + Math.round(ALWAYS + 800_000) + ", 1 missing", text(session()));
        assertEquals(0, view(TrackerPeriod.SESSION, "T1/2/3/4").runs + view(TrackerPeriod.SESSION, "T5").runs);
        assertTrue(session().profitText().endsWith("*"));
    }

    // ---- prices ----

    @Test
    void aChestWithoutPricesGetsThemLater() {
        PriceBook.Entry boots = book.get("AURORA_BOOTS");
        now += 60 * 60_000L; // every price is an hour old
        fight();
        open("Paid", GOOD, new Object());
        tracker.chat(KISMET_LINE);
        open("Paid", REROLLED, new Object());
        tracker.chat(PAID_LINE);
        Bucket b = session();
        assertEquals(-KEY, b.profit());
        assertEquals(6, b.missing); // five items and the Kismet
        assertTrue(tracker.waiting());
        assertTrue(tracker.lootTags().containsAll(List.of("AURORA_BOOTS", "MANDRAA", "ESSENCE_CRIMSON", "KUUDRA_TEETH", "SHARD_KRAKEN")));
        for (String tag : List.of("ESSENCE_CRIMSON", "KUUDRA_TEETH", "SHARD_KRAKEN", "MANDRAA")) price(tag, book.get(tag).sellOffer());
        kismet();
        tracker.fillPrices();
        assertEquals(1, session().missing);
        // Another day on another profile, and the last one arrives.
        price("AURORA_BOOTS", boots.sellOffer());
        medianLoading.add("AURORA_BOOTS");
        tracker.fillPrices();
        assertEquals(1, session().missing);
        medianLoading.clear();
        profile = "me/pear";
        tracker.fillPrices();
        profile = "me/apple";
        expect(1, 1, 1, REROLLED_PROFIT - KISMET);
        // The reroll waits for the last thing the chest held before it, and for the profile whose key it is.
        assertEquals(0, session().judged);
        assertTrue(tracker.waiting());
        price("ENCHANTMENT_STRONG_MANA_5", 2_500_000);
        tracker.fillPrices();
        assertEquals(REROLLED_PROFIT - GOOD_PROFIT - KISMET, session().gained);
        // It stays as it was counted, whatever happens to the prices.
        price("AURORA_BOOTS", 9e9);
        tracker.fillPrices();
        expect(1, 1, 1, REROLLED_PROFIT - KISMET);
        assertEquals(1, session().judged);
        assertEquals(REROLLED_PROFIT - GOOD_PROFIT - KISMET, session().gained);
        assertFalse(tracker.waiting());
    }

    /** The Bazaar's prices come into the book one by one, so some can be there while the one for the teeth isn't yet. */
    @Test
    void nothingIsTakenForAnAuctionItemWhileTheBazaarIsHalfLoaded() {
        PriceBook half = new PriceBook();
        half.put("ENCHANTED_BREAD", new PriceBook.Entry(50, 40, 0, LootItem.Market.BZ, "Live", now));
        KuudraTracker early = new KuudraTracker(new KuudraTracker.Store(), () -> profile, () -> settings, half, medianLoading::contains, () -> now, () -> {});
        early.opened(true);
        early.look("Paid", paid("Infernal", false, item("AURORA_BOOTS", 1)), new Object());
        assertTrue(early.lootTags().contains("KUUDRA_TEETH"));
        assertEquals(Set.of(), early.auctionTags(false));
        half.put("KUUDRA_TEETH", new PriceBook.Entry(10_000, 9_000, 0, LootItem.Market.BZ, "Live", now));
        assertEquals(Set.of("AURORA_BOOTS"), early.auctionTags(true));
    }

    @Test
    void whatNeverGetsAPriceStaysMissing() {
        fight();
        claim("Paid", paid("Infernal", false, item("MANDRAA", 1), item("HELLSTORM_STAFF", 1)));
        assertEquals(1, session().missing);
        now += TrackerCounts.ASK_MS + 1;
        assertFalse(tracker.waiting());
        assertFalse(tracker.lootTags().contains("HELLSTORM_STAFF"));
        now += TrackerCounts.PRICE_WAIT_MS;
        tracker.fillPrices();
        price("HELLSTORM_STAFF", 5e6);
        tracker.fillPrices();
        assertEquals("1 runs, 1 chests, 1 paid, 0 rerolls, " + Math.round(ALWAYS + 300_000 - KEY) + ", 1 missing", text(session()));
    }

    /** Without a cost of your own the key is worked out, and only from real prices. */
    @Test
    void theKeysCost() {
        settings.kuudraKeyCost.clear();
        settings.kuudraShopCoins.put("INFERNAL", 1_000_000.0);
        fight();
        claim("Paid", GOOD);
        assertEquals(1, session().missing);
        assertEquals(0, session().costs);
        // It is this profile's price, so another one can't fill it in.
        for (String part : KuudraKey.TAGS) price(part, 1_000);
        profile = "me/pear";
        settings.kuudraShopCoins.put("INFERNAL", 9_000_000.0);
        tracker.fillPrices();
        profile = "me/apple";
        assertEquals(1, session().missing);
        settings.kuudraShopCoins.put("INFERNAL", 1_000_000.0);
        tracker.fillPrices();
        // 80 of the material at the average of its two prices, and 2 stars.
        assertEquals(1_000_000 + 80_000 + 2_000, session().costs);
        expect(1, 1, 0, GOOD_PROFIT + KEY - 1_082_000);
        assertEquals(KuudraKey.cost(KuudraTables.tier("INFERNAL"), settings, book), session().costs);
    }

    @Test
    void essenceAlwaysCounts() {
        settings.countEssence = false;
        fight();
        claim("Paid", GOOD);
        expect(1, 1, 0, GOOD_PROFIT);
    }

    /** Whatever a chest holds, the tracker counts the very number that the panel beside it showed. */
    @Test
    void itCountsWhatThePanelShows() {
        settings.kuudraKeyCost.clear();
        for (String part : KuudraKey.TAGS) price(part, 1_900);
        Random random = new Random(5);
        String[] names = {"Basic", "Hot", "Burning", "Fiery", "Infernal"};
        int i = 0, checked = 0;
        for (KuudraTables.Tier t : KuudraTables.all().values()) {
            for (List<KuudraTables.SlotItem> slot : List.of(t.slot1(), t.slot2())) {
                for (KuudraTables.SlotItem it : slot) {
                    book.put(it.tag(), new PriceBook.Entry(1_000 + random.nextInt(20_000_000), 900, 0, it.market(), "Live", now));
                }
            }
        }
        for (KuudraTables.Tier t : KuudraTables.all().values()) {
            String name = names[i++];
            for (int n = 0; n < 1000; n++) {
                settings.bzTaxPct = random.nextInt(3) * 0.5;
                settings.ahTaxPct = random.nextInt(4);
                settings.sellMode = random.nextBoolean() ? Settings.SellMode.SELL_OFFER : Settings.SellMode.INSTA_SELL;
                settings.kuudraMandible = random.nextBoolean();
                settings.boosts.kuudraPetPct = random.nextInt(21) * 1.0;
                settings.boosts.essenceOfCrimson = random.nextInt(11);
                KuudraTables.SlotItem a = t.slot1().get(random.nextInt(t.slot1().size())), b = t.slot2().get(random.nextInt(t.slot2().size()));
                List<ChestItem> items = new ArrayList<>();
                settings.kuudraArmour = random.nextBoolean() ? Settings.KuudraArmour.SELL : Settings.KuudraArmour.SALVAGE;
                settings.boosts.cooledForges = random.nextInt(6);
                for (KuudraTables.SlotItem it : List.of(a, b)) {
                    int stars = KuudraSalvage.isArmor(it.tag()) ? random.nextInt(11) : 0;
                    items.add(it.tag().equals("ESSENCE_CRIMSON") ? essence(it.count()) : new ChestItem(it.tag(), it.name(), List.of(), it.count(), stars));
                }
                items.add(essence(name.equals("Infernal") ? 2000 : 100 + random.nextInt(900)));
                items.add(item("KUUDRA_TEETH", 3 + random.nextInt(2)));
                items.add(item("SHARD_KRAKEN", 1 + random.nextInt(2)));
                ChestReading chest = new ChestReading(ChestDetector.PAID, items, null, false, true, false, false,
                        List.of("Cost", name.equals("Basic") ? "Kuudra Key" : name + " Kuudra Key"));
                KuudraCalculator.Result panel = KuudraCalculator.evaluate(t, settings, book, chest);
                tracker.resetSession();
                tracker.resetLifetime();
                vesuvius(t.id());
                claim("Paid", chest);
                Bucket now = view(TrackerPeriod.SESSION, t.id());
                assertEquals(0, now.missing);
                assertEquals(panel.current(), now.profit(), 1, name + " with " + a.name() + " and " + b.name());
                assertEquals(panel.keyCost(), now.costs, 1);
                checked++;
            }
        }
        assertEquals(5000, checked);
    }

    /** What was claimed follows how loot is sold now, whichever was chosen then. The key costs the same. */
    @Test
    void theTotalFollowsHowLootIsSold() {
        book.put("ESSENCE_CRIMSON", new PriceBook.Entry(1_000, 900, 0, LootItem.Market.BZ, "Live", now));
        settings.sellMode = Settings.SellMode.INSTA_SELL;
        fight();
        claim("Paid", GOOD);
        expect(1, 1, 0, GOOD_PROFIT - 2_000 * 100);
        settings.sellMode = Settings.SellMode.SELL_OFFER;
        expect(1, 1, 0, GOOD_PROFIT);
        restart();
        assertEquals(GOOD_PROFIT, lifetime().profit());
        settings.sellMode = Settings.SellMode.INSTA_SELL;
        assertEquals(GOOD_PROFIT - 2_000 * 100, lifetime().profit());
        assertEquals(KEY, lifetime().costs);
    }

    // ---- profiles ----

    @Test
    void everyProfileHasItsOwn() {
        fight();
        claim("Paid", GOOD);
        profile = "me/pear";
        expect(0, 0, 0, 0);
        fight();
        claim("Free", FREE);
        expect(1, 0, 0, 200_000);
        // Only this profile's are reset.
        tracker.resetSession();
        assertEquals(0, session().runs);
        assertEquals(1, lifetime().runs);
        tracker.resetLifetime();
        assertEquals(0, lifetime().runs);
        profile = "me/apple";
        expect(1, 1, 0, GOOD_PROFIT);
        restart();
        assertEquals(1, lifetime().paid);
        profile = "me/pear";
        assertEquals(0, lifetime().runs);
    }

    /** What was counted before Hypixel said which profile it is goes to that one, with what still waits for a price. */
    @Test
    void theProfileIsNamedLater() {
        fight();
        claim("Paid", GOOD);
        profile = "me/unknown";
        fight();
        claim("Paid", paid("Infernal", false, item("MANDRAA", 1), item("HELLSTORM_STAFF", 1)));
        profile = "me/apple";
        tracker.named("me/unknown", "me/apple");
        assertEquals(2, session().runs);
        assertEquals(1, session().missing);
        price("HELLSTORM_STAFF", 5e6);
        tracker.fillPrices();
        expect(2, 2, 0, GOOD_PROFIT + ALWAYS + 5_300_000 - KEY);
        // Again on the next login, where there is nothing to move.
        tracker.named("me/unknown", "me/apple");
        expect(2, 2, 0, GOOD_PROFIT + ALWAYS + 5_300_000 - KEY);
        restart();
        assertEquals(2, lifetime().runs);
        profile = "me/unknown";
        assertEquals(0, lifetime().runs);
    }

    // ---- resets, places and the file ----

    @Test
    void resets() {
        fight();
        claim("Paid", paid("Infernal", false, item("MANDRAA", 1), item("HELLSTORM_STAFF", 1)));
        tracker.resetSession();
        assertEquals("0 runs, 0 chests, 0 paid, 0 rerolls, 0, 0 missing", text(session()));
        price("HELLSTORM_STAFF", 5e6);
        tracker.fillPrices();
        assertEquals("0 runs, 0 chests, 0 paid, 0 rerolls, 0, 0 missing", text(session()));
        assertEquals("1 runs, 1 chests, 1 paid, 0 rerolls, " + Math.round(ALWAYS + 5_300_000 - KEY) + ", 0 missing", text(lifetime()));
        fight();
        claim("Free", FREE);
        tracker.resetLifetime();
        assertEquals(0, lifetime().chests);
        assertEquals(1, session().runs);
        restart();
        assertEquals(0, lifetime().chests);
    }

    @Test
    void afterAFightLastsUntilYouLeave() {
        tracker.sidebar("INFERNAL");
        assertFalse(tracker.afterFight());
        tracker.chat("KUUDRA DOWN!");
        assertTrue(tracker.afterFight());
        claim("Paid", GOOD);
        assertTrue(tracker.afterFight());
        tracker.worldChanged();
        assertFalse(tracker.afterFight());
    }

    @Test
    void aBrokenFileIsRefused() {
        for (String bad : List.of("{\"profiles\": null}", "{\"profiles\": {\"a\": null}}", "{\"profiles\": {\"a\": {\"lifetime\": {\"floors\": {\"INFERNAL\": {\"paid\": -1}}}}}}")) {
            boolean refused = false;
            try {
                GSON.fromJson(bad, KuudraTracker.Store.class).check();
            } catch (IllegalStateException e) {
                refused = true;
            }
            assertTrue(refused, bad);
        }
        assertNull(GSON.fromJson("{\"profiles\": {}}", KuudraTracker.Store.class).check().profiles.get("a"));
    }

    @Test
    void theTiersToShow() {
        assertNull(settings.trackedTier());
        settings.toggleTrackedTier(5);
        assertEquals("Infernal", settings.trackedTier());
        settings.toggleTrackedTier(4);
        assertEquals("T4/5", settings.trackedTier());
        assertEquals(Set.of("FIERY", "INFERNAL"), settings.trackedTiers());
        settings.toggleTrackedTier(5);
        settings.toggleTrackedTier(4);
        assertNull(settings.trackedTier());
        for (int i = 1; i <= 5; i++) settings.toggleTrackedTier(i);
        assertNull(settings.trackedTier(), "all five are all of them");
        assertTrue(settings.trackTiers("t1, 3"));
        assertEquals("T1/3", settings.trackedTier());
        for (String bad : List.of("T6", "M7", "", "infernal kuudra", "5")) assertFalse(settings.trackTiers(bad), bad);
        assertEquals("T1/3", settings.trackedTier());
        for (String broken : new String[]{null, "9", "x", "5/6"}) {
            settings.kuudraTrackerTier = broken;
            assertNull(settings.normalise().trackedTier());
        }
    }

    // ---- armor that is salvaged ----

    private static ChestReading with(ChestItem piece) {
        return paid("Infernal", false, piece, item("ENCHANTMENT_STRONG_MANA_5", 1));
    }

    /** The choice counts from the next chest on, and only for armor. */
    @Test
    void armorCountsAtWhatItSalvagesFor() {
        settings.boosts.cooledForges = 5;
        fight();
        claim("Paid", GOOD);
        expect(1, 1, 0, GOOD_PROFIT);
        settings.kuudraArmour = Settings.KuudraArmour.SALVAGE;
        fight();
        claim("Paid", GOOD);
        double salvaged = GOOD_PROFIT - 500_000 + 272 * 1_000;
        expect(2, 2, 0, GOOD_PROFIT + salvaged);
        fight();
        claim("Paid", with(new ChestItem("AURORA_BOOTS", "Aurora Boots", List.of(), 1, 7)));
        expect(3, 3, 0, GOOD_PROFIT + salvaged + GOOD_PROFIT - 500_000 + 308 * 1_000);
        settings.kuudraArmour = Settings.KuudraArmour.SELL;
        fight();
        claim("Paid", with(new ChestItem("AURORA_BOOTS", "Aurora Boots", List.of(), 1, 7)));
        expect(4, 4, 0, 2 * GOOD_PROFIT + salvaged + GOOD_PROFIT - 500_000 + 308 * 1_000);
    }

    /** The essence is sold like all other essence: by "How you sell loot", after the Bazaar's tax, and at the player's own price for it. */
    @Test
    void salvagedEssenceSellsLikeAnyOther() {
        settings.kuudraArmour = Settings.KuudraArmour.SALVAGE;
        settings.boosts.cooledForges = 5;
        settings.sellMode = Settings.SellMode.INSTA_SELL;
        settings.bzTaxPct = 1;
        book.put("ESSENCE_CRIMSON", new PriceBook.Entry(1_000, 900, 0, LootItem.Market.BZ, "Live", now));
        // A Free Chest has none, but a chest without its tier counts what it shows.
        claim("Free", new ChestReading("Free Chest", List.of(item("TERROR_CHESTPLATE", 1)), 0.0, false, false, false, false, List.of("Cost", "FREE")));
        expect(1, 0, 0, 120 * 900 * 0.99);
        settings.manualPrices.put("ESSENCE_CRIMSON", 2_000.0);
        fight();
        claim("Free", new ChestReading("Free Chest", List.of(item("TERROR_CHESTPLATE", 1)), 0.0, false, false, false, false, List.of("Cost", "FREE")));
        expect(2, 0, 0, 120 * 900 * 0.99 + 120 * 2_000 * 0.99);
        // Its use of the average sale only matters to a piece that is sold.
        settings.useAhSoldAverage = true;
        fight();
        claim("Free", new ChestReading("Free Chest", List.of(item("TERROR_CHESTPLATE", 1)), 0.0, false, false, false, false, List.of("Cost", "FREE")));
        expect(3, 0, 0, 120 * 900 * 0.99 + 2 * 120 * 2_000 * 0.99);
    }

    /** A piece that nobody sells still salvages, and what was claimed before the essence had a price gets one later, as it was claimed. */
    @Test
    void salvageWaitsForThePriceOfEssenceAlone() {
        settings.kuudraArmour = Settings.KuudraArmour.SALVAGE;
        medianLoading.add("HOLLOW_BOOTS");
        fight();
        claim("Paid", with(item("HOLLOW_BOOTS", 1)));
        expect(1, 1, 0, GOOD_PROFIT - 500_000 + 227 * 1_000);
        medianLoading.add("ESSENCE_CRIMSON");
        fight();
        claim("Paid", with(item("HOLLOW_BOOTS", 1)));
        assertEquals(2, session().missing, "the chest's essence and the piece's");
        settings.kuudraArmour = Settings.KuudraArmour.SELL;
        restart();
        medianLoading.clear();
        tracker.fillPrices();
        assertEquals(2 * (GOOD_PROFIT - 500_000 + 227 * 1_000), lifetime().profit());
        assertEquals(0, lifetime().missing);
    }

    @Test
    void linesThatAChatModPutTogether() {
        vesuvius("INFERNAL");
        tracker.opened(true);
        tracker.chat(KISMET_LINE + " (x5)");
        assertEquals(5, tracker.view().rerolls);
        tracker.chat(PAID_LINE + " (x3)");
        assertEquals(3, tracker.view().paid);
        assertEquals(3, tracker.view().runs);
        tracker.chat(PAID_LINE + " (x3)");
        tracker.chat(PAID_LINE + " (x0)");
        assertEquals(3, tracker.view().chests, "The same line again, and one that can't be right");
        // One used in a dungeon raises the count, but isn't Kuudra's.
        tracker.opened(false);
        tracker.chat(KISMET_LINE + " (x6)");
        tracker.opened(true);
        tracker.chat(KISMET_LINE + " (x7)");
        assertEquals(6, tracker.view().rerolls);
    }

    @Test
    void aRerollIsWorthWhatThePaidChestGained() {
        vesuvius("Infernal");
        Object menu = new Object();
        open("Paid", GOOD, menu);
        tracker.rerollClicked();
        open("Paid", REROLLED, menu);
        tracker.chat(KISMET_LINE);
        for (int i = 0; i <= SeenChests.STILL; i++) open("Paid", REROLLED, menu);
        assertEquals(1, tracker.view().judged);
        assertEquals(REROLLED_PROFIT - GOOD_PROFIT - KISMET, tracker.view().gained);
        tracker.chat(PAID_LINE);
        assertEquals(1, tracker.view().judged);
        restart();
        settings.kuudraTrackerPeriod = Settings.TrackerPeriod.LIFETIME;
        assertEquals(REROLLED_PROFIT - GOOD_PROFIT - KISMET, tracker.view().gained);
    }

    /** Rerolls an Infernal chest that loses 1M into {@link #GOOD}'s loot. */
    private void rerollALosingChest() {
        settings.kuudraKeyCost.put("INFERNAL", ALWAYS + 1_000_000);
        ChestReading bad = paid("Infernal", false), good = paid("Infernal", true, item("AURORA_BOOTS", 1), item("ENCHANTMENT_STRONG_MANA_5", 1));
        Object menu = new Object();
        open("Paid", bad, menu);
        tracker.rerollClicked();
        tracker.chat(KISMET_LINE);
        for (int i = 0; i <= SeenChests.STILL; i++) open("Paid", good, menu);
        assertEquals(1, tracker.view().judged);
    }

    @Test
    void aRerollIsWorthOnlyWhatItMakesAboveTheFreeChest() {
        // Opened, in the run's menu, and neither: then it is the tier's usual one.
        vesuvius("Infernal");
        open("Free", FREE, new Object());
        rerollALosingChest();
        assertEquals(3_000_000 - 1_000_000 - 200_000 - KISMET, tracker.view().gained);

        tracker.resetSession();
        vesuvius("Infernal");
        tracker.freeChest(new ChestReading("Free Chest", List.of(essence(500)), 0.0, false, false, false, false, List.of("Contents")));
        tracker.freeChest(null);
        rerollALosingChest();
        assertEquals(3_000_000 - 1_000_000 - 500_000 - KISMET, tracker.view().gained);

        tracker.resetSession();
        vesuvius("Infernal");
        rerollALosingChest();
        assertEquals(3_000_000 - 1_000_000 - KuudraTables.tier("INFERNAL").freeEssence() * 1_000 - KISMET, tracker.view().gained, 0.01);
    }

    @Test
    void theFreeChestIsKeptWhileAPriceIsMissing() {
        medianLoading.add("ENCHANTMENT_STRONG_MANA_5");
        vesuvius("Infernal");
        open("Free", FREE, new Object());
        settings.kuudraKeyCost.put("INFERNAL", ALWAYS + 1_000_000);
        Object menu = new Object();
        open("Paid", paid("Infernal", false), menu);
        tracker.rerollClicked();
        tracker.chat(KISMET_LINE);
        for (int i = 0; i <= SeenChests.STILL; i++) open("Paid", paid("Infernal", true, item("AURORA_BOOTS", 1), item("ENCHANTMENT_STRONG_MANA_5", 1)), menu);
        assertEquals(0, tracker.view().judged);
        restart();
        medianLoading.clear();
        tracker.fillPrices();
        settings.kuudraTrackerPeriod = Settings.TrackerPeriod.LIFETIME;
        assertEquals(1, tracker.view().judged);
        assertEquals(3_000_000 - 1_000_000 - 200_000 - KISMET, tracker.view().gained);
    }

    @Test
    void theArchfiendHelmetCounts() {
        ChestReading r = paid("Infernal", false, new ChestItem("AURORA_BOOTS", "Aurora Boots", List.of(), 1), new ChestItem("MANDRAA", "Mandraa", List.of(), 1));
        vesuvius("Infernal");
        open("Paid", r, new Object());
        tracker.chat(PAID_LINE);
        tracker.chat("JACKPOT! You just DOUBLED an Aurora Boots!");
        tracker.chat("WOMP WOMP! You just DELETED a Mandraa!");
        tracker.fillPrices();
        now += DoubleOrNothing.NEAR_MS + 1;
        tracker.fillPrices();
        expect(1, 1, 0, ALWAYS + 1_000_000 - KEY);
    }
}
