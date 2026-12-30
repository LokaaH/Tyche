package dev.lokaa.tyche.core;

import java.util.function.DoubleUnaryOperator;

/**
 * Works out when a meter should be switched off for one drop.
 *
 * <p>With the drop selected its weight is multiplied by {@code 1 + 2 * stored / required}, but getting it early
 * empties the meter. With nothing selected the score still builds up, the drop keeps its normal chance and
 * getting it costs no progress. A full meter guarantees the drop and pays its requirement. So the boost is worth
 * having while there is little progress to lose, and past some point it is better to deselect the drop, let the
 * meter fill and then select it again.
 *
 * <p>That point is found by solving the average-reward problem run by run, for the most copies of the drop. So it doesn't depend on any
 * price, and the advice doesn't move with them. A copy from a full meter can add a little less to a chest than a lucky one, so the most
 * coins can be at another point. What this one earns is worked out exactly all the same: see {@link Copies}.
 *
 * <p>The run being played counts towards its own chest here, and a full meter pays in the run that fills it. Hypixel says that it pays in
 * the next one, and nobody knows whether a run's own score is lost with an early drop. The point hardly depends on any of that: whichever
 * way it is, this one costs a floor's best drop about 1% of what the meter adds, or less, on average.
 */
public final class RngMeterPolicy {

    private RngMeterPolicy() {}

    /**
     * @param offScore    score stored before a run from which the drop should be deselected for it; equals the requirement if never
     * @param gain        per run, what playing the meter this way adds over no meter
     * @param required    score that fills the meter
     * @param perRun      score one run adds
     * @param values      by runs left until the meter is full, what the drop's future is worth more than right after the meter was emptied
     */
    record Result(double offScore, Copies gain, double required, double perRun, Copies[] values) {
        /** Extra copies of the drop per run, however they come. */
        double gainPerRun() {
            return Math.max(0, gain.all());
        }

        /** What this much stored score is worth, in copies of the drop: what getting it early costs. The next chest has a run more. */
        double worth(double stored) {
            return Math.clamp(progress(stored).all(), 0, 1);
        }

        /** Those copies by how they come. */
        Copies progress(double stored) {
            return values.length < 2 ? Copies.NONE : at(values, (required - stored) / perRun - 1);
        }
    }

    /**
     * Copies of a drop by how they come, because what else is in the chest differs with it. A full meter puts the drop in before anything is
     * drawn. A raised weight brings it while drawing, often into a chest that has other loot already.
     *
     * @param sure  from a full meter
     * @param lucky from a raised weight
     * @param tilt  those times how far the weight was above {@link MeterOdds#MIDDLE}. What one adds changes with the weight nearly in a
     *              straight line, so this and their number are all it takes to add them up: see {@link Added}
     */
    record Copies(double sure, double lucky, double tilt) {
        static final Copies NONE = new Copies(0, 0, 0);

        double all() {
            return sure + lucky;
        }

        /** This and that many times the other. */
        Copies plus(double times, Copies o) {
            return new Copies(sure + times * o.sure, lucky + times * o.lucky, tilt + times * o.tilt);
        }

        /** In coins, never below 0. */
        double coins(Added one) {
            return Math.max(0, sure * one.sure() + lucky * one.middle() + tilt * (one.full() - one.middle()) / (MeterOdds.FULL - MeterOdds.MIDDLE));
        }
    }

    /**
     * What one more copy of a drop adds to a run, in coins. Below 0 for one worth less than the loot it takes the room of.
     *
     * @param sure   from a full meter
     * @param middle from a weight raised to {@link MeterOdds#MIDDLE}
     * @param full   from one raised to {@link MeterOdds#FULL}
     */
    record Added(double sure, double middle, double full) {
        /** For a drop that takes no room, so that it doesn't matter how it comes. */
        static Added always(double coins) {
            return new Added(coins, coins, coins);
        }
    }

    /**
     * @param odds       chance of the drop in one run, 0-1, with its weight multiplied by this: see {@link MeterOdds}
     * @param required   score that fills the meter
     * @param perRun     score one run adds
     */
    static Result solve(DoubleUnaryOperator odds, double required, double perRun) {
        if (!(required > 0) || !(perRun > 0)) return new Result(0, Copies.NONE, 0, 1, new Copies[0]);
        double p0 = Math.max(0, Math.min(1, odds.applyAsDouble(1)));
        // Counted back from a full meter, because what goes over the requirement isn't lost: the meter starts over with it.
        int n = (int) Math.max(0, Math.ceil(required / perRun - 1 - 1e-9));
        double[] on = new double[n + 1];
        for (int left = 1; left <= n; left++) on[left] = Math.clamp(odds.applyAsDouble(MeterOdds.weight(1 - left * perRun / required)), 0, 1);
        // An emptied meter has one run's score in it by the next chest.
        double empty = Math.max(0, required / perRun - 1);
        double[] values = new double[n + 1];
        // rate = copies of the drop per run under the best play; found where a full cycle breaks even.
        double lo = 0, hi = 1 + p0;
        for (int i = 0; i < 45; i++) {
            double mid = (lo + hi) / 2;
            values(p0, on, mid, values);
            if (at(values, empty) > 0) lo = mid;
            else hi = mid;
        }
        double off = values(p0, on, lo, values);
        // That is with the run that is played next, which isn't stored yet.
        double offScore = off <= 0 ? required : Math.clamp(required - (off + 1) * perRun, 0, required);
        return split(p0, on, lo, values, offScore, required, perRun, empty);
    }

    /**
     * The same play once more, with its copies told apart. For each kind the value after a run is what the run brings, less the average run,
     * plus the value it goes on with. All of that is a sum, so the average is what makes the value of an empty meter 0.
     */
    private static Result split(double p0, double[] on, double rate, double[] values, double offScore, double required, double perRun, double empty) {
        Copies[] brings = new Copies[values.length];
        double[] runs = new double[values.length]; // how many it takes on average until the meter is emptied
        brings[0] = new Copies(1 - p0, 0, 0);
        runs[0] = 1;
        for (int left = 1; left < values.length; left++) {
            boolean off = p0 + values[left - 1] - rate > on[left] + (1 - on[left]) * values[left - 1] - rate;
            double more = off ? 0 : on[left] - p0, weight = MeterOdds.weight(1 - left * perRun / required), goesOn = off ? 1 : 1 - on[left];
            brings[left] = new Copies(0, more, more * (weight - MeterOdds.MIDDLE)).plus(goesOn, brings[left - 1]);
            runs[left] = 1 + goesOn * runs[left - 1];
        }
        Copies gain = Copies.NONE.plus(1 / at(runs, empty), at(brings, empty));
        Copies[] worth = new Copies[values.length];
        for (int left = 0; left < worth.length; left++) worth[left] = brings[left].plus(-runs[left], gain);
        return new Result(offScore, gain, required, perRun, worth);
    }

    private static Copies at(Copies[] values, double left) {
        double x = Math.clamp(left, 0, values.length - 1);
        int low = (int) x;
        double more = x - low;
        return Copies.NONE.plus(1 - more, values[low]).plus(more, values[Math.min(low + 1, values.length - 1)]);
    }

    /**
     * Fills in the values for a given long-run rate, worked back from a full meter.
     *
     * @return for how many of the last runs before that the drop is better deselected
     */
    private static double values(double p0, double[] on, double rate, double[] values) {
        double h = values[0] = 1 - rate; // full: the drop is guaranteed and the meter starts over
        double last = 0, better = 0;
        boolean offSoFar = true;
        for (int left = 1; left < values.length; left++) {
            double off = p0 + h - rate;
            double sel = on[left] + (1 - on[left]) * h - rate;
            if (offSoFar && off > sel) {
                last = left;
                better = off - sel;
            } else if (offSoFar) {
                // Between the two, so that a small change in the average run doesn't move it by a whole one.
                if (last > 0) last += better / (better + sel - off);
                offSoFar = false;
            }
            h = values[left] = Math.max(off, sel);
        }
        return last;
    }

    /** The value that many runs from a full meter, between whole ones by a straight line. */
    private static double at(double[] values, double left) {
        double x = Math.clamp(left, 0, values.length - 1);
        int low = (int) x;
        return values[low] + (x - low) * (values[Math.min(low + 1, values.length - 1)] - values[low]);
    }
}
