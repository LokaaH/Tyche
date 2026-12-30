package dev.lokaa.tyche.core;

import dev.lokaa.tyche.core.NpcFinder.Body;
import dev.lokaa.tyche.core.NpcFinder.Tag;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class NpcFinderTest {

    /** The tags above Elizabeth and what floats beside her, from a screenshot. */
    private static final List<Tag> SHOP = List.of(new Tag("§6§lCOMMUNITY SHOP", 10.5, 70.3, 4.5), new Tag("§dElizabeth", 10.5, 70, 4.5),
            new Tag("§e§lCLICK", 10.5, 69.7, 4.5), new Tag("§5Warp To §bSecurity Hall", 9, 70, 5));

    @Test
    void theCharacterUnderTheNameIsIt() {
        assertEquals(1, NpcFinder.find("Elizabeth", SHOP, List.of(new Body(2, 9, 70, 5, false), new Body(1, 10.5, 70, 4.5, false))));
    }

    @Test
    void theTagsOwnPlaceCanBeAboveOrBelowTheFeet() {
        for (double y : new double[] {68, 70, 72.5}) {
            assertEquals(1, NpcFinder.find("Malik", List.of(new Tag("§cMalik", 0, y, 0)), List.of(new Body(1, 0, 70, 0, false))));
        }
        assertNull(NpcFinder.find("Malik", List.of(new Tag("§cMalik", 0, 80, 0)), List.of(new Body(1, 0, 70, 0, false))));
    }

    @Test
    void aPlayerInTheSamePlaceIsNot() {
        assertEquals(1, NpcFinder.find("Elizabeth", SHOP, List.of(new Body(3, 10.5, 70, 4.5, true), new Body(1, 10.6, 70, 4.5, false))));
        assertNull(NpcFinder.find("Elizabeth", SHOP, List.of(new Body(3, 10.5, 70, 4.5, true))));
    }

    @Test
    void theWholeLineHasToMatch() {
        List<Body> body = List.of(new Body(1, 0, 70, 0, false));
        assertNull(NpcFinder.find("Malik", List.of(new Tag("Maliks Friend", 0, 70, 0)), body));
        assertNull(NpcFinder.find("Malik", List.of(new Tag("Talk to Malik", 0, 70, 0)), body));
        assertEquals(1, NpcFinder.find("Malik", List.of(new Tag("§6§lBLACKSMITH\n§cMalik\n§e§lCLICK", 0, 70, 0)), body));
    }

    @Test
    void nobodyUnderTheNameIsNobody() {
        assertNull(NpcFinder.find("Elizabeth", SHOP, List.of(new Body(2, 9, 70, 5, false))));
        assertNull(NpcFinder.find("Malik", SHOP, List.of(new Body(1, 10.5, 70, 4.5, false))));
    }
}
