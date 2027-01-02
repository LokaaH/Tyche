package dev.lokaa.tyche.core;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * How a chest's cost adds up when several of its drops add to it, and what the player's own chests say about that. The wiki lists what each
 * one adds and not what they do together. A chest of Lokaa's shows that all of them count: an M5 Obsidian chest with the Shadow Assassin Boots
 * (500,000) and Helmet (1,000,000) asked for 2,500,000 (1 January 2027). So that is the rule until other chests say otherwise. A Necron's
 * Handle, a scroll and the Dark Claymore leave no room for a second costly drop, so their chests can't tell. Saved with what was read in the game.
 */
public final class ChestCosts {

    /**
     * This many chests have to ask for something else before the mod changes a rule. One alone could look like that because the wiki has a
     * drop's cost wrong.
     */
    static final int ENOUGH = 2;
    private static final int REMEMBERED = 30;

    /** Different chests that asked for the dearest drop alone, and for all of them. */
    public int dearestOnly = 0, allTogether = 0;
    /** The last chests that counted, so that looking at one again doesn't count it twice. */
    public List<Integer> counted = new ArrayList<>();

    /** Whether every drop adds to a chest's cost, and not only the dearest one. */
    public boolean addUp() {
        return dearestOnly < ENOUGH || dearestOnly <= allTogether;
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
        int id = Objects.hash(table.table(), all, drops(table, chest).known().stream().map(LootItem::tag).sorted().toList());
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
        Drops drops = drops(table, chest);
        if (drops.unknown()) return null;
        List<LootItem> known = drops.known();
        boolean dearest = fits(chest.shownCost(), table.cost(known, false)), all = fits(chest.shownCost(), table.cost(known, true));
        return dearest == all ? null : all;
    }

    /**
     * What a chest holds that adds to its cost.
     *
     * @param known   the drops that its table has
     * @param unknown whether it holds something else, which may cost something too
     */
    record Drops(List<LootItem> known, boolean unknown) {}

    static Drops drops(LootTables.Floor table, ChestReading chest) {
        List<LootItem> known = new ArrayList<>();
        boolean unknown = false;
        for (ChestReading.ChestItem ci : chest.items()) {
            LootItem it = ChestEvaluator.identify(table, ci);
            String tag = ChestEvaluator.extraTag(ci);
            if (it != null) known.add(it);
            else if (tag == null || !GuaranteedLoot.isEssence(tag) && !GuaranteedLoot.floor(table.table()).shards().contains(tag)) unknown = true;
        }
        return new Drops(known, unknown);
    }

    /** To the coin, because a cheap drop adds little beside a dear one. */
    static boolean same(double shown, double full) {
        return Math.abs(shown - full) <= 1;
    }

    private static boolean fits(double shown, double full) {
        return same(shown, full) || same(shown, full * ChestDiscount.FACTOR);
    }

    /** For /tyche status. */
    public String describe() {
        boolean all = addUp();
        int seen = dearestOnly + allTogether, agree = all ? allTogether : dearestOnly;
        String rule = all ? "every drop adds to it, " : "only the dearest drop adds to it, ";
        if (seen == 0) return rule + "not checked by a chest of yours yet";
        String chests = seen + (seen == 1 ? " chest" : " chests") + " of yours with several costly drops";
        if (agree == 0) return rule + "but not in " + chests + ". One more like that switches the rule";
        return rule + "as in " + agree + " of " + chests;
    }

    void normalise() {
        dearestOnly = Math.max(0, dearestOnly);
        allTogether = Math.max(0, allTogether);
        if (counted == null) counted = new ArrayList<>();
        counted.removeIf(Objects::isNull);
    }
}
