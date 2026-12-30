package dev.lokaa.tyche.core;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The trackers have a line for Kismets only when some were used. */
class TrackerKismetLineTest {

    @Test
    void onlyOnceAKismetWasUsed() {
        TrackerStats.Bucket b = new TrackerStats.Bucket();
        b.runs = b.chests = 3;
        b.loot = 5e6;
        assertFalse(b.usedKismets());
        b.rerolls = 1;
        assertTrue(b.usedKismets(), "a Kismet without a price was used too");
        b.kismets = 1.7e6;
        assertTrue(b.usedKismets());
    }

    @Test
    void whatTheRerollsGainedStaysShort() {
        TrackerStats.Bucket b = new TrackerStats.Bucket();
        b.rerolls = b.judged = 12;
        double[] coins = {8_400_000, -950_000, 99_990_000, 99_996_000, -888_880_000, 999_960_000, 1_234_000_000};
        String[] texts = {"+8.40M", "-950.0K", "+99.99M", "+100.0M", "-888.9M", "+999.96M", "+1.23B"};
        for (int i = 0; i < coins.length; i++) {
            b.gained = coins[i];
            assertEquals(texts[i], b.gainedText());
        }
        b.judged = 9;
        assertEquals("+1.23B*", b.gainedText());
        assertEquals("9 of 12 rerolls", b.judgedText());
    }
}
