package dev.lokaa.tyche.core;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PlaceTest {

    private static final List<String> NONE = List.of();

    private static List<String> sidebar(String location) {
        return List.of("Late Spring 3rd", " \u00a77\u23e3 " + location, "Purse: 20");
    }

    @Test
    void theSidebarOrTheTabListNamesThePlace() {
        assertEquals(Place.DUNGEONS, Place.of(sidebar("\u00a7cThe Catac\u00a7combs \u00a77(F6)"), NONE));
        assertEquals(Place.DUNGEONS, Place.of(sidebar("The Catacombs (E)"), NONE));
        assertEquals(Place.DUNGEONS, Place.of(NONE, List.of("Dungeon: Catacombs")));
        assertEquals(Place.KUUDRA, Place.of(sidebar("Kuudra's Hollow (T5)"), NONE));
        assertEquals(Place.KUUDRA, Place.of(NONE, List.of("Area: Kuudra")));
        assertEquals(Place.DUNGEON_HUB, Place.of(sidebar("\u00a7cDungeon Hub"), NONE));
        assertEquals(Place.DUNGEON_HUB, Place.of(sidebar("Catacombs Entrance"), List.of("\u00a7b\u00a7lArea: \u00a7r\u00a77Dungeon Hub")));
        assertEquals(Place.ELSEWHERE, Place.of(sidebar("Village"), List.of("Info", "Area: Hub")));
        // The Forgotten Skull isn't a Kuudra fight.
        assertEquals(Place.ELSEWHERE, Place.of(sidebar("Forgotten Skull"), List.of("Area: Crimson Isle")));
        assertNull(Place.of(sidebar("Village"), NONE));
        assertNull(Place.of(NONE, NONE));
        // The tab list still has the last server's lines.
        assertEquals(Place.DUNGEONS, Place.of(sidebar("The Catacombs (M7)"), List.of("Area: Dungeon Hub")));
        assertEquals(Place.KUUDRA, Place.of(sidebar("Kuudra's Hollow (T1)"), List.of("Area: Crimson Isle")));
    }

    @Test
    void aServerThatIsStillLoadingIsNoPlace() {
        Place.Finder finder = new Place.Finder();
        Object hub = new Object(), dungeon = new Object();
        assertNull(finder.look(hub, NONE, NONE, 0));
        // Part of the Dungeon Hub: not taken for elsewhere before the tab list came.
        assertNull(finder.look(hub, sidebar("Catacombs Entrance"), NONE, 1000));
        assertEquals(Place.DUNGEON_HUB, finder.look(hub, sidebar("Catacombs Entrance"), List.of("Area: Dungeon Hub"), 2000));
        // A look at a sidebar that is just being written changes nothing.
        assertEquals(Place.DUNGEON_HUB, finder.look(hub, List.of("Late Spring 3rd"), NONE, 3000));
        assertNull(finder.look(dungeon, NONE, NONE, 4000), "what the last server said is over");
        assertEquals(Place.DUNGEONS, finder.look(dungeon, sidebar("The Catacombs (F7)"), NONE, 5000));
    }

    @Test
    void withoutATabListAnyOtherLocationIsElsewhereAfterAWhile() {
        Place.Finder finder = new Place.Finder();
        Object world = new Object();
        assertNull(finder.look(world, sidebar("Village"), NONE, 0));
        assertNull(finder.look(world, sidebar("Village"), NONE, Place.Finder.TAB_LIST_MS - 1));
        assertEquals(Place.ELSEWHERE, finder.look(world, sidebar("Village"), NONE, Place.Finder.TAB_LIST_MS));
        assertEquals(Place.DUNGEON_HUB, finder.look(world, sidebar("Dungeon Hub"), NONE, 9000));
        assertEquals(Place.DUNGEON_HUB, finder.look(world, sidebar("Village"), NONE, 10_000));
        assertEquals(Place.ELSEWHERE, finder.look(world, List.of(" \u0444 Wyld Woods"), NONE, 15_000), "the Rift");
    }

    @Test
    void eachPlaceHasItsOwnSwitch() {
        Settings s = new Settings().normalise();
        for (Place p : Place.values()) assertTrue(s.showsUnclaimed(p), "everywhere, as before");
        assertTrue(s.showsUnclaimed(null));
        s.unclaimedElsewhere = false;
        assertFalse(s.showsUnclaimed(Place.ELSEWHERE));
        assertFalse(s.showsUnclaimed(null), "it could be elsewhere");
        s.unclaimedInHub = false;
        assertFalse(s.showsUnclaimed(Place.DUNGEON_HUB));
        assertTrue(s.showsUnclaimed(Place.DUNGEONS));
        s.unclaimedInDungeons = false;
        assertFalse(s.showsUnclaimed(Place.DUNGEONS));
        assertTrue(s.showsUnclaimed(Place.KUUDRA));
        s.unclaimedInKuudra = false;
        assertFalse(s.showsUnclaimed(Place.KUUDRA));
        s = new Settings().normalise();
        s.unclaimedShown = false;
        for (Place p : Place.values()) assertFalse(s.showsUnclaimed(p));
        assertFalse(s.showsUnclaimed(null));
    }
}
