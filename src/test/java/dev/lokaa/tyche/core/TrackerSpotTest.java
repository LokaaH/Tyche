package dev.lokaa.tyche.core;

import dev.lokaa.tyche.core.TrackerSpot.Area;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TrackerSpotTest {

    /** A six-row chest on 1280x720 at GUI scale 2. */
    private static final Area CHEST = new Area(232, 69, 176, 222);

    private static TrackerSpot at(int x, int y, Area panel) {
        return TrackerSpot.beside(640, 360, x, y, 100, 90, 1, CHEST, panel);
    }

    @Test
    void itStaysInItsPlaceWhenThatIsFree() {
        assertEquals(new TrackerSpot(4, 40, 1), at(4, 40, null));
        assertEquals(new TrackerSpot(4, 40, 1), at(4, 40, new Area(412, 69, 150, 40)));
    }

    @Test
    void itMakesWayForThePanel() {
        assertEquals(new TrackerSpot(40, 113, 1), at(40, 70, new Area(40, 69, 188, 40)));
    }

    @Test
    void itNeverCoversTheChest() {
        assertEquals(new TrackerSpot(412, 100, 1), at(300, 100, null));
        assertEquals(new TrackerSpot(128, 100, 1), at(240, 100, null));
        assertEquals(new TrackerSpot(412, 100, 1), TrackerSpot.beside(640, 360, 300, 100, 200, 90, 1, new Area(60, 69, 348, 222), null));
    }

    @Test
    void itGoesToTheNearestFreePlace() {
        // Let go on the panel, near its lower edge, near its upper edge and near the screen's edge.
        Area panel = new Area(412, 120, 150, 100);
        assertEquals(new TrackerSpot(420, 224, 1), at(420, 200, panel));
        assertEquals(new TrackerSpot(420, 26, 1), at(420, 50, panel));
        assertEquals(new TrackerSpot(540, 26, 1), at(700, 40, panel));
        // Let go on the chest, it doesn't end up on the panel beside it.
        assertEquals(new TrackerSpot(412, 224, 1), at(390, 200, panel));
    }

    @Test
    void itShrinksWhereThereIsLittleRoom() {
        // 80 wide beside the chest.
        TrackerSpot spot = TrackerSpot.beside(344, 240, 4, 40, 100, 90, 1, new Area(84, 9, 176, 222), null);
        assertNotNull(spot);
        assertTrue(spot.scale() < 1);
        assertFalse(new Area(spot.x(), spot.y(), (int) Math.ceil(100 * spot.scale()), (int) Math.ceil(90 * spot.scale())).overlaps(new Area(84, 9, 176, 222)));
        assertNull(TrackerSpot.beside(200, 240, 4, 40, 100, 90, 1, new Area(12, 9, 176, 222), null));
    }
}
