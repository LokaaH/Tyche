package dev.lokaa.tyche.core;

import dev.lokaa.tyche.core.ChestReading.ChestItem;
import dev.lokaa.tyche.price.*;
import org.junit.jupiter.api.*;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** What the Archfiend Helmet did, when a second chest or a reset comes right after the first. */
class HelmetTimingTest {

    private final Settings settings = new Settings();
    private final PriceBook book = new PriceBook();
    private long now = 1_000_000;
    private ProfitTracker tracker;

    @BeforeEach
    void setUp() {
        settings.bzTaxPct = 0;
        settings.auctionFees = false;
        for (String tag : List.of("RECOMBOBULATOR_3000", "HOT_POTATO_BOOK")) book.put(tag, new PriceBook.Entry(1e6, 1e6, 0, LootItem.Market.BZ, "Live", now));
        tracker = new ProfitTracker(new TrackerStats(), () -> settings, book, t -> false, () -> now, () -> {});
    }

    private void look(String chest, String id, String name) {
        tracker.look(chest, new ChestReading("", List.of(new ChestItem(id, name, List.of(), 1)), 0.0, false, true, false, false, List.of("Cost")), new Object());
    }

    /** The helmet's line comes before the second chest's own, less than two seconds after the first chest. */
    @Test
    void theLineBeforeASecondChestIsntLost() {
        tracker.croesusRun("M7");
        look("Bedrock", "RECOMBOBULATOR_3000", "Recombobulator 3000");
        tracker.chat("  BEDROCK CHEST REWARDS");
        now += 1500;
        look("Obsidian", "HOT_POTATO_BOOK", "Hot Potato Book");
        tracker.chat("WOMP WOMP! You just DELETED a Hot Potato Book!");
        tracker.chat("  OBSIDIAN CHEST REWARDS");
        now += 1500;
        tracker.fillPrices();
        assertEquals(1e6, tracker.view().loot);
    }

    /** A session that starts over holds nothing, so nothing can be taken from it. */
    @Test
    void aResetRightAfterADeletedDrop() {
        tracker.croesusRun("M7");
        look("Bedrock", "RECOMBOBULATOR_3000", "Recombobulator 3000");
        tracker.chat("  BEDROCK CHEST REWARDS");
        tracker.chat("WOMP WOMP! You just DELETED a Recombobulator 3000!");
        tracker.resetSession();
        now += 1500;
        tracker.fillPrices();
        assertEquals(0, tracker.view().loot);
    }

    /** What was deleted before a reset of the session still counts for the lifetime. */
    @Test
    void theLifetimeKeepsWhatHappenedBeforeAReset() {
        settings.trackerPeriod = Settings.TrackerPeriod.LIFETIME;
        tracker.croesusRun("M7");
        look("Bedrock", "RECOMBOBULATOR_3000", "Recombobulator 3000");
        tracker.chat("  BEDROCK CHEST REWARDS");
        tracker.chat("WOMP WOMP! You just DELETED a Recombobulator 3000!");
        tracker.resetSession();
        now += 1500;
        tracker.fillPrices();
        assertEquals(0, tracker.view().loot);
    }
}
