package dev.lokaa.tyche.config;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LineFileTest {

    @TempDir
    Path dir;

    @Test
    void thereIsNoFileBeforeTheFirstLine() {
        LineFile file = new LineFile(dir.resolve("log.csv"), "a,b");
        assertTrue(file.flush());
        assertEquals(List.of(), file.read());
        assertFalse(Files.exists(file.path()));
    }

    @Test
    void linesAreAddedUnderOneHeaderAlsoAfterARestart() throws Exception {
        Path path = dir.resolve("log.csv");
        LineFile file = new LineFile(path, "a,b");
        file.add("1,2");
        file.add("3,ä");
        assertEquals(List.of("a,b", "1,2", "3,ä"), file.read());
        LineFile next = new LineFile(path, "a,b");
        next.add("5,6");
        long end = System.nanoTime() + 5_000_000_000L; // in the background, without anyone asking
        while (Files.readAllLines(path).size() < 4 && System.nanoTime() < end) Thread.sleep(5);
        assertEquals(List.of("a,b", "1,2", "3,ä", "5,6"), Files.readAllLines(path));
    }

    @Test
    void linesWaitWhileTheFileCannotBeWritten() throws Exception {
        Path path = dir.resolve("log.csv");
        Files.createDirectory(path); // stands for one that a spreadsheet has locked
        LineFile file = new LineFile(path, "a,b");
        file.add("1,2");
        assertFalse(file.flush());
        file.add("3,4");
        Files.delete(path);
        assertTrue(file.flush());
        assertEquals(List.of("a,b", "1,2", "3,4"), file.read());
    }

    @Test
    void everyLineArrivesOnceFromManyThreads() throws Exception {
        LineFile file = new LineFile(dir.resolve("log.csv"), "n");
        Thread[] all = new Thread[4];
        for (int t = 0; t < all.length; t++) {
            int from = t * 500;
            all[t] = new Thread(() -> {
                for (int i = 0; i < 500; i++) file.add(String.valueOf(from + i));
            });
            all[t].start();
        }
        for (Thread t : all) t.join();
        List<String> lines = file.read();
        assertEquals(2001, lines.size());
        assertEquals(2001, lines.stream().distinct().count());
    }

    @Test
    void aFullFileIsSetAsideAndTheOneBeforeItGoes() throws Exception {
        Path path = dir.resolve("log.csv"), old = dir.resolve("log-old.csv");
        LineFile file = new LineFile(path, "a,b", 12);
        for (int i = 1; i <= 3; i++) {
            file.add(i + "," + i);
            assertTrue(file.flush());
        }
        assertEquals(List.of("a,b", "1,1", "2,2"), Files.readAllLines(old));
        assertEquals(List.of("a,b", "3,3"), Files.readAllLines(path));
        assertEquals(List.of("a,b", "1,1", "2,2", "a,b", "3,3"), file.read());
        // Also after a restart, and nothing is moved before there is something to write.
        LineFile next = new LineFile(path, "a,b", 12);
        next.add("4,4");
        assertEquals(List.of("a,b", "1,1", "2,2", "a,b", "3,3", "4,4"), next.read());
        next.add("5,5");
        assertEquals(List.of("a,b", "3,3", "4,4", "a,b", "5,5"), next.read());
    }

    @Test
    void aFullFileThatCannotBeSetAsideGoesOn() throws Exception {
        Path path = dir.resolve("log.csv"), old = dir.resolve("log-old.csv");
        Files.createDirectories(old.resolve("in the way")); // stands for a full one that a spreadsheet has locked
        LineFile file = new LineFile(path, "a,b", 4);
        for (String line : List.of("1,1", "2,2")) {
            file.add(line);
            assertTrue(file.flush());
        }
        assertEquals(List.of("a,b", "1,1", "2,2"), Files.readAllLines(path));
    }
}
