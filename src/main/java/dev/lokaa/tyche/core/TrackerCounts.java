package dev.lokaa.tyche.core;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.LongSupplier;

import dev.lokaa.tyche.core.TrackerPrices.Coins;
import dev.lokaa.tyche.core.TrackerStats.Bucket;
import dev.lokaa.tyche.core.TrackerStats.Kind;
import dev.lokaa.tyche.core.TrackerStats.Pending;
import dev.lokaa.tyche.core.TrackerStats.Run;
import dev.lokaa.tyche.core.TrackerStats.Side;
import dev.lokaa.tyche.core.TrackerStats.Swap;
import dev.lokaa.tyche.core.TrackerStats.Totals;

/**
 * The sums of a tracker, for the session and for all time. Coins are counted at the price of the moment, loot at what a sell offer and at
 * what an insta-sell makes, so that the sums can follow the player's choice between the two. What has no price yet counts as
 * missing, and gets one as soon as it has loaded.
 */
final class TrackerCounts {

    /** How long something without a price waits for one. After that nothing on the market is likely to have it. */
    static final long PRICE_WAIT_MS = 24 * 60 * 60_000L;
    /** For how much of that prices are loaded just for it. Nobody may be selling the thing. */
    static final long ASK_MS = 30 * 60_000L;

    /** What one of something counts at now, or null while it has no real price. */
    interface Prices {
        Coins unit(Kind kind, String tag);
    }

    private final TrackerStats stats;
    private final Prices prices;
    private final LongSupplier clock;
    /** Saves the lifetime statistics. */
    private final Runnable save;
    private Totals session = new Totals();

    TrackerCounts(TrackerStats stats, Prices prices, LongSupplier clock, Runnable save) {
        this.stats = stats;
        this.prices = prices;
        this.clock = clock;
        this.save = save;
    }

    /**
     * @param ids  the floors or tiers to add up, or null for everything
     * @param sell how the player sells loot now, which all of it counts by
     */
    Bucket view(Settings.TrackerPeriod period, Set<String> ids, Settings.SellMode sell) {
        Bucket out = (period == Settings.TrackerPeriod.SESSION ? session : stats.lifetime).view(ids);
        if (sell == Settings.SellMode.INSTA_SELL) out.instaSold();
        return out;
    }

    /** All floors or tiers of the session and all time together, to tell what could be in any view of it. */
    Bucket everything() {
        Bucket out = stats.lifetime.view(null);
        out.add(session.view(null));
        return out;
    }

    /** What a floor or tier has in all time and in this session. */
    List<Bucket> buckets(String key) {
        return List.of(stats.lifetime.bucket(key), session.bucket(key));
    }

    /**
     * Counts a run, once.
     *
     * @param counts false for one that was counted before the tracker knew it, which only has to be remembered
     */
    void run(Run run, String key, boolean counts) {
        if (!run.counted && counts) stats.lifetime.bucket(key).runs++;
        if (!run.countedInSession && counts) session.bucket(key).runs++;
        run.counted = run.countedInSession = true;
    }

    void missing(String key) {
        for (Bucket b : buckets(key)) b.missing++;
    }

    private static void add(Bucket b, Kind kind, Coins unit, double count) {
        switch (kind) {
            case LOOT -> {
                b.loot += unit.offer() * count;
                b.instaLoot += (unit.insta() - unit.offer()) * count;
            }
            case KEY -> b.costs += unit.offer() * count;
            case KISMET -> b.kismets += unit.offer() * count;
        }
    }

    void count(String key, Kind kind, String tag, double count) {
        Coins unit = prices.unit(kind, tag);
        if (unit != null) {
            for (Bucket b : buckets(key)) add(b, kind, unit, count);
            return;
        }
        missing(key);
        Pending p = new Pending();
        p.at = clock.getAsLong();
        p.floor = key;
        p.kind = kind;
        p.tag = tag;
        p.count = count;
        p.session = true;
        stats.pending.add(p);
    }

    /**
     * The Archfiend Helmet doubled or deleted loot that was counted a moment ago.
     *
     * @param since no loot counted before then is meant
     */
    void again(String key, String tag, double count, boolean doubled, long since) {
        for (Pending p : stats.pending) {
            if (p.kind != Kind.LOOT || p.at < since || p.count != count || !p.tag.equals(tag) || !p.floor.equals(key)) continue;
            if (doubled) {
                p.count *= 2;
                return;
            }
            stats.pending.remove(p);
            for (Bucket b : of(p.floor, p.session, p.sessionOnly)) b.missing = Math.max(0, b.missing - 1);
            return;
        }
        Coins unit = prices.unit(Kind.LOOT, tag);
        if (unit == null) missing(key);
        else for (Bucket b : buckets(key)) add(b, Kind.LOOT, unit, doubled ? count : -count);
    }

    /**
     * Counts what a reroll gained: what the chest makes after it, less what it made before and the Kismet. A chest that loses coins counts
     * as 0 on both sides, because you can leave it closed, and one that makes less than what you could take instead counts as that. It waits until everything has a price, and is never judged if something gets none.
     *
     * @param instead what the run offered in place of the chest, or null for nothing
     */
    void swap(String key, Side before, Side after, Side instead) {
        Swap s = new Swap();
        s.at = clock.getAsLong();
        s.floor = key;
        s.before = before;
        s.after = after;
        s.instead = instead;
        s.session = true;
        if (!judge(s)) stats.swaps.add(s);
        save.run();
    }

    private boolean judge(Swap s) {
        Coins kismet = prices.unit(Kind.KISMET, TrackerPrices.KISMET), other = s.instead == null ? new Coins(0, 0) : makes(s.instead, new Coins(0, 0));
        if (kismet == null || other == null) return false;
        Coins before = makes(s.before, other), after = makes(s.after, other);
        if (before == null || after == null) return false;
        for (Bucket b : of(s.floor, s.session, s.sessionOnly)) {
            b.judged++;
            b.gained += after.offer() - before.offer() - kismet.offer();
            b.instaGained += after.insta() - before.insta() - (after.offer() - before.offer());
        }
        return true;
    }

    /** What opening the chest would make, at least {@code least}, or null while something has no price. */
    private Coins makes(Side side, Coins least) {
        double offer = -side.coins(), insta = offer;
        for (TrackerStats.Part p : side.parts()) {
            Coins unit = prices.unit(p.kind(), p.tag());
            if (unit == null) return null;
            double count = p.kind() == Kind.LOOT ? p.count() : -p.count();
            offer += unit.offer() * count;
            insta += unit.insta() * count;
        }
        return new Coins(Math.max(least.offer(), offer), Math.max(least.insta(), insta));
    }

    /** The sums that something counted earlier is still in. */
    private List<Bucket> of(String floor, boolean inSession, boolean sessionOnly) {
        List<Bucket> in = new ArrayList<>();
        if (!sessionOnly) in.add(stats.lifetime.bucket(floor));
        if (inSession) in.add(session.bucket(floor));
        return in;
    }

    /** Fills in prices that have loaded since. What already has one keeps it. */
    void fillPrices() {
        if (stats.pending.isEmpty() && stats.swaps.isEmpty()) return;
        boolean judged = stats.swaps.removeIf(s -> clock.getAsLong() - s.at > PRICE_WAIT_MS || judge(s));
        boolean changed = stats.pending.removeIf(p -> {
            boolean late = clock.getAsLong() - p.at > PRICE_WAIT_MS;
            Coins unit = late ? null : prices.unit(p.kind, p.tag);
            if (unit == null) return late; // it stays missing
            for (Bucket b : of(p.floor, p.session, p.sessionOnly)) {
                add(b, p.kind, unit, p.count);
                b.missing = Math.max(0, b.missing - 1);
            }
            return true;
        });
        if (changed || judged) save.run();
    }

    /** Whether something waits for a price that is worth asking for. */
    boolean waiting() {
        long now = clock.getAsLong();
        return stats.pending.stream().anyMatch(p -> now - p.at <= ASK_MS) || stats.swaps.stream().anyMatch(s -> now - s.at <= ASK_MS);
    }

    /** The ids of the loot that waits for a price. */
    Set<String> waitingLoot() {
        Set<String> tags = new TreeSet<>();
        for (Pending p : stats.pending) if (p.kind == Kind.LOOT) tags.add(p.tag);
        for (Swap s : stats.swaps) {
            for (Side side : s.instead == null ? List.of(s.before, s.after) : List.of(s.before, s.after, s.instead)) {
                for (TrackerStats.Part p : side.parts()) if (p.kind() == Kind.LOOT) tags.add(p.tag());
            }
        }
        return tags;
    }

    /** Adds what another one has counted, for a profile whose name wasn't known at first. Both have to be of the same clock. */
    void take(TrackerCounts other) {
        stats.lifetime.add(other.stats.lifetime);
        session.add(other.session);
        stats.pending.addAll(other.stats.pending);
        stats.swaps.addAll(other.stats.swaps);
    }

    /** Starts the session's statistics over. */
    void resetSession() {
        session = new Totals();
        for (Pending p : stats.pending) p.session = false;
        for (Swap s : stats.swaps) s.session = false;
    }

    /** Starts the lifetime statistics over. */
    void resetLifetime() {
        stats.lifetime = new Totals();
        for (Pending p : stats.pending) p.sessionOnly = true;
        for (Swap s : stats.swaps) s.sessionOnly = true;
        save.run();
    }
}
