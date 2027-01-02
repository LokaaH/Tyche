package dev.lokaa.tyche.core;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.function.Predicate;

/**
 * What the colours in Croesus's list of runs say about each run's chests. While newer prices load, a run keeps what it last was, so that no
 * colour goes out and comes back a moment later, also when the list is opened again. {@link CroesusRuns} says only what today's prices do.
 */
public final class RunVerdicts {

    /** How long a verdict stands in for a new one. Older prices aren't used for a verdict either. */
    static final long KEPT_MS = PriceState.OUTDATED_MS;

    /**
     * @param big    it has a chest with a big profit, see {@link CroesusRuns#bigProfit}
     * @param second what is known of its second chest
     */
    public record Verdict(boolean big, CroesusRuns.Second second) {}

    /** All that a verdict hangs on but the prices. With any of it changed, the last one says nothing about the run. */
    private record Basis(String floor, CroesusReader.RunState state, boolean rerolled, boolean partly, String grade, List<String> opened,
                         Map<String, ChestReading> chests, double bigProfitMin, double keyMinProfit) {
        static Basis of(CroesusRuns.Run run, Settings s) {
            return new Basis(run.floor, run.state, run.rerolled, run.partly, run.grade, new ArrayList<>(run.opened), new HashMap<>(run.chests), s.bigProfitMin, s.keyMinProfit);
        }
    }

    /** The last answers about a run, each null without one, and when they still held. */
    private static final class Last {
        final Basis basis;
        Boolean big;
        CroesusRuns.Second second;
        long bigAt, secondAt;

        Last(Basis basis) {
            this.basis = basis;
        }
    }

    /** By the run itself, as no two are equal. One that Croesus no longer has goes by itself. */
    private final Map<CroesusRuns.Run, Last> last = new WeakHashMap<>();

    /**
     * What to show of a run now.
     *
     * @param second what {@link CroesusRuns#second} says of it, or null when nobody asks
     * @param loaded whether the Bazaar's prices are there. Without them all others wait too
     * @param loading and the rest are those of {@link CroesusProfits#of}
     */
    public Verdict of(CroesusRuns.Run run, CroesusRuns.Second second, Settings s, PriceBook prices, boolean loaded,
                      Predicate<String> loading, Predicate<String> failed, Predicate<String> unchecked, long now) {
        Basis basis = Basis.of(run, s);
        Last l = last.get(run);
        if (l == null || !l.basis.equals(basis)) last.put(run, l = new Last(basis));

        // A price that is there and only gets newer still counts. One too old for that is among the unchecked.
        Predicate<String> missing = tag -> loading.test(tag) && !s.manualPrices.containsKey(tag) && prices.get(tag) == null && !prices.notListed(tag);
        Predicate<String> waits = tag -> missing.test(tag) || unchecked.test(tag);

        boolean big = loaded && CroesusRuns.bigProfit(run, s, prices, missing, failed, unchecked);
        if (!big && waiting(loaded, CroesusRuns.contents(run, s), waits)) {
            big = Boolean.TRUE.equals(l.big) && !Every.due(now, l.bigAt, KEPT_MS);
        } else {
            l.big = big;
            l.bigAt = now;
        }
        if (second == null) return new Verdict(big, CroesusRuns.Second.UNKNOWN);

        if (second == CroesusRuns.Second.UNKNOWN && loaded) second = CroesusRuns.second(run, s, prices, missing, failed, unchecked);
        List<String> tags = new ArrayList<>(CroesusRuns.tags(run));
        tags.addAll(CroesusRuns.tables(run));
        if (second == CroesusRuns.Second.UNKNOWN && waiting(loaded, tags, waits)) {
            if (l.second != null && !Every.due(now, l.secondAt, KEPT_MS)) second = l.second;
        } else {
            l.second = second;
            l.secondAt = now;
        }
        return new Verdict(big, second);
    }

    /** Whether a price of these is still to come. What hangs on none can't change by waiting. */
    private static boolean waiting(boolean loaded, Collection<String> tags, Predicate<String> waits) {
        return !tags.isEmpty() && (!loaded || tags.stream().anyMatch(waits));
    }
}
