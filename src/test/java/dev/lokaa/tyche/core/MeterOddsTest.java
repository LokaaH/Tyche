package dev.lokaa.tyche.core;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MeterOddsTest {

    /** Hypixel's own example, from the patch of 18 August 2022: 33% progress makes a 1% drop 1.65% likely. */
    @Test
    void aSelectedDropWeighsUpToThreeTimesAsMuch() {
        assertEquals(1, MeterOdds.weight(0));
        assertEquals(2, MeterOdds.weight(0.5));
        assertEquals(3, MeterOdds.weight(1));
        assertEquals(3, MeterOdds.weight(1.4));
        assertEquals(0.0165, MeterOdds.once(0.01, MeterOdds.weight(0.33)), 0.00002);
    }

    /** The quick curve against the chest worked out exactly, for a dear drop, a common one and those in between. */
    @Test
    void theCurveMatchesTheExactChances() {
        for (String id : new String[]{"M6", "F7"}) {
            LootTables.Floor floor = LootTables.floor(id);
            int quality = ChestQuality.maxQuality(floor.table());
            for (LootItem it : floor.items()) {
                if (!it.rngEligible() || !ChestRolls.rolls(floor.table(), it.key())) continue;
                double plain = ChestRolls.chances(floor.table(), quality).get(it.key());
                if (plain <= 0) continue;
                for (double weight : new double[]{1.1, 1.7, 2.4, 2.9}) {
                    double exact = ChestRolls.chance(floor.table(), quality, it.key(), weight);
                    assertEquals(exact, plain * MeterOdds.raise(floor.table(), quality, it.key(), weight), exact * 0.002, id + " " + it.name() + " at " + weight);
                }
            }
        }
    }

    /** A chest can hold a common drop only once, so three times the weight is well below three times the chance. */
    @Test
    void aCommonDropGainsLessThanARareOne() {
        LootTables.Floor m6 = LootTables.floor("M6");
        int quality = ChestQuality.maxQuality(m6.table());
        double common = MeterOdds.raise(m6.table(), quality, "RECOMBOBULATOR_3000", 3);
        assertTrue(common > 2 && common < 2.7, "" + common);
        assertTrue(m6.items().stream().filter(i -> i.rngEligible() && ChestRolls.rolls(m6.table(), i.key()))
                .mapToDouble(i -> MeterOdds.raise(m6.table(), quality, i.key(), 3)).max().orElseThrow() > 2.8);
    }

    /** The advice needs both the raised odds and the chests that have the drop for sure. */
    @Test
    void isReadyOnceBothPartsAreWorkedOut() {
        assertFalse(MeterOdds.ready("M6", 401, "RECOMBOBULATOR_3000"));
        MeterOdds.raise("M6", 401, "RECOMBOBULATOR_3000", 2);
        assertFalse(MeterOdds.ready("M6", 401, "RECOMBOBULATOR_3000"));
        MeterOdds.prepare("M6", 401, "RECOMBOBULATOR_3000");
        assertTrue(MeterOdds.ready("M6", 401, "RECOMBOBULATOR_3000"));
        MeterOdds.prepare("M6", 402, "RECOMBOBULATOR_3000");
        MeterOdds.forget("M6", 401);
        assertFalse(MeterOdds.ready("M6", 401, "RECOMBOBULATOR_3000"));
        assertTrue(MeterOdds.ready("M6", 402, "RECOMBOBULATOR_3000"));
    }

    /** The verdict's fresh chest and the advice on the meter use the same odds. */
    @Test
    void theVerdictHasTheSameChanceAsTheAdvice() {
        Settings s = new Settings().normalise();
        s.floor("M6").rngTarget = "RECOMBOBULATOR_3000";
        s.floor("M6").rngPct = 75;
        LootTables.Floor m6 = LootTables.floor("M6");
        int quality = ChestQuality.quality(m6.table(), s);
        double verdict = ChestRolls.chances(m6.table(), quality, "RECOMBOBULATOR_3000", MeterOdds.weight(0.75)).get("RECOMBOBULATOR_3000");
        double advice = ChestRolls.chances(m6.table(), quality).get("RECOMBOBULATOR_3000") * MeterOdds.raise(m6.table(), quality, "RECOMBOBULATOR_3000", 2.5);
        assertEquals(verdict, advice, verdict * 0.002);
    }

    /** By hand: 10% at twice the weight is 0.2 of 1.1, and at three times 0.3 of 1.2. Twice and three times the chance would be 20% and 30%. */
    @Test
    void somethingDrawnOnceStaysAChance() {
        assertEquals(0.1, MeterOdds.once(0.1, 1), 1e-15);
        assertEquals(0.2 / 1.1, MeterOdds.once(0.1, 2), 1e-15);
        assertEquals(0.25, MeterOdds.once(0.1, 3), 1e-15);
        for (double weight : new double[]{1, 1.5, 2, 3}) {
            assertEquals(0, MeterOdds.once(0, weight));
            assertEquals(1, MeterOdds.once(1, weight), 1e-15);
            assertEquals(1e-12 * weight, MeterOdds.once(1e-12, weight), 1e-20);
            double most = MeterOdds.once(1 - 1e-12, weight);
            assertTrue(most <= 1 && most > 1 - 1e-11, "" + most);
        }
    }

    /** At this quality F1's Wood Chest draws one of three books (weights 40, 40 and 30) or an essence (1), and then has no room for more. */
    @Test
    void aChestThatDrawsOnceMatchesTheCalculationByHand() {
        String key = "ENCHANTMENT_FEATHER_FALLING_6", table = LootTables.chest("F1", "Wood").table();
        double plain = 40 / 111.0;
        assertEquals(plain, ChestRolls.chances(table, 80).get(key), 1e-12);
        for (double weight : new double[]{1, 1.35, 2, 3}) {
            assertEquals(40 * weight / (71 + 40 * weight), MeterOdds.raised(table, 80, key, plain, weight), 1e-12, "" + weight);
        }
        // Each time more that it drops takes the place of one of the others, by their weights.
        ChestRolls.Outcomes all = ChestRolls.outcomes(table, 80);
        assertEquals(4, all.sets().length);
        for (float[] moved : MeterOdds.moved(table, 80, key)) {
            for (int i = 0; i < moved.length; i++) {
                String holds = all.sets()[i] == 0 ? null : all.keys().get(Long.numberOfTrailingZeros(all.sets()[i]));
                double byHand = key.equals(holds) ? 1 : holds == null ? -1 / 71.0 : holds.equals("ENCHANTMENT_REJUVENATE_1") ? -30 / 71.0 : -40 / 71.0;
                assertEquals(byHand, moved[i], 1e-6, holds);
            }
        }
    }

    /** With less quality than any item asks, nothing is ever drawn. With plenty, every item is. */
    @Test
    void impossibleAndCertainDropsStayThat() {
        String key = "ENCHANTMENT_FEATHER_FALLING_6", table = LootTables.chest("F1", "Wood").table();
        for (int quality : new int[]{70, 5_000}) {
            double plain = ChestRolls.chances(table, quality).get(key);
            assertEquals(quality == 70 ? 0 : 1, plain, 1e-9);
            MeterOdds.prepare(table, quality, key);
            assertTrue(MeterOdds.ready(table, quality, key));
            for (double weight : new double[]{1, 1.7, 3}) {
                assertEquals(plain, MeterOdds.raised(table, quality, key, plain, weight), 1e-9);
                // As a factor for the chance.
                assertEquals(quality == 70 ? weight : 1, MeterOdds.raise(table, quality, key, weight), 1e-9);
            }
            for (float[] moved : MeterOdds.moved(table, quality, key)) for (float m : moved) assertEquals(0, m);
        }
    }

    /** A dye is rolled apart, once. The verdict and the advice give it the same chance, and it stays one however much is multiplied. */
    @Test
    void aSelectedDyeIsRolledOnce() {
        Settings s = new Settings().normalise();
        s.floor("M7").rngTarget = "NECRON_DYE";
        LootTables.Floor m7 = LootTables.floor("M7");
        double plain = KismetCalculator.compute(m7, s, new PriceBook(), 0).row("NECRON_DYE").adjProb();
        for (int pct : new int[]{25, 50, 99}) {
            double weight = MeterOdds.weight(pct / 100.0), chance = KismetCalculator.compute(m7, s, new PriceBook(), pct).row("NECRON_DYE").adjProb();
            assertEquals(plain * weight / (1 + plain * (weight - 1)), chance, 1e-15);
            assertTrue(chance < plain * weight);
            assertEquals(chance, MeterOdds.raised("M7", ChestQuality.quality("M7", s), "NECRON_DYE", plain, weight), 1e-15);
        }
    }
}
