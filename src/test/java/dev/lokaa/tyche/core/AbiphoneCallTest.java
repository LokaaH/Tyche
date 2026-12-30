package dev.lokaa.tyche.core;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AbiphoneCallTest {

    private final AbiphoneCall call = new AbiphoneCall();

    @Test
    void silenceEndsItAfterFiveSeconds() {
        assertFalse(call.ringing(0));
        call.start(0);
        assertTrue(call.ringing(4999));
        assertFalse(call.ringing(5000));
    }

    @Test
    void everyRingStartsTheWaitAgain() {
        call.start(0);
        call.chat("§e✆ Ring... ", 3000);
        call.chat("§e✆ RING... RING...", 6000);
        call.chat("✆ Ring... Ring... Ring...", 9000);
        assertTrue(call.ringing(13_999));
        assertFalse(call.ringing(14_000));
    }

    @Test
    void anotherCallComingInDoesNotCount() {
        call.start(0);
        call.chat("§a✆ RING... RING...  §2§l[PICK UP]", 4000);
        call.chat("Party > Someone: ✆ Ring...", 4000);
        assertFalse(call.ringing(5000));
    }

    @Test
    void noAnswerEndsItAtOnce() {
        call.start(0);
        call.chat("✆ Ring...", 1000);
        call.chat("§c✆ No answer.", 1500);
        assertFalse(call.ringing(1500));
    }
}
