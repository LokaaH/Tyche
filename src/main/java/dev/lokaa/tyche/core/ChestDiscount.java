package dev.lokaa.tyche.core;

import java.util.List;
import java.util.Objects;
import java.util.Set;

/**
 * Whether dungeon reward chests cost 20% less right now, which Mayor Paul's Marauder perk does. The chest in front of you
 * knows best: its button shows the reduced cost, also in the minutes after an election and when Hypixel's data can't be loaded.
 * Where its cost leaves a doubt or there is no chest, that data tells whether the mayor or the minister brings the perk.
 */
public final class ChestDiscount {

    /** The perk, as Hypixel's election data names it. Paul can be elected without it, and a minister can bring it. */
    public static final String PERK = "Marauder";
    static final double FACTOR = 0.80;

    private ChestDiscount() {}

    /** Whether the discount counts: your own choice, else what is known, else no. */
    public static boolean active(Settings s, PriceBook prices) {
        return switch (s.paulDiscount) {
            case ON -> true;
            case OFF -> false;
            case AUTO -> Boolean.TRUE.equals(prices.discount());
        };
    }

    public static double multiplier(Settings s, PriceBook prices) {
        return active(s, prices) ? FACTOR : 1;
    }

    /** Whether a perk that makes chests cheaper is among these. */
    public static boolean among(Set<String> perks) {
        return perks.contains(PERK);
    }

    /**
     * Whether this chest's shown cost has the discount in it, or null when that can't be told: a free chest, a cost that
     * wasn't read, one that fits neither, or a full price while something in the chest isn't in its table. The discounted price
     * of a dearer drop is the full price of a cheaper one (8M is 80% of 10M), so that drop could be what the chest asks for.
     *
     * @param addUp how the cost adds up, from {@link ChestCosts}
     */
    public static Boolean seen(LootTables.Floor floor, ChestReading chest, boolean addUp) {
        if (chest.shownCost() == null || chest.shownCost() <= 0) return null;
        List<LootItem> known = chest.items().stream().map(ci -> ChestEvaluator.identify(floor, ci)).filter(Objects::nonNull).toList();
        double full = floor.cost(known, addUp);
        if (near(chest.shownCost(), full)) {
            // What comes with every chest costs nothing.
            long free = chest.items().stream().map(ChestEvaluator::extraTag)
                    .filter(tag -> tag != null && (GuaranteedLoot.isEssence(tag) || GuaranteedLoot.floor(floor.table()).shards().contains(tag))).count();
            return !chest.items().isEmpty() && known.size() + free >= chest.items().size() ? false : null;
        }
        return near(chest.shownCost(), full * FACTOR) ? true : null;
    }

    static boolean near(double shown, double expected) {
        return Math.abs(shown - expected) <= expected * 0.005;
    }

    /** Where the answer comes from, for the breakdown and /tyche debug. */
    public static String describe(Settings s, PriceBook prices) {
        if (s.paulDiscount != Settings.PaulDiscount.AUTO) return (active(s, prices) ? "on" : "off") + ", set by you";
        return prices.discount() == null ? "off, not known yet" : (active(s, prices) ? "on" : "off") + ", " + prices.discountSource();
    }
}
