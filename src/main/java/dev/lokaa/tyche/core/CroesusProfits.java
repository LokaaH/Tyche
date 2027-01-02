package dev.lokaa.tyche.core;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.Predicate;

/**
 * What each chest of a run makes, from its Croesus menu. The profit is the one the panel shows once the chest is open: after
 * the first one is claimed, it includes the Dungeon Chest Key that the next one takes.
 *
 * @param rows   every chest, best first, then those without the price of a drop, then the ones that can't be opened
 * @param best   the chest to open, or null when none is worth it, a price is on its way or failed to load, or another chest holds
 *               something without a price that could make it the better one
 * @param second another one that is worth the Dungeon Chest Key it takes, or null. After one was opened that is {@code best}.
 *               {@link Settings#keyMinProfit} is what it has to make on top of the key
 * @param forKey {@code best} or {@code second}, whichever would take a Dungeon Chest Key, or null
 * @param keyUnpriced the profits leave out a key that is due, because it has no price
 * @param doubt  why no chest is named although one makes a profit: the chest with the loot that has no price, or null
 * @param free   the Wood Chest, which costs nothing, when none is worth opening, or null. It isn't when a chest was opened, because
 *               it takes a key then, nor while another one could still turn out to be worth it
 */
public record CroesusProfits(List<Row> rows, Row best, Row second, Row forKey, boolean keyUnpriced, String doubt, Row free) {

    /** A chest and the slot it is in. */
    public record Seen(int slot, ChestReading reading) {}

    /** GONE: not opened, and it can't be anymore, because the run's one chest was another. LOCKED: your class milestone is too low for it. */
    public enum State { KNOWN, LOADING, FAILED, OPENED, GONE, LOCKED }

    /**
     * @param partial something in it isn't counted, because nobody sells it or the mod doesn't know it, so it can make far more than
     *                its profit says
     */
    public record Row(String chest, int slot, State state, double profit, boolean partial) {}

    /**
     * @param loading whether the price of an id is on its way
     * @param failed  whether looking it up failed, which says nothing about its price, unlike nobody selling it
     * @param unchecked whether the week's median that caps an id's price is on its way: see {@link PriceBook#sellOffer}
     */
    public static CroesusProfits of(String floor, List<Seen> chests, Settings s, PriceBook prices,
                                    Predicate<String> loading, Predicate<String> failed, Predicate<String> unchecked) {
        List<Row> rows = new ArrayList<>();
        int opened = (int) chests.stream().filter(c -> c.reading().alreadyOpened()).count();
        // One may have been opened without its item saying so.
        if (chests.stream().anyMatch(c -> !c.reading().alreadyOpened() && c.reading().needsChestKey())) opened = Math.max(opened, 1);
        double key = RunChests.keyPrice(s, prices);
        boolean keyKnown = Double.isFinite(key);
        double keyDue = opened > 0 && keyKnown ? key : 0;
        for (Seen c : chests) {
            String name = c.reading().title();
            LootTables.Floor table = LootTables.chest(floor, name);
            if (c.reading().alreadyOpened()) {
                rows.add(new Row(name, c.slot(), State.OPENED, 0, false));
            } else if (c.reading().tooLow()) {
                rows.add(new Row(name, c.slot(), State.LOCKED, 0, false));
            } else if (table != null) {
                ChestEvaluator.Evaluation ev = ChestEvaluator.evaluate(table, s, prices, c.reading());
                Set<String> counted = ChestEvaluator.countedTags(table, c.reading());
                List<String> unpriced = counted.stream().filter(t -> !s.manualPrices.containsKey(t) && prices.get(t) == null).toList();
                State state = unpriced.stream().anyMatch(failed) ? State.FAILED : unpriced.stream().anyMatch(loading)
                        || counted.stream().anyMatch(unchecked) || shards(table).stream().anyMatch(unchecked) ? State.LOADING : State.KNOWN;
                rows.add(new Row(name, c.slot(), state, ev.net() - keyDue, !ev.unknown().isEmpty()));
            }
        }
        rows.sort(Comparator.comparing(Row::state).thenComparing(Comparator.comparingDouble(Row::profit).reversed()));

        Row best = null, second = null;
        // Any chest could be the best while one of its drops has no price.
        if (rows.stream().noneMatch(r -> r.state() == State.LOADING || r.state() == State.FAILED)) {
            List<Row> open = rows.stream().filter(r -> r.state() == State.KNOWN && r.profit() > 0).toList();
            // One chest is only its price, a second one takes a key too, and there is no third.
            if (opened == 0 && !open.isEmpty()) {
                best = open.get(0);
                if (open.size() > 1 && open.get(1).profit() > key && open.get(1).profit() - key >= s.keyMinProfit) second = open.get(1);
            } else if (opened == 1 && keyKnown && !open.isEmpty() && open.get(0).profit() >= s.keyMinProfit) {
                best = open.get(0);
            }
        }
        // Loot without a price only ever adds to a chest, so it doesn't matter in the one that is the best already.
        Row named = best;
        String doubt = best == null ? null : rows.stream().filter(r -> r.partial() && r != named).map(Row::chest).findFirst().orElse(null);
        if (doubt != null) best = second = null;
        Row free = null;
        if (opened == 0 && named == null && rows.stream().allMatch(r -> r.state() == State.LOCKED || r.state() == State.KNOWN && (isWood(r) || !r.partial()))) {
            free = rows.stream().filter(r -> isWood(r) && r.state() == State.KNOWN).findFirst().orElse(null);
        }
        return new CroesusProfits(List.copyOf(rows), best, second, opened == 0 ? second : best,
                opened > 0 && !keyKnown && rows.stream().anyMatch(r -> r.state() == State.KNOWN), doubt, free);
    }

    /** Whether your class milestone is too low for every chest of the run. */
    public boolean tooLow() {
        return !rows.isEmpty() && rows.stream().allMatch(r -> r.state() == State.LOCKED);
    }

    private static boolean isWood(Row row) {
        return row.chest().equals("Wood");
    }

    /** Ids of everything in these chests, to look their prices up. */
    public static Set<String> tags(String floor, Collection<Seen> chests) {
        Set<String> tags = new TreeSet<>();
        for (Seen c : chests) {
            LootTables.Floor table = LootTables.chest(floor, c.reading().title());
            if (table == null || !c.reading().canOpen()) continue;
            tags.addAll(ChestEvaluator.countedTags(table, c.reading()));
            tags.addAll(shards(table));
        }
        return tags;
    }

    private static List<String> shards(LootTables.Floor table) {
        return GuaranteedLoot.floor(table.table()).shards();
    }

    /**
     * Whether nothing says what an item counted at 0 is worth. On the Bazaar 0 is an answer: nobody pays for it, as for
     * many of the cheapest books.
     */
    static boolean unsold(String tag, Settings s, PriceBook prices) {
        PriceBook.Entry e = prices.get(tag);
        return !s.manualPrices.containsKey(tag) && (e == null || e.market() != LootItem.Market.BZ);
    }
}
