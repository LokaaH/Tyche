package dev.lokaa.tyche.core;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Chests that the class milestone is too low for, by what a player's game said of one in January 2027: the lore of a Diamond Chest in a run's menu, and the chat. */
class MilestoneTest {

    private static final String CHAT = "The class milestone you reached in the dungeon is too low to be qualified for rewards!";
    private static final List<String> DIAMOND = List.of("Contents", "Enchanted Book (Feather Falling VI)", "Enchanted Book (Infinite Quiver VI)", "Enchanted Book (Bank I)",
            "Wither Essence x26", "Undead Essence x40", "", "Cost", "250,000 Coins", "", "NOTE: Coins are withdrawn from your", "bank if you don't have enough in", "your purse.", "",
            "Class milestone too low!");
    private static final long HOUR = 3_600_000, NOW = 1_800_000_000_000L;

    private final Settings s = new Settings();
    private final PriceBook prices = new PriceBook();

    @BeforeEach
    void setPrices() {
        s.countEssence = false;
        s.manualPrices.put("RECOMBOBULATOR_3000", 10_000_000.0);
        s.manualPrices.put("DUNGEON_CHEST_KEY", 100_000.0);
        s.manualPrices.put("FUMING_POTATO_BOOK", 1_000.0);
        s.kismetManualPrice = 1_000.0;
    }

    /** A chest as the run's menu lists it, with a Recombobulator in it. */
    private static ChestReading listed(String chest, boolean tooLow) {
        List<String> lore = new ArrayList<>(List.of("Contents", "Recombobulator 3000", "", "Cost", "2,000,000 Coins", "", tooLow ? "Class milestone too low!" : "Click to open!"));
        return CroesusReader.chest(chest, lore);
    }

    /** The same chest when it is open, whose button says nothing of the milestone. */
    private static ChestReading open(String chest) {
        return new ChestReading(chest, listed(chest, false).items(), 2_000_000.0, false, true, false, false, List.of("Cost", "2,000,000 Coins"));
    }

    private static CroesusProfits.Seen seen(int slot, ChestReading chest) {
        return new CroesusProfits.Seen(slot, chest);
    }

    private CroesusProfits profits(List<CroesusProfits.Seen> chests) {
        return CroesusProfits.of("M7", chests, s, prices, tag -> false, tag -> false, tag -> false);
    }

    // ---- reading ----

    @Test
    void theLoreOfAChestSaysIt() {
        ChestReading r = CroesusReader.chest("Diamond", DIAMOND);
        assertTrue(r.tooLow());
        assertFalse(r.canOpen());
        assertEquals(250_000, r.shownCost());
        assertEquals(5, r.items().size());
        assertEquals(Milestone.TOO_LOW, r.noRerollReason());
        assertFalse(CroesusReader.chest("Diamond", DIAMOND.subList(0, DIAMOND.size() - 1)).tooLow());
        assertTrue(OpenCost.read(List.of("Cost", "FREE", "", "Class milestone too low!")).tooLow());
    }

    @Test
    void onlyHypixelsOwnLineCounts() {
        assertTrue(Milestone.refused(CHAT));
        assertTrue(Milestone.refused("§c" + CHAT));
        assertTrue(Milestone.refused(CHAT + " (x3)"));
        assertFalse(Milestone.refused("Party > Tester: " + CHAT));
        assertFalse(Milestone.refused("Mage Milestone 2: You have dealt 60000 Total Damage so far! 10s"));
    }

    // ---- the run's menu ----

    @Test
    void noChestOfTheMenuIsSuggested() {
        var chests = List.of(seen(10, listed("Wood", true)), seen(12, CroesusReader.chest("Diamond", DIAMOND)), seen(16, listed("Bedrock", true)));
        CroesusProfits p = profits(chests);
        assertTrue(p.tooLow());
        assertTrue(p.rows().stream().allMatch(r -> r.state() == CroesusProfits.State.LOCKED && r.profit() == 0));
        assertNull(p.best());
        assertNull(p.free(), "not the Wood Chest either, which is free otherwise");
        assertNull(p.forKey());
        assertFalse(p.keyUnpriced());
        assertEquals(Set.of(), CroesusProfits.tags("M7", chests), "no price is needed for that");
        RunChests run = new RunChests();
        for (CroesusProfits.Seen c : chests) run.list(LootTables.chest("M7", c.reading().title()), c.reading());
        assertNull(run.first(s, prices));
    }

    /** Should it ever be only some of them, the others are still judged. */
    @Test
    void theOtherChestsAreJudgedWithoutIt() {
        var chests = List.of(seen(12, listed("Obsidian", false)), seen(16, listed("Bedrock", true)));
        CroesusProfits p = profits(chests);
        assertFalse(p.tooLow());
        assertEquals("Obsidian", p.best().chest());
        assertNull(p.second());
        RunChests run = new RunChests();
        for (CroesusProfits.Seen c : chests) run.list(LootTables.chest("M7", c.reading().title()), c.reading());
        ChestReading obsidian = open("Obsidian");
        run.see(LootTables.chest("M7", "Obsidian"), obsidian);
        RunChests.Judgement j = run.judge(LootTables.chest("M7", "Obsidian"), obsidian, s, prices);
        assertNull(j.other());
        assertEquals(0, j.claims(), "a chest that can't be opened wasn't claimed");
        assertEquals(RunChests.OPEN, j.toOpen());
    }

    @Test
    void aKuudraRunSaysItTheSameWay() {
        var paid = new CroesusProfits.Seen(14, CroesusReader.kuudraChest("Paid Chest", List.of("Contents", "Kuudra Teeth x3", "", "Cost", "Infernal Kuudra Key", "", "Class milestone too low!")));
        var free = new CroesusProfits.Seen(12, CroesusReader.kuudraChest("Free Chest", List.of("Contents", "Crimson Essence x2", "", "Cost", "FREE", "", "Class milestone too low!")));
        KuudraTables.Tier tier = KuudraTables.tier("INFERNAL");
        assertTrue(KuudraProfits.of(tier, List.of(free, paid), s, prices, tag -> false, tag -> false, tag -> false).tooLow());
        assertNull(KuudraProfits.first(tier, List.of(free, paid), s, prices));
        assertEquals(Set.of(), KuudraProfits.tags(List.of(free, paid), s));
    }

    // ---- an open chest ----

    /** Its own button may say nothing. The run's menu did, and no other chest's panel may point to it. */
    @Test
    void anOpenChestKnowsItFromTheRunsMenu() {
        RunReroll run = new RunReroll();
        run.menuOpened("Croesus", null);
        run.picked(false, "S+");
        run.menuOpened("Master Catacombs - Floor VII", "M7");
        var menu = run.chests().withTooLow(List.of(seen(12, listed("Obsidian", true)), seen(16, listed("Bedrock", false))));
        assertTrue(menu.get(0).reading().tooLow());
        assertFalse(menu.get(1).reading().tooLow());
        run.menuOpened("Obsidian", null);
        assertTrue(run.chests().isTooLow("Obsidian"));
        assertFalse(run.chests().isTooLow("Bedrock"));
        run.chests().see(LootTables.chest("M7", "Obsidian"), open("Obsidian"));
        ChestReading bedrock = open("Bedrock");
        run.chests().see(LootTables.chest("M7", "Bedrock"), bedrock);
        RunChests.Judgement j = run.chests().judge(LootTables.chest("M7", "Bedrock"), bedrock, s, prices);
        assertNull(j.other());
        assertNull(j.instead());
        ChestVerdict v = ChestVerdict.cantOpen(Milestone.TOO_LOW);
        assertFalse(v.kismet());
        assertNull(v.headline());
    }

    /** The chat is about every chest of the run, and the next run of the same floor starts over. */
    @Test
    void theChatSaysItOfTheWholeRunAndOfNoOther() {
        RunReroll run = new RunReroll();
        run.menuOpened("Croesus", null);
        run.picked(false, "S+");
        run.menuOpened("Master Catacombs - Floor VII", "M7");
        run.menuOpened("Bedrock", null);
        run.chat(CHAT);
        for (String chest : List.of("Wood", "Obsidian", "Bedrock")) assertTrue(run.chests().isTooLow(chest));
        run.menuOpened("Master Catacombs - Floor VII", "M7");
        assertTrue(run.chests().withTooLow(List.of(seen(16, listed("Bedrock", false)))).getFirst().reading().tooLow());
        run.menuOpened("Croesus", null);
        run.picked(false, "S+");
        run.menuOpened("Master Catacombs - Floor VII", "M7");
        assertFalse(run.chests().isTooLow("Bedrock"));
        // Right after a run there is no menu to go back to, and the next run has chests of its own.
        run.chat(CHAT);
        run.newRun();
        assertFalse(run.chests().isTooLow("Bedrock"));
    }

    // ---- the list of runs ----

    private static CroesusEntry entry(int hours, String... opened) {
        List<String> lore = new ArrayList<>(List.of("Floor VII", "", "Players:", " A: Archer (47)", "", "Completed: " + hours + " hours ago", ""));
        lore.add(opened.length == 0 ? "No chests opened yet!" : "Opened Chest: " + opened[0]);
        lore.add("Chests expire in " + (71 - hours) / 24 + "d " + (71 - hours) % 24 + "h!");
        return CroesusEntry.read("Master Mode The Catacombs", lore, false, NOW);
    }

    private static List<CroesusRuns.Run> see(CroesusRuns runs, CroesusEntry... page) {
        return runs.see(List.of(page), 1, 1, false, NOW);
    }

    @Test
    void onlyTheRunThatWasLookedAtIsTooLow() {
        for (boolean chat : new boolean[]{true, false}) {
            CroesusRuns runs = new CroesusRuns();
            // Three of the same floor and party, within one hour.
            var list = see(runs, entry(5), entry(5), entry(5));
            runs.open(list.get(1));
            runs.saw("M7", listed("Obsidian", !chat));
            runs.saw("M7", listed("Bedrock", !chat));
            if (chat) {
                assertFalse(list.get(1).tooLow());
                assertTrue(runs.refused());
                assertFalse(runs.refused(), "no news");
                assertTrue(list.get(1).chests.values().stream().allMatch(ChestReading::tooLow));
            }
            assertEquals(List.of(false, true, false), list.stream().map(CroesusRuns.Run::tooLow).toList());
            assertEquals(CroesusRuns.Second.NOT_WORTH_KEY, CroesusRuns.second(list.get(1), s, prices, t -> false, t -> false, t -> false));
            assertEquals(Set.of("M7"), PricesAhead.floors(List.of(), true, list));
            assertEquals(Set.of(), PricesAhead.floors(List.of(), true, List.of(list.get(1))));
            // It is still so when the list opens again, and after the game was closed.
            assertEquals(List.of(false, true, false), see(runs, entry(5), entry(5), entry(5)).stream().map(CroesusRuns.Run::tooLow).toList());
            var gson = new com.google.gson.Gson();
            CroesusRuns loaded = gson.fromJson(gson.toJson(runs), CroesusRuns.class).normalise();
            assertEquals(List.of(false, true, false), loaded.runs().stream().map(CroesusRuns.Run::tooLow).toList());
            // With one more that wasn't seen before, any of them could be the one.
            assertTrue(see(runs, entry(5), entry(5), entry(5), entry(5)).stream().noneMatch(CroesusRuns.Run::tooLow));
        }
    }

    @Test
    void oneChestThatCanBeOpenedIsEnough() {
        CroesusRuns runs = new CroesusRuns();
        CroesusRuns.Run run = see(runs, entry(5)).getFirst();
        assertFalse(run.tooLow(), "nothing is known of it yet");
        runs.open(run);
        runs.saw("M7", listed("Obsidian", true));
        runs.saw("M7", listed("Bedrock", false));
        assertFalse(run.tooLow());
        // What the menu said of a chest stays when the chest itself is opened and says nothing.
        runs.saw("M7", listed("Bedrock", true));
        runs.saw(null, open("Bedrock"));
        assertTrue(run.tooLow());
        // A chest was opened after all.
        runs.refused();
        runs.bought("Bedrock");
        assertFalse(run.tooLow());
        assertFalse(run.refused);
    }

    /** It keeps its place in the list and counts as unclaimed, as in Hypixel's own count, but there is nothing in it to lose. */
    @Test
    void noWarningIsAboutARunWithNothingToLose() {
        CroesusRuns runs = new CroesusRuns();
        var list = see(runs, entry(2), entry(5), entry(70));
        assertEquals(3, runs.count());
        assertEquals(3, runs.place());
        assertTrue(runs.oldestLeft(NOW) < 2 * HOUR);
        runs.open(list.get(2));
        runs.refused();
        assertEquals(3, runs.count());
        assertEquals(2, runs.oldestPlace());
        assertEquals(2, runs.place());
        assertTrue(runs.oldestLeft(NOW) > 60 * HOUR);
        for (CroesusRuns.Run r : list) {
            runs.open(r);
            runs.refused();
        }
        assertEquals(0, runs.place());
        assertEquals(-1, runs.oldestLeft(NOW));
        assertNull(runs.warning());
    }

    @Test
    void aFullListOfThemWarnsOfNothing() {
        CroesusRuns runs = new CroesusRuns();
        for (int i = 0; i < CroesusRuns.LIMIT; i++) {
            runs.finished("M7", 200, "C", NOW);
            if (i != 0) runs.refused();
        }
        assertNotNull(runs.warning());
        runs.runs().getLast().refused = true;
        assertNull(runs.warning());
    }
}
