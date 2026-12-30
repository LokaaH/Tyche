package dev.lokaa.tyche.core;

/**
 * For buttons that throw a lot away, such as every lifetime statistic. The first click only arms the button. Clicks in the next three
 * seconds do nothing, so that a double click can't get through. Then one click does it, for as long as the button asks.
 */
public final class SafeClick {

    public enum State { IDLE, WAITING, READY }

    private static final long WAIT_MS = 3000, READY_MS = 5000;

    /** The armed button, or null, and when it was. */
    private String armed = null;
    private long at = 0;

    public State state(String button, long now) {
        if (!button.equals(armed)) return State.IDLE;
        long since = now - at;
        return since < 0 || since >= WAIT_MS + READY_MS ? State.IDLE : since < WAIT_MS ? State.WAITING : State.READY;
    }

    /** The seconds left to wait: 3, 2, 1. */
    public int secondsLeft(long now) {
        return (int) ((WAIT_MS - (now - at) + 999) / 1000);
    }

    /** What the button says instead of its name, or null while it isn't armed. */
    public String label(String button, long now) {
        return switch (state(button, now)) {
            case IDLE -> null;
            case WAITING -> "Wait " + secondsLeft(now);
            case READY -> "Click to reset";
        };
    }

    /** Returns true when this click is the one that does it. */
    public boolean click(String button, long now) {
        State state = state(button, now);
        if (state == State.WAITING) return false;
        armed = state == State.READY ? null : button;
        at = now;
        return state == State.READY;
    }

    /** The button is out of sight. */
    public void cancel() {
        armed = null;
    }
}
