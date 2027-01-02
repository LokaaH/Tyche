package dev.lokaa.tyche.core;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;

/**
 * The lifetime statistics of a tracker, and what is needed to go on with the current run. The dungeon one's are saved in
 * config/tyche-tracker.json, and Kuudra's for each profile in {@link KuudraTracker.Store}.
 */
public final class TrackerStats {

    /** Where a chest counts when nothing said which floor it is from. It is in All Floors only. */
    public static final String UNKNOWN = "UNKNOWN";

    /** What was counted on one floor, or in one Kuudra tier. Coins are as they were priced at the time. */
    public static final class Bucket {
        public int runs, chests, rerolls;
        /** How many of the chests were Kuudra's Paid Chest. Null in dungeons. */
        public Integer paid;
        /** Loot after tax, sold with sell offers, what opening the chests cost, and the Kismet Feathers and Kuudra's Wheels of Fate used. */
        public double loot, costs, kismets, wheels;
        /**
         * What insta-selling adds to {@link #loot}, which is mostly less than 0. What was counted before the mod kept both ways has
         * nothing in it, so that part of the sum stays as it was, whichever way it was sold.
         */
        public double instaLoot;
        /** Things that count but have no price, so that the profit isn't complete. */
        public int missing;

        /** Counts the loot in it as insta-sold. Only for a view, never for the sums that are saved. */
        void instaSold() {
            loot += instaLoot;
            instaLoot = 0;
        }

        public double profit() {
            return loot - costs - kismets - wheels;
        }

        /** The profit to show, as "+2.10M", with a star when something isn't in it. {@link #leftOut} explains the star. */
        public String profitText() {
            return KismetCalculator.fmtCoins(profit(), true) + (missing > 0 ? "*" : "");
        }

        /** The line to show under a profit with a star, or null when nothing is missing. */
        public String leftOut() {
            return missing == 0 ? null : String.format(Locale.ROOT, "* Leaves out %,d %s", missing, missing == 1 ? "thing" : "things");
        }

        /** Whether any Kismet was used, also one whose price is still missing. */
        public boolean usedKismets() {
            return rerolls > 0 || kismets > 0;
        }

        void add(Bucket b) {
            runs += b.runs;
            chests += b.chests;
            rerolls += b.rerolls;
            if (b.paid != null) paid = (paid == null ? 0 : paid) + b.paid;
            loot += b.loot;
            costs += b.costs;
            kismets += b.kismets;
            wheels += b.wheels;
            missing += b.missing;
            instaLoot += b.instaLoot;
        }

        private boolean valid() {
            return runs >= 0 && chests >= 0 && rerolls >= 0 && missing >= 0 && Double.isFinite(instaLoot) && (paid == null || paid >= 0)
                    && Double.isFinite(loot) && Double.isFinite(costs) && Double.isFinite(kismets) && Double.isFinite(wheels);
        }
    }

    public static final class Totals {
        public Map<String, Bucket> floors = new TreeMap<>();

        Bucket bucket(String floor) {
            return floors.computeIfAbsent(floor, k -> new Bucket());
        }

        void add(Totals other) {
            other.floors.forEach((floor, b) -> bucket(floor).add(b));
        }

        /** @param ids the floors to add up, or null for everything */
        public Bucket view(Set<String> ids) {
            Bucket out = new Bucket();
            for (Map.Entry<String, Bucket> e : floors.entrySet()) {
                if (ids == null || ids.contains(e.getKey())) out.add(e.getValue());
            }
            return out;
        }
    }

    /** What is counted. A version from before one of these leaves out what waits for its price. */
    enum Kind { LOOT, KEY, KISMET, WHEEL }

    /** Something that was counted before its price had loaded. */
    static final class Pending {
        long at;
        String floor;
        Kind kind;
        String tag;
        double count;
        /** Whether it is part of the session's statistics too. */
        transient boolean session;
        /** Lifetime was reset since. */
        boolean sessionOnly;
    }

    /** A run in the dungeon, or one run's chests at Croesus. */
    static final class Run {
        String floor;
        String server;
        /** Its summary was in chat. */
        boolean ended;
        /** Whether it is in the lifetime runs, and in the session's. */
        boolean counted;
        transient boolean countedInSession;
        transient boolean croesus;
        Set<String> bought = new HashSet<>();
        /** Kismets by chat, whether the feather was seen changing to "already rerolled", and how many of them are counted. */
        int chatRerolls;
        boolean sawFeather, sawRerolled;
        int countedRerolls;

        boolean untouched() {
            return bought.isEmpty() && countedRerolls == 0;
        }
    }

    public int version = 1;
    public Totals lifetime = new Totals();
    List<Pending> pending = new ArrayList<>();
    Run run = null;

    /** Puts a loaded file in order. Throws when its numbers can't be right, so that the file is kept aside. */
    public TrackerStats check() {
        if (lifetime == null || lifetime.floors == null) throw new IllegalStateException("no lifetime statistics in it");
        for (Bucket b : lifetime.floors.values()) if (b == null || !b.valid()) throw new IllegalStateException("impossible statistics");
        if (pending == null) pending = new ArrayList<>();
        pending.removeIf(p -> p == null || p.floor == null || p.kind == null || p.tag == null || !(p.count > 0));
        if (run != null) {
            if (run.bought == null) run.bought = new HashSet<>();
            run.bought.removeIf(Objects::isNull);
        }
        return this;
    }
}
