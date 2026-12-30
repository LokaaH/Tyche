package dev.lokaa.tyche.config;

import com.google.gson.Gson;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Saving in the background: many saves at once, slow and broken disks, and a game that closes or dies in the middle. */
@Timeout(60)
class SaveQueueTest {

    private static final Gson GSON = new Gson();
    private static final Path A = Path.of("a.json"), B = Path.of("b.json"), C = Path.of("c.json");

    @TempDir
    Path dir;
    /** What reached the disk, in order, as "a.json 1". */
    private final List<String> written = Collections.synchronizedList(new ArrayList<>());

    private void note(Path file, String text) {
        written.add(file.getFileName() + " " + text);
    }

    /** Writes one file for each permit. */
    private static final class Gate {
        final Semaphore started = new Semaphore(0), open = new Semaphore(0);

        void pass() {
            started.release();
            open.acquireUninterruptibly();
        }
    }

    @Test
    void aSaveNeverWaitsForTheDiskAndOnlyTheNewestIsWritten() {
        Gate disk = new Gate();
        SaveQueue queue = new SaveQueue((file, text) -> {
            disk.pass();
            note(file, text);
        });
        queue.add(A, "1");
        disk.started.acquireUninterruptibly();
        // The disk hangs in the middle of the first one, and all of this still returns.
        for (int i = 2; i <= 10_000; i++) queue.add(A, "" + i);
        CompletableFuture<Boolean> overtaken = queue.add(B, "1");
        queue.add(C, "1");
        CompletableFuture<Boolean> last = queue.add(B, "2");
        assertFalse(queue.finish(50), "nothing is written yet");
        assertTrue(written.isEmpty());
        disk.open.release(100);
        assertTrue(queue.finish(10_000));
        assertEquals(List.of("a.json 1", "a.json 10000", "b.json 2", "c.json 1"), written);
        assertTrue(overtaken.join() && last.join());
    }

    @Test
    void aReaderGetsTheNewestSave() throws Exception {
        Path file = dir.resolve("config/a.json");
        for (int i = 0; i < 200; i++) {
            JsonFile.write(file, GSON, Map.of("n", i));
            if (i % 20 == 0) assertEquals((double) i, JsonFile.read(file, GSON, Map.class, m -> m).get("n"));
        }
        assertEquals(199.0, JsonFile.read(file, GSON, Map.class, m -> m).get("n"));
        assertFalse(Files.exists(dir.resolve("config/a.json.tmp")));
    }

    /** The value is taken when it is saved. The game changes it further while the file is being written. */
    @Test
    void laterChangesDontGetIntoAnEarlierSave() {
        Path file = dir.resolve("list.json");
        List<Integer> value = new ArrayList<>();
        for (int i = 0; i < 20_000; i++) value.add(i);
        JsonFile.write(file, GSON, value);
        value.clear();
        assertEquals(20_000, JsonFile.read(file, GSON, List.class, l -> l).size());
    }

    @Test
    void aFailedSaveIsTriedAgainUntilItWorks() {
        int[] tries = {0};
        SaveQueue queue = new SaveQueue((file, text) -> {
            if (file.endsWith(A) && ++tries[0] <= 2) throw new IOException("in use by another program");
            note(file, text);
        });
        assertFalse(queue.add(A, "1").join());
        // Other files don't wait for it.
        assertTrue(queue.add(B, "1").join());
        assertEquals(List.of("b.json 1"), written);
        until(() -> written.size() == 2);
        assertEquals(List.of("b.json 1", "a.json 1"), written);
        assertTrue(queue.finish(1_000));
        assertEquals(3, tries[0]);
    }

    @Test
    void aFailedSaveNeverReplacesANewerOne() {
        Gate disk = new Gate();
        SaveQueue queue = new SaveQueue((file, text) -> {
            disk.pass();
            if (text.equals("old")) throw new IOException("no");
            note(file, text);
        });
        CompletableFuture<Boolean> old = queue.add(A, "old");
        disk.started.acquireUninterruptibly();
        queue.add(A, "new"); // while the old one is being written
        disk.open.release(100);
        assertFalse(old.join());
        assertTrue(queue.finish(5_000));
        assertEquals(List.of("a.json new"), written);
    }

    @Test
    void closingTriesAFailedSaveAgainAtOnceAndThenGivesUp() {
        boolean[] broken = {true};
        int[] tries = {0};
        SaveQueue queue = new SaveQueue((file, text) -> {
            tries[0]++;
            if (broken[0]) throw new IOException("no");
            note(file, text);
        });
        for (int i = 0; i < 3; i++) queue.add(A, "" + i).join();
        broken[0] = false;
        assertTrue(queue.finish(5_000));
        assertEquals(List.of("a.json 2"), written);
        broken[0] = true;
        tries[0] = 0;
        queue.add(B, "1");
        assertFalse(queue.finish(5_000));
        assertEquals(3, tries[0]);
        assertEquals(1, written.size());
    }

    /** Someone edits the file by hand and reloads it. A save that couldn't be written before mustn't undo that later. */
    @Test
    void aFileThatIsReadIsNoLongerReplacedByAnOlderSave() throws Exception {
        int[] tries = {0};
        SaveQueue queue = new SaveQueue((file, text) -> {
            tries[0]++;
            throw new IOException("no");
        });
        assertFalse(queue.add(A, "1").join());
        queue.settle(A);
        int before = tries[0];
        Thread.sleep(600);
        assertEquals(before, tries[0]);
        queue.settle(B); // nothing to wait for
    }

    @Test
    void anErrorInOneSaveDoesntStopTheOthers() {
        SaveQueue queue = new SaveQueue((file, text) -> {
            if (file.endsWith(A)) throw new OutOfMemoryError("a test");
            note(file, text);
        });
        assertFalse(queue.add(A, "1").join());
        assertTrue(queue.add(B, "1").join());
    }

    /** The disk is full or the game dies while the new file is being written. */
    @Test
    void aSaveCutOffHalfwayLeavesTheOldFileAndTheNextOneWorks() throws Exception {
        Path file = dir.resolve("a.json");
        assertTrue(JsonFile.writeNow(file, GSON, Map.of("a", 1)));
        Files.writeString(dir.resolve("a.json.tmp"), "{\"a\":2222222222222222222222222222"); // what is left of it
        assertEquals(1.0, JsonFile.read(file, GSON, Map.class, m -> m).get("a"));
        assertTrue(JsonFile.writeNow(file, GSON, Map.of("a", 3)));
        assertEquals("{\"a\":3}", Files.readString(file));
        assertFalse(Files.exists(dir.resolve("a.json.tmp")));
        assertFalse(Files.exists(dir.resolve("a.json.broken")));
    }

    /** Files from before saving moved to the background, and what is written now, look the same. */
    @Test
    void theFilesThemselvesDidntChange() throws Exception {
        Path file = dir.resolve("a.json");
        Files.writeString(file, "{\"name\":\"\u00e9\u2605\",\"n\":null,\"list\":[1,2]}");
        Object value = JsonFile.read(file, new Gson(), com.google.gson.JsonObject.class, m -> m);
        assertTrue(JsonFile.writeNow(file, new com.google.gson.GsonBuilder().serializeNulls().create(), value));
        assertEquals("{\"name\":\"\u00e9\u2605\",\"n\":null,\"list\":[1,2]}", Files.readString(file));
    }

    // ---- a game of its own, which closes or is killed ----

    private Process game(String how) throws IOException {
        return new ProcessBuilder(Path.of(System.getProperty("java.home"), "bin", "java").toString(),
                "-cp", System.getProperty("java.class.path"), Game.class.getName(), dir.toString(), how)
                .redirectErrorStream(true).redirectOutput(dir.resolve("out.txt").toFile()).start();
    }

    @Test
    void closingTheGameWritesEverythingThatWaits() throws Exception {
        for (String how : List.of("exit", "crash")) {
            Process game = game(how);
            assertTrue(game.waitFor(30, TimeUnit.SECONDS));
            for (int f = 0; f < Game.FILES; f++) {
                Map<?, ?> saved = JsonFile.read(dir.resolve(f + ".json"), GSON, Map.class, m -> m);
                assertNotNull(saved, how + ": " + Files.readString(dir.resolve("out.txt")));
                assertEquals(how + " 500", saved.get("n"));
            }
        }
    }

    @Test
    void aKilledGameNeverLeavesADamagedFile() throws Exception {
        Path file = dir.resolve("0.json");
        for (int i = 0; i < 5; i++) {
            Process game = game("forever");
            until(() -> Files.exists(file));
            Thread.sleep(100 + 37 * i);
            game.destroyForcibly().waitFor();
            Map<?, ?> saved = JsonFile.read(file, GSON, Map.class, m -> m);
            assertNotNull(saved);
            assertEquals(Game.FILLER, saved.get("filler"));
            assertFalse(Files.exists(dir.resolve("0.json.broken")));
            Files.delete(file);
        }
    }

    private interface Check {
        boolean done() throws Exception;
    }

    private static void until(Check check) {
        try {
            for (int i = 0; i < 1_000; i++) {
                if (check.done()) return;
                Thread.sleep(10);
            }
        } catch (Exception e) {
            throw new AssertionError(e);
        }
        throw new AssertionError("It never happened");
    }

    /** Stands for the game: saves a lot and then ends in one of three ways. */
    static final class Game {
        static final int FILES = 4;
        static final String FILLER = "x".repeat(200_000);

        public static void main(String[] args) {
            Path dir = Path.of(args[0]);
            boolean forever = args[1].equals("forever");
            for (int n = 1; forever || n <= 500; n++) {
                for (int f = 0; f < FILES; f++) {
                    JsonFile.write(dir.resolve(f + ".json"), GSON, Map.of("n", args[1] + " " + n, "filler", FILLER));
                }
            }
            if (args[1].equals("crash")) throw new IllegalStateException("the game crashed"); // Java still runs its last steps
            System.exit(0);
        }
    }
}
