package dev.lokaa.tyche.core;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

class KuudraTierTest {

    private static String tier(List<String> openLore, ChestReading.ChestItem... items) {
        ChestReading chest = new ChestReading("Paid Chest", List.of(items), null, false, true, false, false, openLore);
        KuudraCalculator.TierPick pick = KuudraCalculator.detectTier(chest, "INFERNAL");
        assertEquals(pick.how().equals("guessed"), pick.guessed());
        return pick.tier().id() + " " + pick.how();
    }

    @Test
    void keyOnTheOpenButtonDecidesTheTier() {
        assertEquals("BASIC from the key", tier(List.of("Cost", "Kuudra Key")));
        assertEquals("FIERY from the key", tier(List.of("Cost", "Fiery Kuudra Key")));
    }

    @Test
    void withoutAKeyTheLootDecides() {
        ChestReading.ChestItem book = new ChestReading.ChestItem("ENCHANTMENT_MANA_VAMPIRE_3", "Enchanted Book", List.of(), 1);
        assertEquals("BURNING from the book", tier(List.of(), book));
        // Every tier drops the plain pieces, so armor says nothing.
        ChestReading.ChestItem boots = new ChestReading.ChestItem("TERROR_BOOTS", "Terror Boots", List.of(), 1);
        assertEquals("INFERNAL guessed", tier(List.of(), boots));
        assertEquals("INFERNAL guessed", tier(List.of()));
    }
}
