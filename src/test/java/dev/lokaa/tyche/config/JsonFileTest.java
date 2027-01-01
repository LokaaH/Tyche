package dev.lokaa.tyche.config;

import com.google.gson.Gson;
import com.google.gson.JsonObject;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

class JsonFileTest {

    private static final Gson GSON = new Gson();
    private static final String OLD = "{\"runs\":500}", NEW = "{\"runs\":1}";

    @TempDir
    Path dir;

    private static JsonObject json(String text) {
        return GSON.fromJson(text, JsonObject.class);
    }

    /** A virus scanner has it open while the game starts. */
    @Test
    void aFileThatIsLockedForAMomentIsReadAfterAll() throws IOException {
        Path file = Files.writeString(dir.resolve("tracker.json"), OLD);
        int[] tries = {0};
        JsonObject read = JsonFile.read(file, GSON, JsonObject.class, j -> j, f -> {
            if (++tries[0] < 3) throw new IOException("locked");
            return Files.readAllBytes(f);
        });
        assertEquals(json(OLD), read);
        assertTrue(JsonFile.writeNow(file, GSON, json(NEW)));
        assertFalse(Files.exists(dir.resolve("tracker.json.broken")));
    }

    /** What couldn't be read may be years of statistics, so nothing replaces it before there is a copy. */
    @Test
    void aFileThatStaysLockedIsKeptBesideTheNewOne() throws IOException {
        Path file = Files.writeString(dir.resolve("tracker.json"), OLD), kept = dir.resolve("tracker.json.broken");
        assertNull(JsonFile.read(file, GSON, JsonObject.class, j -> j, f -> {
            throw new IOException("locked");
        }));
        Path inTheWay = Files.createDirectories(kept).resolve("x");
        Files.writeString(inTheWay, "");
        assertFalse(JsonFile.writeNow(file, GSON, json(NEW)), "no copy, no save");
        assertEquals(OLD, Files.readString(file, StandardCharsets.UTF_8));
        Files.delete(inTheWay);
        Files.delete(kept);
        assertTrue(JsonFile.writeNow(file, GSON, json(NEW)));
        assertEquals(OLD, Files.readString(kept));
        assertEquals(NEW, Files.readString(file));
        assertTrue(JsonFile.writeNow(file, GSON, json("{}")));
        assertEquals(OLD, Files.readString(kept), "the copy is of the first one");
    }

    /** Started without a folder of its own, the game names its files from where it runs. */
    @Test
    void aLockedFileIsKeptHoweverItsPathIsWritten() throws IOException {
        Path file = Files.writeString(dir.resolve("tracker.json"), OLD), same = dir.resolve("other").resolve("..").resolve("tracker.json");
        Files.createDirectories(dir.resolve("other"));
        assertNull(JsonFile.read(same, GSON, JsonObject.class, j -> j, f -> {
            throw new IOException("locked");
        }));
        assertTrue(JsonFile.writeNow(same, GSON, json(NEW)));
        assertEquals(NEW, Files.readString(file));
        assertEquals(OLD, Files.readString(dir.resolve("tracker.json.broken")));
    }
}
