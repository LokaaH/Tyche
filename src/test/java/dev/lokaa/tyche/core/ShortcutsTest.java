package dev.lokaa.tyche.core;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class ShortcutsTest {

    @Test
    void eachShortcutStandsForItsCommand() {
        assertEquals("warp dungeon_hub", Shortcuts.all().get("dh"));
        assertEquals("joininstance CATACOMBS_FLOOR_ONE", Shortcuts.all().get("f1"));
        assertEquals("joininstance MASTER_CATACOMBS_FLOOR_SEVEN", Shortcuts.all().get("m7"));
        assertEquals("joininstance KUUDRA_NORMAL", Shortcuts.all().get("t1"));
        assertEquals("joininstance KUUDRA_INFERNAL", Shortcuts.all().get("t5"));
        assertEquals(1 + 7 + 7 + 5, Shortcuts.all().size());
    }
}
