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
}
