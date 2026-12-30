package dev.lokaa.tyche.price;

import dev.lokaa.tyche.core.Settings;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.BooleanSupplier;
import java.util.function.ToDoubleFunction;

/** Looks items up at Coflnet one at a time on a thread of its own, and remembers how each one's last lookup went. */
final class LookupQueue {

    /** Looks one item up. False when it wasn't even tried, which counts as failed. */
    interface Lookup {
        boolean run(Settings s, String tag) throws Exception;
    }

    /** What to do about a lookup that failed. */
    interface Failure {
        void handle(Settings s, String tag, Exception ex);
    }

    private final Coflnet coflnet;
    private final Lookup lookup;
    private final Failure failure;
    private final BooleanSupplier skip;
    private final LookupQueue before;
    private final ToDoubleFunction<String> weight;
    /** Told after every lookup that worked. */
    volatile Runnable changed = () -> {};
    private final ExecutorService worker;
    private final Set<String> queued = ConcurrentHashMap.newKeySet();
    /** The queued lookups that haven't started, next one first. */
    private final LinkedHashSet<String> waiting = new LinkedHashSet<>();
    /** How much the queued lookups are needed. One that isn't here is only made ahead of time. */
    private final Map<String, Need> needs = new ConcurrentHashMap<>();
    private final Map<String, Long> triedAt = new ConcurrentHashMap<>();
    private final Set<String> failed = ConcurrentHashMap.newKeySet();

    /**
     * @param skip   says that no request will be made now, so that the rate limits don't matter
     * @param before a queue whose lookups go first where they weigh more or nobody waits for this one's, or null
     * @param weight how many coins an item's price could move a chest's value by. The most goes first
     */
    LookupQueue(String name, Coflnet coflnet, BooleanSupplier skip, LookupQueue before, ToDoubleFunction<String> weight,
                Lookup lookup, Failure failure) {
        this.coflnet = coflnet;
        this.skip = skip;
        this.before = before;
        this.weight = weight;
        this.lookup = lookup;
        this.failure = failure;
        worker = worker(name);
    }

    static ExecutorService worker(String name) {
        return Executors.newSingleThreadExecutor(r -> {
            Thread t = new Thread(r, name);
            t.setDaemon(true);
            return t;
        });
    }

    /** Queues an item, unless it already is. */
    void add(Settings s, String tag) {
        if (!queued.add(tag)) return;
        synchronized (waiting) {
            waiting.addLast(tag);
        }
        worker.submit(() -> {
            String next = next();
            if (next != null) run(s, next);
        });
    }

    /** Queues an item when it was last looked up longer ago than this, or never. */
    void addIfOlder(Settings s, String tag, long ms) {
        if (!triedWithin(tag, ms)) add(s, tag);
    }

    /**
     * Takes the next lookup off the queue once the rate limits allow its first request. Only then is it chosen, so one
     * that somebody waits for never stands behind one made ahead of time.
     */
    private String next() {
        try {
            while (true) {
                long delay;
                synchronized (waiting) {
                    String tag = mostNeeded();
                    Need need = need(tag);
                    boolean hold = before != null && before.goesBefore(need, tag, weight);
                    if (skip.getAsBoolean() || !hold && coflnet.take(need)) {
                        waiting.remove(tag);
                        return tag;
                    }
                    delay = hold ? Coflnet.LOOK_AGAIN_MS : coflnet.delay(need);
                }
                Coflnet.pause(delay);
            }
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            return null;
        }
    }

    /** The most urgent lookup that waits. Those needed now go in the order they were asked for, the rest by weight. */
    private String mostNeeded() {
        String best = null;
        double most = 0;
        for (String tag : waiting) {
            Need need = need(tag);
            if (need == Need.NOW) return tag;
            double weighs = weight.applyAsDouble(tag);
            int order = best == null ? -1 : need.compareTo(need(best));
            if (order < 0 || order == 0 && weighs > most) {
                best = tag;
                most = weighs;
            }
        }
        return best;
    }

    /** Whether something here is worth looking up before that lookup of another queue. */
    private boolean goesBefore(Need need, String theirs, ToDoubleFunction<String> theirWeight) {
        if (need == Need.NOW) return false;
        if (need == Need.AHEAD) return size() > 0;
        double weighs = theirWeight.applyAsDouble(theirs);
        synchronized (waiting) {
            for (String tag : waiting) if (need(tag) != Need.AHEAD && weight.applyAsDouble(tag) > weighs) return true;
        }
        return false;
    }

    private void run(Settings s, String tag) {
        boolean worked = false;
        try {
            worked = lookup.run(s, tag);
            if (!worked) failed.add(tag);
        } catch (InterruptedException ie) {
            Thread.currentThread().interrupt();
        } catch (Exception ex) {
            failed.add(tag);
            failure.handle(s, tag, ex);
        } finally {
            triedAt.put(tag, System.currentTimeMillis()); // after a failure too, so as not to hammer a failing endpoint
            queued.remove(tag);
            needs.remove(tag);
        }
        if (!worked) return;
        // Only now, or another try after a failure would look like a first one for a moment.
        failed.remove(tag);
        changed.run();
    }

    /** These are needed now, the first one most, and before all that was asked for earlier. */
    void first(Collection<String> tags) {
        synchronized (waiting) {
            for (String tag : new ArrayList<>(tags).reversed()) {
                need(tag, Need.NOW);
                if (waiting.remove(tag)) waiting.addFirst(tag);
            }
        }
    }

    /** Somebody needs this one that much, if it is queued. It never becomes less urgent. */
    void need(String tag, Need need) {
        if (queued.contains(tag)) needs.merge(tag, need, (a, b) -> a.compareTo(b) <= 0 ? a : b);
    }

    Need need(String tag) {
        return needs.getOrDefault(tag, Need.AHEAD);
    }

    boolean queued(String tag) {
        return queued.contains(tag);
    }

    /** Whether a first answer is on its way. Another try after a failure doesn't count. */
    boolean loading(String tag) {
        return queued.contains(tag) && !failed.contains(tag);
    }

    /** Whether the last lookup failed, as opposed to there being nothing to find. */
    boolean failed(String tag) {
        return failed.contains(tag);
    }

    boolean tried(String tag) {
        return triedAt.containsKey(tag);
    }

    boolean triedWithin(String tag, long ms) {
        Long at = triedAt.get(tag);
        return at != null && within(at, ms);
    }

    /** Whether that is at most this long ago. A time to come isn't: the computer's clock was set back since. */
    static boolean within(long at, long ms) {
        long ago = System.currentTimeMillis() - at;
        return ago >= 0 && ago <= ms;
    }

    /** Lookups still waiting or running. */
    int size() {
        return queued.size();
    }
}
