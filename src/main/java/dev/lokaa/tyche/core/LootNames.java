package dev.lokaa.tyche.core;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;

/** The names of everything in the mod's loot tables by SkyBlock id, to find an item by when setting its price. */
public final class LootNames {

    private LootNames() {}

    private static final Map<String, String> NAMES = new TreeMap<>();

    static {
        for (LootTables.Floor f : LootTables.tables()) for (LootItem it : f.items()) NAMES.putIfAbsent(it.tag(), it.name());
        for (KuudraTables.Tier t : KuudraTables.all().values()) {
            for (KuudraTables.SlotItem it : t.slot1()) NAMES.putIfAbsent(it.tag(), it.name());
            for (KuudraTables.SlotItem it : t.slot2()) NAMES.putIfAbsent(it.tag(), it.name());
            for (KuudraTables.SlotItem it : t.dyes()) NAMES.putIfAbsent(it.tag(), it.name());
        }
        for (Slayers.Slayer s : Slayers.all()) for (LootItem it : s.meter().items()) NAMES.putIfAbsent(it.tag(), it.name());
        NAMES.put(RunChests.KEY, "Dungeon Chest Key");
        NAMES.put(KuudraKey.MYCELIUM, "Enchanted Mycelium");
        NAMES.put(KuudraKey.RED_SAND, "Enchanted Red Sand");
        NAMES.put(KuudraKey.STAR, "Nether Star");
    }

    /** The item's name, or one made from its id: "Necron handle" for NECRON_HANDLE. */
    public static String of(String tag) {
        String name = NAMES.get(tag);
        return name != null ? name : SettingInfo.words(tag);
    }

    /**
     * Ids of the items whose name or id has every word of this, those whose name starts with it first. Something that could be
     * the id of another item comes last.
     */
    public static List<String> find(String query, int most) {
        String q = query.trim().toLowerCase(Locale.ROOT);
        if (q.length() < 2) return List.of();
        List<String> starts = new ArrayList<>(), others = new ArrayList<>();
        String[] words = q.replace("'", "").split("\\s+");
        for (Map.Entry<String, String> e : NAMES.entrySet()) {
            String name = e.getValue().toLowerCase(Locale.ROOT), text = name.replace("'", "") + " " + e.getKey().toLowerCase(Locale.ROOT);
            boolean all = true;
            for (String w : words) all &= text.contains(w);
            if (all) (name.startsWith(q) ? starts : others).add(e.getKey());
        }
        starts.addAll(others);
        List<String> out = new ArrayList<>(starts.subList(0, Math.min(most, starts.size())));
        String id = q.toUpperCase(Locale.ROOT);
        if (id.matches("[A-Z0-9_]{3,64}") && id.contains("_") && !out.contains(id) && out.size() < most) out.add(id);
        return out;
    }
}
