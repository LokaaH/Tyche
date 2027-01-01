package dev.lokaa.tyche.core;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Stream;

/**
 * Loot tables for every reward chest of every Catacombs floor, from {@link LootData}. Only the drops that the "M4 / M6 / M7 Kismet
 * Feather Profit Calculator" page had say what they usually go for. All of them count at live Bazaar and Auction House prices.
 */
public final class LootTables {

    /**
     * What one kind of chest on one floor can hold.
     *
     * @param id        the floor, e.g. "F6"
     * @param table     names this table alone: the floor's id for its top chest, "F6_OBSIDIAN" for another one
     * @param chestName the chest's name in {@link ChestDetector}, from "Wood" to "Bedrock"
     */
    public record Floor(String id, String table, String name, String chestName, String defaultRngTarget,
                        List<LootItem> items) {

        public LootItem item(String key) {
            for (LootItem it : items) if (it.key().equals(key)) return it;
            return null;
        }

        /** Ids of every drop that can be sold. */
        public List<String> soldTags() {
            List<String> out = new ArrayList<>();
            for (LootItem it : items) if (it.market() != LootItem.Market.NONE) out.add(it.tag());
            return out;
        }

        /** The same when only the dearest drop counts and the others add nothing. */
        double cost(List<LootItem> drops) {
            return cost(drops, false);
        }

        /**
         * What a chest with these table drops costs, before Paul's discount.
         *
         * @param addUp whether every drop adds its part, and not only the dearest one: see {@link ChestCosts}
         */
        double cost(List<LootItem> drops, boolean addUp) {
            // Every item's cost includes the chest's base cost, which the cheapest ones don't add to.
            double base = items.stream().mapToDouble(LootItem::chestCost).min().orElse(0);
            return addUp ? base + drops.stream().mapToDouble(it -> it.chestCost() - base).sum()
                    : drops.stream().mapToDouble(LootItem::chestCost).reduce(base, Math::max);
        }
    }

    /** The top chests, by floor. */
    private static final Map<String, Floor> FLOORS = new LinkedHashMap<>();
    /** The other chests, by {@link Floor#table}. */
    private static final Map<String, Floor> LOWER = new LinkedHashMap<>();

    private static final List<Floor> TABLES;

    static {
        register(LootData.BUNDLED, FLOORS, LOWER);
        TABLES = Stream.concat(FLOORS.values().stream(), LOWER.values().stream()).toList();
    }

    /** Leaves out a floor whose top chest is missing, because that has the RNG meter target of them all. */
    static void register(LootData data, Map<String, Floor> top, Map<String, Floor> lower) {
        for (LootData.Chest c : data.chests()) {
            if (!c.top()) continue;
            String name = (c.floor().startsWith("M") ? "Master Mode Floor " : "Floor ") + c.floor().charAt(1);
            top.put(c.floor(), new Floor(c.floor(), c.table(), name, c.name(), c.meterDrop(), items(c)));
        }
        for (LootData.Chest c : data.chests()) {
            if (c.top() || !top.containsKey(c.floor())) continue;
            Floor best = top.get(c.floor());
            lower.put(c.table(), new Floor(c.floor(), c.table(), best.name(), c.name(), best.defaultRngTarget(), items(c)));
        }
    }

    private static List<LootItem> items(LootData.Chest c) {
        return c.drops().stream().map(d -> new LootItem(d.key(), d.item().name(), d.item().id(), d.item().market(), d.cost(), d.chance(),
                d.maxChance() / d.chance(), d.usualPrice(), d.item().aliases())).toList();
    }

    /** Every table by its chest's name, in the order of {@link #tables}. */
    private static final Map<String, List<Floor>> BY_CHEST = new HashMap<>();

    static {
        for (Floor f : tables()) BY_CHEST.computeIfAbsent(f.chestName(), k -> new ArrayList<>()).add(f);
    }

    /** The tables of all floors' chests with this name. */
    static List<Floor> named(String chestName) {
        return Collections.unmodifiableList(BY_CHEST.getOrDefault(chestName, List.of()));
    }

    private LootTables() {}

    public static Floor floor(String id) {
        return id == null ? null : FLOORS.get(id.toUpperCase());
    }

    /** Every floor, with the table of its top chest. */
    public static Map<String, Floor> all() {
        return Collections.unmodifiableMap(FLOORS);
    }

    /** Every table: the top chest of each floor, then the chests below them. */
    public static List<Floor> tables() {
        return TABLES;
    }

    /** The table of a floor's chest, by its name from {@link ChestDetector}, or null when the floor has no such chest. */
    public static Floor chest(String id, String chestName) {
        Floor top = floor(id);
        if (top == null || top.chestName().equals(chestName)) return top;
        return LOWER.get(top.id() + "_" + chestName.toUpperCase(Locale.ROOT));
    }
}
