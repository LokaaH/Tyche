package dev.lokaa.tyche.config;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class OldFilesTest {

    @TempDir
    Path dir;

    private List<String> names() throws IOException {
        try (var files = Files.list(dir)) {
            return files.map(p -> p.getFileName().toString()).sorted().toList();
        }
    }

    @Test
    void everyFileKeepsItsContentUnderTheNewName() throws IOException {
        List<String> ends = List.of("-before-reset.json", "-chests.csv", "-tracker.json", ".json", ".json.broken");
        for (String end : ends) Files.writeString(dir.resolve("kismetcalc" + end), "saved" + end);
        OldFiles.rename(dir);
        assertEquals(ends.stream().map(end -> "tyche" + end).toList(), names());
        for (String end : ends) assertEquals("saved" + end, Files.readString(dir.resolve("tyche" + end)));
    }

    @Test
    void aNewFileIsNeverReplaced() throws IOException {
        Files.writeString(dir.resolve("kismetcalc.json"), "old");
        Files.writeString(dir.resolve("tyche.json"), "new");
        OldFiles.rename(dir);
        assertEquals("new", Files.readString(dir.resolve("tyche.json")));
        assertEquals("old", Files.readString(dir.resolve("kismetcalc.json")));
    }

    @Test
    void otherModsFilesAndFoldersStay() throws IOException {
        Files.writeString(dir.resolve("kismetcalculator.json"), "");
        Files.createDirectory(dir.resolve("kismetcalc-folder"));
        OldFiles.rename(dir);
        assertEquals(List.of("kismetcalc-folder", "kismetcalculator.json"), names());
    }

    @Test
    void withoutAConfigFolderNothingHappens() {
        OldFiles.rename(dir.resolve("none"));
        assertFalse(Files.exists(dir.resolve("none")));
    }

    @Test
    void oldSettingsAndBoostsAreReadAfterwards() {
        Path old = dir.resolve("kismetcalc.json");
        var s = settings(old);
        s.kismetManualPrice = 1_600_000.0;
        s.sackKismets.put("profile", 7);
        ConfigIO.save(old, s);
        settings(old); // waits for the save
        OldFiles.rename(dir);
        var now = settings(dir.resolve("tyche.json"));
        assertEquals(1_600_000.0, now.kismetManualPrice);
        assertEquals(7, now.sackKismets.get("profile"));
    }

    private static dev.lokaa.tyche.core.Settings settings(Path file) {
        return ConfigIO.load(file);
    }
}
