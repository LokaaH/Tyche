package dev.lokaa.tyche.core;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

/**
 * How the reward chests roll their loot, from the Hypixel SkyBlock Wiki floor pages read in December 2026.
 * Every entry costs quality. The chest keeps drawing entries it can still afford, by weight and each at most once,
 * until its quality runs out; single Wither Essence can be drawn again and again.
 * Quality too small for even that becomes single Undead Essence, one each.
 *
 * <p>{@link #outcomes} follows that process exactly, and {@link #chances} adds its chests up for each item. That reproduces the wiki's "no bonuses" and "S+ max bonuses" columns
 * to their last digit, and gives the chances for every quality in between.
 */
final class ChestRolls {

    static final String WITHER_ESSENCE = "WITHER_ESSENCE", UNDEAD_ESSENCE = "UNDEAD_ESSENCE";
    static final int ESSENCE_QUALITY = 10;

    /** @param key the item's key in the loot table */
    record Roll(String key, int quality, int weight) {}

    /**
     * @param plainQuality chest quality behind the wiki's "no bonuses" column
     * @param keys         of the items
     */
    record Floor(int plainQuality, List<Roll> items, int essenceWeight, Set<String> keys) {}

    private static final Map<String, Floor> FLOORS = new HashMap<>();
    /** Chances per table and quality. Working one out takes milliseconds, so they are kept. */
    private static final Map<Chances, Map<String, Double>> CACHE = new ConcurrentHashMap<>();

    private static final Map<Chances, Outcomes> OUTCOMES = new ConcurrentHashMap<>();

    private record Chances(String table, int quality) {}

    /** The same with one item more likely to be drawn. */
    private record Raised(String table, int quality, String key, double times) {}

    /** How many of those to keep. A run has six chests, and each is judged for a few qualities. They change with every run. */
    private static final int RAISED_KEPT = 24;
    private static final Map<Raised, RaisedRoll> RAISED = new LinkedHashMap<>(16, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<Raised, RaisedRoll> eldest) {
            return size() > RAISED_KEPT;
        }
    };

    private record RaisedRoll(Outcomes outcomes, Map<String, Double> chances) {}

    private ChestRolls() {}

    static {
        for (LootData.Chest c : LootData.BUNDLED.chests()) {
            List<Roll> items = c.drops().stream().filter(LootData.Drop::rolled).map(d -> new Roll(d.key(), d.quality(), d.weight())).toList();
            FLOORS.put(c.table(), new Floor(c.plainQuality(), items, c.essenceWeight(), items.stream().map(Roll::key).collect(Collectors.toSet())));
        }
    }

    /** @param table the {@link LootTables.Floor#table} */
    static Floor floor(String table) {
        return FLOORS.get(table);
    }

    /** What an item takes of its chest's quality: nothing for a dye, which is rolled apart from the rest. */
    static int quality(String table, String key) {
        for (Roll r : FLOORS.get(table).items()) if (r.key().equals(key)) return r.quality();
        return 0;
    }

    /**
     * Chance, 0 to 1, that a chest of this quality holds each item, by calculator key. Under WITHER_ESSENCE and
     * UNDEAD_ESSENCE it has the average number of single essences instead; the Undead one is within 1 of the wiki's.
     */
    static Map<String, Double> chances(String table, int quality) {
        return CACHE.computeIfAbsent(new Chances(table, quality), k -> average(outcomes(table, quality)));
    }

    /**
     * Every set of items a chest of one quality can end up with.
     *
     * @param keys    the items, by calculator key
     * @param sets    bit i of a set stands for {@code keys.get(i)}
     * @param chances how likely each set is, adding up to 1
     * @param wither  single Wither Essence that comes with each set: every 10 quality the items leave
     * @param undead  single Undead Essence that comes with each set: what is left after that
     */
    record Outcomes(List<String> keys, long[] sets, double[] chances, int[] wither, int[] undead) {}

    /** The sets behind {@link #chances}. */
    static Outcomes outcomes(String table, int quality) {
        return OUTCOMES.computeIfAbsent(new Chances(table, quality), k -> roll(table, quality, null, 1, false));
    }

    /**
     * The same with one item's weight multiplied in every draw, which is what a selected RNG meter drop gets.
     *
     * @param key an item that is rolled, or null for none
     */
    static Outcomes outcomes(String table, int quality, String key, double times) {
        return key == null || times == 1 ? outcomes(table, quality) : raised(table, quality, key, times).outcomes();
    }

    /** The {@link #chances} of those. */
    static Map<String, Double> chances(String table, int quality, String key, double times) {
        return key == null || times == 1 ? chances(table, quality) : raised(table, quality, key, times).chances();
    }

    private static RaisedRoll raised(String table, int quality, String key, double times) {
        Raised wanted = new Raised(table, quality, key, times);
        synchronized (RAISED) {
            RaisedRoll known = RAISED.get(wanted);
            if (known != null) return known;
        }
        Outcomes o = roll(table, quality, key, times, false);
        RaisedRoll out = new RaisedRoll(o, average(o));
        synchronized (RAISED) {
            RAISED.put(wanted, out);
        }
        return out;
    }

    /** Chance of that item then, without keeping anything. */
    static double chance(String table, int quality, String key, double times) {
        return times == 1 ? chances(table, quality).get(key) : holding(roll(table, quality, key, times, false), key);
    }

    private static double holding(Outcomes o, String key) {
        int item = o.keys().indexOf(key);
        double p = 0;
        for (int i = 0; i < o.sets().length; i++) if ((o.sets()[i] >> item & 1) != 0) p += o.chances()[i];
        return p;
    }

    /**
     * What a raised weight changes.
     *
     * @param chance of the item then
     * @param moved  for each of the {@link #outcomes}, in their order, how much likelier it gets for each time more that the item drops.
     *               The chests with the item add up to 1 and the others to -1
     */
    record Shift(double chance, float[] moved) {}

    /** That for an item whose weight is multiplied. Nothing is kept. */
    static Shift shift(String table, int quality, String key, double times) {
        double[] plain = outcomes(table, quality).chances();
        Outcomes raised = roll(table, quality, key, times, false);
        double chance = holding(raised, key), more = chance - chances(table, quality).get(key);
        float[] moved = new float[plain.length];
        // A drop that is certain or impossible either way moves nothing.
        if (more > 1e-12) for (int i = 0; i < moved.length; i++) moved[i] = (float) ((raised.chances()[i] - plain[i]) / more);
        return new Shift(chance, moved);
    }

    /**
     * How likely each set is when an item is in the chest for sure, as with a full RNG meter: it is drawn before anything else, and the
     * rest of the quality goes on as usual.
     *
     * @return one chance for each of the {@link #outcomes} with that item, in their order. Nothing is kept
     */
    static float[] guaranteed(String table, int quality, String key) {
        Outcomes sure = roll(table, quality, key, 1, true);
        int item = sure.keys().indexOf(key), n = 0;
        float[] out = new float[sure.sets().length];
        for (int i = 0; i < out.length; i++) if ((sure.sets()[i] >> item & 1) != 0) out[n++] = (float) sure.chances()[i];
        return Arrays.copyOf(out, n);
    }

    /** Whether the item uses up quality. Dyes don't: they are rolled apart from the rest. */
    static boolean rolls(String table, String key) {
        return FLOORS.get(table).keys().contains(key);
    }

    private static Map<String, Double> average(Outcomes o) {
        double[] held = new double[o.keys().size()];
        double wither = 0, undead = 0;
        for (int i = 0; i < o.sets().length; i++) {
            double p = o.chances()[i];
            for (long set = o.sets()[i]; set != 0; set &= set - 1) held[Long.numberOfTrailingZeros(set)] += p;
            wither += p * o.wither()[i];
            undead += p * o.undead()[i];
        }
        Map<String, Double> out = new HashMap<>();
        for (int i = 0; i < held.length; i++) out.put(o.keys().get(i), held[i]);
        out.put(WITHER_ESSENCE, wither);
        out.put(UNDEAD_ESSENCE, undead);
        return out;
    }

    /**
     * Every set of items that can be drawn from a table with one quality, and what can be drawn next to each. A meter only changes the
     * weights, so all of its rolls go the same steps.
     *
     * @param sets    the smaller ones first. Bit i of a set stands for item i
     * @param wither  how many single Wither Essence the quality that each set leaves makes, and {@code undead} what is left then
     * @param chances where the chances of each set start in an array with those of all, one for each number of single essences drawn with
     *                it. At the end, how many that are
     * @param starts  where the steps from each set start, and at the end how many there are
     * @param items   the item drawn in each step. Those from one set go from the cheapest to the dearest
     * @param to      the set that each step leads to, by its place in {@code sets}
     */
    private record Steps(long[] sets, int[] wither, int[] undead, int[] chances, int[] starts, int[] items, int[] to) {}

    /** How many of those to keep, about 1 MB: one for each chest of a run and some for the top chests whose meters are worked out. */
    private static final int STEPS_KEPT = 8;
    private static final Map<Chances, Steps> STEPS = new LinkedHashMap<>(16, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<Chances, Steps> eldest) {
            return size() > STEPS_KEPT;
        }
    };

    private static Steps steps(String table, int quality) {
        Chances wanted = new Chances(table, quality);
        synchronized (STEPS) {
            return STEPS.computeIfAbsent(wanted, k -> walk(FLOORS.get(table).items(), quality));
        }
    }

    private static Steps walk(List<Roll> items, int quality) {
        int n = items.size();
        if (n > Long.SIZE) throw new IllegalStateException("a set can't hold " + n + " items");
        int[] cheapest = IntStream.range(0, n).boxed().sorted(Comparator.comparingInt(i -> items.get(i).quality())).mapToInt(i -> i).toArray();
        Map<Long, Integer> places = new HashMap<>(Map.of(0L, 0));
        List<Long> sets = new ArrayList<>(List.of(0L));
        List<Integer> spare = new ArrayList<>(List.of(quality));
        IntStream.Builder chances = IntStream.builder(), starts = IntStream.builder(), drawn = IntStream.builder(), to = IntStream.builder();
        int chance = 0, step = 0;
        // The list grows meanwhile. A set is found from one with an item less, so they come in the order of their size.
        for (int at = 0; at < sets.size(); at++) {
            long set = sets.get(at);
            chances.add(chance);
            starts.add(step);
            chance += spare.get(at) / ESSENCE_QUALITY + 1;
            for (int i : cheapest) {
                int left = spare.get(at) - items.get(i).quality();
                if (left < 0) break;
                if ((set >> i & 1) != 0) continue;
                Integer place = places.putIfAbsent(set | 1L << i, sets.size());
                if (place == null) {
                    place = sets.size();
                    sets.add(set | 1L << i);
                    spare.add(left);
                }
                drawn.add(i);
                to.add(place);
                step++;
            }
        }
        return new Steps(sets.stream().mapToLong(i -> i).toArray(), spare.stream().mapToInt(q -> q / ESSENCE_QUALITY).toArray(),
                spare.stream().mapToInt(q -> q % ESSENCE_QUALITY).toArray(), chances.add(chance).build().toArray(),
                starts.add(step).build().toArray(), drawn.build().toArray(), to.build().toArray());
    }

    /**
     * How likely each set is. Every one is a chest that can come up, because all items cost more than an essence ({@link LootData} checks
     * that), so in the end nothing fits anymore. Goes from every set to the ones with an item more, and takes along the probability of
     * having drawn it together with 0, 1, 2... single essences, which fixes the quality that is left.
     *
     * @param raised an item whose weight is multiplied, or null
     * @param first  whether that item is drawn first for sure. The sets without it have a chance of 0 then
     */
    private static Outcomes roll(String table, int quality, String raised, double times, boolean first) {
        Floor floor = FLOORS.get(table);
        List<Roll> items = floor.items();
        Steps steps = steps(table, quality);
        double[] weight = items.stream().mapToDouble(r -> r.key().equals(raised) ? r.weight() * times : r.weight()).toArray();
        int[] costs = items.stream().mapToInt(Roll::quality).toArray();
        double[] p = new double[steps.chances()[steps.sets().length]];
        int start = 0;
        if (first) for (int i = steps.starts()[0]; i < steps.starts()[1]; i++) if (items.get(steps.items()[i]).key().equals(raised)) start = steps.to()[i];
        p[steps.chances()[start]] = 1;

        double[] chances = new double[steps.sets().length];
        for (int at = start; at < chances.length; at++) {
            int from = steps.chances()[at], most = steps.chances()[at + 1], step = steps.starts()[at], last = steps.starts()[at + 1];
            double fitting = 0;
            for (int i = step; i < last; i++) fitting += weight[steps.items()[i]];
            int fits = last;
            for (int e = from, left = steps.wither()[at] * ESSENCE_QUALITY + steps.undead()[at]; e < most; e++, left -= ESSENCE_QUALITY) {
                boolean fewer = false;
                for (; fits > step && costs[steps.items()[fits - 1]] > left; fits--) fewer = true;
                if (fewer) {
                    fitting = 0;
                    for (int i = step; i < fits; i++) fitting += weight[steps.items()[i]];
                }
                if (fits == step) { // only essence fits from here on
                    chances[at] += p[e];
                    continue;
                }
                // From here on, what one of weight 1 gets of it.
                p[e] /= e + 1 < most ? fitting + floor.essenceWeight() : fitting;
                if (e + 1 < most) p[e + 1] += p[e] * floor.essenceWeight();
            }
            for (int i = step; i < last; i++) {
                double weighs = weight[steps.items()[i]];
                int to = steps.chances()[steps.to()[i]], many = steps.chances()[steps.to()[i] + 1] - to;
                for (int e = 0; e < many; e++) p[to + e] += p[from + e] * weighs;
            }
        }
        return new Outcomes(items.stream().map(Roll::key).toList(), steps.sets(), chances, steps.wither(), steps.undead());
    }
}
