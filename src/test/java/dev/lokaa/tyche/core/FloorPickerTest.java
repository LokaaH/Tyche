package dev.lokaa.tyche.core;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class FloorPickerTest {

    private static final FloorMemory.Seen M6 = new FloorMemory.Seen("M6", "from Croesus", 0), M7 = new FloorMemory.Seen("M7", "from Croesus", 0);

    private static String pick(String chest, String forced, String dungeon, FloorMemory.Seen last, String... items) {
        return pick(chest, forced, dungeon, null, last, items);
    }

    private static String pick(String chest, String forced, String dungeon, String run, FloorMemory.Seen last, String... items) {
        var loot = Stream.of(items).map(n -> new ChestReading.ChestItem(n.endsWith("Shard") ? "ATTRIBUTE_SHARD" : null, n, List.of(), 1)).toList();
        FloorPicker.Pick p = FloorPicker.pick(new ChestReading(chest, loot, null, false, true, false, false, List.of()), forced, dungeon, run, last, "M7");
        return (p.floor() == null ? "none" : p.floor().table()) + " " + p.how() + (p.guessed() ? "?" : "");
    }

    @Test
    void m6AndM7AreToldApart() {
        assertEquals("M7 from the loot", pick("Bedrock", null, null, null, "Recombobulator 3000", "Apex Dragon Shard"));
        assertEquals("M7 from the loot", pick("Bedrock", null, null, M6, "Power Dragon Shard"));
        assertEquals("M6 from the loot", pick("Bedrock", null, null, null, "Fourth Master Star"));
        assertEquals("M6 from Croesus", pick("Bedrock", null, null, M6, "Recombobulator 3000"));
        assertEquals("M7 guessed?", pick("Bedrock", null, null, null, "Recombobulator 3000"));
    }

    /** No single drop here is on one floor only, but no other floor has both. */
    @Test
    void severalDropsTogetherCanNameTheFloor() {
        assertEquals("M6 from the loot", pick("Bedrock", null, null, null, "Giant's Sword", "Master Skull - Tier 4"));
    }

    /** Guaranteed essence plus up to 9 from leftover quality. The first is a real F6 chest, sent by Lokaa. */
    @Test
    void theUndeadEssenceNamesTheFloor() {
        String[] books = {"Enchanted Book (Rejuvenate III)", "Enchanted Book (Last Stand II)", "Wither Essence x43"};
        for (String[] c : new String[][]{{"F6", "64"}, {"F7", "79"}, {"M5", "109"}}) {
            assertEquals(c[0] + " from the essence?", pick("Bedrock", null, null, M7, books[0], books[1], books[2], "Undead Essence x" + c[1]));
        }
        // Every other floor with these books guarantees more than 54.
        assertEquals("F5 from the loot", pick("Bedrock", null, null, M7, books[0], books[1], books[2], "Undead Essence x54"));
        // An attribute adds up to 13%, which can reach the next floor's amount. Then the run you opened decides.
        for (String[] c : new String[][]{{"F6", "71"}, {"F5", "58"}, {"M5", "113"}, {"M6", "126"}}) {
            FloorMemory.Seen seen = new FloorMemory.Seen(c[0], "from Croesus", 0);
            assertEquals(c[0] + " from Croesus", pick("Bedrock", null, null, seen, books[0], books[1], books[2], "Undead Essence x" + c[1]));
        }
        // M7 never gives this little, and no other floor normally this much.
        assertEquals("none unknown", pick("Bedrock", null, null, M7, books[0], "Undead Essence x95"));
    }

    /** Lokaa's F6 Obsidian chest, 2026-12-27. It has more essence than F6's data explains, which must not point to another floor. */
    @Test
    void moreEssenceThanExpectedDoesntRuleTheFloorOut() {
        String[] loot = {"Recombobulator 3000", "Enchanted Book (Last Stand I)", "Undead Essence x72"};
        assertEquals("F6_OBSIDIAN from your last run", pick("Obsidian", null, null, new FloorMemory.Seen("F6", "from your last run", 0), loot));
        assertEquals("F6_OBSIDIAN from Croesus", pick("Obsidian", null, null, "F6", null, loot));
        assertEquals(List.of("72 Undead Essence isn't 45 to 62"), misfits("F6", item(loot[0]), item(loot[1]), item(loot[2])));
    }

    @Test
    void aRememberedFloorCountsOnlyWhenItFits() {
        assertEquals("none unknown", pick("Bedrock", null, null, M7, "Giant's Sword"));
        assertEquals("M7 guessed?", pick("Bedrock", null, null, new FloorMemory.Seen("F1", "from your last run", 0), "Recombobulator 3000"));
        assertEquals("none unknown", pick("Obsidian", null, null, null, "Recombobulator 3000"));
    }

    /** Lokaa opened an F6 run at Croesus, and its Obsidian chest said the floor was unknown. */
    @Test
    void aChestOpenedFromACroesusRunHasThatRunsFloor() {
        // However long ago the run was opened.
        assertEquals("F6_OBSIDIAN from Croesus", pick("Obsidian", null, null, "F6", null, "Recombobulator 3000"));
        // Whatever the loot says: F6's table has no Livid Dagger, and its chest never this much essence.
        assertEquals("F6_OBSIDIAN from Croesus", pick("Obsidian", null, null, "F6", null, "Livid Dagger", "Undead Essence x70"));
        assertEquals("M6 from Croesus", pick("Bedrock", null, null, "M6", M7, "Power Dragon Shard"));
        // A floor set by hand and the dungeon you are in still come first.
        assertEquals("M5 set with /tyche floor", pick("Bedrock", "M5", null, "F6", null));
        assertEquals("F7 from the sidebar", pick("Bedrock", null, "F7", "F6", null));
        // F1 has no Bedrock chest.
        assertEquals("M7 from Croesus", pick("Bedrock", null, null, "F1", M7, "Recombobulator 3000"));
    }

    private static List<String> misfits(String floor, ChestReading.ChestItem... items) {
        return FloorPicker.misfits(LootTables.chest(floor, "Obsidian"), new ChestReading("Obsidian", List.of(items), null, false, true, false, false, List.of()));
    }

    private static ChestReading.ChestItem item(String name, String... lore) {
        return new ChestReading.ChestItem(null, name, List.of(lore), 1);
    }

    @Test
    void namesWhatDoesntFitTheFloor() {
        assertEquals(List.of(), misfits("F6", item("Recombobulator 3000"), item("Enchanted Book", "Rejuvenate II"),
                item("Wither Essence x28"), item("Undead Essence x45")));
        assertEquals(List.of(), misfits("F6", item("Undead Essence x62")));
        assertEquals(List.of("Enchanted Book (Rejuvenate I) isn't in its table", "63 Undead Essence isn't 45 to 62"),
                misfits("F6", item("Enchanted Book", "Combinable in Anvil", "", "Rejuvenate I", "Grants"), item("Undead Essence x63")));
        assertEquals(List.of("44 Undead Essence isn't 45 to 62"), misfits("F6", item("Undead Essence x44")));
        // The guaranteed shard fits, and another floor's doesn't.
        assertEquals(List.of("Scarf Shard isn't in its table"), misfits("M7", item("Apex Dragon Shard"), item("Scarf Shard")));
    }

    @Test
    void theSidebarAndYourOwnChoiceComeFirst() {
        assertEquals("F6 from the sidebar", pick("Bedrock", null, "F6", M7, "Recombobulator 3000"));
        assertEquals("F6_OBSIDIAN from the sidebar", pick("Obsidian", null, "F6", M7));
        assertEquals("M7 from Croesus", pick("Bedrock", null, "F1", M7), "F1 has no Bedrock chest");
        assertEquals("M5 set with /tyche floor", pick("Bedrock", "M5", "F6", M7, "Power Dragon Shard"));
        assertEquals("none set with /tyche floor", pick("Bedrock", "F1", "F6", M7));
    }

    @Test
    void readsTheSidebar() {
        assertEquals("F6", FloorDetector.fromSidebar(List.of("Late Spring 3rd", " \u00a77\u23e3 \u00a7cThe Catac\u00a7combs \u00a77(F6)", "Purse: 20")));
        assertEquals("M7", FloorDetector.fromSidebar(List.of("The Catacombs (M7)")));
        assertNull(FloorDetector.fromSidebar(List.of("The Catacombs", "Dungeon Hub", "Master (F6)")));
    }
}
