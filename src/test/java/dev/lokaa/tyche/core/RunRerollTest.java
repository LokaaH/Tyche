package dev.lokaa.tyche.core;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RunRerollTest {

    private static final String M7 = "Master Catacombs - Floor VII";

    private static RunReroll rerolledAtCroesus() {
        RunReroll r = new RunReroll();
        r.menuOpened("Croesus", null);
        r.menuOpened(M7, "M7");
        r.menuOpened("Bedrock", null);
        r.chat("You used a Kismet Feather!");
        return r;
    }

    @Test
    void theOtherChestOfTheRunKnows() {
        RunReroll r = rerolledAtCroesus();
        r.menuOpened(M7, "M7");
        r.menuOpened("Emerald", null);
        r.menuOpened(M7, "M7");
        r.menuOpened("Obsidian", null);
        assertTrue(r.used());
    }

    @Test
    void anotherRunOfTheSameFloorHasItsOwnReroll() {
        RunReroll r = rerolledAtCroesus();
        r.menuOpened("Croesus", null);
        r.menuOpened(M7, "M7");
        assertFalse(r.used());
        r = rerolledAtCroesus();
        r.menuOpened("Some menu nobody told the mod about", null);
        r.menuOpened(M7, "M7");
        assertFalse(r.used());
        r = rerolledAtCroesus();
        r.menuOpened("Master Catacombs - Floor VI", "M6");
        assertFalse(r.used());
    }

    @Test
    void theRunsFloorIsKnownUntilTheMenusGoElsewhere() {
        RunReroll r = new RunReroll();
        r.menuOpened("Bedrock", null);
        assertNull(r.croesusFloor());
        r.menuOpened(M7, "M7");
        r.menuOpened("Obsidian", null);
        r.menuOpened("Obsidian", null); // a reroll opens it again
        assertEquals("M7", r.croesusFloor());
        r.menuOpened("Catacombs - Floor VI", "F6");
        r.menuOpened("Obsidian Chest", null);
        assertEquals("F6", r.croesusFloor());
        r.menuOpened("Croesus", null);
        assertNull(r.croesusFloor());
        r.menuOpened(M7, "M7");
        r.newRun();
        assertNull(r.croesusFloor());
    }

    /** In the dungeon the chests stand side by side, and other menus in between don't change the run. */
    @Test
    void aFinishedRunKeepsItsRerollUntilTheNext() {
        RunReroll r = new RunReroll();
        r.newRun();
        r.menuOpened("Bedrock", null);
        r.rerolled();
        r.menuOpened("SkyBlock Menu", null);
        r.menuOpened("Obsidian", null);
        assertTrue(r.used());
        r.newRun();
        assertFalse(r.used());
    }

    /** The chests are remembered exactly as long as the reroll. */
    @Test
    void chestsAreForgottenWithTheRun() {
        LootTables.Floor bedrock = LootTables.floor("M7");
        ChestReading loot = new ChestReading("Bedrock", List.of(), 0.0, false, true, false, false, List.of());
        RunReroll r = new RunReroll();
        r.menuOpened(M7, "M7");
        r.chests().see(bedrock, loot);
        r.menuOpened("Bedrock", null);
        r.menuOpened(M7, "M7");
        assertFalse(r.chests().all().isEmpty());
        r.menuOpened("Croesus", null);
        r.menuOpened(M7, "M7");
        assertTrue(r.chests().all().isEmpty(), "Another run of the same floor");
        r.chests().see(bedrock, loot);
        r.newRun();
        assertTrue(r.chests().all().isEmpty());
    }

    /** Kuudra's button may not say that the chest was rerolled. */
    @Test
    void aPaidChestRemembersItsFeatherUntilAnotherMenuOpens() {
        RunReroll r = new RunReroll();
        r.menuOpened("Kuudra - Infernal", null);
        r.menuOpened("Paid Chest", null);
        assertFalse(r.usedHere());
        r.chat("You used a Kismet Feather!");
        assertTrue(r.usedHere());
        r.menuOpened("Paid Chest", null);
        assertTrue(r.usedHere(), "the same chest, opened again by the reroll");
        r.menuOpened("Kuudra - Infernal", null);
        r.menuOpened("Paid Chest", null);
        assertFalse(r.usedHere(), "this may be another run's");
        r.chat("You used a Kismet Feather!");
        r.newRun();
        r.menuOpened("Paid Chest", null);
        assertFalse(r.usedHere(), "another server");
    }

    @Test
    void aKuudraRunsFreeChestIsRememberedBesideItsPaidOne() {
        ChestReading free = CroesusReader.kuudraChest("Free Chest", List.of("Contents", "Crimson Essence x200", "", "Cost", "FREE"));
        RunReroll r = new RunReroll();
        r.menuOpened("Kuudra - Infernal", null);
        r.freeChest(free);
        r.menuOpened("Paid Chest", null);
        r.chat("You used a Kismet Feather!");
        r.menuOpened("Paid Chest", null);
        assertEquals(free, r.freeChest(), "a reroll leaves it alone");
        r.menuOpened("Croesus", null);
        r.menuOpened("Paid Chest", null);
        assertNull(r.freeChest(), "this may be another run's");
        r.freeChest(free);
        r.picked(false, null);
        assertNull(r.freeChest());
        r.freeChest(free);
        r.newRun();
        assertNull(r.freeChest());
    }

    @Test
    void onlyHypixelsOwnLineCounts() {
        RunReroll r = new RunReroll();
        r.chat("Party > Someone: You used a Kismet Feather!");
        r.chat("You found a Kismet Feather!");
        assertFalse(r.used());
        r.chat("\u00a7aYou used a \u00a79Kismet Feather\u00a7a!");
        assertTrue(r.used());
    }

    /** Right after the fight there is no run's menu that says which chest is gone. */
    @Test
    void theChatSaysThatTheFreeChestWasTaken() {
        RunReroll r = new RunReroll();
        assertFalse(r.tookFree());
        r.menuOpened("Free Chest", null);
        r.chat("  FREE CHEST REWARDS");
        assertTrue(r.tookFree());
        r.menuOpened("Paid Chest", null);
        assertTrue(r.tookFree());
        r.picked(false, null);
        assertFalse(r.tookFree(), "another run");
        r.chat("  FREE CHEST REWARDS");
        r.newRun();
        assertFalse(r.tookFree());
        r.chat("  FREE CHEST REWARDS");
        r.chat("                               KUUDRA DOWN!");
        assertFalse(r.tookFree(), "the next fight");
        r.chat("  FREE CHEST REWARDS");
        r.menuOpened("Vesuvius", null);
        assertFalse(r.tookFree(), "the list has other runs too");
    }

    @Test
    void aPaidChestThatHypixelWontOpenMeansTheFreeOneWasTaken() {
        String line = "You've already opened another chest for this run!";
        RunReroll r = new RunReroll();
        for (String other : new String[]{"Free Chest", "Kuudra - Basic", "Bedrock"}) {
            r.menuOpened(other, null);
            r.chat(line);
            assertFalse(r.tookFree(), other);
        }
        r.menuOpened("Paid Chest", null);
        r.chat("Party > Someone: " + line);
        r.chat("  PAID CHEST REWARDS");
        assertFalse(r.tookFree());
        r.chat(line);
        assertTrue(r.tookFree());
    }

    /** Whether the run's menu or the chat line comes first, what the chest held before isn't there any more. */
    @Test
    void theOldLootOfARerolledChestIsForgotten() {
        LootTables.Floor bedrock = LootTables.floor("M7");
        ChestReading loot = new ChestReading("Bedrock", List.of(), 0.0, false, true, false, false, List.of());
        ChestReading fresh = new ChestReading("Bedrock", List.of(), 5.0, false, true, true, false, List.of());
        for (boolean chatFirst : new boolean[]{true, false}) {
            RunReroll r = new RunReroll();
            r.menuOpened(M7, "M7");
            r.menuOpened("Bedrock", null);
            r.chests().see(bedrock, loot);
            if (chatFirst) {
                r.chat("You used a Kismet Feather!");
                r.chests().see(bedrock, loot); // the panel reads it once more before the menu changes
                r.menuOpened(M7, "M7");
            } else {
                r.menuOpened(M7, "M7");
                r.chat("You used a Kismet Feather!");
            }
            assertTrue(r.used());
            r.chests().list(bedrock, fresh); // as the run's menu shows it now
            assertTrue(r.chests().all().stream().anyMatch(s -> s.reading().equals(fresh)), "chat first: " + chatFirst);
        }
    }
}
