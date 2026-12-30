package dev.lokaa.tyche.core;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class EveryTest {

    @Test
    void aClockThatIsSetBackDoesNotFreezeThePanel() {
        long opened = 10_000_000;
        assertFalse(Every.due(opened + 249, opened, 250));
        assertTrue(Every.due(opened + 250, opened, 250));
        assertTrue(Every.due(opened - 3_600_000, opened, 250));
    }
}
