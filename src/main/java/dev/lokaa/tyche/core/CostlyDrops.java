package dev.lokaa.tyche.core;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;

/**
 * The drops that are worth so much that a chest or a verdict without their price says nothing. What a drop usually goes for
 * comes from the loot tables: the price the calculator page had for it, or else what the chest charges for it. It is only
 * used to tell these drops from the rest, never as a price.
 */
public final class CostlyDrops {

    static final double FROM = 10_000_000;

    private static final Map<String, Double> USUAL = new HashMap<>();
    private static final Set<String> DYES = new HashSet<>();

    static {
        for (LootTables.Floor f : LootTables.tables()) {
            for (LootItem it : f.items()) {
                if (!it.rngEligible()) continue;
                boolean dye = !ChestRolls.rolls(f.table(), it.key());
                if (dye) DYES.add(it.tag());
                // What the chest costs says nothing about a dye, which doesn't add to it.
                USUAL.merge(it.tag(), dye ? it.defaultPrice() : Math.max(it.defaultPrice(), it.chestCost()), Math::max);
            }
        }
        for (KuudraTables.Tier t : KuudraTables.all().values()) {
            for (KuudraTables.SlotItem it : t.dyes()) DYES.add(it.tag());
            Stream.of(t.slot1(), t.slot2(), t.dyes()).flatMap(List::stream)
                    .forEach(it -> USUAL.merge(it.tag(), it.defaultPrice() / it.count(), Math::max));
        }
    }

    private CostlyDrops() {}

    public static boolean contains(String tag) {
        return usual(tag) >= FROM;
    }

    /** Whether it is one of the dyes, which a chest rolls apart from the rest and few people ever sell. */
    public static boolean dye(String tag) {
        return DYES.contains(tag);
    }

    /** Roughly what one goes for, 0 when the tables don't say. */
    public static double usual(String tag) {
        return USUAL.getOrDefault(tag, 0.0);
    }
}
