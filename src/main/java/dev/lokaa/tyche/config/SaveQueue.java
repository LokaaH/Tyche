package dev.lokaa.tyche.config;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

/**
 * Writes files on a thread of its own, one after the other, so that the game never waits for the disk. While a file waits for
 * its turn, only its newest contents are kept. One that can't be written is tried again until it works or something newer
 * replaces it, because the next change that would save it may never come.
 */
final class SaveQueue {

    /** What puts a file on the disk. The tests have slow and broken ones. */
    interface Disk {
        void write(Path file, String text) throws IOException;
    }

    private static final Logger LOG = LoggerFactory.getLogger("tyche");
    /** How long after each failure it tries again. The last one repeats. A virus scanner lets go of a file within the first few. */
    private static final long[] RETRY_MS = {250, 1_000, 5_000, 30_000};
    /** While the game closes there is time for only this many tries. */
    private static final int LAST_TRIES = 3;

    private static final class Save {
        final Path file;
        final String text;
        /** Whether the first try worked, or that of a newer save which took this one's place. */
        final CompletableFuture<Boolean> tried = new CompletableFuture<>();
        int failures = 0;
        /** How many of them were while the game was closing. */
        int lastFailures = 0;
        long notBefore = System.nanoTime();

        Save(Path file, String text) {
            this.file = file;
            this.text = text;
        }
    }

    private final Disk disk;
    /** By file, the one that has waited longest first. */
    private final Map<Path, Save> waiting = new LinkedHashMap<>();
    /** Files whose last try failed and that aren't given up, so that a disk that stays broken is logged once. */
    private final Set<Path> failing = new HashSet<>();
    private Save writing = null;
    private Thread thread = null;
    /** The game is closing. */
    private boolean closing = false;

    SaveQueue(Disk disk) {
        this.disk = disk;
    }

    /** Has the file written soon, in place of anything older that still waits. Returns whether the first try worked, once it was made. */
    synchronized CompletableFuture<Boolean> add(Path path, String text) {
        Save save = new Save(key(path), text);
        Save older = waiting.put(save.file, save); // keeps the older one's place in the line
        if (older != null) save.tried.thenAccept(older.tried::complete);
        if (thread == null) {
            thread = new Thread(this::run, "Tyche file saver");
            thread.setDaemon(true); // finish() is what waits for it
            thread.start();
        }
        notifyAll();
        return save.tried;
    }

    /** Waits until nothing newer is on its way to the file, so that it can be read. A save that keeps failing is given up. */
    void settle(Path path) {
        Path file = key(path);
        synchronized (this) {
            boolean interrupted = false;
            while (true) {
                Save next = waiting.get(file);
                if (next != null && next.failures > 0) {
                    waiting.remove(file);
                    failing.remove(file);
                } else if (next == null && (writing == null || !writing.file.equals(file))) break;
                else interrupted |= !pause(0);
            }
            if (interrupted) Thread.currentThread().interrupt();
        }
    }

    /**
     * For when the game closes: waits until everything is written, at most this long. What failed before is tried again now.
     * Returns whether all of it is on the disk.
     */
    synchronized boolean finish(long timeoutMs) {
        closing = true;
        for (Save save : waiting.values()) save.notBefore = System.nanoTime();
        notifyAll();
        long end = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(timeoutMs);
        while (!waiting.isEmpty() || writing != null) {
            long left = TimeUnit.NANOSECONDS.toMillis(end - System.nanoTime());
            if (left <= 0 || !pause(left)) return false;
        }
        return failing.isEmpty();
    }

    private void run() {
        while (true) {
            Save save = next();
            Throwable problem = null;
            try {
                disk.write(save.file, save.text);
            } catch (Throwable e) { // this thread has to outlive anything
                problem = e;
            }
            done(save, problem);
            save.tried.complete(problem == null); // outside the lock, because it can run other code
        }
    }

    /** The next file whose turn it is, once there is one. */
    private synchronized Save next() {
        while (true) {
            long now = System.nanoTime(), wait = Long.MAX_VALUE;
            for (Iterator<Save> i = waiting.values().iterator(); i.hasNext(); ) {
                Save save = i.next();
                long left = save.notBefore - now;
                if (left <= 0) {
                    i.remove();
                    return writing = save;
                }
                wait = Math.min(wait, left);
            }
            pause(wait == Long.MAX_VALUE ? 0 : TimeUnit.NANOSECONDS.toMillis(wait) + 1);
        }
    }

    private synchronized void done(Save save, Throwable problem) {
        writing = null;
        if (problem == null) {
            if (failing.remove(save.file)) LOG.info("Saved {} after all", save.file);
        } else {
            if (failing.add(save.file)) LOG.warn("Couldn't save {}, trying again: {}", save.file, problem.toString());
            if (!closing || ++save.lastFailures < LAST_TRIES) {
                long pause = RETRY_MS[closing ? 0 : Math.min(save.failures, RETRY_MS.length - 1)];
                save.notBefore = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(pause);
                save.failures++;
                waiting.putIfAbsent(save.file, save); // unless something newer came meanwhile
            }
        }
        notifyAll();
    }

    /** Returns false when the thread was interrupted. */
    private boolean pause(long ms) {
        try {
            wait(ms);
            return true;
        } catch (InterruptedException e) {
            return false;
        }
    }

    /** The same for a file however its path is written. */
    static Path key(Path path) {
        return path.toAbsolutePath().normalize();
    }
}
