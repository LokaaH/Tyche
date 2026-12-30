package dev.lokaa.tyche.config;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.List;

/**
 * A text file that new lines are added to. Once it is full it is set aside as "name-old", in place of the one before, and a new one
 * begins. Lines are written in the background, and there is no file before the first one. While the file can't be written, such as when
 * a spreadsheet has it open on Windows, they wait and are tried again.
 */
public final class LineFile {

    private static final Logger LOG = LoggerFactory.getLogger("tyche");
    private static final long RETRY_MS = 10_000;
    /** How big the file gets. About 20,000 chests, and still quick to open in a spreadsheet. */
    private static final long MOST_BYTES = 5_000_000;

    private final Path file;
    private final String header;
    private final long most;
    /** What isn't in the file yet. Also the lock for it and the thread. */
    private final StringBuilder waiting = new StringBuilder();
    private Thread thread = null;
    private volatile boolean failing = false;

    /** @param header the first line of a new file */
    public LineFile(Path file, String header) {
        this(file, header, MOST_BYTES);
    }

    /** @param most the size in bytes after which the next lines begin a new file */
    LineFile(Path file, String header, long most) {
        this.file = file;
        this.header = header;
        this.most = most;
    }

    public Path path() {
        return file;
    }

    /** Where the last full one is. */
    Path old() {
        String name = file.getFileName().toString();
        int dot = name.lastIndexOf('.');
        return file.resolveSibling(dot < 0 ? name + "-old" : name.substring(0, dot) + "-old" + name.substring(dot));
    }

    public void add(String line) {
        synchronized (waiting) {
            waiting.append(line).append('\n');
            if (thread == null) {
                thread = new Thread(this::run, "Tyche log writer");
                thread.setDaemon(true); // the hook writes what is left
                thread.start();
                Runtime.getRuntime().addShutdownHook(new Thread(this::flush, "Tyche last log lines"));
            }
            waiting.notifyAll();
        }
    }

    /** Writes what waits now, on this thread. Returns whether nothing is left. One at a time, and never while {@link #add} has to wait for it. */
    public synchronized boolean flush() {
        String text;
        synchronized (waiting) {
            text = waiting.toString();
        }
        if (text.isEmpty()) return true;
        try {
            Files.createDirectories(file.toAbsolutePath().getParent());
            if (Files.isRegularFile(file) && Files.size(file) >= most) setAside();
            boolean fresh = !Files.exists(file) || Files.size(file) == 0;
            Files.writeString(file, (fresh ? header + "\n" : "") + text, StandardCharsets.UTF_8, StandardOpenOption.CREATE, StandardOpenOption.APPEND);
            failing = false;
        } catch (IOException e) {
            if (!failing) LOG.warn("Couldn't write to {}, trying again: {}", file, e.toString());
            failing = true;
            return false;
        }
        synchronized (waiting) {
            waiting.delete(0, text.length());
            return waiting.isEmpty();
        }
    }

    /** Without this the file only gets longer than it should, so the lines are added to it all the same. */
    private void setAside() {
        try {
            try {
                Files.move(file, old(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            } catch (AtomicMoveNotSupportedException e) {
                Files.move(file, old(), StandardCopyOption.REPLACE_EXISTING);
            }
        } catch (IOException e) {
            if (!failing) LOG.warn("Couldn't set the full {} aside: {}", file, e.toString());
        }
    }

    /** Every line there is, those of the last full file first, or none without a file. Each file begins with the header. */
    public List<String> read() {
        flush();
        try {
            List<String> lines = new ArrayList<>();
            for (Path part : List.of(old(), file)) if (Files.exists(part)) lines.addAll(Files.readAllLines(part, StandardCharsets.UTF_8));
            return lines;
        } catch (IOException e) {
            LOG.warn("Couldn't read {}: {}", file, e.toString());
            return List.of();
        }
    }

    private void run() {
        while (true) {
            boolean stuck = !flush() && failing;
            synchronized (waiting) {
                try {
                    if (stuck) waiting.wait(RETRY_MS);
                    else while (waiting.isEmpty()) waiting.wait();
                } catch (InterruptedException e) {
                    return;
                }
            }
        }
    }
}
