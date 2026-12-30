package dev.lokaa.tyche.price;

import java.util.ArrayList;
import java.util.List;

/**
 * Keeps requests to Coflnet under its limits of 30 in 10 seconds and 100 a minute, and some below both, because other
 * mods on the same connection share them. Lookups that a player waits for may come in a burst, of which the last few are kept for
 * what is needed now: the next chest's own drops don't wait until the limits allow more. Lookups made ahead of time are
 * spread out, so that they leave most of the minute's requests for a menu that opens meanwhile.
 */
final class RateLimit {

    static final int PER_10_SECONDS = 28;
    static final int PER_MINUTE = 80;
    /** This many of both are only for {@link Need#NOW}. */
    static final int KEPT_FREE = 4;
    static final long SPACING_MS = 100;
    static final long AHEAD_SPACING_MS = 1_500;

    /** When the last requests were made, oldest first. No more than a minute's worth. */
    private final List<Long> requests = new ArrayList<>();
    private long pausedUntil = 0;

    /** How long a request has to wait from now on, 0 when it may go. */
    synchronized long delay(long now, Need need) {
        setBack(now);
        int free = need == Need.NOW ? 0 : KEPT_FREE;
        long at = pausedUntil;
        if (!requests.isEmpty()) at = Math.max(at, requests.getLast() + (need == Need.AHEAD ? AHEAD_SPACING_MS : SPACING_MS));
        at = Math.max(at, after(PER_10_SECONDS - free, 10_000));
        at = Math.max(at, after(PER_MINUTE - free, 60_000));
        return Math.max(0, at - now);
    }

    /** The computer's clock can be set back, and then everything would wait until it is as late again. */
    private void setBack(long now) {
        long ahead = requests.isEmpty() ? 0 : requests.getLast() - now;
        if (ahead <= 0) return;
        requests.replaceAll(at -> at - ahead);
        pausedUntil -= ahead;
    }

    /** When there are fewer than {@code max} requests in the {@code ms} before it. */
    private long after(int max, long ms) {
        return requests.size() < max ? 0 : requests.get(requests.size() - max) + ms;
    }

    /** Counts a request if it may go now. */
    synchronized boolean take(long now, Need need) {
        if (delay(now, need) > 0) return false;
        requests.addLast(now);
        if (requests.size() > PER_MINUTE) requests.removeFirst();
        return true;
    }

    /** Coflnet said that there were too many requests, so none goes for this long. */
    synchronized void pause(long now, long ms) {
        pausedUntil = Math.max(pausedUntil, now + ms);
    }
}
