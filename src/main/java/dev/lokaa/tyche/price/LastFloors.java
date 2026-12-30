package dev.lokaa.tyche.price;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;

/**
 * The floors and Kuudra tiers whose chests you opened last. Those come next most likely, so their prices load once when you
 * start playing, before anything else tells where you are going.
 */
final class LastFloors {

    /** More would take minutes to load, at the pace of what is only loaded ahead. */
    static final int MOST = 3;
    static final long FORGOTTEN_MS = 7 * 24 * 60 * 60_000L;
    /** So few are asked for at a time that a floor you go to meanwhile hardly has to wait for them. */
    static final int AT_ONCE = 6;
    /** Failed lookups are tried again for this long. */
    static final long GIVE_UP_MS = 5 * 60_000L;
    /** An open chest says it many times a second, and the file doesn't need to know that well. */
    private static final long SAME_MS = 60 * 60_000L;

    private final Map<String, Long> openedAt = new ConcurrentHashMap<>();
    /** Those of the last session that haven't been loaded, the last opened first. */
    private final List<String> toLoad = new ArrayList<>();
    /** What the first of them still needs, or null before that is known. */
    private List<String> tags = null;
    private long failingSince = 0;
    volatile Runnable changed = () -> {};

    /** A chest of this floor or tier is open. */
    synchronized void opened(String floor, long now) {
        Long before = openedAt.get(floor);
        if (before != null && now - before < SAME_MS && openedAt.values().stream().allMatch(at -> at <= before)) return;
        openedAt.put(floor, now);
        changed.run();
    }

    /** The next one whose prices to load, or null when all are. */
    synchronized String next() {
        return toLoad.isEmpty() ? null : toLoad.getFirst();
    }

    /**
     * The next few of its items to load.
     *
     * @param all everything that its chests can hold, what matters most first. Only asked for once
     */
    synchronized List<String> some(Supplier<List<String>> all) {
        if (tags == null) tags = new ArrayList<>(all.get());
        return List.copyOf(tags.subList(0, Math.min(AT_ONCE, tags.size())));
    }

    /**
     * Those few are done.
     *
     * @param failed whether any of them has to be tried again
     */
    synchronized void loaded(boolean failed, long now) {
        if (failed && failingSince == 0) failingSince = now;
        if (tags == null || failed && now - failingSince < GIVE_UP_MS) return;
        failingSince = 0;
        tags.subList(0, Math.min(AT_ONCE, tags.size())).clear();
        if (!tags.isEmpty()) return;
        toLoad.removeFirst();
        tags = null;
    }

    Map<String, Long> keep() {
        return new TreeMap<>(openedAt);
    }

    /** Takes those of an earlier session. */
    synchronized void restore(Map<String, Long> kept, long now) {
        kept.forEach((floor, at) -> {
            if (floor != null && at != null && at <= now && now - at <= FORGOTTEN_MS) openedAt.putIfAbsent(floor, at);
        });
        openedAt.entrySet().stream().sorted(Map.Entry.<String, Long>comparingByValue().reversed()).limit(MOST).forEach(e -> toLoad.add(e.getKey()));
    }
}
