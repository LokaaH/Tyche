package dev.lokaa.tyche.core;

import dev.lokaa.tyche.core.KismetCalculator.Kind;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RunChestsTest {

    private final Settings s = new Settings();
    private final PriceBook prices = new PriceBook();
    private final RunChests run = new RunChests();

    /** A chest whose loot is worth nothing, or its Recombobulator, which is given the price {@code recomb}. */
    private static ChestReading chest(String name, double cost, boolean recomb, boolean opened) {
        var loot = recomb ? List.of(new ChestReading.ChestItem("RECOMBOBULATOR_3000", "Recombobulator 3000", List.of(), 1))
                : List.<ChestReading.ChestItem>of();
        return new ChestReading(name, loot, cost, false, true, false, opened, List.of());
    }

    private RunChests.Judgement look(String name, double cost, boolean recomb) {
        LootTables.Floor floor = LootTables.chest("F6", name);
        ChestReading c = chest(name, cost, recomb, false);
        run.see(floor, c);
        return run.judge(floor, c, s, prices);
    }

    private void recombPrice(double price, double kismet) {
        s.countEssence = false;
        s.manualPrices.put("RECOMBOBULATOR_3000", price);
        s.kismetManualPrice = kismet;
    }

    @Test
    void oneChestAloneIsJudgedAsBefore() {
        recombPrice(50_000_000, 100_000);
        LootTables.Floor f = LootTables.chest("F6", "Bedrock");
        RunChests.Judgement j = look("Bedrock", 2_000_000, false);
        KismetCalculator.Metrics m = KismetCalculator.compute(f, s, prices);
        assertEquals(KismetCalculator.verdict(f, s, m, 0, false), j.verdict());
        assertNull(j.other());
        assertNull(j.instead());
    }

    @Test
    void onlyTheChestThatGainsMostSaysKismet() {
        recombPrice(50_000_000, 100_000);
        look("Obsidian", 1_000_000, false);
        look("Bedrock", 2_000_000, false);
        int kismets = 0;
        for (String name : List.of("Obsidian", "Bedrock")) {
            RunChests.Judgement j = look(name, 1_000_000, false);
            assertEquals(Kind.KISMET, j.verdict().kind(), name);
            if (j.instead() == null) kismets++;
            else assertTrue(j.instead().delta() > j.verdict().delta(), name);
        }
        assertEquals(1, kismets);
    }

    @Test
    void onceTheRerollIsGoneItSaysWhichChestToOpen() {
        recombPrice(50_000_000, 100_000);
        s.manualPrices.put("DUNGEON_CHEST_KEY", 1_000_000.0);
        assertEquals(RunChests.LEAVE, look("Bedrock", 2_000_000, false).toOpen());
        assertEquals(RunChests.OPEN, look("Bedrock", 2_000_000, true).toOpen());
        // The Wood Chest is free, so it is still the one to open, unless another one makes something.
        run.forget();
        look("Bedrock", 2_000_000, false);
        assertEquals(RunChests.OPEN, look("Wood", 0, false).toOpen());
        assertEquals(RunChests.LEAVE, look("Bedrock", 2_000_000, false).toOpen());
        look("Bedrock", 2_000_000, true);
        assertTrue(look("Wood", 0, false).toOpen().startsWith("Open Bedrock instead"));
        run.bought("Bedrock");
        assertEquals(RunChests.LEAVE, look("Wood", 0, false).toOpen(), "it takes a key now");
        run.forget();
        look("Bedrock", 2_000_000, true);
        // The better of two, whichever is open.
        RunChests.Judgement best = look("Obsidian", 1_000_000, true);
        assertEquals(RunChests.OPEN, best.toOpen());
        assertEquals("Open Obsidian instead: " + KismetCalculator.fmtCoins(best.profit(), true), look("Bedrock", 2_000_000, true).toOpen());
        // With one claimed, the next has to pay for its key too, and then there is none left.
        run.bought("Obsidian");
        assertEquals(RunChests.OPEN, look("Bedrock", 2_000_000, true).toOpen());
        s.manualPrices.put("DUNGEON_CHEST_KEY", 100_000_000.0);
        assertEquals(RunChests.LEAVE, look("Bedrock", 2_000_000, true).toOpen());
        s.manualPrices.remove("DUNGEON_CHEST_KEY");
        assertNull(look("Bedrock", 2_000_000, true).toOpen(), "what the key costs isn't known");
        run.bought("Emerald");
        assertEquals("You already claimed this run's chests.", look("Bedrock", 2_000_000, true).toOpen());
        // Loot without a price could be worth anything.
        run.forget();
        s.manualPrices.remove("RECOMBOBULATOR_3000");
        look("Obsidian", 1_000_000, true);
        assertNull(look("Bedrock", 2_000_000, false).toOpen());
    }

    /** You claim one chest, so a reroll has to beat the good one you already have. */
    @Test
    void aGoodChestInHandMakesRerollingAnotherWorthLess() {
        recombPrice(50_000_000, 100_000);
        s.manualPrices.put("DUNGEON_CHEST_KEY", 60_000_000.0);
        double alone = look("Bedrock", 2_000_000, false).verdict().delta();
        look("Obsidian", 6_000_000, true);
        RunChests.Judgement j = look("Bedrock", 2_000_000, false);
        assertEquals("Obsidian", j.other());
        assertTrue(j.otherProfit() > 40_000_000);
        assertTrue(j.verdict().delta() < alone);
        assertEquals(Kind.DONT_KISMET, j.verdict().kind());
        assertEquals(0, j.verdict().rerollUnder());
        assertEquals(RunChests.Reason.OTHER_CHEST, j.reason());
    }

    /** The other chest is only the reason when this one would be worth rerolling without it. */
    @Test
    void aChestThatIsNeverWorthItDoesNotBlameTheOtherOne() {
        recombPrice(50_000_000, 1e9);
        look("Obsidian", 6_000_000, true);
        RunChests.Judgement j = look("Bedrock", 2_000_000, false);
        assertEquals(Kind.DONT_KISMET, j.verdict().kind());
        assertEquals(RunChests.Reason.NONE, j.reason());
    }

    @Test
    void aKeyLimitsWhatAGoodChestInHandCosts() {
        recombPrice(50_000_000, 100_000);
        s.manualPrices.put("DUNGEON_CHEST_KEY", 450_000.0);
        RunChests.Judgement alone = look("Bedrock", 2_000_000, false);
        assertEquals(RunChests.Reason.NONE, alone.reason(), "it wins without a key");
        look("Obsidian", 6_000_000, true);
        RunChests.Judgement both = look("Bedrock", 2_000_000, false);
        assertEquals(Kind.KISMET, both.verdict().kind());
        assertEquals(RunChests.Reason.COUNTS_ON_KEY, both.reason());
        assertEquals(450_000, both.key());
        assertTrue(both.verdict().delta() < alone.verdict().delta());
        s.manualPrices.put("DUNGEON_CHEST_KEY", 60_000_000.0);
        RunChests.Judgement dear = look("Bedrock", 2_000_000, false);
        assertEquals(Kind.DONT_KISMET, dear.verdict().kind());
        assertEquals(RunChests.Reason.OTHER_CHEST, dear.reason());
    }

    @Test
    void aKeyWithoutAPriceIsOnlyNamedWhenItCouldDecide() {
        recombPrice(50_000_000, 100_000);
        look("Obsidian", 1_000_000, true);
        assertEquals(RunChests.Reason.KEY_WITHOUT_PRICE, look("Bedrock", 2_000_000, false).reason());
        // Two others that each make more than this one can: even a free key leaves no room for it.
        s.manualPrices.put("ENCHANTMENT_FEATHER_FALLING_6", 100_000_000.0);
        LootTables.Floor emerald = LootTables.chest("F6", "Emerald");
        run.see(emerald, new ChestReading("Emerald", List.of(new ChestReading.ChestItem("ENCHANTMENT_FEATHER_FALLING_6", "Feather Falling VI", List.of(), 1)),
                1_500_000.0, false, true, false, false, List.of()));
        assertEquals(RunChests.Reason.OTHER_CHEST, look("Bedrock", 2_000_000, false).reason());
    }

    @Test
    void onceAChestIsBoughtTheNextNeedsAKeyAndAThirdIsNotToBeHad() {
        recombPrice(50_000_000, 100_000);
        s.manualPrices.put("DUNGEON_CHEST_KEY", 450_000.0);
        look("Bedrock", 2_000_000, false);
        run.bought("Obsidian");
        assertEquals(Kind.KISMET, look("Bedrock", 2_000_000, false).verdict().kind());
        s.manualPrices.put("DUNGEON_CHEST_KEY", 60_000_000.0);
        assertEquals(RunChests.Reason.KEY, look("Bedrock", 2_000_000, false).reason());
        s.manualPrices.put("DUNGEON_CHEST_KEY", 450_000.0);
        run.bought("Emerald");
        assertEquals(RunChests.Reason.ALL_CLAIMED, look("Bedrock", 2_000_000, false).reason());
    }

    @Test
    void aKeyWithoutAPriceIsNotTakenForAClaim() {
        recombPrice(50_000_000, 100_000);
        run.bought("Obsidian");
        assertEquals(RunChests.Reason.KEY_WITHOUT_PRICE, look("Bedrock", 2_000_000, false).reason());
        run.bought("Emerald");
        assertEquals(RunChests.Reason.ALL_CLAIMED, look("Bedrock", 2_000_000, false).reason());
    }

    @Test
    void theProfitAndTheLimitIncludeTheKeyOnceAChestIsClaimed() {
        recombPrice(50_000_000, 100_000);
        s.manualPrices.put("DUNGEON_CHEST_KEY", 450_000.0);
        RunChests.Judgement before = look("Bedrock", 2_000_000, false);
        assertEquals(before.ev().net(), before.profit());
        assertEquals(before.verdict().rerollUnder(), before.rerollUnder());
        run.bought("Obsidian");
        RunChests.Judgement after = look("Bedrock", 2_000_000, false);
        assertEquals(before.profit() - 450_000, after.profit());
        // Right at the limit, a chest gains nothing from a reroll.
        s.manualPrices.put("RECOMBOBULATOR_3000", 50_000_000.0);
        double value = look("Bedrock", 0, true).profit();
        assertEquals(0, look("Bedrock", value - after.rerollUnder(), true).verdict().delta(), 1);
    }

    /** An opened chest only says "Already opened!", so what it took has to be remembered. */
    @Test
    void anOpenedChestKeepsWhatItCost() {
        recombPrice(50_000_000, 100_000);
        s.manualPrices.put("DUNGEON_CHEST_KEY", 450_000.0);
        double obsidian = look("Obsidian", 1_000_000, true).profit();
        run.bought("Obsidian");
        double bedrock = look("Bedrock", 2_000_000, true).profit();
        run.bought("Bedrock");
        assertEquals(obsidian, reopen("Obsidian", 1_000_000).profit());
        assertEquals(bedrock, reopen("Bedrock", 2_000_000).profit());
        assertEquals(450_000, reopen("Bedrock", 2_000_000).keyCost());

        // The first was claimed before the mod could see it, so only Bedrock's button tells.
        run.forget();
        LootTables.Floor floor = LootTables.chest("F6", "Bedrock");
        ChestReading asks = chest("Bedrock", 2_000_000, true, false);
        run.see(floor, new ChestReading("Bedrock", asks.items(), asks.shownCost(), true, true, false, false, List.of()));
        run.bought("Bedrock");
        assertEquals(bedrock, reopen("Bedrock", 2_000_000).profit());
        run.forget();
        look("Bedrock", 2_000_000, true);
        run.bought("Bedrock");
        assertEquals(0, reopen("Bedrock", 2_000_000).keyCost());
    }

    private RunChests.Judgement reopen(String name, double cost) {
        LootTables.Floor floor = LootTables.chest("F6", name);
        ChestReading c = chest(name, cost, true, true);
        run.see(floor, c);
        return run.judge(floor, c, s, prices);
    }

    @Test
    void anotherChestInHandIsNamedWithItsKeyTakenOff() {
        recombPrice(50_000_000, 100_000);
        s.manualPrices.put("DUNGEON_CHEST_KEY", 450_000.0);
        double obsidian = look("Obsidian", 1_000_000, true).profit();
        run.bought("Emerald");
        assertEquals(obsidian - 450_000, look("Bedrock", 2_000_000, false).otherProfit());
        run.bought("Gold");
        assertEquals(obsidian - 450_000, look("Bedrock", 2_000_000, false).otherProfit());
    }

    /** As at Croesus, when the first chest was claimed before the mod could see it. */
    @Test
    void aButtonThatAsksForAKeyMeansAChestWasClaimed() {
        recombPrice(50_000_000, 100_000);
        s.manualPrices.put("DUNGEON_CHEST_KEY", 60_000_000.0);
        LootTables.Floor bedrock = LootTables.chest("F6", "Bedrock");
        ChestReading asks = new ChestReading("Bedrock", List.of(), 2_000_000.0, true, true, false, false, List.of());
        assertEquals(RunChests.Reason.KEY, run.judge(bedrock, asks, s, prices).reason());
        s.manualPrices.put("DUNGEON_CHEST_KEY", 450_000.0);
        assertEquals(Kind.KISMET, run.judge(bedrock, asks, s, prices).verdict().kind());
        run.bought("Obsidian");
        run.bought("Emerald");
        assertEquals(RunChests.Reason.ALL_CLAIMED, run.judge(bedrock, asks, s, prices).reason());
    }

    /** Against trying every way to claim the chests: one for free, a second for a key, or fewer after buying some. */
    @Test
    void whatAChestHasToBeatMatchesTryingEveryClaim() {
        Random random = new Random(1);
        for (int i = 0; i < 20_000; i++) {
            double key = random.nextInt(4) == 0 ? Double.POSITIVE_INFINITY : random.nextInt(12);
            int claimed = random.nextInt(3);
            double mine = random.nextInt(20), a = random.nextInt(20), b = random.nextInt(20), c = random.nextInt(20);
            double beat = RunChests.toBeat(Map.of("Bedrock", mine, "Obsidian", a, "Gold", b, "Wood", c), "Bedrock", claimed, key);
            double adds = claims(claimed, key, mine, a, b, c) - claims(claimed, key, a, b, c);
            assertEquals(adds, Math.max(0, mine - beat), 1e-9, mine + " " + a + " " + b + " " + c + " key " + key + " claimed " + claimed);
        }
    }

    private static double claims(int claimed, double key, double... chests) {
        double best = 0;
        for (int i = 0; i < chests.length; i++) {
            if (claimed == 0) best = Math.max(best, chests[i]);
            if (claimed == 1) best = Math.max(best, chests[i] - key);
            for (int j = 0; j < i; j++) if (claimed == 0) best = Math.max(best, chests[i] + chests[j] - key);
        }
        return best;
    }

    /** The verdict against its formula: the best claims on average after the reroll, less the Kismet, against the best claims as it is. */
    @Test
    void whatARerollGainsMatchesTryingEveryClaimOfEveryFreshChest() {
        Random random = new Random(2);
        LootTables.Floor m7 = LootTables.floor("M7");
        for (int i = 0; i < 20_000; i++) {
            double key = random.nextInt(4) == 0 ? Double.POSITIVE_INFINITY : random.nextInt(12), kismet = random.nextInt(6);
            int claimed = random.nextInt(2);
            double mine = random.nextInt(20), a = random.nextInt(20), b = random.nextInt(20);
            double[] profits = {random.nextInt(60) - 20, random.nextInt(60) - 20, random.nextInt(60) - 20}, chances = {0.5, 0.3, 0.2};
            double after = 0;
            for (int j = 0; j < profits.length; j++) after += chances[j] * claims(claimed, key, Math.max(0, profits[j]), a, b);
            var m = new KismetCalculator.Metrics(List.of(), new FreshChest(profits, chances), kismet);
            double beat = RunChests.toBeat(Map.of("Bedrock", mine, "Obsidian", a, "Gold", b), "Bedrock", claimed, key);
            assertEquals(after - kismet - claims(claimed, key, mine, a, b), KismetCalculator.verdict(m7, s, m, mine, false, beat).delta(), 1e-9,
                    mine + " " + a + " " + b + " key " + key + " claimed " + claimed);
        }
    }

    @Test
    void aClaimedChestIsNoChoiceAndOtherFloorsDoNotCount() {
        recombPrice(50_000_000, 100_000);
        s.manualPrices.put("DUNGEON_CHEST_KEY", 450_000.0);
        double alone = look("Bedrock", 2_000_000, false).verdict().delta();
        run.see(LootTables.chest("F6", "Obsidian"), chest("Obsidian", 6_000_000, true, true));
        RunChests.Judgement j = look("Bedrock", 2_000_000, false);
        assertNull(j.other());
        assertTrue(j.verdict().delta() < alone && j.verdict().delta() > alone - 450_000, "a second chest costs a key");
        run.see(LootTables.chest("F5", "Obsidian"), chest("Obsidian", 6_000_000, true, false));
        assertEquals(1, run.all().size());
        assertEquals(alone, look("Bedrock", 2_000_000, false).verdict().delta());
    }

    @Test
    void aChestBoughtInChatNoLongerCounts() {
        recombPrice(50_000_000, 100_000);
        RunReroll r = new RunReroll();
        LootTables.Floor bedrock = LootTables.chest("F6", "Bedrock"), obsidian = LootTables.chest("F6", "Obsidian");
        ChestReading bad = chest("Bedrock", 2_000_000, false, false);
        r.chests().see(obsidian, chest("Obsidian", 6_000_000, true, false));
        assertEquals("Obsidian", r.chests().judge(bedrock, bad, s, prices).other());
        r.chat("  \u00a75OBSIDIAN CHEST REWARDS");
        assertNull(r.chests().judge(bedrock, bad, s, prices).other());
    }
}
