package dev.lokaa.tyche.core;

import dev.lokaa.tyche.core.BoostReader.MenuItem;
import dev.lokaa.tyche.core.ChestReading.ChestItem;
import dev.lokaa.tyche.core.KuudraCalculator.Amount;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class KuudraSalvageTest {

    /** What Lokaa read in Hypixel's salvage menu on 28 December 2026, with Cooled Forges maxed. */
    @Test
    void whatTheSalvageMenuShowed() {
        assertEquals(210, KuudraSalvage.essence(4, 5), "Fervor Leggings, 4 stars");
        assertEquals(308, KuudraSalvage.essence(7, 5), "Fervor Boots, 7 stars");
        assertEquals(138, KuudraSalvage.essence(1, 5), "Terror Chestplate, 1 star");
    }

    /**
     * His Infernal Crimson Leggings without stars of their own gave 84,722 essence. Ten stars on each of the four tiers below cost 110,055
     * (NotEnoughUpdates' list), and the upgrades between them the rest. No source has all of those, so this only says that the rule can give
     * that number, with the 30,950 that fit.
     */
    @Test
    void theRuleHoldsForAnInfernalPieceToo() {
        assertEquals(84_722, KuudraSalvage.essenceBack(110_055 + 30_950, 5));
    }

    @Test
    void pearlsComeWithTheEighthStar() {
        assertEquals(List.of(0, 0, 0, 1, 2, 4), java.util.stream.Stream.of(0, 5, 7, 8, 9, 10).map(KuudraSalvage::pearls).toList());
        Settings s = new Settings().normalise();
        s.kuudraArmour = Settings.KuudraArmour.SALVAGE;
        s.boosts.cooledForges = 5;
        assertEquals(List.of(new Amount("ESSENCE_CRIMSON", 452, 0), new Amount("HEAVY_PEARL", 4, 0)), KuudraSalvage.counted(new Amount("AURORA_HELMET", 1, 10), s));
    }

    @Test
    void starsAndThePerkAddUp() {
        assertEquals(100, KuudraSalvage.essence(0, 0));
        assertEquals(120, KuudraSalvage.essence(0, 5));
        // Half of 30 + 35 is 32.5, and half an essence is lost before the perk: 132 and 4%.
        assertEquals(132, KuudraSalvage.essence(2, 0));
        assertEquals(137, KuudraSalvage.essence(2, 1));
        // 555 for all ten. A plain piece takes no more of them, and the perk has no sixth level.
        assertEquals(377, KuudraSalvage.essence(10, 0));
        assertEquals(KuudraSalvage.essence(10, 5), KuudraSalvage.essence(15, 9));
        for (int stars = 0; stars < 10; stars++) {
            for (int level = 0; level <= 5; level++) assertTrue(KuudraSalvage.essence(stars + 1, level) > KuudraSalvage.essence(stars, level));
        }
    }

    /** Every piece in the loot tables can be salvaged, and nothing else in them counts as one. */
    @Test
    void theArmorInTheTables() {
        for (KuudraTables.Tier t : KuudraTables.all().values()) {
            assertEquals(20, t.slot1().stream().filter(it -> KuudraSalvage.isArmor(it.tag())).count(), t.id());
            assertEquals(0, t.slot2().stream().filter(it -> KuudraSalvage.isArmor(it.tag())).count(), t.id());
        }
        for (String other : List.of("HOLLOW_WAND", "MOLTEN_CLOAK", "INFERNAL_TERROR_BOOTS", "HOT_CRIMSON_HELMET", "BERSERKER_CHESTPLATE")) assertFalse(KuudraSalvage.isArmor(other), other);
        assertFalse(KuudraSalvage.isArmor(null));
    }

    @Test
    void onlyArmorAndOnlyWhenChosen() {
        Settings s = new Settings().normalise();
        s.boosts.cooledForges = 5;
        Amount boots = new Amount("FERVOR_BOOTS", 1, 7), wand = new Amount("HOLLOW_WAND", 1, 0), unknown = new Amount(null, 1, 0);
        assertEquals(List.of(boots), KuudraSalvage.counted(boots, s), "sold unless the player says otherwise");
        s.kuudraArmour = Settings.KuudraArmour.SALVAGE;
        assertEquals(List.of(new Amount("ESSENCE_CRIMSON", 308, 0)), KuudraSalvage.counted(boots, s));
        assertEquals(List.of(wand), KuudraSalvage.counted(wand, s));
        assertEquals(List.of(unknown), KuudraSalvage.counted(unknown, s));
        s.manualPrices.put("FERVOR_BOOTS", 2_000_000.0);
        assertEquals(List.of(boots), KuudraSalvage.counted(boots, s), "the player's own price for it");
        s.manualPrices.clear();
        s.boosts.cooledForges = null;
        assertEquals(257, KuudraSalvage.counted(boots, s).getFirst().count(), "a perk that wasn't read counts as none");
    }

    /** By the item's data when it is there. The name alone tells up to five. */
    @Test
    void starsOfAnItem() {
        assertEquals(0, new ChestItem("FERVOR_BOOTS", "Fervor Boots", List.of(), 1).stars());
        assertEquals(4, new ChestItem("FERVOR_LEGGINGS", "Fervor Leggings \u272a\u272a\u272a\u272a", List.of(), 1).stars());
        assertEquals(0, new ChestItem("FERVOR_BOOTS", null, List.of(), 1).stars());
        // They don't keep a piece from being known by its name.
        ChestItem starred = new ChestItem(null, "Fervor Leggings \u272a\u272a\u272a\u272a", List.of(), 1);
        assertEquals("FERVOR_LEGGINGS", KuudraCalculator.find(KuudraTables.tier("INFERNAL").slot1(), starred, new Settings()).tag());
    }

    private static MenuItem perk(String name, String... lore) {
        return new MenuItem(20, null, name, List.of(lore));
    }

    @Test
    void theLevelOfCooledForges() {
        for (String title : List.of("Ice Essence Shop", "\u00a78Ice Essence Shop", "Undead Essence Shop")) assertTrue(BoostReader.sellsPerks(title), title);
        for (String title : List.of("Essence Shop", "Paid Chest", "Essence Guide")) assertFalse(BoostReader.sellsPerks(title), title);
        assertEquals(5, BoostReader.forges(List.of(perk("Season of Joy II", "UNLOCKED"), perk("Cooled Forges V", "UNLOCKED"))));
        assertEquals(4, BoostReader.forges(List.of(perk("Cooled Forges V", "Cost", "Ice Essence x5,000"))));
        assertEquals(0, BoostReader.forges(List.of(perk("Cooled Forges I", "Cost", "Ice Essence x100"))));
        assertNull(BoostReader.forges(List.of(perk("Boss Luck IV", "UNLOCKED"))));
        assertNull(BoostReader.forges(List.of()));
    }
}
