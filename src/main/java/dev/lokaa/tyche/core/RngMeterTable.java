package dev.lokaa.tyche.core;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Dungeon score each RNG meter drop needs, per floor, keyed by the SkyBlock id used for prices.
 *
 * <p>Worked out from the weights in the loot files by the wiki's formula: 300 points for each draw that the drop takes on average, so 300 times
 * the weight of everything in the floor's top chest over the drop's own. It gives what the NotEnoughUpdates item repo lists, except where the
 * loot changed since. On M4 that list still had the Spirit Mask at 22,200, and Hypixel's menu says 87,900 (Lokaa, 28 December 2026).
 *
 * <p>A slayer's drops are here too, by {@link Slayers.Slayer#id}, with the Slayer XP they need. Those that can't be sold go by their name.
 *
 * <p>These are only the starting values: the number shown in the player's own RNG meter menu replaces them once it has been seen.
 */
public final class RngMeterTable {

    private RngMeterTable() {}

    /** Dyes have a roll of their own. This is from the NotEnoughUpdates item repo, for both that a floor's meter has. */
    private static final int DYE = 1_000_000;

    /** Rolled, but neither the wiki's meter menus nor the NotEnoughUpdates repo have them. The mod takes them in once a player's menu shows one. */
    private static final Set<String> NOT_OFFERED = Set.of("SHARD_WITHER", "ENCHANTMENT_GIANT_KILLER_7");

    private static final Map<String, Map<String, Integer>> REQUIRED = new HashMap<>();

    static {
        for (LootData.Chest c : LootData.BUNDLED.chests()) {
            if (!c.top()) continue;
            long total = c.essenceWeight() + c.drops().stream().mapToLong(LootData.Drop::weight).sum();
            Map<String, Integer> scores = new LinkedHashMap<>();
            for (LootData.Drop d : c.drops()) {
                String tag = d.item().id();
                if (!NOT_OFFERED.contains(tag)) scores.put(tag, d.rolled() ? (int) (300 * total / d.weight()) : DYE);
            }
            REQUIRED.put(c.floor(), scores);
        }
        for (Slayers.Slayer s : Slayers.all()) {
            Map<String, Integer> xp = new LinkedHashMap<>();
            for (Slayers.Drop d : s.drops()) xp.put(d.item().tag(), d.needed());
            xp.putAll(s.unsold());
            REQUIRED.put(s.id(), xp);
        }
    }

    /** What has an RNG meter: a floor with the table of its top chest, or a slayer. Null for anything else. */
    public static LootTables.Floor meter(String id) {
        Slayers.Slayer s = Slayers.of(id);
        return s == null ? LootTables.floor(id) : s.meter();
    }

    /** Every meter, the floors' first. */
    public static List<LootTables.Floor> meters() {
        List<LootTables.Floor> out = new ArrayList<>(LootTables.all().values());
        for (Slayers.Slayer s : Slayers.all()) out.add(s.meter());
        return out;
    }

    /** Every meter drop of a floor with the score it needs. */
    public static Map<String, Integer> floor(String floorId) {
        return REQUIRED.getOrDefault(floorId, Map.of());
    }
}
