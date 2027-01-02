package dev.lokaa.tyche.core;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.function.ToIntFunction;

/**
 * Every chest a reroll can bring, with its profit. A chest costs what all of its drops ask (or the dearest alone, see {@link ChestCosts}) and
 * everything in it counts, so drops that don't pay for the chest alone can do it together. Adding up what each drop makes on its own would
 * underrate a fresh chest.
 *
 * <p>What it was asked is kept, because going through all of an M7 chest takes 0.05 milliseconds. Nobody may change the arrays it hands out.
 */
public final class FreshChest {

    /**
     * What the chests hold, whatever that is worth.
     *
     * @param chances how likely each is, adding up to 1
     * @param sets    what each holds of the table's drops: bit i of a set stands for {@code keys.get(i)}
     * @param keys    the drops, by calculator key
     */
    private record Loot(double[] chances, long[] sets, List<String> keys) {}

    private final double[] profits;
    private final Loot loot;
    /** The last answers of {@link #gainOver}. A verdict asks for a few, and the next one for the same. */
    private final Map<Double, Double> gains = new Kept<>(16, g -> 1);
    private volatile Double worthOpening = null;

    private FreshChest(double[] profits, Loot loot) {
        this.profits = profits;
        this.loot = loot;
    }

    FreshChest(double[] profits, double[] chances) {
        this(profits, new Loot(chances, new long[profits.length], List.of()));
    }

    /** What each possible chest makes, below 0 for one to leave closed. */
    double[] profits() {
        return profits;
    }

    /** How likely each of them is, adding up to 1. */
    double[] chances() {
        return loot.chances();
    }

    /** What each holds of the table's drops: bit i of a set stands for the drop at i in {@link #keys}. */
    long[] sets() {
        return loot.sets();
    }

    /** The drops, by calculator key. */
    List<String> keys() {
        return loot.keys();
    }

    /**
     * How much a fresh chest brings on average on top of another chest you could claim instead, 0 for none. A chest that
     * makes less than that one is left closed.
     */
    public double gainOver(double other) {
        synchronized (gains) {
            Double known = gains.get(other);
            if (known == null) gains.put(other, known = addUp(other));
            return known;
        }
    }

    private double addUp(double other) {
        double[] chances = loot.chances();
        double gain = 0;
        for (int i = 0; i < profits.length; i++) if (profits[i] > other) gain += chances[i] * (profits[i] - other);
        return gain;
    }

    /**
     * What one more of a drop adds to a run. That is less than its price less the chest's cost where
     * the chest is often worth opening anyway, because then the drop isn't what pays for it, where the run's other chests are worth
     * something, because you only claim one, and because the drop takes up room that other loot would have had.
     *
     * <p>All of it is the average chest with a meter less the one without, for each time more that the drop comes. So the advice, which
     * multiplies it by those times, gets back just the coins that the meter makes.
     *
     * @param table the chest's loot table and quality, without a drop that a meter raises
     * @param other what claiming another chest of the run would make instead
     */
    RngMeterPolicy.Added adds(String key, String table, int quality, double other) {
        int item = loot.keys().indexOf(key);
        if (item < 0) throw new NoSuchElementException(key);
        double[] chances = loot.chances();
        long[] sets = loot.sets();
        if (!ChestRolls.rolls(table, key)) {
            double with = 0, chance = 0;
            for (int i = 0; i < profits.length; i++) {
                if ((sets[i] >> item & 1) == 0) continue;
                chance += chances[i];
                with += chances[i] * Math.max(0, profits[i] - other);
            }
            return RngMeterPolicy.Added.always(chance <= 0 || chance >= 1 ? 0 : (with / chance - gainOver(other)) / (1 - chance));
        }
        double[] plain = ChestRolls.outcomes(table, quality).chances();
        // What each chest makes as it was drawn, with what is added to it afterwards, which comes as often whatever was drawn.
        double[] makes = new double[plain.length];
        for (int i = 0; i < profits.length; i++) if (profits[i] > other) makes[i % plain.length] += chances[i] / plain[i % plain.length] * (profits[i] - other);
        float[] sure = MeterOdds.guaranteed(table, quality, key);
        float[][] moved = MeterOdds.moved(table, quality, key);
        double with = 0, chance = 0, middle = 0, full = 0;
        for (int i = 0, at = 0; i < plain.length; i++) {
            middle += moved[0][i] * makes[i];
            full += moved[1][i] * makes[i];
            if ((sets[i] >> item & 1) == 0) continue;
            chance += plain[i];
            with += sure[at++] * makes[i];
        }
        return new RngMeterPolicy.Added(chance <= 0 || chance >= 1 ? 0 : (with - gainOver(other)) / (1 - chance), middle, full);
    }

    /** Chance, 0 to 1, that a fresh chest is worth opening. */
    public double worthOpening() {
        Double known = worthOpening;
        if (known != null) return known;
        double[] chances = loot.chances();
        double chance = 0;
        for (int i = 0; i < profits.length; i++) if (profits[i] > 0) chance += chances[i];
        worthOpening = chance;
        return chance;
    }

    /** What a floor's chests are worked out from. Equal when everything is the same, the numbers to the last bit. */
    private record Key(String table, int quality, String raised, double weight, List<KismetCalculator.Row> rows,
                       double wither, double undead, List<Double> shards, boolean addUp) {}

    /** A drop that is rolled apart from the rest, and its chance. */
    private record Apart(String drop, double chance) {}

    /** What decides {@link Loot}. No price does, so it stays the same while those come in. */
    private record LootKey(String table, int quality, String raised, double weight, int shards, List<Apart> apart) {}

    /** What was used last, up to a size in all. */
    private static final class Kept<K, V> extends LinkedHashMap<K, V> {
        private final int most;
        private final ToIntFunction<V> size;
        private int held = 0;

        Kept(int most, ToIntFunction<V> size) {
            super(16, 0.75f, true);
            this.most = most;
            this.size = size;
        }

        /** Only for a key that it doesn't have. */
        @Override
        public V put(K key, V value) {
            V before = super.put(key, value);
            held += size.applyAsInt(value);
            for (Iterator<V> eldest = values().iterator(); held > most; eldest.remove()) held -= size.applyAsInt(eldest.next());
            return before;
        }
    }

    /**
     * How many possible chests to keep of each, about 4 MB both. Every table of the game takes 65,000, and M7's Bedrock alone 42,000. An open
     * chest is judged again a few times a second, nearly always with the same prices. Both only under the lock of the first.
     */
    private static final Map<Key, FreshChest> LAST = new Kept<>(500_000, f -> f.profits.length);
    private static final Map<LootKey, Loot> LOOT = new Kept<>(250_000, l -> l.sets().length);

    /**
     * @param rows   value, cost and chance of every item in the floor's table
     * @param raised the rolled item that the RNG meter makes likelier, or null
     * @param weight how many times its usual weight that has: see {@link MeterOdds}
     */
    static FreshChest of(LootTables.Floor floor, List<KismetCalculator.Row> rows, String raised, double weight, Settings s, PriceBook prices) {
        Key key = new Key(floor.table(), ChestQuality.quality(floor.table(), s), raised, weight, rows,
                s.countEssence ? ChestEvaluator.extraUnitAfterTax(GuaranteedLoot.WITHER, s, prices) : 0,
                s.countEssence ? ChestEvaluator.extraUnitAfterTax(GuaranteedLoot.UNDEAD, s, prices) : 0,
                GuaranteedLoot.floor(floor.table()).shards().stream().map(tag -> ChestEvaluator.extraUnitAfterTax(tag, s, prices)).toList(), s.chestCosts.addUp());
        synchronized (LAST) {
            FreshChest known = LAST.get(key);
            if (known == null) LAST.put(key, known = workOut(key));
            return known;
        }
    }

    private static FreshChest workOut(Key key) {
        ChestRolls.Outcomes rolled = ChestRolls.outcomes(key.table(), key.quality(), key.raised(), key.weight());
        Map<String, KismetCalculator.Row> byKey = new HashMap<>();
        for (KismetCalculator.Row r : key.rows()) byKey.put(r.item().key(), r);
        double base = key.rows().stream().mapToDouble(KismetCalculator.Row::effCost).min().orElse(0);

        double[] values = new double[rolled.keys().size()], costs = new double[values.length];
        for (int i = 0; i < values.length; i++) {
            KismetCalculator.Row r = byKey.remove(rolled.keys().get(i));
            values[i] = r.afterTax();
            costs[i] = r.effCost();
        }
        // What is left doesn't use up quality: dyes, which are rolled separately and don't make the chest dearer.
        List<Apart> apart = new ArrayList<>();
        for (KismetCalculator.Row r : byKey.values()) apart.add(new Apart(r.item().key(), r.adjProb()));
        LootKey holds = new LootKey(key.table(), key.quality(), key.raised(), key.weight(), key.shards().size(), apart);
        Loot loot = LOOT.get(holds);
        if (loot == null) LOOT.put(holds, loot = loot(rolled, holds));

        GuaranteedLoot.Entry sure = GuaranteedLoot.floor(key.table());
        double[] profits = new double[loot.sets().length];
        int n = rolled.sets().length;
        for (int i = 0; i < n; i++) {
            double value = (sure.wither() + rolled.wither()[i]) * key.wither() + (sure.undead() + rolled.undead()[i]) * key.undead(), cost = base;
            for (long set = rolled.sets()[i]; set != 0; set &= set - 1) {
                int item = Long.numberOfTrailingZeros(set);
                value += values[item];
                cost = key.addUp() ? cost + costs[item] - base : Math.max(cost, costs[item]);
            }
            profits[i] = value - cost;
        }
        // In the same order as the loot.
        if (!key.shards().isEmpty()) n = add(profits, n, key.shards().stream().mapToDouble(Double::doubleValue).toArray());
        for (KismetCalculator.Row r : byKey.values()) n = add(profits, n, 0, r.afterTax());
        return new FreshChest(profits, loot);
    }

    /** Follows the first {@code n} chests by as many again for each of these but the first, with that added to their profit. */
    private static int add(double[] profits, int n, double... added) {
        for (int j = added.length - 1; j >= 0; j--) {
            double more = added[j];
            for (int i = 0; i < n; i++) profits[j * n + i] = profits[i] + more;
        }
        return n * added.length;
    }

    /** Every chest that was rolled with each of the shards, of which it gets exactly one, and with and without each drop rolled apart. */
    private static Loot loot(ChestRolls.Outcomes rolled, LootKey key) {
        Loot loot = new Loot(rolled.chances(), rolled.sets(), rolled.keys());
        if (key.shards() > 0) {
            double[] each = new double[key.shards()];
            Arrays.fill(each, 1.0 / each.length);
            loot = with(loot, each, null);
        }
        for (Apart a : key.apart()) loot = with(loot, new double[]{1 - a.chance(), a.chance()}, a.drop());
        return loot;
    }

    /**
     * These chests with each of several things that are this likely, of which one gets exactly one.
     *
     * @param drop the drop that the second of them is, or null when they are none of the table's
     */
    private static Loot with(Loot loot, double[] likely, String drop) {
        int n = loot.sets().length;
        double[] chances = new double[n * likely.length];
        long[] sets = new long[chances.length];
        List<String> names = new ArrayList<>(loot.keys());
        long bit = drop == null ? 0 : 1L << names.size();
        if (drop != null) names.add(drop);
        for (int j = 0; j < likely.length; j++) {
            for (int i = 0; i < n; i++) {
                chances[j * n + i] = loot.chances()[i] * likely[j];
                sets[j * n + i] = loot.sets()[i] | (j == 1 ? bit : 0);
            }
        }
        return new Loot(chances, sets, names);
    }
}
