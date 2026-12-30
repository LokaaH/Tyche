package dev.lokaa.tyche.core;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

class TrackerPlaceTest {

    private static List<TrackerPlace> shown(boolean on, boolean onlyAtChests, boolean around) {
        List<TrackerPlace> out = new ArrayList<>();
        for (TrackerPlace p : TrackerPlace.values()) if (p.shows(on, onlyAtChests, around)) out.add(p);
        return out;
    }

    @Test
    void itShowsWhereThePlayerWantsIt() {
        assertFalse(new Settings().normalise().trackerOnlyAtChests, "as before, until it is turned on");
        // In the Dungeon Hub or after a run, and anywhere else.
        assertEquals(List.of(TrackerPlace.values()), shown(true, false, true));
        assertEquals(List.of(TrackerPlace.CHEST), shown(true, false, false));
        assertEquals(List.of(TrackerPlace.CHEST, TrackerPlace.CHEST_LIST), shown(true, true, true));
        assertEquals(List.of(TrackerPlace.CHEST), shown(true, true, false));
        // Off is off everywhere.
        for (boolean only : new boolean[]{false, true}) for (boolean around : new boolean[]{false, true}) assertEquals(List.of(), shown(false, only, around));
    }
}
