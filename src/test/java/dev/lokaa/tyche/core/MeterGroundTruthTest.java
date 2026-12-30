package dev.lokaa.tyche.core;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.stream.IntStream;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The RNG meter's odds against chests worked out here from the loot files alone, by the rules in docs/loot-data.md and the wiki: draw by
 * weight among what still fits and wasn't drawn, until nothing fits, with the selected drop at weight x (1 + 2 x filled). Nothing of
 * {@link ChestRolls} is used for that, so a mistake there or in the curve of {@link MeterOdds} shows.
 */
class MeterGroundTruthTest {

    private static final Path LOOT = Path.of("src/main/resources/tyche/loot");
    /** How full the meter is: a few round ones, nearly full, and halfway between the points of the curve (0, 17.5, 50, 82.5 and 100%). */
    private static final double[] FILLED = {0, 0.0875, 0.25, 0.3375, 0.5, 0.6625, 0.75, 0.9125, 0.99, 0.999, 1};

    /** A chest as its file has it. Dyes are left out, because they take no quality. */
    private record Chest(String table, boolean top, int essence, List<String> ids, int[] quality, long[] weight) {}

    private static List<Chest> chests() throws IOException {
        List<Path> files;
        try (Stream<Path> all = Files.walk(LOOT)) {
            files = all.filter(p -> p.getParent().getFileName().toString().matches("[fm][1-7]")).sorted().toList();
        }
        List<Chest> out = new ArrayList<>();
        for (Path file : files) {
            String floor = file.getParent().getFileName().toString().toUpperCase(Locale.ROOT);
            String chest = file.getFileName().toString().replace(".json", "");
            LootTables.Floor table = LootTables.chest(floor, chest.substring(0, 1).toUpperCase(Locale.ROOT) + chest.substring(1));
            JsonObject json = JsonParser.parseString(Files.readString(file)).getAsJsonObject();
            List<JsonObject> drops = new ArrayList<>();
            for (JsonElement d : json.getAsJsonArray("drops")) if (d.getAsJsonObject().get("quality").getAsInt() > 0) drops.add(d.getAsJsonObject());
            out.add(new Chest(table.table(), json.has("meterDrop"), json.get("essenceWeight").getAsInt(),
                    drops.stream().map(d -> (d.has("key") ? d.get("key") : d.get("id")).getAsString()).toList(),
                    drops.stream().mapToInt(d -> d.get("quality").getAsInt()).toArray(), drops.stream().mapToLong(d -> d.get("weight").getAsLong()).toArray()));
        }
        assertEquals(LootTables.tables().size(), out.size());
        return out;
    }

    /**
     * How likely each set of drops is, once for each filling of the meter. Goes through the quality that is left from the top down, because
     * every draw lowers it.
     *
     * @param target the drop that is selected, or -1
     * @param sure   whether it is in the chest before anything is drawn
     */
    private static Map<Long, double[]> sets(Chest c, int quality, int target, boolean sure, double... filled) {
        List<Map<Long, double[]>> at = new ArrayList<>();
        for (int left = 0; left <= quality; left++) at.add(new HashMap<>());
        double[] one = new double[filled.length];
        Arrays.fill(one, 1);
        if (sure) at.get(quality - c.quality()[target]).put(1L << target, one);
        else at.get(quality).put(0L, one);
        Map<Long, double[]> done = new HashMap<>();
        for (int left = quality; left >= 0; left--) {
            for (Map.Entry<Long, double[]> e : at.get(left).entrySet()) {
                long set = e.getKey(), others = left >= 10 ? c.essence() : 0;
                boolean anyFits = false, targetFits = false;
                for (int i = 0; i < c.ids().size(); i++) {
                    if ((set & 1L << i) != 0 || c.quality()[i] > left) continue;
                    anyFits = true;
                    if (i == target) targetFits = true;
                    else others += c.weight()[i];
                }
                if (!anyFits) {
                    add(done, set, e.getValue(), 1, null);
                    continue;
                }
                double[] share = new double[filled.length];
                for (int x = 0; x < share.length; x++) share[x] = 1 / (others + (targetFits ? c.weight()[target] * (1 + 2 * filled[x]) : 0));
                if (left >= 10) add(at.get(left - 10), set, e.getValue(), c.essence(), share);
                for (int i = 0; i < c.ids().size(); i++) {
                    if ((set & 1L << i) != 0 || c.quality()[i] > left) continue;
                    double[] raised = share;
                    if (i == target) {
                        raised = share.clone();
                        for (int x = 0; x < raised.length; x++) raised[x] *= 1 + 2 * filled[x];
                    }
                    add(at.get(left - c.quality()[i]), set | 1L << i, e.getValue(), c.weight()[i], raised);
                }
            }
            at.get(left).clear();
        }
        return done;
    }

    private static void add(Map<Long, double[]> to, long set, double[] p, double times, double[] share) {
        double[] sum = to.computeIfAbsent(set, k -> new double[p.length]);
        for (int x = 0; x < p.length; x++) sum[x] += p[x] * times * (share == null ? 1 : share[x]);
    }

    /** An S+ run's chest without boosts, the same below S+, one with half of the boosts, and one with all. */
    private static Set<Integer> qualities(String table) {
        int least = ChestQuality.quality(table, new DropBoosts(), false), most = ChestQuality.maxQuality(table);
        return new LinkedHashSet<>(List.of(least, ChestQuality.quality(table, new DropBoosts(), true), (least + most) / 2, most));
    }

    /**
     * Every rolled drop of every chest, scrolls and Necron's Handle as well as common books. The worst is F5's Emerald Chest with
     * Infinite Quiver VI, 0.13% off at a third of the meter. Among the top chests, which the advice goes by, it is F7 with Feather Falling
     * VII, 0.05% off.
     */
    @Test
    void theCurveIsAtMostAFifthOfAPercentOff() throws IOException {
        chests().parallelStream().forEach(c -> {
            for (int quality : qualities(c.table())) {
                for (int target = 0; target < c.ids().size(); target++) {
                    String key = c.ids().get(target);
                    double[] total = new double[FILLED.length], exact = new double[FILLED.length];
                    for (Map.Entry<Long, double[]> e : sets(c, quality, target, false, FILLED).entrySet()) {
                        for (int x = 0; x < FILLED.length; x++) {
                            total[x] += e.getValue()[x];
                            if ((e.getKey() & 1L << target) != 0) exact[x] += e.getValue()[x];
                        }
                    }
                    double plain = ChestRolls.chances(c.table(), quality).get(key);
                    for (int x = 0; x < FILLED.length; x++) {
                        String at = c.table() + " " + key + " at quality " + quality + ", " + 100 * FILLED[x] + "% full";
                        assertEquals(1, total[x], 1e-9, at);
                        double curve = plain * MeterOdds.raise(c.table(), quality, key, MeterOdds.weight(FILLED[x]));
                        assertEquals(exact[x], curve, exact[x] * (c.top() ? 0.001 : 0.002), at);
                        // Nothing is estimated at the curve's own points.
                        if (FILLED[x] == 0 || FILLED[x] == 0.5 || FILLED[x] == 1) assertEquals(exact[x], curve, 1e-12, at);
                    }
                }
            }
        });
    }

    /** What the verdict takes: whole chests with the drop at its raised weight, and with it in the chest for sure. */
    @Test
    void wholeChestsMatchOneByOne() throws IOException {
        chests().parallelStream().filter(Chest::top).forEach(c -> {
            int quality = ChestQuality.quality(c.table(), new DropBoosts());
            for (int target = 0; target < c.ids().size(); target += 4) {
                String key = c.ids().get(target), at = c.table() + " " + key;
                Map<Long, double[]> mine = sets(c, quality, target, false, 0.9), sure = sets(c, quality, target, true, 0);
                ChestRolls.Outcomes theirs = ChestRolls.outcomes(c.table(), quality, key, MeterOdds.weight(0.9));
                assertEquals(c.ids(), theirs.keys());
                assertEquals(mine.size(), theirs.sets().length, at);
                for (int i = 0; i < theirs.sets().length; i++) assertEquals(mine.get(theirs.sets()[i])[0], theirs.chances()[i], 1e-12, at);
                // A full meter isn't three times the weight but the drop for sure.
                float[] full = MeterOdds.guaranteed(c.table(), quality, key);
                assertEquals(sure.size(), full.length, at);
                double sum = 0;
                int next = 0;
                for (long set : ChestRolls.outcomes(c.table(), quality).sets()) {
                    if ((set & 1L << target) == 0) continue;
                    assertEquals(sure.get(set)[0], full[next], 1e-7, at);
                    sum += full[next++];
                }
                assertEquals(1, sum, 1e-5, at);
            }
        });
    }

    /**
     * The value of a reroll with a drop selected that alone is worth anything: every chest by hand, less its cost, and less what getting the
     * drop early takes out of the meter. The advice and the verdict have to count that the same way.
     */
    @Test
    void aRerollPaysForTheProgressItUsesUp() throws IOException {
        for (String[] drop : new String[][]{{"M7", "NECRON_HANDLE"}, {"M5", "SHADOW_FURY"}}) {
            Chest c = chests().stream().filter(f -> f.table().equals(drop[0])).findFirst().orElseThrow();
            int target = c.ids().indexOf(drop[1]);
            LootTables.Floor floor = LootTables.floor(drop[0]);
            double price = 700_000_000, required = new RngMeterState().required(drop[0], floor.item(drop[1]).tag());
            Settings s = new Settings().normalise();
            s.countEssence = false;
            s.bzTaxPct = 0;
            s.ahTaxPct = 0;
            for (LootItem it : floor.items()) s.manualPrices.put(it.tag(), 0.0);
            for (String shard : GuaranteedLoot.floor(drop[0]).shards()) s.manualPrices.put(shard, 0.0);
            s.manualPrices.put(floor.item(drop[1]).tag(), price);
            s.floor(drop[0]).rngTarget = drop[1];
            s.floor(drop[0]).rngRequired = required;
            int quality = ChestQuality.quality(drop[0], new DropBoosts());

            double plain = holding(sets(c, quality, target, false, 0), target);
            double[] at = IntStream.rangeClosed(0, 200).mapToDouble(i -> i / 200.0).toArray();
            double[] odds = new double[at.length];
            sets(c, quality, target, false, at).forEach((set, p) -> {
                if ((set & 1L << target) != 0) for (int x = 0; x < at.length; x++) odds[x] += p[x];
            });
            RngMeterPolicy.Result meter = RngMeterPolicy.solve(w -> odds[(int) Math.round((w - 1) * 100)], required, 300);
            // One drop for sure in place of the usual luck.
            double adds = (gain(floor, c, sets(c, quality, target, true, 0), target, price) - gain(floor, c, sets(c, quality, target, false, 0), target, price)) / (1 - plain);
            for (int pct : new int[]{0, 25, 50, 90}) {
                double usedUp = pct == 0 ? 0 : meter.worth(required * pct / 100) * adds;
                double byHand = gain(floor, c, sets(c, quality, target, false, pct / 100.0), target, price - usedUp);
                double ours = KismetCalculator.compute(floor, s, new PriceBook(), pct).evFresh();
                assertEquals(byHand, ours, byHand * 0.005, drop[1] + " at " + pct + "%");
                if (pct == 90) assertTrue(ours < 0.5 * KismetCalculator.compute(floor, s, new PriceBook(), 0).evFresh(), "a nearly full meter is no reason to reroll");
            }
            assertEquals(KismetCalculator.compute(floor, s, new PriceBook(), 0).evFresh(), KismetCalculator.compute(floor, s, new PriceBook(), 100).evFresh(), 1e-6);
        }
    }

    private static double holding(Map<Long, double[]> sets, int target) {
        return sets.entrySet().stream().filter(e -> (e.getKey() & 1L << target) != 0).mapToDouble(e -> e.getValue()[0]).sum();
    }

    /** The average profit of these chests when only the target is worth anything. One that loses coins is left closed. */
    private static double gain(LootTables.Floor floor, Chest c, Map<Long, double[]> sets, int target, double price) {
        double sum = 0;
        for (Map.Entry<Long, double[]> e : sets.entrySet()) {
            if ((e.getKey() & 1L << target) == 0) continue;
            double cost = 0;
            for (int i = 0; i < c.ids().size(); i++) if ((e.getKey() & 1L << i) != 0) cost = Math.max(cost, floor.item(c.ids().get(i)).chestCost());
            sum += e.getValue()[0] * Math.max(0, price - cost);
        }
        return sum;
    }
}
