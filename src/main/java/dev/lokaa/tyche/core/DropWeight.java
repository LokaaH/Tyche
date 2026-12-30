package dev.lokaa.tyche.core;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

/**
 * How much a drop's price matters to what a fresh chest is worth: its chance times the most it can go for. A few drops make
 * up nearly all of a chest, so those are looked up first.
 */
public final class DropWeight {

    /** No drop goes for more, which keeps the numbers finite. */
    private static final double ENOUGH = 1_000_000_000;
    /** The drops that have a usual price went for at most 2.6 times as much in December 2026. */
    private static final double MOST_TIMES_USUAL = 5;

    /** The best chance to get each drop in any one chest, as a fraction, and more than 1 for a stack. */
    private static final Map<String, Double> CHANCE = new HashMap<>();
    /** The price of one that the calculator page had for it. */
    private static final Map<String, Double> USUAL = new HashMap<>();

    static {
        for (LootTables.Floor f : LootTables.tables()) {
            for (LootItem it : f.items()) if (it.rngEligible()) add(it.tag(), it.baseWeight() / 100, it.defaultPrice());
        }
        for (KuudraTables.Tier t : KuudraTables.all().values()) {
            Stream.of(t.slot1(), t.slot2(), t.dyes()).flatMap(List::stream)
                    .forEach(it -> add(it.tag(), it.chance() * it.count(), it.defaultPrice() / it.count()));
        }
    }

    private DropWeight() {}

    private static void add(String tag, double chance, double price) {
        CHANCE.merge(tag, chance, Math::max);
        if (price > 0) USUAL.merge(tag, price, Math::max);
    }

    /** @param price the most that one can go for */
    public static double of(String tag, double price) {
        return CHANCE.getOrDefault(tag, 0.0) * Math.min(price, ENOUGH);
    }

    /**
     * More than a drop can turn out to go for before it is looked up, or infinity when nothing tells.
     *
     * @param before what it went for when it last had a price, 0 for never
     */
    public static double most(String tag, double before) {
        double usual = Math.max(before, USUAL.getOrDefault(tag, 0.0));
        return usual > 0 ? usual * MOST_TIMES_USUAL : Double.POSITIVE_INFINITY;
    }
}
