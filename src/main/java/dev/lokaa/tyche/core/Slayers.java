package dev.lokaa.tyche.core;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * The slayers, with what their bosses drop, from {@link LootData}. A boss rolls every drop on its own, so unlike in a reward chest none
 * takes the place of another.
 */
public final class Slayers {

    private Slayers() {}

    /** The Vampire's drop that can't be sold, but that {@link Settings#preferBurger} goes for. It is among the {@link Slayer#unsold}. */
    public static final String BURGER = "McGrubber's Burger";

    /**
     * @param item    {@link LootItem#baseWeight} is the chance from the tier where it is highest
     * @param sold    what its price is that of: the same, or for a drop that can't be sold, the item it crafts
     * @param level   the Slayer Level it takes, 0 for none
     * @param chances by tier, in percent and without Magic Find, 0 where the boss doesn't drop it
     * @param amounts by tier, how many drop at once on average
     * @param needed  Slayer XP that fills the meter for it
     */
    public record Drop(LootItem item, LootItem sold, int level, List<Double> chances, List<Double> amounts, int needed) {}

    /**
     * @param id        its name in Hypixel's /rng command in upper case, and the key of its meter in the saved states
     * @param boss      the boss's name, without its tier
     * @param xp        by tier, what a boss puts in the RNG meter, 0 for the tiers that don't
     * @param xpPerDrop a drop needs this much for each time it takes on average
     * @param unsold    names of the drops that can't be sold and craft nothing that can, so the mod has no value for them, with the Slayer XP that fills the meter for each
     * @param meter     the same drops as a table, as the RNG meter's classes take it
     */
    public record Slayer(String id, String boss, List<Integer> xp, int xpPerDrop, List<Drop> drops, Map<String, Integer> unsold, LootTables.Floor meter) {

        /** "Zombie". */
        public String type() {
            return meter.name().substring(0, meter.name().indexOf(' '));
        }

        public int topTier() {
            return xp.size();
        }

        /** The Slayer XP a boss of this tier puts in the meter. */
        public int xp(int tier) {
            return tier < 1 || tier > xp.size() ? 0 : xp.get(tier - 1);
        }

        /** The tier to count with: the one last killed that fills the meter, else the highest. */
        public int tier(RngMeterState st) {
            return xp(st.tier) > 0 ? st.tier : topTier();
        }

        public Drop drop(String key) {
            for (Drop d : drops) if (d.item().key().equals(key)) return d;
            return null;
        }
    }

    private static final Map<String, Slayer> ALL = new LinkedHashMap<>();
    /** The drops that count as something else than themselves. */
    private static final List<Drop> CRAFTING = new ArrayList<>();

    static {
        for (Slayer s : LootData.BUNDLED.slayers()) {
            ALL.put(s.id(), s);
            for (Drop d : s.drops()) if (d.sold() != d.item()) CRAFTING.add(d);
        }
    }

    public static Collection<Slayer> all() {
        return Collections.unmodifiableCollection(ALL.values());
    }

    /** By "ZOMBIE" in any case, or null. */
    public static Slayer of(String id) {
        return id == null ? null : ALL.get(id.toUpperCase(Locale.ROOT));
    }

    /** By "Zombie Slayer" or "Revenant Horror", or null. */
    static Slayer named(String name) {
        for (Slayer s : ALL.values()) if (s.meter().name().equalsIgnoreCase(name) || s.boss().equalsIgnoreCase(name)) return s;
        return null;
    }

    /** What a meter's drop counts as: itself, or for one that can't be sold, what it crafts. Anything that asks for its price has to ask for this. */
    public static LootItem sold(LootItem it) {
        for (Drop d : CRAFTING) if (d.item().equals(it)) return d.sold();
        return it;
    }

    /** What fills a meter: "run" for a floor's, "boss" for a slayer's. */
    public static String unit(String meter) {
        return of(meter) == null ? "run" : "boss";
    }

    /** "1 run", "3 bosses". */
    public static String count(int n, String meter) {
        return n + " " + unit(meter) + (n == 1 ? "" : of(meter) == null ? "s" : "es");
    }

    /** The meter's name where there is little room: "M7" or "Zombie". */
    public static String label(LootTables.Floor meter) {
        Slayer s = of(meter.id());
        return s == null ? meter.id() : s.type();
    }
}
