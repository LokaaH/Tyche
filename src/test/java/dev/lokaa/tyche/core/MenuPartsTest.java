package dev.lokaa.tyche.core;

import dev.lokaa.tyche.core.TrackerSpot.Area;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** What the menu is made of that needs no game: colours, the text box, snapping and finding items. */
class MenuPartsTest {

    @Test
    void coloursAreReadAsPeopleTypeThem() {
        assertEquals(0xFF4ADE80, Argb.parse("#4ade80"));
        assertEquals(0xFF4ADE80, Argb.parse(" 4ADE80 "));
        assertEquals(0xFF44DD88, Argb.parse("#4d8"));
        for (String bad : new String[]{null, "", "#", "green", "#12345", "#1234567"}) assertNull(Argb.parse(bad));
        assertEquals("#00000A", Argb.hex(0xFF00000A));
    }

    @Test
    void coloursBlendAndFade() {
        assertEquals(0xFF000000, Argb.lerp(0xFF000000, 0xFFFFFFFF, 0));
        assertEquals(0xFFFFFFFF, Argb.lerp(0xFF000000, 0xFFFFFFFF, 1));
        assertEquals(0xFF808080, Argb.lerp(0xFF000000, 0xFFFFFFFF, 0.5f));
        assertEquals(0x40123456, Argb.fade(0x80123456, 0.5f));
        assertEquals(0x80123456, Argb.alpha(0x12123456, 0.5f));
        assertEquals(0xFFFF0000, Argb.hsv(0, 1, 1));
        assertEquals(0xFF0000FF, Argb.hsv(2 / 3f, 1, 1));
        // Dark text on a light accent and the other way around.
        assertTrue(Argb.lightness(Argb.textOn(0xFFF0E442)) < 0.3f);
        assertTrue(Argb.lightness(Argb.textOn(0xFF0072B2)) > 0.7f);
    }

    @Test
    void typingReplacesWhatIsSelected() {
        TextEdit e = new TextEdit("1.25");
        assertEquals("1.25", e.selected());
        e.insert("2");
        assertEquals("2", e.text());
        e.insert("5\n0");
        assertEquals("250", e.text());
        e.backspace(false);
        assertEquals("25", e.text());
        e.move(-1, false, false);
        e.insert(".");
        assertEquals("2.5", e.text());
        e.delete(false);
        assertEquals("2.", e.text());
        e.delete(false);
        assertEquals("2.", e.text());
    }

    @Test
    void theCursorMovesByWordsAndSelects() {
        TextEdit e = new TextEdit("sold average price");
        e.to(0, false);
        e.move(1, true, false);
        assertEquals(5, e.cursor());
        e.move(1, true, true);
        assertEquals("average ", e.selected());
        // Without Shift it goes to the end of what was selected.
        e.move(1, false, false);
        assertEquals(13, e.cursor());
        assertEquals("", e.selected());
        e.backspace(true);
        assertEquals("sold price", e.text());
        e.to(99, false);
        assertEquals(10, e.cursor());
    }

    @Test
    void aCharacterOfTwoPartsStaysWhole() {
        TextEdit e = new TextEdit("a\uD83D\uDE00");
        e.to(3, false);
        e.backspace(false);
        assertEquals("a", e.text());
    }

    @Test
    void thereIsALongestText() {
        TextEdit e = new TextEdit("");
        e.insert("x".repeat(1000));
        assertEquals(256, e.text().length());
        e.insert("y");
        assertEquals(256, e.text().length());
        assertFalse(e.text().contains("y"));
    }

    private static final List<Area> CHEST = List.of(new Area(152, 24, 176, 222));

    @Test
    void draggedThingsSnapToWhatIsNear() {
        // 3 right of the middle of a 480 wide screen, then 3 from the chest's left side.
        assertEquals(new HudSnap.Spot(190, 2, 240, -1), HudSnap.at(193, 2, 100, 20, 480, 270, List.of(), 4, 0));
        assertEquals(new HudSnap.Spot(48, 24, 152, 24), HudSnap.at(51, 26, 100, 90, 480, 270, CHEST, 4, 0));
        assertEquals(new HudSnap.Spot(60, 60, -1, -1), HudSnap.at(60, 60, 50, 30, 480, 270, CHEST, 4, 0));
        assertEquals(new HudSnap.Spot(51, 26, -1, -1), HudSnap.at(51, 26, 100, 90, 480, 270, CHEST, -1, 0));
    }

    @Test
    void theGridTakesTheRestAndNothingLeavesTheScreen() {
        assertEquals(new HudSnap.Spot(60, 50, -1, -1), HudSnap.at(63, 54, 50, 33, 480, 270, List.of(), 4, 10));
        assertEquals(new HudSnap.Spot(380, 250, -1, -1), HudSnap.at(900, 900, 100, 20, 480, 270, List.of(), 4, 10));
        assertEquals(new HudSnap.Spot(0, 0, -1, -1), HudSnap.at(-50, -50, 100, 20, 480, 270, List.of(), 4, 0));
        assertEquals(new HudSnap.Spot(0, 0, -1, -1), HudSnap.at(5, 5, 900, 900, 480, 270, List.of(), -1, 0));
    }

    @Test
    void itemsAreFoundByNameAndById() {
        assertEquals("NECRON_HANDLE", LootNames.find("necron's hand", 6).getFirst());
        assertEquals("NECRON_HANDLE", LootNames.find("handle necron", 6).getFirst());
        assertEquals("RECOMBOBULATOR_3000", LootNames.find("recomb", 6).getFirst());
        assertEquals("Necron's Handle", LootNames.of("NECRON_HANDLE"));
        assertEquals(List.of(), LootNames.find("n", 6));
        assertEquals(List.of(), LootNames.find("nothing like this", 6));
        // An id the mod doesn't know can be priced too.
        assertEquals(List.of("SOME_NEW_ITEM"), LootNames.find("some_new_item", 6));
        assertTrue(LootNames.find("shard", 4).size() <= 4);
    }

    /** A fixed price is for one of an item, so the menu must not call it "5x Kuudra Teeth". */
    @Test
    void noItemIsNamedAfterAStack() {
        List<String> stacks = new ArrayList<>();
        for (KuudraTables.Tier t : KuudraTables.all().values()) {
            for (List<KuudraTables.SlotItem> slot : List.of(t.slot1(), t.slot2(), t.dyes())) {
                for (KuudraTables.SlotItem it : slot) if (LootNames.of(it.tag()).matches("\\d+x .*")) stacks.add(LootNames.of(it.tag()));
            }
        }
        assertEquals(List.of(), stacks);
        assertEquals("Kuudra Teeth", LootNames.of("KUUDRA_TEETH"));
        assertEquals("KUUDRA_TEETH", LootNames.find("teeth", 6).getFirst());
        // For the command that sets one, which takes an id in any case.
        assertEquals("NECRON_HANDLE", LootNames.id("necron_handle"));
        assertEquals("POTION_wisp_ice", LootNames.id("potion_wisp_ice"));
        assertEquals("SOME_NEW_ITEM", LootNames.id("some_new_item"));
    }

    @Test
    void aModeCanBeShownWithoutPickingItsFloors() {
        Settings s = new Settings().normalise();
        s.trackMode(true);
        assertEquals("M1-7", s.trackedFloor());
        s.trackMode(false);
        assertEquals("F1-7", s.trackedFloor());
        // From all of them, a click on one leaves that one.
        s.toggleTrackedFloor(7);
        assertEquals("F7", s.trackedFloor());
        s.toggleTrackedFloor(5);
        assertEquals("F5/7", s.trackedFloor());
        s.trackMode(true);
        assertEquals("M5/7", s.trackedFloor());
        s.toggleTrackedFloor(5);
        s.toggleTrackedFloor(7);
        assertNull(s.trackedFloor());
    }
}
