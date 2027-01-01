package dev.lokaa.tyche.price;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RateLimitTest {

    /** Takes a request at the first moment it may go. */
    private static long next(RateLimit limit, long now, Need need) {
        long at = now + limit.delay(now, need);
        assertTrue(limit.take(at, need));
        return at;
    }

    @Test
    void aBurstGoesQuicklyButNeverBreaksCoflnetsLimits() {
        RateLimit limit = new RateLimit();
        List<Long> at = new ArrayList<>();
        long now = 0;
        for (int i = 0; i < 300; i++) at.add(now = next(limit, now, Need.NOW));
        assertTrue(at.get(13) < 1_500, "The 14 auction items of M7 took " + at.get(13) + " ms");
        for (int i = 0; i < at.size(); i++) {
            long from = at.get(i);
            assertTrue(at.stream().filter(t -> t >= from && t < from + 10_000).count() <= 28);
            assertTrue(at.stream().filter(t -> t >= from && t < from + 60_000).count() <= 80);
        }
    }

    @Test
    void lookupsAheadOfTimeLeaveRoomForAChest() {
        RateLimit limit = new RateLimit();
        long now = 0;
        for (int i = 0; i < 100; i++) now = next(limit, now, Need.AHEAD);
        long opened = now;
        for (int i = 0; i < 14; i++) now = next(limit, now, Need.NOW);
        assertTrue(now - opened < 1_500, "Took " + (now - opened) + " ms");
    }

    /** All of a table's prices at once must not make the next chest wait until the ten seconds are over. */
    @Test
    void aTableLeavesRoomForWhatTheNextChestHolds() {
        RateLimit limit = new RateLimit();
        long now = 0;
        for (int i = 0; i < 24; i++) now = next(limit, now, Need.SOON);
        assertTrue(now < 2_500);
        assertTrue(limit.delay(now, Need.SOON) > 7_000);
        for (int i = 0; i < 4; i++) now = next(limit, now, Need.NOW);
        assertTrue(now < 3_000);
        assertTrue(limit.delay(now, Need.NOW) > 6_000, "And together they stay under Coflnet's limits");
    }

    /** Windows sets a wrong clock right some time after the start. An hour back must not hold every price up for an hour. */
    @Test
    void aClockThatIsSetBackHoldsNothingUp() {
        RateLimit limit = new RateLimit();
        long now = 7_200_000;
        for (int i = 0; i < 28; i++) now = next(limit, now, Need.NOW);
        long wait = limit.delay(now, Need.NOW);
        assertTrue(wait > 6_000);
        assertEquals(wait, limit.delay(now - 3_600_000, Need.NOW), "What was asked just before still counts");
        assertTrue(limit.take(now - 3_600_000 + wait, Need.NOW));

        limit = new RateLimit();
        now = next(limit, 7_200_000, Need.NOW);
        limit.pause(now, 5_000);
        assertEquals(5_000, limit.delay(now - 3_600_000, Need.NOW));

        now = System.currentTimeMillis();
        assertTrue(LookupQueue.within(now - 1_000, 60_000));
        assertFalse(LookupQueue.within(now - 61_000, 60_000));
        assertFalse(LookupQueue.within(now + 3_600_000, 60_000), "Or prices would be an hour old before the next look");
    }

    @Test
    void aRefusalHoldsEverythingBack() {
        RateLimit limit = new RateLimit();
        limit.pause(1_000, 5_000);
        assertEquals(5_000, limit.delay(1_000, Need.NOW));
        limit.pause(1_000, 2_000);
        assertEquals(5_000, limit.delay(1_000, Need.NOW), "A shorter one doesn't cut it short");
        assertEquals(0, limit.delay(6_000, Need.NOW));
        assertEquals(7_000, Site.retryAfter("7"));
        assertEquals(86_400_000, Site.retryAfter("9223372036854775807"), "Not a time in the past, which would hold nothing back");
        assertEquals(5_000, Site.retryAfter("Wed, 21 Oct 2026 07:28:00 GMT"));
    }
}
