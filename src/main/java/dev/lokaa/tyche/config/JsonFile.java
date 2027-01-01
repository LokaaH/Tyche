package dev.lokaa.tyche.config;

import com.google.gson.Gson;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.UnaryOperator;

/**
 * Reads and writes the mod's JSON files so that a crash or a damaged file doesn't lose what was saved. Writing happens in the
 * background. When the game closes, also after a crash of its own, Java waits for what is left.
 */
public final class JsonFile {

    private static final Logger LOG = LoggerFactory.getLogger("tyche");
    /** How long closing the game may take longer because of a disk that doesn't answer. */
    private static final long CLOSE_MS = 10_000;
    private static final int TRIES = 5;
    private static final long WAIT_MS = 100;
    /** Files that are there but couldn't be opened, by their whole path as in the queue. */
    private static final Set<Path> UNSEEN = ConcurrentHashMap.newKeySet();
    private static final SaveQueue QUEUE = new SaveQueue(JsonFile::replace);

    static {
        Runtime.getRuntime().addShutdownHook(new Thread(() -> {
            if (!QUEUE.finish(CLOSE_MS)) LOG.warn("Couldn't save everything before the game closed");
        }, "Tyche last saves"));
    }

    private JsonFile() {}

    /**
     * Reads a file, or returns null when there is none or it can't be read. An unreadable file is first copied to
     * "name.broken", because the next save replaces it. Saves of this file that are still on their way are waited for.
     *
     * @param check puts the value in order; it may throw, which counts as unreadable
     */
    public static <T> T read(Path file, Gson gson, Class<T> type, UnaryOperator<T> check) {
        return read(file, gson, type, check, Files::readAllBytes);
    }

    /** Where the text of a file comes from. A test gives one that fails. */
    interface Source {
        byte[] read(Path file) throws IOException;
    }

    static <T> T read(Path file, Gson gson, Class<T> type, UnaryOperator<T> check, Source from) {
        QUEUE.settle(file);
        if (!Files.exists(file)) return null;
        String text;
        try {
            text = text(file, from);
            UNSEEN.remove(SaveQueue.key(file));
        } catch (IOException e) {
            UNSEEN.add(SaveQueue.key(file));
            LOG.warn("Couldn't open {}, starting over. The old file will be kept as {}: {}", file, broken(file).getFileName(), e.toString());
            return null;
        }
        try {
            T value = gson.fromJson(text, type);
            if (value == null) throw new IOException("the file is empty");
            return check.apply(value);
        } catch (Exception e) {
            Path backup = broken(file);
            try {
                Files.copy(file, backup, StandardCopyOption.REPLACE_EXISTING);
                LOG.warn("Couldn't read {}, starting over. The old file is kept as {}: {}", file, backup.getFileName(), e.toString());
            } catch (IOException copy) {
                LOG.warn("Couldn't read {} ({}) or back it up: {}", file, e, copy.toString());
            }
            return null;
        }
    }

    private static Path broken(Path file) {
        return file.resolveSibling(file.getFileName() + ".broken");
    }

    /** What a file holds. A virus scanner or a backup can have it locked for a moment, so it is tried a few times. */
    private static String text(Path file, Source from) throws IOException {
        for (int left = TRIES - 1; ; left--) {
            try {
                return new String(from.read(file), StandardCharsets.UTF_8);
            } catch (IOException e) {
                if (left == 0) throw e;
                try {
                    Thread.sleep(WAIT_MS);
                } catch (InterruptedException i) {
                    Thread.currentThread().interrupt();
                    throw e;
                }
            }
        }
    }

    /**
     * Saves the value as it is now, in the background. Later changes to it need another save. Of several saves in a row only the
     * newest is sure to be written. One that fails is logged and tried again.
     */
    public static void write(Path file, Gson gson, Object value) {
        String json = json(file, gson, value);
        if (json != null) QUEUE.add(file, json);
    }

    /**
     * Saves the value and waits for it, for the few times when what comes next depends on it. Returns false, and logs why, when
     * that failed. Then it isn't tried again.
     */
    public static boolean writeNow(Path file, Gson gson, Object value) {
        String json = json(file, gson, value);
        if (json == null) return false;
        boolean saved = QUEUE.add(file, json).join();
        QUEUE.settle(file);
        return saved;
    }

    private static String json(Path file, Gson gson, Object value) {
        try {
            return gson.toJson(value);
        } catch (RuntimeException e) {
            LOG.warn("Couldn't save {}: {}", file, e.toString());
            return null;
        }
    }

    /**
     * Writes the whole file next to the old one and then swaps them, so the old one stays intact until the new one is
     * complete.
     */
    static void replace(Path file, String text) throws IOException {
        // What it holds was never read, so it is only replaced once there is a copy. Until that works, the save is tried again.
        if (UNSEEN.contains(SaveQueue.key(file))) {
            if (Files.exists(file)) Files.copy(file, broken(file), StandardCopyOption.REPLACE_EXISTING);
            UNSEEN.remove(SaveQueue.key(file));
        }
        Path temp = file.resolveSibling(file.getFileName() + ".tmp");
        Files.createDirectories(file.getParent());
        try (FileChannel out = FileChannel.open(temp, StandardOpenOption.CREATE, StandardOpenOption.WRITE,
                StandardOpenOption.TRUNCATE_EXISTING)) {
            ByteBuffer bytes = ByteBuffer.wrap(text.getBytes(StandardCharsets.UTF_8));
            while (bytes.hasRemaining()) out.write(bytes);
            out.force(true); // on the disk before the swap, in case the computer goes down
        }
        try {
            Files.move(temp, file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } catch (AtomicMoveNotSupportedException e) {
            Files.move(temp, file, StandardCopyOption.REPLACE_EXISTING);
        }
    }
}
