package dev.lokaa.tyche.core;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;

class LootTablesTest {

    @Test
    void everyFloorHasItsChests() {
        for (LootTables.Floor top : LootTables.all().values()) {
            boolean bedrock = "567".indexOf(top.id().charAt(1)) >= 0;
            assertEquals(bedrock ? "Bedrock" : "Obsidian", top.chestName(), top.id());
            assertSame(top, LootTables.chest(top.id(), top.chestName()));
            for (String name : List.of("Wood", "Gold", "Diamond", "Emerald", "Obsidian")) {
                LootTables.Floor chest = LootTables.chest(top.id(), name);
                assertNotNull(chest, top.id() + " " + name);
                assertEquals(top.id(), chest.id());
                assertEquals(name, chest.chestName());
            }
            if (!bedrock) assertNull(LootTables.chest(top.id(), "Bedrock"), top.id());
        }
        assertNull(LootTables.chest(null, "Bedrock"));
        assertEquals(14 * 5 + 6, LootTables.tables().size());
    }

    /** The RNG meter target is kept by key, so an item needs the same key in all of a floor's chests. */
    @Test
    void chestsOfAFloorShareKeys() {
        for (LootTables.Floor top : LootTables.all().values()) {
            for (LootTables.Floor chest : LootTables.tables()) {
                if (!chest.id().equals(top.id())) continue;
                for (LootItem it : chest.items()) {
                    for (LootItem same : top.items()) if (same.tag().equals(it.tag())) assertEquals(same.key(), it.key(), chest.table());
                }
            }
        }
    }

    /** The two pets have one name in the game. Which it is depends on the chest. */
    @Test
    void spiritPetRarityComesFromTheChest() {
        ChestReading.ChestItem pet = new ChestReading.ChestItem("PET", "[Lvl 1] Spirit", List.of(), 1);
        assertEquals("PET_SPIRIT_EPIC", ChestEvaluator.identify(LootTables.chest("F4", "Diamond"), pet).tag());
        assertEquals("PET_SPIRIT", ChestEvaluator.identify(LootTables.chest("F4", "Emerald"), pet).tag());
        assertEquals("PET_SPIRIT", ChestEvaluator.identify(LootTables.floor("M4"), pet).tag());
    }

    /** The Obsidian chest has its own odds and price: a Recombobulator is five times as rare as in F6's Bedrock chest. */
    @Test
    void obsidianIsJudgedByItsOwnTable() {
        LootTables.Floor bedrock = LootTables.floor("F6"), obsidian = LootTables.chest("F6", "Obsidian");
        assertEquals(6.8198, bedrock.item("RECOMBOBULATOR_3000").baseWeight());
        assertEquals(1.3423, obsidian.item("RECOMBOBULATOR_3000").baseWeight());
        Settings s = new Settings().normalise();
        PriceBook book = new PriceBook();
        for (LootItem it : bedrock.items()) book.put(it.tag(), new PriceBook.Entry(20_000_000, 20_000_000, 0, it.market(), "Live", 1));
        double top = KismetCalculator.compute(bedrock, s, book).evFresh(), second = KismetCalculator.compute(obsidian, s, book).evFresh();
        assertEquals(true, second > 0 && second < top, second + " " + top);
    }
}
