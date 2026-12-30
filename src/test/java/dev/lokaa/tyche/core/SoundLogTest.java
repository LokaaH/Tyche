package dev.lokaa.tyche.core;

import org.junit.jupiter.api.Test;

import java.time.ZoneOffset;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SoundLogTest {

    private static final String PLING = "minecraft:block.note_block.pling";
    private static final long END = 1_000_000;

    private int saves = 0;
    private final SoundLog.Store store = new SoundLog.Store();
    private final SoundLog log = new SoundLog(store, () -> saves++);

    private void end(long at) {
        log.runEnded(at, "F6", 304, "S+", "Recombobulator 3000 selected, 20,000 of 18,900");
    }

    private static ChestReading chest(boolean rerolled, String... loot) {
        return new ChestReading("Obsidian", List.of(loot).stream().map(n -> new ChestReading.ChestItem(null, n, List.of(), 1)).toList(),
                null, false, true, rerolled, false, List.of());
    }

    private static ChestReading locked(String loot) {
        return new ChestReading("Obsidian", chest(false, loot).items(), null, false, true, false, false, List.of(), true);
    }

    @Test
    void keepsTheSoundsAroundTheScoreLineOnly() {
        log.sound(END - 8_001, "a:early", 1, 1, true);
        log.sound(END - 8_000, "a:first", 1, 1, true);
        log.sound(END - 16, PLING, 1, 1, true);
        end(END);
        log.sound(END + 3_000, PLING, 1.5f, 1, false);
        log.sound(END + 5_000, "a:last", 1, 1, true);
        log.tick(END + 4_999);
        assertTrue(log.runs().isEmpty(), "sounds are still coming in");
        log.sound(END + 5_001, "a:late", 1, 1, true);
        log.tick(END + 5_001);
        assertEquals(List.of("-8.000s a:first pitch 1.000 volume 1.00 server",
                "-0.016s " + PLING + " pitch 1.000 volume 1.00 server",
                "+3.000s " + PLING + " pitch 1.500 volume 1.00 client",
                "+5.000s a:last pitch 1.000 volume 1.00 server"), log.runs().getFirst().sounds);
        assertEquals(1, saves);
        log.tick(END + 9_000);
        assertEquals(1, log.runs().size());
    }

    @Test
    void copiesInOneTickAreOneLineAndFootstepsAreLeftOut() {
        end(END);
        log.sound(END + 10, "a:b", 1, 1, true);
        log.sound(END + 10, "minecraft:block.stone.step", 1, 1, false);
        log.sound(END + 10, "a:c", 1, 1, true);
        log.sound(END + 11, "a:b", 1, 1, true);
        log.sound(END + 11, "a:b", 1, 1, false);
        log.sound(END + 100, "a:b", 1, 1, true);
        log.tick(END + 6_000);
        assertEquals(List.of("+0.010s a:b pitch 1.000 volume 1.00 server x2", "+0.010s a:c pitch 1.000 volume 1.00 server",
                "+0.011s a:b pitch 1.000 volume 1.00 client", "+0.100s a:b pitch 1.000 volume 1.00 server"), log.runs().getFirst().sounds);
    }

    @Test
    void notesTheFirstLootOfTheRunsChests() {
        log.chest(chest(false, "From another run"));
        end(END);
        log.tick(END + 5_000);
        log.chest(chest(false));
        assertEquals(1, saves);
        log.chest(locked("Recombobulator 3000"));
        log.chest(locked("Recombobulator 3000"));
        assertEquals(2, saves, "nothing new the second time");
        log.chest(chest(true, "Fuming Potato Book"));
        assertEquals("Recombobulator 3000 (RNG Meter locked)", log.runs().getFirst().chests.get("Obsidian"));
        log.reselected(END + 60_000);
        log.reselected(END + 90_000);
        assertEquals(60.0, log.runs().getFirst().reselected);
        log.left();
        log.chest(chest(false, "From Croesus"));
        assertFalse(log.text(ZoneOffset.UTC).contains("Croesus"));
    }

    @Test
    void booksAreToldApart() {
        end(END);
        log.chest(new ChestReading("Bedrock", List.of(
                new ChestReading.ChestItem("ENCHANTMENT_ULTIMATE_ONE_FOR_ALL_1", "Enchanted Book", List.of("Combinable in Anvil", "", "One For All I", "Something it does"), 1),
                new ChestReading.ChestItem("ENCHANTMENT_REJUVENATE_1", "Enchanted Book", List.of("Rejuvenate I"), 1),
                new ChestReading.ChestItem(null, "Enchanted Book", List.of(), 1)),
                null, false, true, false, false, List.of()));
        log.tick(END + 5_000);
        assertEquals("Enchanted Book (One For All I), Enchanted Book (Rejuvenate I), Enchanted Book",
                log.runs().getFirst().chests.get("Bedrock"));
    }

    @Test
    void aRunSaysWhenSoundsWereLost() {
        for (int i = 0; i < SoundLog.MAX_SOUNDS + 3; i++) log.sound(END - 5_000 + i, "a:" + i, 1, 1, true);
        end(END);
        log.tick(END + 5_000);
        assertEquals("Too many sounds: those up to -4.998s are missing", log.runs().getFirst().sounds.getFirst());
        assertEquals("-4.997s a:3 pitch 1.000 volume 1.00 server", log.runs().getFirst().sounds.get(1));

        end(END + 60_000);
        log.tick(END + 65_000);
        assertEquals(List.of(), log.runs().getLast().sounds, "the next run lost nothing");
    }

    @Test
    void anotherRunSoonAfterClosesTheFirst() {
        end(END);
        log.sound(END + 100, "a:b", 1, 1, true);
        end(END + 2_000);
        log.left(); // the run is still written down when you leave at once
        log.tick(END + 7_000);
        assertEquals(2, log.runs().size());
        assertEquals(List.of("-1.900s a:b pitch 1.000 volume 1.00 server"), log.runs().getLast().sounds);
    }

    @Test
    void keepsTheLatestRunsAndPutsTheNewestFirst() {
        for (int i = 0; i <= SoundLog.MAX_RUNS; i++) {
            end(END + i * 60_000L);
            log.tick(END + i * 60_000L + 5_000);
        }
        assertEquals(SoundLog.MAX_RUNS, log.runs().size());
        assertEquals(END + 60_000, log.runs().getFirst().time);
        assertTrue(log.text(ZoneOffset.UTC).startsWith("""
                F6, 1970-01-01 00:36:40, score 304 (S+)
                Meter: Recombobulator 3000 selected, 20,000 of 18,900
                Reselected line: not seen
                Chests: none opened in the dungeon

                F6, 1970-01-01 00:35:40"""));
    }

    @Test
    void aDamagedFileIsPutInOrder() {
        SoundLog.Run bad = new SoundLog.Run();
        bad.floor = "F6";
        bad.sounds = null;
        bad.chests = null;
        store.runs.add(null);
        store.runs.add(bad);
        assertEquals(1, store.check().runs.size());
        assertNull(bad.reselected);
        assertTrue(log.text(ZoneOffset.UTC).contains("score 0"));
    }
}
