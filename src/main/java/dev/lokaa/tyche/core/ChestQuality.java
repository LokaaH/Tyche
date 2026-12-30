package dev.lokaa.tyche.core;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Reward chest quality, the budget a dungeon chest spends on loot, from the wiki's Dungeon Reward Chest page:
 * <pre>
 *   initial  = floor(base * 1.05)                        S+ score, else just base
 *   intended = round(initial  * treasure + boss luck + catacombs box)
 *   actual   = round(intended * treasure + boss luck + catacombs box)
 * </pre>
 * The bonuses really are applied twice; the wiki lists it as a Hypixel bug.
 */
public final class ChestQuality {

    private ChestQuality() {}

    /** Base quality by table. */
    private static final Map<String, Integer> BASE = new HashMap<>();

    static {
        for (LootData.Chest c : LootData.BUNDLED.chests()) BASE.put(c.table(), c.quality());
    }

    /** The grade that makes a run's chests better. No other one does. */
    public static final String S_PLUS = "S+";

    /** Quality of an S+ run's chest with these boosts. Boosts that weren't read count as absent. */
    public static int quality(String table, DropBoosts b) {
        return quality(table, b, true);
    }

    public static int quality(String table, DropBoosts b, boolean sPlus) {
        int initial = sPlus ? BASE.get(table) * 105 / 100 : BASE.get(table);
        double flat = b.bossLuck() + b.catacombsBoxQuality();
        long intended = Math.round(initial * b.treasure() + flat);
        return (int) Math.round(intended * b.treasure() + flat);
    }

    public static int maxQuality(String table) {
        return quality(table, DropBoosts.maxed());
    }

    /** Quality the maths assumes, with the boosts that were read: see {@link Settings#lootBoosts} and {@link Settings#forGrade}. */
    static int quality(String table, Settings s) {
        return quality(table, s.lootBoosts(), !s.belowSPlus);
    }

    /** Works out every table's chances in the background, so that opening the first chest doesn't stutter. */
    public static void warmUp(Settings s) {
        // The open chest is also judged as if the unread boosts were at the other end of what they can be.
        Settings other = s.otherBoosts();
        Map<String, Set<Integer>> needed = new HashMap<>();
        for (String table : BASE.keySet()) {
            Set<Integer> qualities = new LinkedHashSet<>(List.of(ChestRolls.floor(table).plainQuality()));
            for (Settings each : other == null ? List.of(s) : List.of(s, other)) {
                qualities.add(quality(table, each));
                qualities.add(quality(table, each.lootBoosts(), false));
            }
            needed.put(table, qualities);
        }
        // Then what a meter does to each drop of the top chests, first to the selected ones: the meter's advice goes by it.
        List<Runnable> meters = new ArrayList<>();
        for (LootTables.Floor f : LootTables.all().values()) {
            int quality = quality(f.table(), s.lootBoosts(), true);
            for (LootItem it : f.items()) {
                if (!it.rngEligible() || !ChestRolls.rolls(f.table(), it.key())) continue;
                Runnable curve = () -> MeterOdds.prepare(f.table(), quality, it.key());
                if (it.key().equals(s.floor(f.id()).rngTarget)) meters.addFirst(curve);
                else meters.add(curve);
            }
        }
        background(() -> {
            needed.forEach((table, qualities) -> qualities.forEach(q -> ChestRolls.chances(table, q)));
            meters.forEach(Runnable::run);
        });
    }

    /**
     * The same for a floor whose meter just changed, because that changes the odds of its chests.
     *
     * @param grade of the run that just ended there, or null when it was something else
     */
    public static void warmUp(Settings any, String floor, String grade) {
        Settings s = any.forGrade(grade == null || grade.equals(S_PLUS));
        Settings.FloorSettings fs = s.floor(floor);
        if (fs.rngPct <= 0 || fs.rngPct >= 100) return;
        String target = fs.rngTarget;
        double weight = MeterOdds.weight(fs.rngPct / 100.0);
        List<Runnable> chests = new ArrayList<>();
        for (LootTables.Floor f : LootTables.tables()) {
            if (!f.id().equals(floor) || !ChestRolls.rolls(f.table(), target)) continue;
            int quality = quality(f.table(), s);
            chests.add(() -> ChestRolls.chances(f.table(), quality, target, weight));
        }
        background(() -> chests.forEach(Runnable::run));
    }

    /** The meters whose odds were asked for, by table and quality. */
    private static final Set<String> METERS = ConcurrentHashMap.newKeySet();

    /** Works out one floor's meter ahead of the others, because its advice waits for it. Asking again does nothing. */
    public static void warmUpMeter(LootTables.Floor f, Settings s) {
        int quality = quality(f.table(), s);
        if (!METERS.add(f.table() + " " + quality)) return;
        background(() -> f.items().stream().filter(LootItem::rngEligible).forEach(it -> MeterOdds.prepare(f.table(), quality, it.key())));
    }

    private static void background(Runnable work) {
        Thread t = new Thread(work, "Tyche-chances");
        t.setDaemon(true);
        t.setPriority(Thread.MIN_PRIORITY);
        t.start();
    }

    /** What to multiply the table's "no bonuses" chance of an item with. */
    static double multiplier(LootTables.Floor floor, LootItem item, int quality) {
        Double plain = ChestRolls.chances(floor.table(), ChestRolls.floor(floor.table()).plainQuality()).get(item.key());
        Double yours = ChestRolls.chances(floor.table(), quality).get(item.key());
        // Dyes are rolled separately and don't depend on quality.
        return plain == null || yours == null ? 1 : yours / plain;
    }
}
