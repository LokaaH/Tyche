package dev.lokaa.tyche.core;

import dev.lokaa.tyche.core.TrackerSwitch.Playing;
import org.junit.jupiter.api.Test;

import static dev.lokaa.tyche.core.Settings.TrackerGame.DUNGEONS;
import static dev.lokaa.tyche.core.Settings.TrackerGame.KUUDRA;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class TrackerSwitchTest {

    private final TrackerSwitch s = new TrackerSwitch();

    @Test
    void itFollowsWhatIsPlayedAndStaysWithTheLast() {
        assertNull(s.follow(null, null), "nothing is known yet");
        assertEquals(KUUDRA, s.follow(null, Playing.SKULL));
        assertEquals(KUUDRA, s.follow(null, Playing.FIGHT));
        assertNull(s.follow(null, null), "back in a hub");
        assertEquals(DUNGEONS, s.follow(null, Playing.RUN));
        assertNull(s.follow(null, null));
    }

    @Test
    void aChestGoesBeforeWhatIsPlayed() {
        s.follow(null, Playing.SKULL);
        assertEquals(DUNGEONS, s.follow(DUNGEONS, Playing.SKULL));
        assertNull(s.follow(DUNGEONS, Playing.FIGHT), "still looking at it");
        assertNull(s.follow(null, Playing.FIGHT), "closing it changes nothing");
        assertEquals(KUUDRA, s.follow(KUUDRA, null));
        assertEquals(DUNGEONS, s.follow(DUNGEONS, null), "from one to the other");
    }

    /** What the player picks with the buttons stays until they open a chest or play something again. */
    @Test
    void itLeavesThePlayersChoiceAlone() {
        s.follow(null, Playing.RUN);
        for (int i = 0; i < 3; i++) assertNull(s.follow(null, Playing.RUN));
        s.worldChanged();
        assertEquals(DUNGEONS, s.follow(null, Playing.RUN), "the next run");
        s.follow(KUUDRA, null);
        for (int i = 0; i < 3; i++) assertNull(s.follow(KUUDRA, null));
        s.follow(null, null);
        assertEquals(KUUDRA, s.follow(KUUDRA, null), "the next chest");
    }
}
