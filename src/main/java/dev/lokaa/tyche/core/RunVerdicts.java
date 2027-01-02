package dev.lokaa.tyche.core;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.function.Predicate;

/**
 * What the colours in Croesus's list of runs say about each run's chests. While newer prices load, a run keeps what it last was, so that no
 * colour goes out and comes back a moment later, also when the list or the game is opened again. {@link CroesusRuns} says only what today's prices do.
 */
public final class RunVerdicts {

    private RunVerdicts() {}

    /** How long a verdict stands in for a new one. */
    static final long KEPT_MS = 24 * 60 * 60_000L;
    /** A verdict that stays the same is written down anew this often, so that the file isn't saved each time it is looked at. */
    static final long NOTED_MS = 10 * 60_000L;

    /** All that a verdict hangs on but the prices. With any of it changed, the last one says nothing about the run. It has to be the same after a restart, which an enum's own hash isn't. */
    private static int basis(CroesusRuns.Run run, Settings s) {
        return Objects.hash(run.floor, run.state.name(), run.rerolled, run.allSeen(), run.grade, run.opened, run.chests, s.keyMinProfit);
    }

    /**
     * What to show of a run's second chest now. It notes that in the run.
     *
     * @param second what {@link CroesusRuns#second} says of it
     * @param loaded whether the Bazaar's prices are there. Without them all others wait too
     * @param range  what the prices still on their way can turn out to be, or null when that can't be told or one of them is of something in its chests
     * @param loading and the rest are those of {@link CroesusProfits#of}
     */
    public static CroesusRuns.Second of(CroesusRuns.Run run, CroesusRuns.Second second, Settings s, PriceBook prices, boolean loaded, PriceRange range,
                           Predicate<String> loading, Predicate<String> failed, Predicate<String> unchecked, long now) {
        int basis = basis(run, s);
        if (run.shown != null && run.shown.of() != basis) run.shown = null;

        // A price that is there and only gets newer still counts. One too old for that is among the unchecked.
        Predicate<String> missing = tag -> loading.test(tag) && !s.manualPrices.containsKey(tag) && prices.get(tag) == null && !prices.notListed(tag);
        Predicate<String> waits = tag -> missing.test(tag) || unchecked.test(tag);

        if (second == CroesusRuns.Second.UNKNOWN && loaded) second = CroesusRuns.second(run, s, prices, missing, failed, unchecked);
        // A few drops decide what a reroll brings, so the last of them rarely matter.
        if (second == CroesusRuns.Second.UNKNOWN && loaded && range != null && CroesusRuns.neverWorthKey(run, s, prices, range, missing, failed, unchecked)) {
            second = CroesusRuns.Second.NOT_WORTH_KEY;
        }
        if (second != CroesusRuns.Second.UNKNOWN) {
            CroesusRuns.Verdict last = run.shown;
            if (last == null || last.second() != second || Every.due(now, last.at(), NOTED_MS)) run.shown = new CroesusRuns.Verdict(second, now, basis);
            return second;
        }
        List<String> tags = new ArrayList<>(CroesusRuns.tags(run));
        tags.addAll(CroesusRuns.tables(run));
        // Whether a price of these is still to come. What hangs on none can't change by waiting.
        boolean waiting = !tags.isEmpty() && (!loaded || tags.stream().anyMatch(waits));
        // The last answer only stands in while there is something to wait for, and not for long.
        if (!waiting || run.shown != null && Every.due(now, run.shown.at(), KEPT_MS)) run.shown = null;
        return run.shown == null ? second : run.shown.second();
    }
}
