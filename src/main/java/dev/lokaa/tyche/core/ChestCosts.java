package dev.lokaa.tyche.core;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * What the player's own chests say about how a chest's cost adds up when several of its drops add to it. The wiki lists what each one adds
 * and not what they do together, so until chests say otherwise only the dearest one counts. Saved with what was read in the game.
 */
public final class ChestCosts {

    /** This many chests have to ask for all of their drops before the mod believes it. One could be a drop that was read wrong. */
    static final int ENOUGH = 2;
    private static final int REMEMBERED = 30;

    /** Different chests that asked for the dearest drop alone, and for all of them. */
    public int dearestOnly = 0, allTogether = 0;
    /** The last chests that counted, so that looking at one again doesn't count it twice. */
    public List<Integer> counted = new ArrayList<>();

    /** Whether every drop adds to a chest's cost, and not only the dearest one. */
    public boolean addUp() {
        return allTogether >= ENOUGH && allTogether > dearestOnly;
    }

    /**
     * An unopened chest with its cost.
     *
     * @return whether it said something new
     */
    public boolean see(LootTables.Floor table, ChestReading chest) {
        Boolean all = all(table, chest);
        if (all == null) return false;
        // Croesus and the open chest may word, order or list the same loot differently, so a chest is known by its drops from the table.
        int id = Objects.hash(table.table(), all, drops(table, chest).stream().map(LootItem::tag).sorted().toList());
        if (counted.contains(id)) return false;
        counted.add(id);
        if (counted.size() > REMEMBERED) counted.removeFirst();
        if (all) allTogether++;
        else dearestOnly++;
        return true;
    }

    /**
     * Whether this chest asks for all of its drops, or null when it can't tell: with fewer than two that add something, with loot that isn't
     * in its table, or with a cost that fits neither rule or, because of Mayor Paul's discount, both.
     */
    static Boolean all(LootTables.Floor table, ChestReading chest) {
        if (table == null || chest.shownCost() == null || chest.shownCost() <= 0) return null;
        List<LootItem> known = drops(table, chest);
        if (known == null) return null;
        boolean dearest = fits(chest.shownCost(), table.cost(known, false)), all = fits(chest.shownCost(), table.cost(known, true));
        return dearest == all ? null : all;
    }

    /** The chest's drops that its table has, or null when it holds something unknown, which may cost something too. */
    private static List<LootItem> drops(LootTables.Floor table, ChestReading chest) {
        List<LootItem> known = new ArrayList<>();
        for (ChestReading.ChestItem ci : chest.items()) {
            LootItem it = ChestEvaluator.identify(table, ci);
            String tag = ChestEvaluator.extraTag(ci);
            if (it != null) known.add(it);
            else if (tag == null || !GuaranteedLoot.isEssence(tag) && !GuaranteedLoot.floor(table.table()).shards().contains(tag)) return null;
        }
        return known;
    }

    private static boolean fits(double shown, double full) {
        return ChestDiscount.near(shown, full) || ChestDiscount.near(shown, full * ChestDiscount.FACTOR);
    }

    /** For /tyche status. */
    public String describe() {
        int seen = dearestOnly + allTogether;
        if (seen == 0) return "base and the dearest drop, not checked by a chest of yours yet";
        return (addUp() ? "base and every drop, " + allTogether : "base and the dearest drop, " + dearestOnly) + " of " + seen + (seen == 1 ? " chest" : " chests") + " that can tell say so";
    }

    void normalise() {
        dearestOnly = Math.max(0, dearestOnly);
        allTogether = Math.max(0, allTogether);
        if (counted == null) counted = new ArrayList<>();
        counted.removeIf(Objects::isNull);
    }
}
