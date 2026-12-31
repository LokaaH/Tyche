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
        /** Loot after tax, sold with sell offers, what opening the chests cost, and the Kismet Feathers used. */
        public double loot, costs, kismets;
        /**
         * What insta-selling adds to {@link #loot} and to {@link #gained}, which is mostly less than 0. What was counted before
         * the mod kept both ways has nothing in it, so that part of the sums stays as it was, whichever way it was sold.
         */
        public double instaLoot, instaGained;
        /** Things that count but have no price, so that the profit isn't complete. */
        public int missing;
        /** Rerolls whose chest was seen before and after with every price known, and what they gained in all, with their Kismets taken off. */
        public int judged;
        public double gained;

        /** Counts the loot in it as insta-sold. Only for a view, never for the sums that are saved. */
        void instaSold() {
            loot += instaLoot;
            gained += instaGained;
            instaLoot = instaGained = 0;
        }

        public double profit() {
            return loot - costs - kismets;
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

        /** The rerolls that {@link #gained} is of, as "12 rerolls", or "9 of 12 rerolls" when some couldn't be judged. */
        public String judgedText() {
            return String.format(Locale.ROOT, judged < rerolls ? "%,d of %,d %s" : "%1$,d %3$s", judged, rerolls, Math.max(judged, rerolls) == 1 ? "reroll" : "rerolls");
        }

        /** {@link #gained} for the tracker, with a star when some rerolls aren't in it. It is short, so that its line never widens the tracker. */
        public String gainedText() {
            double abs = Math.abs(gained);
            String coins = abs >= 99_995_000 && abs < 999_950_000 ? String.format(Locale.ROOT, "%+.1fM", gained / 1e6) : KismetCalculator.fmtCoins(gained, true);
            return coins + (judged < rerolls ? "*" : "");
        }

        void add(Bucket b) {
            runs += b.runs;
            chests += b.chests;
            rerolls += b.rerolls;
            if (b.paid != null) paid = (paid == null ? 0 : paid) + b.paid;
            loot += b.loot;
            costs += b.costs;
            kismets += b.kismets;
            missing += b.missing;
            judged += b.judged;
            gained += b.gained;
            instaLoot += b.instaLoot;
            instaGained += b.instaGained;
        }

        private boolean valid() {
            return runs >= 0 && chests >= 0 && rerolls >= 0 && missing >= 0 && judged >= 0 && Double.isFinite(gained) && Double.isFinite(instaLoot) && Double.isFinite(instaGained) && (paid == null || paid >= 0)
                    && Double.isFinite(loot) && Double.isFinite(costs) && Double.isFinite(kismets);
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

    enum Kind { LOOT, KEY, KISMET }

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

    /** Some of one thing in a chest. */
    record Part(Kind kind, String tag, double count) {}

    /** What a chest held and cost at one moment: its loot, a key if it takes one, and coins. */
    record Side(List<Part> parts, double coins) {
        private boolean valid() {
            return parts != null && Double.isFinite(coins) && parts.stream().allMatch(p -> p != null && p.kind != null && p.tag != null && p.count > 0);
        }
    }

    /** A reroll whose chest was seen before and after, until everything in both has a price. */
    static final class Swap {
        long at;
        String floor;
        Side before, after;
        /** What the run offered instead of that chest: Kuudra's Free Chest. Null for nothing. */
        Side instead;
        /** As in {@link Pending}. */
        transient boolean session;
        boolean sessionOnly;
    }

    /** A run in the dungeon, or one run's chests at Croesus. */
    static final class Run {
        String floor;
        /** What the Free Chest of a Kuudra run held when last seen, or null. */
        transient ChestReading free;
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
    List<Swap> swaps = new ArrayList<>();
    Run run = null;

    /** Puts a loaded file in order. Throws when its numbers can't be right, so that the file is kept aside. */
    public TrackerStats check() {
        if (lifetime == null || lifetime.floors == null) throw new IllegalStateException("no lifetime statistics in it");
        for (Bucket b : lifetime.floors.values()) if (b == null || !b.valid()) throw new IllegalStateException("impossible statistics");
        if (pending == null) pending = new ArrayList<>();
        pending.removeIf(p -> p == null || p.floor == null || p.kind == null || p.tag == null || !(p.count > 0));
        if (swaps == null) swaps = new ArrayList<>();
        swaps.removeIf(s -> s == null || s.floor == null || s.before == null || s.after == null || !s.before.valid() || !s.after.valid() || s.instead != null && !s.instead.valid());
        if (run != null) {
            if (run.bought == null) run.bought = new HashSet<>();
            run.bought.removeIf(Objects::isNull);
        }
        return this;
    }
}
