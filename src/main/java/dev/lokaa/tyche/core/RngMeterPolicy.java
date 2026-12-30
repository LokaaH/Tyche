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
 * <p>That point is found by solving the average-reward problem run by run. It doesn't depend on the drop's price.
 *
 * <p>The run being played counts towards its own chest here, and a full meter pays in the run that fills it. Hypixel says that it pays in
 * the next one, and nobody knows whether a run's own score is lost with an early drop. The point hardly depends on any of that: whichever
 * way it is, this one costs a floor's best drop about 1% of what the meter adds, or less, on average.
 */
public final class RngMeterPolicy {

    private RngMeterPolicy() {}

    /**
     * @param offScore    score stored before a run from which the drop should be deselected for it; equals the requirement if never
     * @param gainPerRun  extra copies of the drop per run that playing the meter this way adds over no meter
     * @param required    score that fills the meter
     * @param perRun      score one run adds
     * @param values      by runs left until the meter is full, what the drop's future is worth more than right after the meter was emptied,
     *                    in copies of the drop
     */
    public record Result(double offScore, double gainPerRun, double required, double perRun, double[] values) {
        /** What this much stored score is worth, in copies of the drop: what getting it early costs. The next chest has a run more. */
        public double worth(double stored) {
            return values.length < 2 ? 0 : Math.clamp(at(values, (required - stored) / perRun - 1), 0, 1);
        }
    }

    /**
     * @param odds       chance of the drop in one run, 0-1, with its weight multiplied by this: see {@link MeterOdds}
     * @param required   score that fills the meter
     * @param perRun     score one run adds
     */
    static Result solve(DoubleUnaryOperator odds, double required, double perRun) {
        if (!(required > 0) || !(perRun > 0)) return new Result(0, 0, 0, 1, new double[0]);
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
        return new Result(offScore, Math.max(0, lo - p0), required, perRun, values);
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
