package dev.lokaa.tyche.core;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;

class DropNamesTest {

    private static String marked(String text) {
        List<DropNames.Part> parts = DropNames.split(text);
        assertEquals(text, parts.stream().map(DropNames.Part::text).collect(Collectors.joining()));
        return parts.stream().map(p -> p.color() == 0 ? p.text() : "<" + p.color() + ":" + p.text() + ">").collect(Collectors.joining());
    }

    @Test
    void dropsGetTheColourOfTheirRarity() {
        assertEquals("Deselect <9:Bonzo's Staff>, select <6:Recombobulator 3000>", marked("Deselect Bonzo's Staff, select Recombobulator 3000"));
        assertEquals("<6:Auto Recombobulator 3000>", marked("Auto Recombobulator 3000"));
        assertEquals("M7: <d:One For All I Book> 45%, <d:One For All I>", marked("M7: One For All I Book 45%, One For All I"));
        assertEquals("Boost check stopped at 2/5.", marked("Boost check stopped at 2/5."));
        assertEquals("", marked(""));
    }

    @Test
    void aNameInsideAWordIsNoDrop() {
        assertEquals("The One For All II is no drop, and neither is xDark Orb", marked("The One For All II is no drop, and neither is xDark Orb"));
    }

    @Test
    void anIdBecomesTheItemsName() {
        assertEquals(new DropNames.Part("Recombobulator 3000", '6'), DropNames.of("RECOMBOBULATOR_3000"));
        assertEquals(new DropNames.Part("Dungeon Chest Key", (char) 0), DropNames.of("DUNGEON_CHEST_KEY"));
        assertEquals(new DropNames.Part("NOT_A_DROP", (char) 0), DropNames.of("NOT_A_DROP"));
    }

    /** Hypixel made every dye legendary on 6 August 2024. */
    @Test
    void dyesAreLegendary() {
        assertEquals("<6:Necron Dye> or <6:Livid Dye>", marked("Necron Dye or Livid Dye"));
        List<LootData.Item> dyes = LootData.BUNDLED.items().stream().filter(i -> i.id().startsWith("DYE_")).toList();
        assertFalse(dyes.isEmpty());
        for (LootData.Item dye : dyes) assertEquals('6', DropNames.of(dye.id()).color(), dye.id());
    }

    @Test
    void everyDropOfTheCatacombsHasARarity() {
        for (LootData.Chest chest : LootData.BUNDLED.chests()) {
            for (LootData.Drop d : chest.drops()) {
                String id = d.item().id();
                // Neither a book nor a shard is written in the colour of a rarity here.
                if (!id.startsWith("ENCHANTMENT_") && !id.startsWith("SHARD_")) assertNotNull(d.item().rarity(), id);
            }
        }
    }
}
