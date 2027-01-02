package dev.lokaa.tyche.core;

import dev.lokaa.tyche.core.ChestDetector.State;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ChestDetectorTest {

    /** From Lokaa's screenshot of a Hot chest. It has the id of a Wheel of Fate. */
    @Test
    void theButtonForAWheelOfFateIsNoLoot() {
        assertTrue(ChestDetector.isShardReroll("\u00a7aReroll Shard"));
        for (String other : List.of("Wheel of Fate", "Reroll Chest", "Kraken Shard", "")) assertFalse(ChestDetector.isShardReroll(other), other);
    }

    /** The chest from Lokaa's F6 screenshot: loot, blank panes and the three buttons. */
    private static final List<String> MENU = List.of("", "Enchanted Book", "Wither Essence", "Open Reward Chest", "Close", "Reroll Chest");

    private static ChestDetector.Result detect(String title, List<String> names, String... openLore) {
        return ChestDetector.detect(title, names, () -> List.of(openLore));
    }

    private static void supported(String chest, String title, String... openLore) {
        ChestDetector.Result r = detect(title, MENU, openLore);
        assertEquals(State.SUPPORTED, r.state(), title);
        assertEquals(chest, r.chest(), title);
    }

    /** Hypixel's dungeon titles have no "Chest" in them. */
    @Test
    void titles() {
        for (String chest : List.of("Wood", "Gold", "Diamond", "Emerald", "Bedrock")) supported(chest, chest);
        supported("Obsidian", "Obsidian");
        supported("Bedrock", "Bedrock Chest");
        supported("Paid Chest", "Paid Chest");
    }

    @Test
    void formattingDoesNotMatter() {
        supported("Bedrock", "\u00a78\u00a7lBedrock\u00a7r ");
        supported("Obsidian", "\u200bOBSIDIAN\u00a0 chest");
        supported("Bedrock", "\ue001Bedrock");
    }

    @Test
    void theOpenButtonMakesUpForAnUnusualTitle() {
        supported("Obsidian", "The Catacombs - Obsidian Rewards");
        supported("Paid Chest", "Kuudra Rewards", "Cost", "\u00a75Infernal Kuudra Key");
        assertEquals(State.UNKNOWN, detect("Rewards", MENU, "Cost", "2,000,000 Coins").state());
    }

    /** Wording of the buttons can change too, so with the right title any sign of a menu is enough. */
    @Test
    void theTitleMakesUpForUnknownButtons() {
        assertEquals(State.SUPPORTED, detect("Bedrock", List.of("", "Enchanted Book", "Purchase")).state());
        assertEquals(State.SUPPORTED, detect("Bedrock", List.of("Enchanted Book", "Close")).state());
    }

    @Test
    void waitsForTheContents() {
        assertEquals(State.WAITING, detect("Bedrock", List.of()).state());
        assertEquals(State.OTHER, detect("Rewards", List.of()).state());
    }

    @Test
    void otherMenusAreLeftAlone() {
        List<String> plain = List.of("", "Bedrock", "Obsidian", "Go Back");
        for (String title : List.of("", "Croesus", "Catacombs - Floor VI", "Bedrock Generator", "Obsidian Backpack", "SkyBlock Menu", "Large Chest")) {
            assertEquals(State.OTHER, detect(title, plain).state(), title);
        }
        // One-word titles that other menus could have.
        for (String title : List.of("Wood", "Gold", "Diamond", "Emerald")) assertEquals(State.OTHER, detect(title, plain).state(), title);
        assertEquals(State.OTHER, detect("Free Chest", MENU).state());
        ChestDetector.Result renamed = detect("Obsidian", List.of("Recombobulator 3000", "Fuming Potato Book"));
        assertEquals(State.OTHER, renamed.state());
        assertNull(renamed.chest());
    }

    /** Croesus's run menu lists chests by name, and shops and NPCs have panes and buttons of their own. None of them is an open chest. */
    @Test
    void previewsAndShopsAreNoChests() {
        List<String> preview = List.of("", "Wood", "Gold", "Bedrock", "Go Back", "Close");
        for (String title : List.of("Master Mode The Catacombs - Floor VII", "Catacombs - Flo", "(1/2) Croesus", "Vesuvius", "Kuudra - Infernal",
                "Undead Essence Shop", "Gold Essence Shop", "Obsidian \u279c Instant Buy", "Obsidian Recipe", "Malik")) {
            assertEquals(State.OTHER, detect(title, preview).state(), title);
        }
    }

    @Test
    void plainTextLosesCodesInvisibleCharactersAndExtraSpaces() {
        for (String same : List.of("", "Necron's Handle", "Undead Essence x40", "- a (M7) ~")) assertEquals(same, ChestDetector.plain(same));
        for (String s : List.of(" Wood Chest", "Wood Chest ", "Wood  Chest", "§6Wood Chest", "Wood\u00a0Chest", "Wood\u200b Chest", "Wood\tChest", "\ue000Wood Chest")) {
            assertEquals("Wood Chest", ChestDetector.plain(s));
        }
        assertEquals("", ChestDetector.plain(" "));
        assertEquals("", ChestDetector.plain(null));
    }

    /** The rules as patterns: the codes first, then what can't be seen, then the spaces. */
    private static String byPatterns(String s) {
        return s.replaceAll("§.", "").replaceAll("[\\p{Cf}\\p{Co}]", "").replaceAll("[\\s\\p{Z}]+", " ").trim();
    }

    @Test
    void plainTextFollowsItsRulesForAnyCharacters() {
        String[] parts = {"§", "§a", "§", " ", "  ", "\n", "\r", "\t", "\u0085", "\u2028", "\u00a0", "\u200b", "\u00ad", "\ue000", "\ud83d\ude00", "\udbc0\udc01",
                "\ud83d", "\ude00", "\u0001", "\u001b", "\u007f", "a", "é", "✪", "(x3)"};
        Random random = new Random(1);
        for (int i = 0; i < 20_000; i++) {
            StringBuilder s = new StringBuilder();
            for (int n = random.nextInt(9); n > 0; n--) s.append(parts[random.nextInt(parts.length)]);
            String text = s.toString();
            assertEquals(byPatterns(text), ChestDetector.plain(text));
            assertEquals(text.replaceAll("§.", ""), ChestDetector.withoutCodes(text));
        }
    }
}
