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

    /** From this chance on a drop counts as certain. The odds of one that is all but certain can't be told from infinite ones. */
    private static final double CERTAIN = 1 - 1e-9;

    /** The two weights of {@link #AT} at which {@link Curve#moved} is kept. */
    static final double MIDDLE = 2, FULL = 3;

    /**
     * What a raised weight does to a drop's chests.
     *
     * @param bend  how its odds grow at {@link #AT}, less the 1 they would grow by if a chest drew once
     * @param moved {@link ChestRolls.Shift#moved} at {@link #MIDDLE} and at {@link #FULL}. About 80 kB for a drop of M7, and less elsewhere
     */
    private record Curve(double[] bend, float[][] moved) {}

    private static final Map<Drop, Curve> CURVES = new ConcurrentHashMap<>();

    /** By drop, {@link ChestRolls#guaranteed}. About a megabyte for the top chests of all floors. */
    private static final Map<Drop, float[]> SURE = new ConcurrentHashMap<>();

    /** How many times the usual weight the drop has with this much of the meter filled, 0 to 1. */
    static double weight(double filled) {
        return 1 + 2 * Math.clamp(filled, 0, 1);
    }

    /** Whether {@link #raised}, {@link #moved} and {@link #guaranteed} can answer at once. */
    static boolean ready(String table, int quality, String key) {
        Drop d = new Drop(table, quality, key);
        return !ChestRolls.rolls(table, key) || CURVES.containsKey(d) && SURE.containsKey(d);
    }

    /** Works both out. The first time for a drop takes a few milliseconds, which {@link ChestQuality#warmUp} does ahead. */
    static void prepare(String table, int quality, String key) {
        if (!ChestRolls.rolls(table, key)) return;
        curve(table, quality, key);
        guaranteed(table, quality, key);
    }

    /** Drops what was worked out for one chest. Asking for it again works it out anew. */
    static void forget(String table, int quality) {
        CURVES.keySet().removeIf(d -> d.quality() == quality && d.table().equals(table));
        SURE.keySet().removeIf(d -> d.quality() == quality && d.table().equals(table));
    }

    /** How likely each chest with the drop is when the meter is full: see {@link ChestRolls#guaranteed}. */
    static float[] guaranteed(String table, int quality, String key) {
        return SURE.computeIfAbsent(new Drop(table, quality, key), d -> ChestRolls.guaranteed(table, quality, key));
    }

    /** How the chests change, at {@link #MIDDLE} and at {@link #FULL}, for each time more that a raised weight brings the drop. */
    static float[][] moved(String table, int quality, String key) {
        return curve(table, quality, key).moved();
    }

    /**
     * The chance of a drop, 0 to 1, when its weight is multiplied by {@code weight}.
     *
     * @param plain its chance without that. A dye's hangs on more than the chest, so it can't be looked up here
     */
    static double raised(String table, int quality, String key, double plain, double weight) {
        return ChestRolls.rolls(table, key) ? Math.clamp(plain * raise(table, quality, key, weight), 0, 1) : once(plain, weight);
    }

    /**
     * How many times as likely a chest holds a drop that it draws when the drop's weight is multiplied by {@code weight}. This is a factor
     * for the chance, neither a chance nor a weight. It is 1 for a drop that is certain anyway, and {@code weight} for one that never drops,
     * which is where the factor of an ever rarer drop goes.
     */
    static double raise(String table, int quality, String key, double weight) {
        if (weight == 1) return 1;
        double plain = ChestRolls.chances(table, quality).get(key);
        if (plain <= 0) return weight;
        if (plain >= CERTAIN) return 1;
        double[] c = curve(table, quality, key).bend();
        double bend = 0;
        for (int i = 0; i < AT.length; i++) {
            double part = c[i];
            for (int j = 0; j < AT.length; j++) if (j != i) part *= (weight - AT[j]) / (AT[i] - AT[j]);
            bend += part;
        }
        double odds = plain / (1 - plain) * weight * (1 + bend);
        return odds / (1 + odds) / plain;
    }

    private static Curve curve(String table, int quality, String key) {
        return CURVES.computeIfAbsent(new Drop(table, quality, key), MeterOdds::workOut);
    }

    private static Curve workOut(Drop d) {
        double plain = ChestRolls.chances(d.table(), d.quality()).get(d.key());
        double[] bend = new double[AT.length];
        float[][] moved = new float[2][];
        for (int i = 1; i < AT.length; i++) {
            double p;
            if (AT[i] == MIDDLE || AT[i] == FULL) {
                ChestRolls.Shift shift = ChestRolls.shift(d.table(), d.quality(), d.key(), AT[i]);
                moved[AT[i] == MIDDLE ? 0 : 1] = shift.moved();
                p = shift.chance();
            } else {
                p = ChestRolls.chance(d.table(), d.quality(), d.key(), AT[i]);
            }
            if (plain > 0 && plain < CERTAIN) bend[i] = p / (1 - p) / (plain / (1 - plain)) / AT[i] - 1;
        }
        return new Curve(bend, moved);
    }

    /**
     * The chance, 0 to 1, of something that is drawn once: the weight p becomes p * weight, and with the 1 - p of all else that adds up to
     * 1 + p * (weight - 1). So it is for a dye, which has a roll of its own, and for a drop the tables don't have.
     */
    static double once(double chance, double weight) {
        return chance * weight / (1 + chance * (weight - 1));
    }
}
