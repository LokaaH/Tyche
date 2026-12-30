package dev.lokaa.tyche.core;

import java.util.List;

/**
 * One row of a floor's loot table.
 *
 * @param key          calculator key (unique within a floor)
 * @param name         display name used by the calculator
 * @param tag          SkyBlock item id used for price lookups
 * @param market       where the item sells
 * @param chestCost    coins the chest costs when this item is the chest's main drop
 * @param baseWeight   drop chance in percent
 * @param maxMult      weight multiplier applied when "max bonuses" (chest luck) is on
 * @param defaultPrice what it usually goes for, 0 when unknown. Never counted as a price: see {@link CostlyDrops}
 * @param aliases      extra in-game names that identify this item in a reward chest
 */
public record LootItem(
        String key,
        String name,
        String tag,
        Market market,
        double chestCost,
        double baseWeight,
        double maxMult,
        double defaultPrice,
        List<String> aliases) {

    public enum Market { BZ, AH, NONE }

    /** The calculator marks every item that has a market as a possible RNG meter target. */
    public boolean rngEligible() {
        return market != Market.NONE;
    }
}
