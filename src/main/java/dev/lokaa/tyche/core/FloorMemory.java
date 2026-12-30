package dev.lokaa.tyche.core;

/**
 * The floor whose chests you are most likely looking at: the last Croesus run screen you opened or the run you just
 * finished, whichever came later. It is forgotten after a while.
 */
public final class FloorMemory {

    static final long TTL = 15 * 60_000L;

    static final String CROESUS = "from Croesus";

    /** @param how where the floor came from, for /tyche status */
    public record Seen(String floor, String how, long at) {}

    private Seen last = null;

    /** A Croesus run screen named this floor. */
    public void croesus(String floor, long now) {
        last = new Seen(floor, CROESUS, now);
    }

    /** A run on this floor just ended, so its chests come next. */
    public void runEnded(String floor, long now) {
        last = new Seen(floor, "from your last run", now);
    }

    /** What was seen last, or null when that was too long ago. */
    public Seen recent(long now) {
        return last != null && now - last.at() < TTL ? last : null;
    }
}
