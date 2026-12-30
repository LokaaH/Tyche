package dev.lokaa.tyche.core;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class UnfoldingButtonTest {

    private static final long T = 1_000_000_000;
    private final UnfoldingButton reset = new UnfoldingButton();

    private void open() {
        assertFalse(reset.update(true, true, T));
        assertTrue(reset.update(true, true, T + 200));
    }

    @Test
    void itStaysOpenOnItsWords() {
        open();
        assertTrue(reset.update(false, true, T + 300));
        assertTrue(reset.update(false, true, T + 60_000));
    }

    @Test
    void itClosesWhenTheMouseLeaves() {
        open();
        assertFalse(reset.update(false, false, T + 300));
        assertFalse(reset.update(false, true, T + 400), "the words alone don't open it");
    }

    @Test
    void passingOverTheIconDoesNotOpenIt() {
        assertFalse(reset.update(true, true, T));
        assertFalse(reset.update(true, true, T + 199));
        assertFalse(reset.update(false, true, T + 210));
        assertFalse(reset.update(true, true, T + 300), "each visit counts from its own start");
        assertTrue(reset.update(true, true, T + 500));
    }

    @Test
    void aClockThatIsPutBackOnlyStartsTheWaitAgain() {
        assertFalse(reset.update(true, true, T));
        assertFalse(reset.update(true, true, T - 3_600_000));
        assertTrue(reset.update(true, true, T - 3_600_000 + 200));
        assertTrue(reset.update(false, true, T - 7_200_000), "nor does it close an open one");
        assertFalse(reset.update(false, false, T - 7_200_000));
    }

    @Test
    void outOfSightItStartsOver() {
        open();
        reset.close();
        assertFalse(reset.update(true, true, T + 210));
    }
}
