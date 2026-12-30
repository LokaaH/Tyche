package dev.lokaa.tyche.core;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.stream.LongStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SafeClickTest {

    private static final long T = 1_000_000;
    private final SafeClick reset = new SafeClick();

    @Test
    void itCountsDownAndThenAsks() {
        assertNull(reset.label("a", T));
        assertFalse(reset.click("a", T));
        assertEquals(List.of("Wait 3", "Wait 3", "Wait 2", "Wait 1", "Wait 1", "Click to reset", "Click to reset"),
                LongStream.of(0, 999, 1500, 2000, 2999, 3000, 7999).mapToObj(ms -> reset.label("a", T + ms)).toList());
        assertTrue(reset.click("a", T + 4000));
        assertNull(reset.label("a", T + 4001), "done once");
        assertFalse(reset.click("a", T + 4001));
    }

    /** They aren't saved up either, and don't make the wait longer. */
    @Test
    void clicksWhileItWaitsDoNothing() {
        reset.click("a", T);
        for (long ms = 0; ms < 3000; ms += 40) assertFalse(reset.click("a", T + ms), ms + " ms");
        assertEquals(SafeClick.State.READY, reset.state("a", T + 3000));
    }

    @Test
    void itGivesUpAfterAWhile() {
        reset.click("a", T);
        assertNull(reset.label("a", T + 8000));
        assertFalse(reset.click("a", T + 8000), "that only arms it again");
        assertEquals("Wait 3", reset.label("a", T + 8000));
    }

    @Test
    void onlyOneIsArmed() {
        reset.click("a", T);
        assertFalse(reset.click("b", T + 3500));
        assertNull(reset.label("a", T + 3500));
        reset.cancel();
        assertNull(reset.label("b", T + 3500));
        assertFalse(reset.click("b", T + 7000));
    }
}
