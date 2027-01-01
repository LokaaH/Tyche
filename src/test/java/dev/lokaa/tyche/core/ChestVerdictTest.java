package dev.lokaa.tyche.core;

import dev.lokaa.tyche.core.ChestVerdict.Answer;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** What the panel ends up saying: the chest read, judged among the run's others and held against what isn't known. */
class ChestVerdictTest {

    private final Settings s = new Settings().normalise();
    private final PriceBook prices = new PriceBook();
    private final RunReroll run = new RunReroll();

    /** M7 with a Handle dear enough that an empty chest is worth rerolling, and keys for next to nothing. */
    @BeforeEach
    void setPrices() {
        s.countEssence = false;
        price("NECRON_HANDLE", 900_000_000);
        price("RECOMBOBULATOR_3000", 10_000_000);
        price("FUMING_POTATO_BOOK", 1_000);
        price("DUNGEON_CHEST_KEY", 500_000);
        s.kismetManualPrice = 1_000_000.0;
        s.floors.values().forEach(f -> f.rngTarget = "NONE");
    }

    private void price(String tag, double coins) {
        s.manualPrices.put(tag, coins);
    }

    private void allBoostsRead(int treasure, int bossLuck, int box) {
        s.boosts.treasurePct = treasure;
        s.boosts.bossLuckTier = bossLuck;
        s.boosts.catacombsBox = s.boosts.echoOfBoxes = s.boosts.echoOfEchoes = box;
    }

    private static ChestReading.ChestItem item(String id, String name) {
        return new ChestReading.ChestItem(id, name, List.of(), 1);
    }

    private static ChestReading open(String chest, double cost, ChestReading.ChestItem... loot) {
        return new ChestReading(chest, List.of(loot), cost, false, true, false, false, List.of());
    }

    private RunChests.Judgement judge(String floor, ChestReading chest, Settings with) {
        return run.chests().judge(LootTables.chest(floor, chest.title()), chest, with, prices);
    }

    /** As the panel does for the chest that is open. */
    private ChestVerdict panel(String floor, ChestReading chest) {
        run.chests().see(LootTables.chest(floor, chest.title()), chest);
        Settings most = s.otherBoosts();
        return ChestVerdict.dungeon(judge(floor, chest, s), most == null ? null : judge(floor, chest, most), chest.noRerollReason(), true, true);
    }

    /** As Croesus's menu of the run lists it. */
    private static ChestReading listed(String chest, String cost, String... loot) {
        List<String> lore = new ArrayList<>(List.of("Contents"));
        lore.addAll(List.of(loot));
        lore.addAll(List.of("", "Cost", cost));
        return CroesusReader.chest(chest, lore);
    }

    private void menu(String floor, ChestReading... chests) {
        for (ChestReading c : chests) run.chests().list(LootTables.chest(floor, c.title()), c);
    }

    // ---- loot that nothing gives a price for ----

    @Test
    void lootWithoutAPriceHoldsBackKismetButNotDontKismet() {
        assertTrue(panel("M7", open("Bedrock", 2_000_000)).kismet());
        for (ChestReading.ChestItem odd : List.of(item("NEW_DYE", "New Dye"), item(null, "Mystery Thing"))) {
            ChestVerdict v = panel("M7", open("Bedrock", 2_000_000, odd));
            assertEquals(Answer.NONE, v.answer(), odd.name());
            assertEquals("No verdict: no price for " + odd.name(), v.note());
            assertFalse(v.firm(), "a reroll isn't blocked without a verdict");
            // More of it only makes the chest better.
            v = panel("M7", open("Bedrock", 2_000_000, odd, item("NECRON_HANDLE", "Necron's Handle")));
            assertEquals(Answer.DONT_KISMET, v.answer());
            assertTrue(v.firm());
        }
    }

    /** A dye of the chest's own table holds it back too, whether the chest gives its id or only its name. */
    @Test
    void aDyeWithoutAPriceHoldsBackKismet() {
        price("SHADOW_FURY", 900_000_000);
        for (String[] dye : new String[][]{{"M5", "DYE_LIVID", "Livid Dye"}, {"M7", "DYE_NECRON", "Necron Dye"}}) {
            assertTrue(panel(dye[0], open("Bedrock", 2_000_000)).kismet(), dye[0]);
            for (ChestReading.ChestItem it : List.of(item(dye[1], dye[2]), item(null, dye[2]))) {
                ChestVerdict v = panel(dye[0], open("Bedrock", 2_000_000, it));
                assertEquals(Answer.NONE, v.answer(), dye[2]);
                assertEquals("No verdict: no price for " + dye[2], v.note());
            }
            price(dye[1], 40_000_000);
            assertEquals(Answer.OPEN, panel(dye[0], open("Bedrock", 2_000_000, item(dye[1], dye[2]))).answer(), dye[2]);
        }
    }

    @Test
    void lootMissingFromTheTableCountsAndARerollGivesItUp() {
        assertEquals("No verdict: no price for New Dye", panel("M7", open("Bedrock", 2_000_000, item("NEW_DYE", "New Dye"))).note());
        price("NEW_DYE", 50_000_000);
        ChestReading dye = open("Bedrock", 2_000_000, item("NEW_DYE", "New Dye"));
        assertEquals(Answer.OPEN, panel("M7", dye).answer());
        assertTrue(judge("M7", dye, s).verdict().delta() < -40_000_000);
        double without = judge("M7", open("Bedrock", 2_000_000), s).profit();
        assertEquals(KismetCalculator.afterTax(50_000_000, LootItem.Market.BZ, s, prices), judge("M7", dye, s).profit() - without, 0.01);
    }

    @Test
    void anotherChestsUnknownLootMattersOnlyWhenItCanDecide() {
        menu("M7", listed("Obsidian", "1,000,000 Coins", "Mystery Thing"));
        // However good the other chest is, a key opens both.
        assertTrue(panel("M7", open("Bedrock", 2_000_000)).kismet());
        // With a dear key only one of them is claimed, and that could be the other.
        price("DUNGEON_CHEST_KEY", 900_000_000);
        ChestVerdict v = panel("M7", open("Bedrock", 2_000_000));
        assertEquals(Answer.NONE, v.answer());
        assertEquals("No verdict: your Obsidian chest holds loot without a price", v.note());
        assertNull(run.chests().first(s, prices));
    }

    private static ChestReading infernal(ChestReading.ChestItem... more) {
        List<ChestReading.ChestItem> items = new ArrayList<>(List.of(item("AURORA_BOOTS", "Aurora Boots"),
                new ChestReading.ChestItem("KUUDRA_TEETH", "Kuudra Teeth", List.of(), 3)));
        items.addAll(List.of(more));
        return new ChestReading(ChestDetector.PAID, items, null, false, true, false, false, List.of("Infernal Kuudra Key"));
    }

    private ChestVerdict kuudra(ChestReading chest) {
        KuudraTables.Tier tier = KuudraTables.tier("INFERNAL");
        Settings most = s.otherBoosts();
        return ChestVerdict.kuudra(KuudraCalculator.evaluate(tier, s, prices, chest),
                most == null ? null : KuudraCalculator.evaluate(tier, most, prices, chest), chest.noRerollReason(), true, true);
    }

    /** A Tentacle Dye next to the two rolled drops: a reroll would destroy it, and a fresh chest hasn't got one. */
    @Test
    void aDyeInAKuudraChestIsOnlyInThatChest() {
        KuudraTables.Tier tier = KuudraTables.tier("INFERNAL");
        var second = tier.slot2().stream().filter(i -> i.count() == 1 && i.market() == LootItem.Market.BZ).findFirst().orElseThrow();
        ChestReading.ChestItem rolled = item(second.tag(), second.name()), dye = item("TENTACLE_DYE", "Tentacle Dye");
        s.kismetManualPrice = 1.0;
        for (var i : tier.slot1()) price(i.tag(), i.tag().equals("AURORA_BOOTS") ? 1 : 20_000_000);
        for (var i : tier.slot2()) price(i.tag(), 1);
        price("KUUDRA_TEETH", 1);
        s.kuudraKeyCost.put("INFERNAL", 1.0);
        assertTrue(kuudra(infernal(rolled)).kismet());

        ChestVerdict v = kuudra(infernal(rolled, dye));
        assertEquals(Answer.NONE, v.answer());
        assertEquals("No verdict: no price for Tentacle Dye", v.note());

        KuudraCalculator.Result before = KuudraCalculator.evaluate(tier, s, prices, infernal(rolled));
        price("TENTACLE_DYE", 790_000_000);
        KuudraCalculator.Result r = KuudraCalculator.evaluate(tier, s, prices, infernal(rolled, dye));
        assertEquals(1, r.extras().size());
        assertEquals(before.after() - before.current() - r.extras().get(0).afterTax(), r.delta(), 10, "the whole dye is lost, not a part of it");
        assertTrue(kuudra(infernal(rolled, dye)).firm());

        v = kuudra(infernal());
        assertEquals("No verdict: no price for a rolled drop", v.note());
    }

    // ---- boosts ----

    /** The report's example: an M7 chest that makes 900K looked worth a reroll because every boost was assumed. */
    @Test
    void unreadBoostsDoNotMakeAChestLookWorthRerolling() {
        LootTables.Floor m7 = LootTables.floor("M7");
        KismetCalculator.Metrics none = KismetCalculator.compute(m7, s, prices), most = KismetCalculator.compute(m7, s.otherBoosts(), prices);
        assertTrue(most.evFresh() > none.evFresh() * 1.2);
        // Between what a fresh chest makes without boosts and with all of them.
        double makes = (none.evFresh() + most.evFresh()) / 2 - s.kismetManualPrice;
        price("NEW_DYE", 1e9);
        double worth = KismetCalculator.afterTax(1e9, LootItem.Market.BZ, s, prices);
        ChestReading chest = open("Bedrock", worth - makes, item("NEW_DYE", "New Dye"));
        ChestVerdict v = panel("M7", chest);
        assertEquals(Answer.DONT_KISMET, v.answer());
        assertTrue(v.note().startsWith("With every loot boost: KISMET, +") && v.note().endsWith("Run /tyche setup"), v.note());
        assertFalse(v.firm(), "the player may well have them, so a reroll isn't blocked");

        allBoostsRead(0, 0, 0);
        s.boosts.kuudraPetPct = 0.0;
        s.boosts.essenceOfCrimson = s.boosts.echoOfEssence = s.boosts.kuudrasBox = 0;
        assertFalse(s.boosts.dyesKnown(), "read before the mod looked for dye boosts");
        s.boosts.fourLeafClover = s.boosts.bucketOfDye = false;
        assertNotNull(s.otherBoosts());
        s.boosts.miracleChance = 0;
        assertNull(s.otherBoosts());
        v = panel("M7", chest);
        assertEquals(Answer.OPEN, v.answer());
        assertNull(v.note());
        assertTrue(v.firm());
        allBoostsRead(3, 4, 10);
        assertTrue(panel("M7", chest).kismet());
    }

    /** More quality nearly always makes a fresh chest better, but not with every set of prices, so KISMET has to hold at both ends. */
    @Test
    void unreadBoostsNeverTurnAKismetAround() {
        Random random = new Random(3);
        int kismets = 0, held = 0;
        for (LootTables.Floor f : LootTables.all().values()) {
            for (int i = 0; i < 40; i++) {
                for (LootItem it : f.items()) if (it.market() != LootItem.Market.NONE) price(it.tag(), Math.pow(10, 3 + 6 * random.nextDouble()));
                ChestReading chest = open(f.chestName(), 1e6);
                s.kismetManualPrice = KismetCalculator.compute(f, s, prices).evFresh() * (0.9 + 0.1 * random.nextDouble());
                run.newRun();
                ChestVerdict v = panel(f.id(), chest);
                boolean none = judge(f.id(), chest, s).gains(), most = judge(f.id(), chest, s.otherBoosts()).gains();
                assertEquals(none && most, v.kismet(), f.id());
                if (v.kismet()) kismets++;
                if (none && !most) {
                    held++;
                    assertEquals("No verdict: it depends on boosts I haven't read. Run /tyche setup", v.note());
                }
            }
        }
        assertTrue(kismets > 300 && held > 0, kismets + " " + held);
    }

    // ---- one reroll for the whole run ----

    /** Croesus's menu, then the Bedrock chest: the Obsidian one was never opened, but it counts. */
    @Test
    void chestsThatOnlyTheMenuShowedCount() {
        price("DUNGEON_CHEST_KEY", 900_000_000);
        ChestReading bedrock = open("Bedrock", 2_000_000);
        assertTrue(panel("M7", bedrock).kismet());
        double alone = judge("M7", bedrock, s).verdict().delta();
        run.newRun();
        menu("M7", listed("Obsidian", "1,000,000 Coins", "Recombobulator 3000"));
        panel("M7", bedrock);
        RunChests.Judgement j = judge("M7", bedrock, s);
        assertEquals("Obsidian", j.other());
        assertTrue(j.verdict().delta() < alone);
        // The menu shows less of an item than the chest itself, so what was seen there stays until something changes.
        ChestReading open = open("Obsidian", 1_000_000, item("NEW_DYE", "New Dye"));
        run.chests().see(LootTables.chest("M7", "Obsidian"), open);
        menu("M7", listed("Obsidian", "1,000,000 Coins", "New Dye"));
        assertEquals(1, run.chests().all().stream().filter(c -> c.reading() == open).count());
        run.menuOpened("Obsidian", null);
        run.chat("You used a Kismet Feather!");
        menu("M7", listed("Obsidian", "1,000,000 Coins", "Recombobulator 3000"));
        assertEquals(0, run.chests().all().stream().filter(c -> c.reading() == open).count());
    }

    @Test
    void aChestThatTheMenuShowsAsOpenedIsClaimed() {
        run.chests().see(LootTables.chest("M7", "Obsidian"), open("Obsidian", 1_000_000, item("RECOMBOBULATOR_3000", "Recombobulator 3000")));
        menu("M7", CroesusReader.chest("Obsidian", List.of("Already opened!")));
        RunChests.Judgement j = judge("M7", open("Bedrock", 2_000_000), s);
        assertNull(j.other());
        assertTrue(j.keyDue());
    }

    @Test
    void everyOtherChestSaysWhichOneToRerollFirst() {
        menu("M7", listed("Wood", "FREE", "Undead Essence x1"), listed("Obsidian", "1,000,000 Coins", "Recombobulator 3000"), listed("Bedrock", "2,000,000 Coins", "Fuming Potato Book"));
        RunChests.First first = run.chests().first(s, prices);
        assertEquals("Bedrock", first.chest());
        assertTrue(first.delta() > 0);
        for (ChestReading c : List.of(open("Wood", 0), open("Obsidian", 1_000_000, item("RECOMBOBULATOR_3000", "Recombobulator 3000")))) {
            assertFalse(panel("M7", c).kismet(), c.title());
            assertEquals("Bedrock", judge("M7", c, s).instead().chest());
            assertEquals(first.delta(), judge("M7", c, s).instead().delta(), 1);
        }
        // Also on one that was claimed already, for as long as the reroll is left.
        run.chat("  OBSIDIAN CHEST REWARDS");
        ChestReading claimed = new ChestReading("Obsidian", List.of(), 1_000_000.0, false, false, false, true, List.of());
        assertEquals("Chest already opened.", claimed.noRerollReason());
        panel("M7", claimed);
        assertEquals("Bedrock", judge("M7", claimed, s).instead().chest());
        assertTrue(panel("M7", open("Bedrock", 2_000_000)).kismet());
        assertNull(judge("M7", open("Bedrock", 2_000_000), s).instead());
    }

    /** Whatever chests a run has, their panels agree on the one to reroll, and it is the one that gains most. */
    @Test
    void thePanelsOfARunNeverDisagree() {
        Random random = new Random(5);
        String[] names = {"Wood", "Gold", "Diamond", "Emerald", "Obsidian", "Bedrock"};
        int rerolls = 0, opens = 0;
        Set<String> reasons = new HashSet<>();
        for (int i = 0; i < 300; i++) {
            String floor = List.of("F5", "F7", "M5", "M6", "M7").get(random.nextInt(5));
            run.newRun();
            price("NECRON_HANDLE", Math.pow(10, 7 + 2 * random.nextDouble()));
            price("RECOMBOBULATOR_3000", Math.pow(10, 6 + 1.5 * random.nextDouble()));
            price("DUNGEON_CHEST_KEY", Math.pow(10, 5 + 3 * random.nextDouble()));
            s.kismetManualPrice = Math.pow(10, 4 + random.nextDouble());
            List<ChestReading> chests = new ArrayList<>();
            for (String name : names) {
                if (random.nextInt(4) == 0) continue;
                List<ChestReading.ChestItem> loot = new ArrayList<>();
                if (random.nextInt(4) == 0) loot.add(item("RECOMBOBULATOR_3000", "Recombobulator 3000"));
                if (random.nextInt(8) == 0) loot.add(item(null, "Mystery Thing"));
                chests.add(new ChestReading(name, loot, random.nextInt(3) * 1e6, false, true, false, random.nextInt(6) == 0, List.of()));
            }
            for (ChestReading c : chests) run.chests().see(LootTables.chest(floor, c.title()), c);
            RunChests.First first = run.chests().first(s, prices);
            if (first != null) rerolls++;
            int kismets = 0;
            for (ChestReading c : chests) {
                RunChests.Judgement j = judge(floor, c, s);
                ChestVerdict v = ChestVerdict.dungeon(j, null, c.noRerollReason(), true, true);
                String at = i + " " + floor + " " + c.title() + " " + first;
                if (v.kismet()) kismets++;
                if (v.kismet()) assertEquals(first.chest(), c.title(), at);
                else assertEquals(first == null ? null : first.chest(), j.instead() == null ? null : j.instead().chest(), at);
                if (v.answer() == Answer.OPEN) {
                    opens++;
                    assertNull(first, "first the reroll, then what to open: " + at);
                    assertTrue(j.profit() > 0 && j.others().stream().allMatch(o -> o.net() <= j.ev().net()), at);
                    assertFalse(c.alreadyOpened(), at);
                    assertNull(j.whyNotOpen(), at);
                }
                if (v.answer() == Answer.DONT_KISMET && j.profit() > 0) {
                    boolean said = j.instead() != null || j.whyNotOpen() != null || !j.ev().unknown().isEmpty() || c.alreadyOpened()
                            || c.noRerollReason() == null && j.reason() != RunChests.Reason.NONE;
                    assertTrue(said, "a green DON'T KISMET without a reason: " + at);
                    if (j.whyNotOpen() != null) reasons.add(j.whyNotOpen().replaceAll("\\w+ chest |: .*", ""));
                }
            }
            assertEquals(first == null ? 0 : 1, kismets, "run " + i);
        }
        // Enough to mean something, whatever the built-in prices are.
        assertTrue(rerolls > 10 && opens > 10, rerolls + " " + opens);
        assertEquals(Set.of("Your makes more", "Your holds loot without a price", RunChests.ALL_CLAIMED), reasons);
    }

    // ---- which chest to open ----

    private ChestReading recomb(String chest, double cost) {
        return open(chest, cost, item("RECOMBOBULATOR_3000", "Recombobulator 3000"));
    }

    /** No reroll pays at this Kismet price, so only what the chests make is left to say. */
    private void noRerollPays() {
        allBoostsRead(3, 4, 10);
        s.kismetManualPrice = 1e12;
    }

    @Test
    void openIsForTheRunsBestChestThatMakesCoins() {
        noRerollPays();
        ChestVerdict v = panel("M7", recomb("Bedrock", 2_000_000));
        assertEquals("OPEN", v.headline());
        assertTrue(v.firm(), "its reroll is held back as on DON'T KISMET");
        assertEquals(Answer.DONT_KISMET, panel("M7", open("Bedrock", 2_000_000)).answer(), "it loses coins");

        // Another chest makes more: that one is to open, and this one names it.
        panel("M7", recomb("Obsidian", 1_000_000));
        ChestReading bedrock = recomb("Bedrock", 2_000_000);
        v = panel("M7", bedrock);
        assertEquals("DON'T KISMET", v.headline());
        assertTrue(v.firm());
        RunChests.Judgement j = judge("M7", bedrock, s);
        assertEquals("Your Obsidian chest makes more: " + KismetCalculator.fmtCoins(j.otherProfit(), true), j.whyNotOpen());
        assertEquals(Answer.OPEN, panel("M7", recomb("Obsidian", 1_000_000)).answer());
        // A chest that loses coins needs no other to say no.
        assertNull(judge("M7", open("Bedrock", 2_000_000), s).whyNotOpen());
    }

    @Test
    void openCountsTheKeyAndStopsWhenNothingIsLeftToClaim() {
        noRerollPays();
        ChestReading bedrock = recomb("Bedrock", 2_000_000);
        panel("M7", recomb("Obsidian", 1_000_000));
        run.chests().bought("Obsidian");
        assertEquals(Answer.OPEN, panel("M7", bedrock).answer(), "it still makes coins with a key");
        price("DUNGEON_CHEST_KEY", 100_000_000);
        assertEquals(Answer.DONT_KISMET, panel("M7", bedrock).answer());
        s.manualPrices.remove("DUNGEON_CHEST_KEY");
        assertEquals(Answer.DONT_KISMET, panel("M7", bedrock).answer(), "nobody knows what the key costs");
        price("DUNGEON_CHEST_KEY", 500_000);
        run.chests().bought("Bedrock");
        assertEquals(Answer.DONT_KISMET, panel("M7", bedrock).answer(), "it is yours already");
        assertEquals(Answer.DONT_KISMET, panel("M7", recomb("Emerald", 0)).answer(), "two are claimed");
        assertEquals(RunChests.ALL_CLAIMED, judge("M7", recomb("Emerald", 0), s).whyNotOpen());
        run.newRun();
        ChestReading opened = new ChestReading("Bedrock", bedrock.items(), 2_000_000.0, false, false, false, true, List.of());
        assertEquals(Answer.DONT_KISMET, panel("M7", opened).answer());
    }

    /** Opening a chest can't be taken back, so nothing may be open that could make another one the better choice. */
    @Test
    void openIsNotSaidOnAGuess() {
        noRerollPays();
        ChestReading bedrock = recomb("Bedrock", 2_000_000);
        RunChests.Judgement j = judge("M7", bedrock, s);
        assertEquals(Answer.OPEN, ChestVerdict.dungeon(j, null, null, true, true).answer());
        assertEquals(Answer.DONT_KISMET, ChestVerdict.dungeon(j, null, null, true, false).answer(), "prices are missing");
        // The meter's drop is locked in: no reroll, but still a chest to open.
        String locked = "Your RNG meter drop is locked in.";
        assertEquals(Answer.OPEN, ChestVerdict.dungeon(j, null, locked, true, true).answer());
        assertEquals(Answer.DONT_KISMET, ChestVerdict.dungeon(j, null, locked, false, true).answer());
        assertEquals(Answer.DONT_KISMET, ChestVerdict.dungeon(j, null, locked, true, false).answer());
        // The other chest's loot has no price, so it could be the better one.
        panel("M7", open("Obsidian", 1_000_000, item("NEW_DYE", "New Dye")));
        assertEquals(Answer.DONT_KISMET, panel("M7", bedrock).answer());
        assertEquals("Your Obsidian chest holds loot without a price", judge("M7", bedrock, s).whyNotOpen());
    }

    /** With every loot boost another chest would be worth the reroll, and could end up the better one. */
    @Test
    void openWaitsForBoostsThatWouldRerollAnotherChest() {
        ChestReading obsidian = recomb("Obsidian", 1_000_000), bedrock = open("Bedrock", 2_000_000);
        price("DUNGEON_CHEST_KEY", 1);
        panel("M7", obsidian);
        double none = judge("M7", bedrock, s).verdict().delta(), most = judge("M7", bedrock, s.otherBoosts()).verdict().delta();
        assertTrue(most > none);
        s.kismetManualPrice += (none + most) / 2;
        assertNull(judge("M7", obsidian, s).instead());
        panel("M7", bedrock);
        assertNull(judge("M7", obsidian, s).instead());
        assertEquals("Bedrock", judge("M7", obsidian, s.otherBoosts()).instead().chest());
        ChestVerdict v = panel("M7", obsidian);
        assertEquals(Answer.DONT_KISMET, v.answer());
        assertEquals("With every loot boost: reroll Bedrock first. Run /tyche setup", v.note());
        assertTrue(v.firm());
        allBoostsRead(0, 0, 0);
        s.boosts.kuudraPetPct = 0.0;
        s.boosts.essenceOfCrimson = s.boosts.echoOfEssence = s.boosts.kuudrasBox = 0;
        s.boosts.fourLeafClover = s.boosts.bucketOfDye = false;
        s.boosts.miracleChance = 0;
        assertEquals(Answer.OPEN, panel("M7", obsidian).answer());
    }

    /** A claimed run turns light blue when its reroll and a key together pay, though no chest is worth a key as it is. */
    @Test
    void aClaimedRunCanBeWorthARerollAndAKey() {
        CroesusRuns runs = new CroesusRuns();
        CroesusRuns.Run claimed = new CroesusRuns.Run();
        claimed.floor = "M7";
        claimed.state = CroesusReader.RunState.OPENED;
        claimed.opened.add("Obsidian");
        ChestReading bedrock = listed("Bedrock", "2,000,000 Coins", "Fuming Potato Book");
        claimed.chests.put("Bedrock", bedrock);
        assertTrue(worthKey(claimed));
        assertTrue(CroesusRuns.tables(claimed).contains("NECRON_HANDLE"), "its price has to be loaded for that");
        assertFalse(CroesusRuns.tags(claimed).contains("NECRON_HANDLE"), "but after those of what the chests hold");
        claimed.rerolled = true;
        assertFalse(worthKey(claimed));
        claimed.rerolled = false;
        s.keyMinProfit = 1e9;
        assertFalse(worthKey(claimed));
        s.keyMinProfit = 0;
        price("DUNGEON_CHEST_KEY", 1e9);
        assertFalse(worthKey(claimed));
        price("DUNGEON_CHEST_KEY", 500_000);
        assertEquals(CroesusRuns.Second.UNKNOWN, CroesusRuns.second(claimed, s, prices, "NECRON_BLADE"::equals, t -> false, t -> true), "prices on their way");
        // The meter's drop is locked in, so there is no rerolling it. Only the open chest says so.
        runs.open(claimed);
        runs.saw("M7", new ChestReading("Bedrock", bedrock.items(), 2_000_000.0, false, true, false, false, List.of(), true));
        runs.saw("M7", bedrock);
        assertFalse(worthKey(claimed));
        assertNotNull(claimed.chests.get("Bedrock"));
    }

    private boolean worthKey(CroesusRuns.Run r) {
        return CroesusRuns.second(r, s, prices, t -> false, t -> false, t -> false) == CroesusRuns.Second.WORTH_KEY;
    }

    @Test
    void withoutAKismetPriceThereIsNoVerdict() {
        allBoostsRead(3, 4, 10);
        ChestReading c = open("Bedrock", 2_000_000);
        assertEquals(Answer.KISMET, panel("M7", c).answer());
        s.kismetManualPrice = null;
        for (ChestReading chest : List.of(c, open("Bedrock", 2_000_000, item("NECRON_HANDLE", "Necron's Handle")))) {
            ChestVerdict v = panel("M7", chest);
            assertEquals(Answer.NONE, v.answer());
            assertFalse(v.firm());
            assertEquals("No verdict: no price for a Kismet Feather", v.note());
        }
        ChestVerdict paid = ChestVerdict.kuudra(KuudraCalculator.evaluate(KuudraTables.tier("INFERNAL"), s, prices, open("Paid Chest", 0)), null, null, true, true);
        assertEquals(Answer.NONE, paid.answer());
        // What can't be rerolled needs no Kismet price.
        assertEquals(Answer.DONT_KISMET, ChestVerdict.dungeon(judge("M7", c, s), null, "Chest already opened.", true, true).answer());
        prices.setKismet(new PriceBook.KismetPrice(1_450_000, 1_400_000, 0));
        assertEquals(Answer.KISMET, panel("M7", c).answer());
    }

    @Test
    void aGuessedFloorOrAUsedRerollGiveNoAdviceToReroll() {
        ChestReading c = open("Bedrock", 2_000_000);
        ChestVerdict v = ChestVerdict.dungeon(judge("M7", c, s), null, null, false, true);
        assertEquals(Answer.NONE, v.answer());
        assertFalse(v.firm());
        v = ChestVerdict.dungeon(judge("M7", c, s), null, "Chest already opened.", false, false);
        assertEquals("DON'T KISMET", v.headline());
        assertTrue(v.firm());
        for (boolean here : new boolean[] {true, false}) {
            v = ChestVerdict.used(here);
            assertEquals(here ? "ALREADY REROLLED" : "REROLL USED", v.headline());
            assertTrue(v.rerollUsed());
            assertTrue(v.firm(), "a click on the feather is still held back");
        }
        // Bad prices don't hold a reroll back.
        price("RECOMBOBULATOR_3000", 1e10);
        v = ChestVerdict.dungeon(judge("M7", open("Bedrock", 2_000_000, item("RECOMBOBULATOR_3000", "Recombobulator 3000")), s), null, null, true, false);
        assertEquals(Answer.DONT_KISMET, v.answer());
        assertFalse(v.firm());
    }

    @Test
    void amountsMoveOnToTheNextUnitWhereTheyRoundUpToIt() {
        double[] coins = {0, 999, 999.4, 999.6, 1_000, 999_949, 999_951, 1_000_000, 999_994_000, 999_996_000, -999_996_000, 1_000_000_000, 1e12};
        List<String> shown = List.of("0", "999", "999", "1.0K", "1.0K", "999.9K", "1.00M", "1.00M", "999.99M", "1.00B", "-1.00B", "1.00B", "1000.00B");
        for (int i = 0; i < coins.length; i++) assertEquals(shown.get(i), KismetCalculator.fmtCoins(coins[i], false));
    }
}
