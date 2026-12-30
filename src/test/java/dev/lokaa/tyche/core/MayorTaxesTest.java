package dev.lokaa.tyche.core;

import org.junit.jupiter.api.Test;

import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MayorTaxesTest {

    private final Settings s = new Settings().normalise();
    private final PriceBook book = new PriceBook();

    private double after(double price, LootItem.Market market) {
        return KismetCalculator.afterTax(price, market, s, book);
    }

    @Test
    void thePerkIsKnownByItsName() {
        assertTrue(MayorTaxes.among(Set.of("TURBO MINIONS!!!", "QUAD TAXES!!!")));
        assertFalse(MayorTaxes.among(Set.of("EZPZ", "Marauder")));
    }

    @Test
    void theBazaarTakesFourTimesTheTax() {
        double usual = 10_000_000 - after(10_000_000, LootItem.Market.BZ);
        assertTrue(usual > 0);
        book.electedTaxes(true);
        assertEquals(4 * usual, 10_000_000 - after(10_000_000, LootItem.Market.BZ), 0.01);
        book.electedTaxes(false);
        assertEquals(usual, 10_000_000 - after(10_000_000, LootItem.Market.BZ), 0.01);
    }

    /** Listing keeps its fee: 2.5% above 100M, 2% below, 1% under 10M. Collecting takes 1% above a million and never leaves less than that. */
    @Test
    void onlyCollectingAnAuctionCostsMore() {
        double[][] cases = {{500_000_000, 0.025}, {50_000_000, 0.02}, {5_000_000, 0.01}};
        for (double[] c : cases) {
            book.electedTaxes(false);
            double usual = after(c[0], LootItem.Market.AH);
            book.electedTaxes(true);
            assertEquals(c[0] * 0.03, usual - after(c[0], LootItem.Market.AH), 1, "3% more on " + c[0]);
        }
        book.electedTaxes(false);
        double usual = after(1_020_000, LootItem.Market.AH);
        book.electedTaxes(true);
        assertTrue(after(1_020_000, LootItem.Market.AH) < usual);
        assertEquals(1_020_000 * 0.99 - 20_000, after(1_020_000, LootItem.Market.AH), 0.01, "collecting leaves a million");
        double small = after(900_000, LootItem.Market.AH);
        book.electedTaxes(false);
        assertEquals(after(900_000, LootItem.Market.AH), small, "nothing to collect under a million");
    }

    /** The meter fills over weeks, so its advice goes by the usual tax. */
    @Test
    void averagePricesLeaveHimOut() {
        book.electedTaxes(true);
        assertTrue(book.mayorTaxes());
        assertFalse(book.averaged().mayorTaxes());
        assertEquals(", x4 for Mayor Derpy", MayorTaxes.describe(book));
        assertEquals("", MayorTaxes.describe(book.averaged()));
    }
}
