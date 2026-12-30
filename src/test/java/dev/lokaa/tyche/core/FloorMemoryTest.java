package dev.lokaa.tyche.core;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class FloorMemoryTest {

    private static final long MINUTE = 60_000;

    @Test
    void theLatestOfCroesusAndAFinishedRunCounts() {
        FloorMemory m = new FloorMemory();
        assertNull(m.recent(0));
        m.croesus("M5", 0);
        m.runEnded("M7", 6 * MINUTE);
        assertEquals("M7 from your last run", seen(m, 7 * MINUTE));
        m.croesus("M5", 8 * MINUTE);
        assertEquals("M5 from Croesus", seen(m, 9 * MINUTE));
    }

    @Test
    void itIsForgottenAfterAQuarterOfAnHour() {
        FloorMemory m = new FloorMemory();
        m.runEnded("M7", 0);
        assertEquals("M7 from your last run", seen(m, FloorMemory.TTL - 1));
        assertNull(m.recent(FloorMemory.TTL));
    }

    private static String seen(FloorMemory m, long now) {
        return m.recent(now).floor() + " " + m.recent(now).how();
    }
}
