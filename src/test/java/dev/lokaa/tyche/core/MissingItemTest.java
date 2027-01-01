package dev.lokaa.tyche.core;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class MissingItemTest {

    /** Both lines as Lokaa gave them on 1 January 2027. */
    @Test
    void readsWhatHypixelSays() {
        assertEquals(MissingItem.CHEST_KEY, MissingItem.in("You need a Dungeon Chest Key to open another chest!"));
        assertEquals(MissingItem.KISMET, MissingItem.in("You need a Kismet Feather to reroll this chest."));
        assertEquals(MissingItem.KISMET, MissingItem.in("§cYou need a §9Kismet Feather§c to reroll this chest."));
    }

    @Test
    void nothingElseGetsAButton() {
        for (String line : List.of(
            "",
            "You used a Kismet Feather!",
            "[MVP+] Someone: You need a Kismet Feather to reroll this chest.",
            "Party > Someone: You need a Dungeon Chest Key to open another chest!",
            "You need an Infernal Kuudra Key to open this chest!",
            "[TY] Need a Kismet Feather? [Buy one at the Bazaar]")) {
            assertNull(MissingItem.in(line), line);
        }
    }

    @Test
    void looksItUpInTheBazaar() {
        assertEquals("/bz Dungeon Chest Key", MissingItem.CHEST_KEY.bazaar());
        assertEquals("/bz Kismet Feather", MissingItem.KISMET.bazaar());
    }
}
