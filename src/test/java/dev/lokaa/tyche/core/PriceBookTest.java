package dev.lokaa.tyche.core;

import dev.lokaa.tyche.core.LootItem.Market;
import dev.lokaa.tyche.core.PriceBook.Basis;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** What an auction item counts at, from its listings and the week's sales. */
class PriceBookTest {

    private static final long HOUR = 60 * 60_000L;

    private final PriceBook book = new PriceBook();
    private final Settings s = new Settings().normalise();

    private void sold(double median, Integer sales, long at) {
        book.putAverage("X", new PriceBook.Entry(median, median, median, Market.AH, "Week", at), sales);
    }

    private void expect(Basis basis, Double price) {
        assertEquals(price, book.unit("X", s));
        assertEquals(basis, book.basis("X", s));
    }

    @Test
    void theListingCountsWhateverTheSalesSay() {
        book.putAh("X", 500, null, HOUR);
        expect(Basis.LISTING, 500.0);
        sold(300, 3, HOUR);
        expect(Basis.LISTING, 500.0);
        book.putAh("X", 30_000, null, HOUR);
        expect(Basis.LISTING, 30_000.0);
        book.putAh("X", 200, null, 2 * HOUR);
        expect(Basis.LISTING, 200.0);
        assertEquals(300, book.get("X").soldAverage());
        s.useAhSoldAverage = true;
        expect(Basis.SOLD_MEDIAN, 300.0);
        s.manualPrices.put("X", 7.0);
        expect(Basis.YOURS, 7.0);
    }

    /** Lokaa's M5 Bedrock chest of 30 December 2026, which showed a loss because the median counted. */
    @Test
    void aMasterSkullListedJustAboveItsMedianCountsAtTheListing() {
        sold(7_100_000, 3581, HOUR);
        book.putAh("X", 7_490_000, null, HOUR);
        expect(Basis.LISTING, 7_490_000.0);
        s.useAhSoldAverage = true;
        expect(Basis.SOLD_MEDIAN, 7_100_000.0);
    }

    @Test
    void twoSalesAreNoMedian() {
        book.putAh("X", 500, null, HOUR);
        sold(1, 2, HOUR);
        expect(Basis.LISTING, 500.0);
        s.useAhSoldAverage = true;
        expect(Basis.LISTING, 500.0);
        sold(1, null, HOUR);
        expect(Basis.SOLD_MEDIAN, 1.0);
    }

    @Test
    void aDyesListingCountsHoweverHighItIs() {
        long now = System.currentTimeMillis();
        String dye = "TENTACLE_DYE";
        double usual = CostlyDrops.usual(dye);
        assertTrue(CostlyDrops.dye(dye) && CostlyDrops.dye("DYE_LIVID") && CostlyDrops.dye("DYE_NECRON") && !CostlyDrops.dye("NECRON_HANDLE"));
        book.putAh(dye, usual * 2, null, now);
        assertEquals(usual * 2, book.unit(dye, s));
        book.putAverage(dye, new PriceBook.Entry(usual * 1.1, usual * 1.1, usual * 1.1, Market.AH, PriceBook.MONTH, now), 3);
        assertEquals(usual * 2, book.unit(dye, s));
        assertEquals(Basis.LISTING, book.basis(dye, s));
        s.useAhSoldAverage = true;
        assertEquals(usual * 1.1, book.unit(dye, s));
        assertEquals(Basis.MONTH_MEDIAN, book.basis(dye, s));
    }

    @Test
    void aMonthOfSalesIsStillOneAfterARestart() {
        long now = System.currentTimeMillis();
        book.putAverage("DYE_LIVID", new PriceBook.Entry(300, 300, 300, Market.AH, PriceBook.MONTH, now), 3);
        book.putAverage("X", new PriceBook.Entry(300, 300, 300, Market.AH, "Week", now), 3);
        PriceBook next = new PriceBook();
        next.restore(book.keep(), now);
        next.putAh("DYE_LIVID", 0, null, now);
        next.putAh("X", 0, null, now);
        assertEquals(Basis.MONTH_MEDIAN, next.basis("DYE_LIVID", s));
        assertEquals(Basis.SOLD_MEDIAN, next.basis("X", s));
    }

    @Test
    void whatNobodyListedIsNotListedAfterARestartEither() {
        long now = System.currentTimeMillis();
        for (String tag : List.of("X", "Y", "Z")) book.putAh(tag, 100_000, null, now - 1_000);
        book.putAverage("X", new PriceBook.Entry(900_000, 900_000, 900_000, Market.AH, "Week", now), 9);
        book.putAverage("Z", new PriceBook.Entry(900_000, 900_000, 900_000, Market.AH, "Week", now), 9);
        // The cheap ones were bought, but for that of Z.
        book.putAh("X", 0, null, now);
        book.putAh("Y", 0, null, now);
        PriceBook next = book;
        for (int restarts = 0; restarts < 3; restarts++) {
            assertEquals(900_000, next.unit("X", s));
            assertEquals(Basis.SOLD_MEDIAN, next.basis("X", s));
            assertEquals(100_000, next.unit("Y", s));
            assertEquals(Basis.OLD_LISTING, next.basis("Y", s));
            assertEquals(Basis.LISTING, next.basis("Z", s));
            // Somebody can sell one by now, so what an earlier session was told is no reason not to wait for the answer.
            assertEquals(restarts == 0, next.notListed("X"));
            Map<String, PriceBook.Kept> kept = next.keep();
            next = new PriceBook();
            next.restore(kept, now);
        }
    }

    @Test
    void aMedianHoldsForADay() {
        sold(300, 9, HOUR);
        s.useAhSoldAverage = true;
        book.putAh("X", 500, null, 25 * HOUR);
        expect(Basis.SOLD_MEDIAN, 300.0);
        book.putAh("X", 500, null, 25 * HOUR + 1);
        expect(Basis.LISTING, 500.0);
        book.putAh("X", 0, null, 26 * HOUR);
        expect(Basis.OLD_LISTING, 500.0);
    }

    @Test
    void withNothingListedTheBestThatIsKnownCounts() {
        book.putAh("X", 0, null, HOUR);
        expect(Basis.NONE, null);
        assertTrue(book.notListed("X"));
        sold(300, 1, HOUR);
        expect(Basis.FEW_SALES, 300.0);
        sold(400, 5, HOUR);
        expect(Basis.SOLD_MEDIAN, 400.0);
        assertEquals(HOUR, book.get("X").fetchedAt());
        book.noAverage("X", 2 * HOUR);
        expect(Basis.NONE, null);
        book.putAh("X", 350, null, 3 * HOUR);
        assertFalse(book.notListed("X"));
        book.putAh("X", 0, null, 9 * HOUR);
        expect(Basis.OLD_LISTING, 350.0);
        assertEquals(3 * HOUR, book.get("X").fetchedAt(), "with the age of the listing, not of the answer");
        sold(1, 1, 9 * HOUR);
        expect(Basis.OLD_LISTING, 350.0);
    }

    @Test
    void aFailedLookupChangesNothingButLetsTheSalesFillIn() {
        sold(300, 5, HOUR);
        assertNull(book.get("X"), "An average alone is no current price");
        book.ahFailed("X", HOUR);
        expect(Basis.SOLD_MEDIAN, 300.0);
        assertFalse(book.notListed("X"));
        book.putAh("X", 200, null, HOUR);
        book.ahFailed("X", 2 * HOUR);
        expect(Basis.LISTING, 200.0);
        assertEquals(HOUR, book.get("X").fetchedAt());
    }

    @Test
    void theBazaarsPriceStays() {
        book.putAh("X", 500, null, HOUR);
        book.put("X", new PriceBook.Entry(90, 80, 0, Market.BZ, "Live", HOUR));
        book.putAh("X", 500, 400.0, 2 * HOUR);
        book.ahFailed("X", 2 * HOUR);
        expect(Basis.BAZAAR, 90.0);
        s.sellMode = Settings.SellMode.INSTA_SELL;
        expect(Basis.BAZAAR_SELL, 80.0);
    }

    /** Counting a Necron's Handle that nobody listed at 680M added half a million to every fresh M7 chest. */
    @Test
    void nothingBuiltInCountsAsAPrice() {
        LootItem handle = LootTables.floor("M7").item("NECRON_HANDLE");
        assertEquals(0, KismetCalculator.afterTax(handle, s, book));
        assertFalse(KismetCalculator.hasPrice(handle.tag(), s, book));
        assertEquals("no price", KismetCalculator.priceSource(handle.tag(), s, book));
        KuudraTables.Tier infernal = KuudraTables.tier("INFERNAL");
        for (KuudraTables.SlotItem it : infernal.slot1()) assertEquals(0, KuudraCalculator.value(it, s, book));
        for (KuudraTables.SlotItem it : infernal.slot2()) assertEquals(0, KuudraCalculator.value(it, s, book));
        assertEquals(0, KismetCalculator.compute(LootTables.floor("M7"), s, book).evFresh());
    }

    @Test
    void theTablesTellWhichDropsAreCostly() {
        for (String tag : List.of("NECRON_HANDLE", "DYE_NECRON", "DYE_LIVID", "DARK_CLAYMORE", "SHADOW_FURY", "GIANTS_SWORD", "ANANKE_FEATHER")) {
            assertTrue(CostlyDrops.contains(tag), tag);
        }
        for (String tag : List.of("STORM_THE_FISH", "WITHER_BOOTS", "KUUDRA_TEETH", "ESSENCE_CRIMSON", "NEVER_HEARD_OF")) {
            assertFalse(CostlyDrops.contains(tag), tag + " " + CostlyDrops.usual(tag));
        }
    }

    /** Everything goes to the next session with its age, and what is too old or can't be true stays behind. */
    @Test
    void pricesOfAnEarlierSessionCountByTheirAge() {
        long now = System.currentTimeMillis(), hour = 60 * 60_000L;
        PriceBook before = new PriceBook();
        before.putAh("LISTED", 9_000_000, null, now - 2 * hour);
        before.putAverage("LISTED", new PriceBook.Entry(5_000_000, 5_000_000, 5_000_000, LootItem.Market.AH, "Week", now - 2 * hour), 7);
        before.putAh("FEW", 9_000_000, null, now - 2 * hour);
        before.putAverage("FEW", new PriceBook.Entry(5_000_000, 5_000_000, 5_000_000, LootItem.Market.AH, "Week", now - 2 * hour), 1);
        before.putAverage("BOOK", new PriceBook.Entry(800_000, 700_000, 0, LootItem.Market.BZ, "Week", now - 2 * hour));
        before.putAh("LONG_AGO", 9_000_000, null, now - PriceBook.LISTING_MS - hour);
        before.putAverage("OLD_WEEK", new PriceBook.Entry(1, 1, 1, LootItem.Market.AH, "Week", now - 25 * hour), 7);
        before.putAh("FUTURE", 9_000_000, null, now + hour);
        before.putAh("NEVER_SEEN", 0, null, now);
        assertFalse(before.keep().containsKey("NEVER_SEEN"));

        PriceBook book = new PriceBook();
        book.putAh("FEW", 4_000_000, null, now);
        book.restore(before.keep(), now);
        Settings s = new Settings();
        assertEquals(9_000_000, book.unit("LISTED", s));
        assertEquals(PriceBook.Basis.LISTING, book.basis("LISTED", s));
        assertEquals(5_000_000, book.soldMedian("LISTED", now));
        assertEquals(now - 2 * hour, book.get("LISTED").fetchedAt());
        assertEquals(4_000_000, book.unit("FEW", s), "This session knows better");
        assertEquals(0, book.soldMedian("FEW", now), "One sale is still only one");
        assertEquals(700_000, book.average("BOOK").instaSell());
        assertNull(book.get("BOOK"), "Only the Bazaar has its price");
        for (String tag : List.of("LONG_AGO", "FUTURE")) assertNull(book.get(tag), tag);
        assertNull(book.average("OLD_WEEK"));
    }

    /** It tells what the item can be worth at most, and is never a price itself. */
    @Test
    void anOldMedianOfManySalesIsKeptForAWeek() {
        long now = System.currentTimeMillis(), day = 24 * 3_600_000L;
        PriceBook first = new PriceBook();
        for (int days : new int[]{0, 3, 8}) first.putAverage("DAYS_" + days, sold(5_000_000, now - days * day), 40);
        first.putAverage("FEW", sold(5_000_000, now - 3 * day), 9);
        first.putAverage("UNKNOWN", sold(5_000_000, now - 3 * day));
        first.putAverage("GONE", sold(5_000_000, now - 3 * day), 40);
        PriceBook second = new PriceBook(), third = new PriceBook();
        second.restore(first.keep(), now);
        second.noAverage("GONE", now);
        // A session in between that never looked at them doesn't lose them.
        third.restore(second.keep(), now);
        for (PriceBook book : List.of(first, second, third)) {
            assertEquals(5_000_000, book.soldBefore("DAYS_0", now));
            assertEquals(5_000_000, book.soldBefore("DAYS_3", now));
            for (String tag : List.of("DAYS_8", "FEW", "UNKNOWN", "NEVER_SEEN")) assertEquals(0, book.soldBefore(tag, now), tag);
        }
        assertEquals(0, third.soldBefore("GONE", now), "Nobody bought it this week");
        assertEquals(0, third.soldMedian("DAYS_3", now));
        assertNull(third.get("DAYS_3"));
        assertNull(third.average("DAYS_3"));
        third.putAh("DAYS_3", 14_000_000, null, now);
        assertEquals(14_000_000, third.unit("DAYS_3", new Settings()), "What it sold for before doesn't cap it");
        third.putAverage("DAYS_3", sold(9_000_000, now), 12);
        assertEquals(9_000_000, third.soldBefore("DAYS_3", now));
    }

    private static PriceBook.Entry sold(double median, long at) {
        return new PriceBook.Entry(median, median, median, LootItem.Market.AH, "Week", at);
    }

    @Test
    void whatNothingIsKnownOfWeighsTheMost() {
        assertEquals(0, DropWeight.of("COBBLESTONE", 1e9));
        assertTrue(DropWeight.of("NECRON_HANDLE", 400e6) > DropWeight.of("WITHER_BOOTS", 400e3));
        assertEquals(Double.POSITIVE_INFINITY, DropWeight.most("TORMENTOR", 0));
        assertTrue(DropWeight.of("TORMENTOR", DropWeight.most("TORMENTOR", 0)) > DropWeight.of("AURORA_BOOTS", DropWeight.most("AURORA_BOOTS", 0)));
        assertEquals(5 * 30e6, DropWeight.most("TORMENTOR", 30e6));
    }

    /** The lookups run on threads of their own, so a median can go away while the panel is drawn. */
    @Test
    void aMedianThatGoesAwayMeanwhileIsNoError() {
        PriceBook.Entry offer = new PriceBook.Entry(900, 800, 0, LootItem.Market.BZ, "Live", 0), week = new PriceBook.Entry(500, 400, 0, LootItem.Market.BZ, "Week", 0);
        PriceBook book = new PriceBook() {
            private boolean asked = false;

            @Override
            public Entry average(String tag) {
                boolean first = !asked;
                asked = true;
                return first ? week : null;
            }
        };
        assertEquals(500, book.sellOffer("BOOK", offer));
        assertEquals(900, book.sellOffer("BOOK", offer));
    }

    /** The thread that loads prices can take one away while a tracker looks at it. */
    @Test
    void aPriceThatGoesWhileATrackerLooksAtItDoesNoHarm() {
        long now = System.currentTimeMillis();
        for (int reads = 1; reads <= 4; reads++) {
            int[] left = {reads};
            PriceBook going = new PriceBook() {
                @Override
                public Entry get(String tag) {
                    return left[0]-- > 0 ? super.get(tag) : null;
                }
            };
            going.put("RARE", new PriceBook.Entry(5e6, 5e6, 5e6, Market.AH, "Week", now));
            assertDoesNotThrow(() -> TrackerPrices.unit(TrackerStats.Kind.LOOT, "RARE", new Settings(), going, tag -> false, now));
        }
    }
}
