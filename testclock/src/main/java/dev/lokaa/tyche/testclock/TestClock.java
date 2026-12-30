package dev.lokaa.tyche.testclock;

/** The clock that the mod reads in the client tests instead of {@link System}'s: the real time plus all that was skipped. */
public final class TestClock {

    private static volatile long skipped = 0;

    private TestClock() {}

    /** Stands in for {@link System#currentTimeMillis}. */
    public static long currentTimeMillis() {
        return System.currentTimeMillis() + skipped / 1_000_000;
    }

    /** Stands in for {@link System#nanoTime}. */
    public static long nanoTime() {
        return System.nanoTime() + skipped;
    }

    /** All the time skipped so far, in nanoseconds. */
    public static long skipped() {
        return skipped;
    }

    /** Puts the clock forward. Only the client thread does. */
    public static void skip(long nanos) {
        if (nanos < 0) throw new IllegalArgumentException("Can't go back by " + -nanos);
        skipped += nanos;
    }
}
