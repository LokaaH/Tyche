package dev.lokaa.tyche.core;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.SplittableRandom;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class FreshChestTest {

    private final Settings s = new Settings().normalise();
    private final PriceBook book = new PriceBook();

    /** By hand: half the chests make 100, the others lose 20. */
    @Test
    void theGainIsWhatIsAboveTheOtherChest() {
        FreshChest f = new FreshChest(new double[]{100, -20}, new double[]{0.5, 0.5});
        assertEquals(50, f.gainOver(0), 1e-9);
        assertEquals(35, f.gainOver(30), 1e-9);
        assertEquals(0, f.gainOver(200), 1e-9);
        assertEquals(0.5, f.worthOpening(), 1e-9);
    }

    /** Two books that each sell for just what the chest costs make nothing alone. A chest with both makes the price of one. */
    @Test
    void dropsPayForTheChestTogether() {
        LootTables.Floor f1 = LootTables.floor("F1");
        s.countEssence = false;
        s.bzTaxPct = 0;
        for (LootItem it : f1.items()) s.manualPrices.put(it.tag(), 0.0);
        for (String key : List.of("HOT_POTATO_BOOK", "ENCHANTMENT_REJUVENATE_1")) {
            s.manualPrices.put(f1.item(key).tag(), f1.item(key).chestCost());
        }
        KismetCalculator.Metrics m = KismetCalculator.compute(f1, s, book);
        assertEquals(0, m.rows().stream().mapToDouble(KismetCalculator.Row::evContrib).sum(), 1e-9);
        assertTrue(m.evFresh() > 0);
    }

    /** Rolls whole chests the way the wiki describes it, for every chest on every floor, and compares the average profit. */
    @Test
    void everyChestOnEveryFloorMatchesASimulation() {
        SplittableRandom random = new SplittableRandom(7);
        for (LootTables.Floor floor : LootTables.tables()) {
            Settings plain = new Settings().normalise();
            PriceBook prices = new PriceBook();
            double base = floor.items().stream().mapToDouble(LootItem::chestCost).min().orElseThrow();
            // From worthless to twice the chest, so that many chests are close to paying for themselves.
            for (LootItem it : floor.items()) plain.manualPrices.put(it.tag(), random.nextDouble() * 2 * Math.max(base, 100_000));
            plain.manualPrices.put(GuaranteedLoot.UNDEAD, 400.0);
            plain.manualPrices.put(GuaranteedLoot.WITHER, 2_000.0);
            GuaranteedLoot.floor(floor.table()).shards().forEach(tag -> plain.manualPrices.put(tag, random.nextDouble() * 500_000));
            for (double other : new double[]{0, base / 2 + 50_000}) {
                double exact = KismetCalculator.compute(floor, plain, prices).fresh().gainOver(other);
                double[] sim = simulate(floor, plain, prices, base, other, null, 40_000, random);
                assertEquals(exact, sim[0], 5 * sim[1] + 1, floor.table() + " above " + other);
            }
        }
    }

    /** What the RNG meter's advice counts a drop at: a chest that has it for sure against one that has it by luck. */
    @Test
    void whatADropAddsMatchesASimulation() {
        SplittableRandom random = new SplittableRandom(11);
        for (String id : List.of("F1", "F5", "F7", "M4", "M6", "M7")) {
            LootTables.Floor floor = LootTables.floor(id);
            Settings plain = new Settings().normalise();
            PriceBook prices = new PriceBook();
            double base = floor.items().stream().mapToDouble(LootItem::chestCost).min().orElseThrow();
            for (LootItem it : floor.items()) plain.manualPrices.put(it.tag(), random.nextDouble() * 2 * Math.max(base, 100_000));
            GuaranteedLoot.floor(floor.table()).shards().forEach(tag -> plain.manualPrices.put(tag, random.nextDouble() * 500_000));
            int quality = ChestQuality.quality(floor.table(), plain);
            FreshChest fresh = KismetCalculator.compute(floor, plain, prices, 0).fresh();
            for (int i = 0; i < 6; i++) {
                LootItem it = floor.items().get(random.nextInt(floor.items().size()));
                if (!ChestRolls.rolls(floor.table(), it.key())) continue;
                double other = i % 2 * base / 2, chance = ChestRolls.chances(floor.table(), quality).get(it.key());
                double[] with = simulate(floor, plain, prices, base, other, it.key(), 60_000, random);
                assertEquals(with[0] - fresh.gainOver(other), fresh.adds(it.key(), floor.table(), quality, other).sure() * (1 - chance), 5 * with[1] + 1, id + " " + it.name());
            }
        }
    }

    /** Chests, their odds and what they were asked are kept, so everything that goes into them has to bring new ones, and changing it back the old. */
    @Test
    void nothingKeptOutlivesAChange() {
        LootTables.Floor m7 = LootTables.floor("M7");
        LootItem dye = m7.items().stream().filter(it -> it.rngEligible() && !ChestRolls.rolls("M7", it.key())).findFirst().orElseThrow();
        for (LootItem it : m7.items()) s.manualPrices.put(it.tag(), Math.max(1_000_000, 1.5 * it.chestCost()));
        s.manualPrices.put(GuaranteedLoot.UNDEAD, 1_000.0);
        s.manualPrices.put(GuaranteedLoot.WITHER, 2_000.0);
        for (String shard : GuaranteedLoot.floor("M7").shards()) s.manualPrices.put(shard, 300_000.0);
        s.floor("M7").rngTarget = "NECRON_HANDLE";
        double[] before = answers(m7);
        Map<String, Runnable[]> changes = new LinkedHashMap<>();
        changes.put("price", new Runnable[]{() -> s.manualPrices.merge("NECRON_HANDLE", 1.0, Double::sum), () -> s.manualPrices.merge("NECRON_HANDLE", -1.0, Double::sum)});
        changes.put("dye's price", new Runnable[]{() -> s.manualPrices.merge(dye.tag(), 1e6, Double::sum), () -> s.manualPrices.merge(dye.tag(), -1e6, Double::sum)});
        changes.put("shard's price", new Runnable[]{() -> s.manualPrices.put(GuaranteedLoot.floor("M7").shards().getFirst(), 5.0), () -> s.manualPrices.put(GuaranteedLoot.floor("M7").shards().getFirst(), 300_000.0)});
        changes.put("essence", new Runnable[]{() -> s.countEssence = false, () -> s.countEssence = true});
        changes.put("tax", new Runnable[]{() -> s.bzTaxPct = 1, () -> s.bzTaxPct = 1.25});
        changes.put("mayor's taxes", new Runnable[]{() -> book.electedTaxes(true), () -> book.electedTaxes(false)});
        changes.put("mayor's discount", new Runnable[]{() -> book.electedDiscount(true), () -> book.electedDiscount(false)});
        changes.put("chest boost", new Runnable[]{() -> s.boosts.treasurePct = 3, () -> s.boosts.treasurePct = null});
        changes.put("dye boost", new Runnable[]{() -> s.boosts.fourLeafClover = true, () -> s.boosts.fourLeafClover = null});
        changes.put("grade", new Runnable[]{() -> s.belowSPlus = true, () -> s.belowSPlus = false});
        changes.put("meter", new Runnable[]{() -> s.floor("M7").rngPct = 50, () -> s.floor("M7").rngPct = 0});
        changes.forEach((what, change) -> {
            change[0].run();
            double[] after = answers(m7);
            for (int i = 0; i < before.length; i++) assertNotEquals(before[i], after[i], what);
            change[1].run();
            assertArrayEquals(before, answers(m7), what);
        });
    }

    /** What a chest is asked, each twice and held against its own chests. */
    private double[] answers(LootTables.Floor floor) {
        FreshChest fresh = KismetCalculator.compute(floor, s, book).fresh();
        double[] out = {fresh.gainOver(0), fresh.gainOver(2_000_000)};
        for (int i = 0; i < out.length; i++) {
            double other = i * 2_000_000, sum = 0;
            for (int c = 0; c < fresh.profits().length; c++) sum += fresh.chances()[c] * Math.max(0, fresh.profits()[c] - other);
            assertEquals(sum, out[i], 1e-9 * sum);
            assertEquals(out[i], fresh.gainOver(other));
        }
        assertEquals(1, Arrays.stream(fresh.chances()).sum(), 1e-9);
        return out;
    }

    /** A dye has a roll of its own and takes no room, so it adds its price, less what the chest lacks to pay for itself. */
    @Test
    void aDyeAddsItsPrice() {
        LootTables.Floor m7 = LootTables.floor("M7");
        s.countEssence = false;
        for (LootItem it : m7.items()) s.manualPrices.put(it.tag(), 0.0);
        for (String tag : GuaranteedLoot.floor("M7").shards()) s.manualPrices.put(tag, 0.0);
        LootItem dye = m7.items().stream().filter(it -> !ChestRolls.rolls("M7", it.key())).findFirst().orElseThrow();
        s.manualPrices.put(dye.tag(), 1_000_000_000.0);
        FreshChest fresh = KismetCalculator.compute(m7, s, book, 0).fresh();
        double cost = -java.util.stream.IntStream.range(0, fresh.profits().length).filter(i -> fresh.profits()[i] < 0).mapToDouble(i -> fresh.profits()[i] * fresh.chances()[i]).sum()
                / java.util.stream.IntStream.range(0, fresh.profits().length).filter(i -> fresh.profits()[i] < 0).mapToDouble(i -> fresh.chances()[i]).sum();
        double after = KismetCalculator.afterTax(dye, s, book);
        assertEquals(after - cost, fresh.adds(dye.key(), "M7", ChestQuality.quality("M7", s), 0).sure(), 1);
        assertEquals(after - cost - 5_000_000, fresh.adds(dye.key(), "M7", ChestQuality.quality("M7", s), 5_000_000).sure(), 1);
    }

    /**
     * @param first the drop that is drawn before anything else, or null
     * @return the average and its standard error
     */
    private static double[] simulate(LootTables.Floor floor, Settings s, PriceBook prices, double base, double other, String first, int n, SplittableRandom random) {
        ChestRolls.Floor f = ChestRolls.floor(floor.table());
        List<ChestRolls.Roll> rolls = f.items();
        double[] values = rolls.stream().mapToDouble(r -> KismetCalculator.afterTax(floor.item(r.key()), s, prices)).toArray();
        List<LootItem> dyes = floor.items().stream().filter(it -> rolls.stream().noneMatch(r -> r.key().equals(it.key()))).toList();
        GuaranteedLoot.Entry sure = GuaranteedLoot.floor(floor.table());
        double wither = ChestEvaluator.extraUnitAfterTax(GuaranteedLoot.WITHER, s, prices);
        double undead = ChestEvaluator.extraUnitAfterTax(GuaranteedLoot.UNDEAD, s, prices);
        int quality = ChestQuality.quality(floor.table(), s);
        double sum = 0, squares = 0;
        boolean[] drawn = new boolean[values.length];
        for (int chest = 0; chest < n; chest++) {
            Arrays.fill(drawn, false);
            double profit = sure.wither() * wither + sure.undead() * undead, cost = base;
            int left = quality;
            for (int i = 0; i < values.length; i++) {
                if (!rolls.get(i).key().equals(first)) continue;
                drawn[i] = true;
                left -= rolls.get(i).quality();
                profit += values[i];
            }
            while (true) {
                int total = left >= ChestRolls.ESSENCE_QUALITY ? f.essenceWeight() : 0;
                for (int i = 0; i < values.length; i++) if (!drawn[i] && rolls.get(i).quality() <= left) total += rolls.get(i).weight();
                if (total == 0) break;
                int pick = random.nextInt(total), item = -1;
                for (int i = 0; i < values.length && item < 0; i++) {
                    if (drawn[i] || rolls.get(i).quality() > left) continue;
                    pick -= rolls.get(i).weight();
                    if (pick < 0) item = i;
                }
                if (item >= 0) drawn[item] = true;
                left -= item < 0 ? ChestRolls.ESSENCE_QUALITY : rolls.get(item).quality();
                profit += item < 0 ? wither : values[item];
            }
            for (int i = 0; i < values.length; i++) if (drawn[i]) cost += floor.item(rolls.get(i).key()).chestCost() - base;
            profit += left * undead;
            for (LootItem dye : dyes) if (random.nextDouble() * 100 < dye.baseWeight()) profit += KismetCalculator.afterTax(dye, s, prices);
            if (!sure.shards().isEmpty()) {
                profit += ChestEvaluator.extraUnitAfterTax(sure.shards().get(random.nextInt(sure.shards().size())), s, prices);
            }
            double gain = Math.max(0, profit - cost - other);
            sum += gain;
            squares += gain * gain;
        }
        double mean = sum / n;
        return new double[]{mean, Math.sqrt((squares / n - mean * mean) / n)};
    }

    /** An M5 Obsidian chest of Lokaa's (1 January 2027) asked for both of its costly drops. */
    @Test
    void everyDropAddsToTheCost() {
        LootTables.Floor m7 = LootTables.floor("M7");
        boolean rule = s.chestCosts.addUp();
        assertEquals(6_500_000, m7.cost(List.of(m7.item("RECOMBOBULATOR_3000"), m7.item("WITHER_BOOTS"), m7.item("HOT_POTATO_BOOK")), rule));
        // The same in every chest that a reroll can bring, with loot that makes nothing.
        s.countEssence = false;
        for (LootItem it : m7.items()) s.manualPrices.put(it.tag(), 0.0);
        for (String tag : GuaranteedLoot.floor("M7").shards()) s.manualPrices.put(tag, 0.0);
        FreshChest fresh = KismetCalculator.compute(m7, s, this.book).fresh();
        for (int i = 0; i < fresh.sets().length; i++) {
            List<LootItem> drops = new ArrayList<>();
            for (int k = 0; k < fresh.keys().size(); k++) if ((fresh.sets()[i] >> k & 1) != 0) drops.add(m7.item(fresh.keys().get(k)));
            assertEquals(-m7.cost(drops, rule), fresh.profits()[i], 1e-3, () -> drops.toString());
        }
    }

    @Test
    void onlyTheDearestDropSetsTheCostWhenThePlayersChestsSaySo() {
        s.chestCosts.dearestOnly = 2;
        LootTables.Floor m7 = LootTables.floor("M7");
        LootItem recomb = m7.item("RECOMBOBULATOR_3000"), boots = m7.item("WITHER_BOOTS"), book = m7.item("HOT_POTATO_BOOK");
        assertEquals(6_000_000, m7.cost(List.of(boots, recomb, book), s.chestCosts.addUp()));
        assertEquals(2_500_000, m7.cost(List.of(book, boots), s.chestCosts.addUp()));
        assertEquals(2_000_000, m7.baseCost());
        // By hand: the most any chest can cost is the dearest drop's, however many others are with it.
        s.countEssence = false;
        for (LootItem it : m7.items()) s.manualPrices.put(it.tag(), 0.0);
        for (String tag : GuaranteedLoot.floor("M7").shards()) s.manualPrices.put(tag, 0.0);
        double[] profits = KismetCalculator.compute(m7, s, this.book).fresh().profits();
        assertEquals(-150_000_000, Arrays.stream(profits).min().orElseThrow());
        // Mayor Paul takes 20% off the whole cost, so off the cheapest chest too.
        s.paulDiscount = Settings.PaulDiscount.ON;
        profits = KismetCalculator.compute(m7, s, this.book).fresh().profits();
        assertEquals(-120_000_000, Arrays.stream(profits).min().orElseThrow());
        assertEquals(-1_600_000, Arrays.stream(profits).max().orElseThrow());
    }

    @Test
    void dyesDoNotMakeTheChestDearer() {
        for (LootTables.Floor f : LootTables.tables()) {
            for (LootItem it : f.items()) {
                if (ChestRolls.floor(f.table()).items().stream().noneMatch(r -> r.key().equals(it.key()))) {
                    assertEquals(f.baseCost(), it.chestCost(), f.table() + " " + it.key());
                }
            }
        }
    }

    /** The meter makes the selected drop more likely, and the chances still add up to 1. */
    @Test
    void theMeterMovesTheChancesOfWholeChests() {
        LootTables.Floor m6 = LootTables.floor("M6");
        s.floor("M6").rngTarget = "RECOMBOBULATOR_3000";
        s.manualPrices.put("RECOMBOBULATOR_3000", 1e12);
        for (int pct : new int[]{0, 50, 90, 100}) {
            KismetCalculator.Metrics m = KismetCalculator.compute(m6, s, book, pct);
            assertEquals(1, Arrays.stream(m.fresh().chances()).sum(), 1e-9, pct + "%");
            KismetCalculator.Row drop = m.row("RECOMBOBULATOR_3000");
            // At this price nothing else in the chest matters.
            assertEquals(1, m.evFresh() / (drop.adjProb() * drop.netProfit()), 1e-3, pct + "%");
        }
    }

    @Test
    void theGuaranteedDropsOnlyAddWhatIsLeftOnceTheChestIsPaidFor() {
        LootTables.Floor m7 = LootTables.floor("M7");
        Settings none = new Settings().normalise();
        none.countEssence = false;
        for (LootItem it : m7.items()) none.manualPrices.put(it.tag(), 0.0);
        none.manualPrices.put("SHARD_APEX_DRAGON", 2_500_000.0);
        none.manualPrices.put("SHARD_POWER_DRAGON", 0.0);
        none.bzTaxPct = 0;
        none.auctionFees = false;
        FreshChest f = KismetCalculator.compute(m7, none, book).fresh();
        // Half the chests hold the shard that pays for a 2M chest, and dear items eat into it.
        assertTrue(f.gainOver(0) > 0 && f.gainOver(0) <= 250_000 + 1e-6, f.gainOver(0) + "");
        assertTrue(f.worthOpening() <= 0.5 + 1e-9);
    }

    /** Chests are remembered, so one judged before must not keep its old average when a price or a setting changes. */
    @Test
    void aRememberedChestIsOnlyUsedForTheSameNumbers() {
        LootTables.Floor m7 = LootTables.floor("M7");
        UsualPrices.add(book, "M7");
        s.manualPrices.put(GuaranteedLoot.WITHER, 2_000.0);
        double before = KismetCalculator.compute(m7, s, book).evFresh();
        s.manualPrices.put(GuaranteedLoot.WITHER, 4_000.0);
        assertTrue(KismetCalculator.compute(m7, s, book).evFresh() > before);
        s.manualPrices.put(GuaranteedLoot.WITHER, 2_000.0);
        s.manualPrices.put("SHARD_APEX_DRAGON", 500_000.0);
        assertTrue(KismetCalculator.compute(m7, s, book).evFresh() > before);
        s.manualPrices.remove("SHARD_APEX_DRAGON");
        assertEquals(before, KismetCalculator.compute(m7, s, book).evFresh());
        s.unreadMaxed = true;
        assertTrue(KismetCalculator.compute(m7, s, book).evFresh() > before);
    }

    /** Nothing, next to nothing and more than any drop goes for, at every filling of the meter: every number stays one, and every chance a chance. */
    @Test
    void extremePricesAndMetersStayNumbers() {
        for (LootTables.Floor floor : LootTables.all().values()) {
            s.floor(floor.id()).rngTarget = floor.defaultRngTarget();
            s.floor(floor.id()).rngRequired = 10_000;
            for (double price : new double[]{0, 1e-9, 1e15}) {
                for (LootItem it : floor.items()) s.manualPrices.put(it.tag(), price);
                for (int pct : new int[]{-5, 0, 1, 50, 99, 100, 250}) {
                    KismetCalculator.Metrics m = KismetCalculator.compute(floor, s, book, pct);
                    String at = floor.id() + " " + price + " at " + pct + "%";
                    assertTrue(Double.isFinite(m.evFresh()) && m.evFresh() >= 0, at);
                    assertEquals(1, Arrays.stream(m.fresh().chances()).sum(), 1e-9, at);
                    for (KismetCalculator.Row r : m.rows()) assertTrue(r.adjProb() >= 0 && r.adjProb() <= 1 && Double.isFinite(r.evContrib()), at + " " + r.item().name());
                }
            }
        }
    }
}
