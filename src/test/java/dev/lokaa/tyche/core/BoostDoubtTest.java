package dev.lokaa.tyche.core;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BoostDoubtTest {

    private static final long NOW = 1_800_000_000_000L;
    private static final List<String> NAMES = List.of("Wood", "Gold", "Diamond", "Emerald", "Obsidian", "Bedrock");

    private static DropBoosts boosts(int treasure, int luck, int box, int boxes, int echoes) {
        DropBoosts b = new DropBoosts();
        b.treasurePct = treasure;
        b.bossLuckTier = luck;
        b.catacombsBox = box;
        b.echoOfBoxes = boxes;
        b.echoOfEchoes = echoes;
        return b;
    }

    private static DropBoosts maxed(int treasure) {
        return boosts(treasure, 4, 10, 10, 10);
    }

    private static CroesusRuns.Run run(String floor, String grade) {
        CroesusRuns runs = new CroesusRuns();
        runs.finished(floor, null, grade, NOW);
        return runs.open();
    }

    private static ChestReading chest(String title, String... loot) {
        List<String> lore = new ArrayList<>(List.of("Contents"));
        lore.addAll(List.of(loot));
        lore.addAll(List.of("", "Cost", "FREE", "", "Click to open!"));
        return CroesusReader.chest(title, lore);
    }

    /** A chest that got nothing but essence for its quality, and some more from the Gobbler. */
    private static ChestReading essence(LootTables.Floor table, int quality, int gobbler) {
        GuaranteedLoot.Entry sure = GuaranteedLoot.floor(table.table());
        List<String> loot = new ArrayList<>(List.of("Wither Essence x" + (sure.wither() + quality / 10), "Undead Essence x" + (sure.undead() + quality % 10 + gobbler)));
        if (!sure.shards().isEmpty()) loot.add(shard(sure.shards().get(0)));
        return chest(table.chestName(), loot.toArray(String[]::new));
    }

    /** "SHARD_APEX_DRAGON" as "Apex Dragon Shard". */
    private static String shard(String tag) {
        StringBuilder name = new StringBuilder();
        for (String word : tag.substring("SHARD_".length()).split("_")) name.append(word.charAt(0)).append(word.substring(1).toLowerCase(Locale.ROOT)).append(' ');
        return name.append("Shard").toString();
    }

    /** All chests of a run that was played with these boosts. */
    private static List<ChestReading> chests(String floor, DropBoosts real, boolean sPlus, int gobbler) {
        List<ChestReading> out = new ArrayList<>();
        for (String name : NAMES) {
            LootTables.Floor table = LootTables.chest(floor, name);
            if (table != null) out.add(essence(table, ChestQuality.quality(table.table(), real, sPlus), gobbler));
        }
        return out;
    }

    /** What the mod read for the chests of a real M5 run with a Treasure Artifact, while it took the player for one without. */
    private static final List<ChestReading> REAL = List.of(
            chest("Wood", "Enchanted Book (Bank I)", "Enchanted Book (Rejuvenate I)", "Wither Essence x28", "Undead Essence x23"),
            chest("Gold", "Enchanted Book (Wisdom I)", "Enchanted Book (Feather Falling VI)", "Enchanted Book (Rejuvenate I)", "Wither Essence x33", "Undead Essence x42"),
            chest("Diamond", "Enchanted Book (Rejuvenate I)", "Enchanted Book (Feather Falling VI)", "Enchanted Book (Ultimate Wise I)", "Wither Essence x55", "Undead Essence x65"),
            chest("Emerald", "Enchanted Book (Combo I)", "Enchanted Book (Last Stand I)", "Enchanted Book (Rejuvenate II)", "Wither Essence x56", "Undead Essence x80"),
            chest("Obsidian", "Shadow Assassin Boots", "Shadow Assassin Helmet", "Wither Essence x65", "Undead Essence x87"),
            chest("Bedrock", "Dark Orb", "Shadow Assassin Leggings", "Wither Essence x86", "Undead Essence x104"));

    @Test
    void aRealRunTellsWhichTreasureAccessoryItWas() {
        CroesusRuns.Run run = run("M5", "S+");
        for (int saved = 0; saved < 3; saved++) assertEquals(new BoostDoubt.Treasure(3), BoostDoubt.find(run, "M5", REAL, maxed(saved)), "saved " + saved);
        assertNull(BoostDoubt.find(run, "M5", REAL, maxed(3)));
        // Any four of them do.
        for (int a = 0; a < 6; a++) {
            for (int b = 0; b < a; b++) {
                List<ChestReading> four = new ArrayList<>(REAL);
                four.remove(a);
                four.remove(b);
                assertEquals(new BoostDoubt.Treasure(3), BoostDoubt.find(run, "M5", four, maxed(0)), a + " and " + b + " missing");
                assertNull(BoostDoubt.find(run, "M5", four, maxed(3)));
            }
        }
        assertNull(BoostDoubt.find(run, "M5", REAL.subList(0, 3), maxed(0)), "three aren't enough");
    }

    /** Right boosts are never doubted, on no floor, and a wrong Treasure accessory is found and never taken for the wrong one. */
    @Test
    void rightBoostsAreNeverDoubtedOnAnyFloor() {
        Random random = new Random(7);
        int wrong = 0, found = 0;
        for (String floor : LootTables.all().keySet()) {
            for (int i = 0; i < 60; i++) {
                DropBoosts real = boosts(random.nextInt(4), random.nextInt(5), random.nextInt(11), random.nextInt(11), random.nextInt(11));
                boolean sPlus = random.nextInt(3) > 0;
                List<ChestReading> chests = chests(floor, real, sPlus, random.nextInt(21));
                CroesusRuns.Run run = run(floor, sPlus ? "S+" : "S");
                assertNull(BoostDoubt.find(run, floor, chests, real), floor);
                // With a wrong grade too, which is no boost.
                assertNull(BoostDoubt.find(run(floor, sPlus ? "S" : "S+"), floor, chests, real), floor + " with a wrong grade");
                // Nor is the Treasure accessory to blame for another boost.
                DropBoosts other = boosts(real.treasurePct, random.nextInt(5), random.nextInt(11), random.nextInt(11), random.nextInt(11));
                BoostDoubt.Finding flat = BoostDoubt.find(run, floor, chests, other);
                assertTrue(flat == null || flat instanceof BoostDoubt.TooHigh, floor + " " + flat);
                DropBoosts saved = boosts((real.treasurePct + 1 + random.nextInt(3)) % 4, real.bossLuckTier, real.catacombsBox, real.echoOfBoxes, real.echoOfEchoes);
                BoostDoubt.Finding treasure = BoostDoubt.find(run, floor, chests, saved);
                wrong++;
                if (treasure == null) continue;
                found++;
                assertEquals(new BoostDoubt.Treasure(real.treasurePct), treasure, floor);
            }
        }
        assertTrue(found > wrong * 0.97, found + " of " + wrong);
    }

    /** If the table of one chest had its quality wrong, as the wiki had M5's Wood Chest, that is no reason to doubt a boost. */
    @Test
    void oneWrongTableDoubtsNothing() {
        for (String floor : LootTables.all().keySet()) {
            for (int off : new int[] {-10, -5, -3, -2, -1, 1, 2, 3, 5, 10}) {
                for (int at = 0; at < 5; at++) {
                    List<ChestReading> chests = chests(floor, maxed(2), true, 10);
                    LootTables.Floor table = LootTables.chest(floor, chests.get(at).title());
                    chests.set(at, essence(table, ChestQuality.quality(table.table(), maxed(2), true) + off, 10));
                    assertNull(BoostDoubt.find(run(floor, "S+"), floor, chests, maxed(2)), floor + " " + chests.get(at).title() + " " + off);
                }
            }
        }
    }

    /** Chests can hold more than the boosts give, from the Gobbler, but never less. */
    @Test
    void onlyTooHighABossLuckOrBoxShows() {
        CroesusRuns.Run run = run("M7", "S+");
        List<ChestReading> chests = chests("M7", boosts(3, 3, 10, 10, 10), true, 2);
        assertInstanceOf(BoostDoubt.TooHigh.class, BoostDoubt.find(run, "M7", chests, maxed(3)));
        assertNull(BoostDoubt.find(run, "M7", chests, boosts(3, 0, 10, 10, 10)), "too low looks like more from the Gobbler");
        // So does a little too high, once the Gobbler gave as much.
        assertNull(BoostDoubt.find(run, "M7", chests("M7", boosts(3, 3, 10, 10, 10), true, 20), maxed(3)));
    }

    @Test
    void whatIsNotCertainDoubtsNothing() {
        DropBoosts none = maxed(0);
        assertNull(BoostDoubt.find(null, "M5", REAL, none), "no run");
        assertNull(BoostDoubt.find(run("M5", null), "M5", REAL, none), "no score");
        assertNull(BoostDoubt.find(run("M7", "S+"), "M5", REAL, none), "another run's score");
        DropBoosts unread = maxed(0);
        unread.echoOfBoxes = null;
        assertNull(BoostDoubt.find(run("M5", "S+"), "M5", REAL, unread), "a boost that wasn't read");

        // Chests that still load, or hold something that no table has, don't count.
        List<ChestReading> some = new ArrayList<>(REAL.subList(2, 6));
        assertEquals(new BoostDoubt.Treasure(3), BoostDoubt.find(run("M5", "S+"), "M5", some, none));
        some.set(3, chest("Bedrock", "Dark Orb", "Shadow Assassin Leggings", "Wither Essence x86"));
        assertNull(BoostDoubt.find(run("M5", "S+"), "M5", some, none), "without its Undead Essence");
        some.set(3, chest("Bedrock", "Dark Orb", "Something New", "Wither Essence x86", "Undead Essence x104"));
        assertNull(BoostDoubt.find(run("M5", "S+"), "M5", some, none), "unknown loot");

        // The rerolled chest may have been rolled with other boosts.
        CroesusRuns.Run rerolled = run("M5", "S+");
        rerolled.rerolled = true;
        assertNull(BoostDoubt.find(rerolled, "M5", REAL, none), "any of them could be it");
        rerolled.rerolledChest = "Bedrock";
        List<ChestReading> chests = new ArrayList<>(REAL);
        chests.set(5, chest("Bedrock", "Dark Orb", "Wither Essence x80", "Undead Essence x80"));
        assertEquals(new BoostDoubt.Treasure(3), BoostDoubt.find(rerolled, "M5", chests, none));
        assertNull(BoostDoubt.find(rerolled, "M5", chests, maxed(3)));
    }

    /** A run from before an upgrade rightly has the old boosts. */
    @Test
    void onlyRunsSinceTheLastChangeCount() {
        DropBoosts saved = maxed(0);
        saved.qualitySince = NOW + 1;
        assertNull(BoostDoubt.find(run("M5", "S+"), "M5", REAL, saved));
        saved.qualitySince = NOW - 10 * 60_000;
        assertEquals(new BoostDoubt.Treasure(3), BoostDoubt.find(run("M5", "S+"), "M5", REAL, saved));
    }
}
