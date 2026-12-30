package dev.lokaa.tyche.core;

import java.util.Locale;
import java.util.Set;

/**
 * Mayor Derpy's QUAD TAXES!!! perk: while he is in office you pay four times the normal tax on the Bazaar and for collecting
 * an auction. The fee for listing one stays as it is (wiki, Auction House; Coflnet's guide to taxes).
 */
public final class MayorTaxes {

    /** How Hypixel's election data names the perk, without its exclamation marks. */
    static final String PERK = "QUAD TAXES";
    static final double TIMES = 4;

    private MayorTaxes() {}

    /** Whether the perk is among these. */
    public static boolean among(Set<String> perks) {
        return perks.stream().anyMatch(p -> p.toUpperCase(Locale.ROOT).startsWith(PERK));
    }

    /** What to add where a tax is named, or nothing. */
    public static String describe(PriceBook prices) {
        return prices.mayorTaxes() ? ", x4 for Mayor Derpy" : "";
    }
}
