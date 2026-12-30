package dev.lokaa.tyche.core;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * What every reward chest with a table holds besides its rolled items, from the Hypixel SkyBlock Wiki floor pages (the entries
 * with quality 0 and weight 0), read in December 2026: Undead and Wither Essence, and on some Master Mode floors a shard.
 */
public final class GuaranteedLoot {

    static final String UNDEAD = "ESSENCE_UNDEAD", WITHER = "ESSENCE_WITHER";

    /** @param shards the chest holds one of these, each as likely as the others; empty on most floors */
    public record Entry(int undead, int wither, List<String> shards) {}

    private static final Map<String, Entry> FLOORS = new HashMap<>();

    static {
        for (LootData.Chest c : LootData.BUNDLED.chests()) FLOORS.put(c.table(), new Entry(c.undead(), c.wither(), c.shards()));
    }

    private GuaranteedLoot() {}

    /** @param table the {@link LootTables.Floor#table} */
    public static Entry floor(String table) {
        return FLOORS.get(table);
    }

    static boolean isEssence(String tag) {
        return tag.startsWith("ESSENCE_");
    }

    /**
     * Average value after tax of the essence in a fresh chest: the guaranteed amounts plus the single essences the chest
     * spends leftover quality on. 0 when you chose not to count essence.
     */
    static double essence(LootTables.Floor floor, Settings s, PriceBook prices) {
        if (!s.countEssence) return 0;
        Entry e = floor(floor.table());
        Map<String, Double> rolled = ChestRolls.chances(floor.table(), ChestQuality.quality(floor.table(), s));
        return (e.undead() + rolled.get(ChestRolls.UNDEAD_ESSENCE)) * ChestEvaluator.extraUnitAfterTax(UNDEAD, s, prices)
                + (e.wither() + rolled.get(ChestRolls.WITHER_ESSENCE)) * ChestEvaluator.extraUnitAfterTax(WITHER, s, prices);
    }

    /** Average value after tax of a fresh chest's guaranteed shard, 0 on floors without one. */
    static double shard(LootTables.Floor floor, Settings s, PriceBook prices) {
        return floor(floor.table()).shards().stream()
                .mapToDouble(tag -> ChestEvaluator.extraUnitAfterTax(tag, s, prices)).average().orElse(0);
    }

    static double value(LootTables.Floor floor, Settings s, PriceBook prices) {
        return essence(floor, s, prices) + shard(floor, s, prices);
    }
}
