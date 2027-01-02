package dev.lokaa.tyche.core;

import org.junit.jupiter.api.Test;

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
}
