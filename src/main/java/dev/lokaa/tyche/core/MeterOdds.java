package dev.lokaa.tyche.core;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * What a selected RNG meter drop does to a chest, for the verdict and for the advice on the meter alike: the drop weighs up to three
 * times as much in every draw. A chest draws several times and has only so much quality, so for a common drop that is less than three
 * times the chance. A full meter puts it in the chest for sure.
 *
 * <p>That it is the weight comes from a Hypixel developer, about the RNG meter of the Frozen Corpses (the wiki's RNG Meters page quotes it,
 * September 2026): new weight = weight + 0.02 * progress in percent * weight. The wiki has the same for the Catacombs. Hypixel's own
 * example, from the patch of 18 August 2022, is a 1% drop that has 1.65% at 33% progress, and the weight gives 1.649%.
 */
final class MeterOdds {

    private MeterOdds() {}

    /** Where the chance is worked out exactly. In between it is so smooth that a curve through these is at most 0.2% off. */
    private static final double[] AT = {1, 1.35, 2, 2.65, 3};

    private record Drop(String table, int quality, String key) {}

    /** By drop, how its odds grow at {@link #AT}, less the 1 they would grow by if a chest drew once. */
    private static final Map<Drop, double[]> CURVES = new ConcurrentHashMap<>();

    /** By drop, {@link ChestRolls#guaranteed}. About a megabyte for the top chests of all floors. */
    private static final Map<Drop, float[]> SURE = new ConcurrentHashMap<>();

    /** How many times the usual weight the drop has with this much of the meter filled, 0 to 1. */
    static double weight(double filled) {
        return 1 + 2 * Math.clamp(filled, 0, 1);
    }

    /** Whether {@link #raise} and {@link #guaranteed} can answer at once. */
    static boolean ready(String table, int quality, String key) {
        Drop d = new Drop(table, quality, key);
        return !ChestRolls.rolls(table, key) || CURVES.containsKey(d) && SURE.containsKey(d);
    }

    /** Works both out. The first time for a drop takes a few milliseconds, which {@link ChestQuality#warmUp} does ahead. */
    static void prepare(String table, int quality, String key) {
        raise(table, quality, key, 2);
        if (ChestRolls.rolls(table, key)) guaranteed(table, quality, key);
    }

    /** How likely each chest with the drop is when the meter is full: see {@link ChestRolls#guaranteed}. */
    static float[] guaranteed(String table, int quality, String key) {
        return SURE.computeIfAbsent(new Drop(table, quality, key), d -> ChestRolls.guaranteed(table, quality, key));
    }

    /** How many times as likely a chest holds the drop when its weight is multiplied by {@code weight}. */
    static double raise(String table, int quality, String key, double weight) {
        if (weight == 1) return 1;
        double plain = ChestRolls.rolls(table, key) ? ChestRolls.chances(table, quality).get(key) : 0;
        // A dye has a roll of its own, so there its chance goes up. A chest too small for the drop never holds it.
        if (plain <= 0 || plain >= 1) return weight;
        double[] c = CURVES.computeIfAbsent(new Drop(table, quality, key), MeterOdds::curve);
        double bend = 0;
        for (int i = 0; i < AT.length; i++) {
            double part = c[i];
            for (int j = 0; j < AT.length; j++) if (j != i) part *= (weight - AT[j]) / (AT[i] - AT[j]);
            bend += part;
        }
        double odds = plain / (1 - plain) * weight * (1 + bend);
        return odds / (1 + odds) / plain;
    }

    private static double[] curve(Drop d) {
        double plain = ChestRolls.chances(d.table(), d.quality()).get(d.key());
        double[] out = new double[AT.length];
        for (int i = 1; i < AT.length; i++) {
            double p = ChestRolls.chance(d.table(), d.quality(), d.key(), AT[i]);
            out[i] = p / (1 - p) / (plain / (1 - plain)) / AT[i] - 1;
        }
        return out;
    }

    /** The same for a drop the tables don't have, as if it were drawn once. */
    static double once(double chance, double weight) {
        return chance * weight / (1 + chance * (weight - 1));
    }
}
