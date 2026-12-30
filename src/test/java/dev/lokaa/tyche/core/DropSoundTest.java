package dev.lokaa.tyche.core;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DropSoundTest {

    private static final String PLING = "minecraft:block.note_block.pling", RECOMB = "Recombobulator 3000";
    private static final long END = 1_000_000;

    private final DropSound s = new DropSound();

    private void boss() {
        s.chat("§4[BOSS] Sadan§r§f: ENOUGH!", () -> true);
    }

    @Test
    void theNoteJustBeforeTheScoreIsTheDrop() {
        boss();
        s.sound(END - 20, PLING, 1);
        s.runEnded(END, RECOMB);
        assertEquals("Recombobulator 3000 dropped, check your chests", s.poll(END + 10).text());
        assertNull(s.poll(END + 20), "told once");
        assertFalse(s.listening());
    }

    @Test
    void theNoteMayComeJustAfterTheScore() {
        boss();
        s.runEnded(END, RECOMB);
        assertNull(s.poll(END));
        s.sound(END + 40, PLING, 1);
        assertEquals(RECOMB, s.poll(END + 50).drop());
    }

    @Test
    void theNotesOfEveryRunSayNothing() {
        boss();
        s.sound(END - DropSound.WINDOW - 1, PLING, 1);
        s.sound(END - 20, PLING, 1.06f);
        s.sound(END - 20, "minecraft:block.note_block.harp", 1);
        s.runEnded(END, RECOMB);
        assertNull(s.poll(END + 400));
        assertNull(s.poll(END + DropSound.WINDOW + 1));
        assertFalse(s.listening(), "it stops soon after the score");
        s.sound(END + 2_000, PLING, 2);
        s.sound(END + 3_000, PLING, 1);
        assertNull(s.poll(END + 3_000));
    }

    @Test
    void itListensInTheBossFightOnly() {
        assertFalse(s.listening());
        s.chat("[BOSS] The Watcher: You have proven yourself. You may pass.", () -> true);
        s.chat("[MVP+] Someone: [BOSS] Sadan: ENOUGH!", () -> true);
        s.chat("[BOSS] Arachne: With your sacrifice.", () -> false);
        assertFalse(s.listening());
        s.sound(END - 20, PLING, 1);
        s.runEnded(END, RECOMB);
        assertNull(s.poll(END));
        boss();
        assertTrue(s.listening());
        s.stop();
        assertFalse(s.listening());
    }

    @Test
    void theDungeonIsLookedForOnlyWhenABossSpeaks() {
        s.chat("You have joined the party", () -> {
            throw new AssertionError("an ordinary line");
        });
    }

    @Test
    void aDropTheModDoesNotKnowIsStillTold() {
        boss();
        s.sound(END - 20, PLING, 1);
        s.runEnded(END, null);
        assertEquals("Your RNG meter drop fell, check your chests", s.poll(END).text());
        assertFalse(s.listening());
    }
}
