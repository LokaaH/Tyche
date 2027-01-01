package dev.lokaa.tyche.core;

import java.util.Locale;

/**
 * How many times as often a dye drops from a reward chest as the game's own odds say. Dyes have a roll of their own there, which neither
 * chest quality nor Magic Find touches (Lokaa, from playing). Two things do:
 * <ul>
 *   <li>the player's own dye boosts, which add up: {@link DropBoosts#dyeOdds}</li>
 *   <li>{@link VincentDyes}, which multiplies the result</li>
 * </ul>
 * The wiki works its Livid and Necron Dye odds out the same way: 0.02% x 3 x 1.06 = 0.0636%.
 */
final class DyeOdds {

    private DyeOdds() {}

    static double times(String dye, Settings s) {
        return s.lootBoosts().dyeOdds() * s.vincent.times(dye, System.currentTimeMillis());
    }

    /** "3x from Vincent, +6% from your boosts", or null when nothing raises them. */
    static String describe(String dye, Settings s) {
        int vincent = s.vincent.times(dye, System.currentTimeMillis());
        double own = (s.lootBoosts().dyeOdds() - 1) * 100;
        String boosts = own < 0.05 ? null : String.format(Locale.ROOT, "+%.1f%%", own).replace(".0%", "%") + " from your boosts";
        return vincent == 1 ? boosts : vincent + "x from Vincent" + (boosts == null ? "" : ", " + boosts);
    }
}
