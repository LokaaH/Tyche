package dev.lokaa.tyche.core;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** What a run scored: S+ makes its chests better, any other grade doesn't. */
class RunGradesTest {

    private static final long HOUR = 3_600_000, NOW = 1_800_000_000_000L;

    private final CroesusRuns runs = new CroesusRuns();
    private final Settings s = new Settings().normalise();
    private final PriceBook prices = new PriceBook();

    private static CroesusEntry entry(String floor, long finished, long now, String... opened) {
        long hours = (now - finished) / HOUR;
        List<String> lore = new ArrayList<>(List.of(floor, "", "Players:", " A: Archer (47)", ""));
        lore.add(opened.length == 0 ? "No chests opened yet!" : opened.length == 1 ? "Opened Chest: " + opened[0] : "No more chests to open!");
        long left = 71 - hours;
        lore.add("Chests expire in " + left / 24 + "d " + left % 24 + "h!");
        return CroesusEntry.read("Master Mode The Catacombs", lore, false, now);
    }

    // ---- finding the run again at Croesus ----

    @Test
    void theGradeIsFoundAgainAtCroesus() {
        runs.finished("M7", 285, "S", NOW);
        runs.finished("M6", 305, "S+", NOW + HOUR);
        long later = NOW + 5 * HOUR;
        List<CroesusRuns.Run> list = runs.see(List.of(entry("Floor VI", NOW + HOUR, later), entry("Floor VII", NOW, later)), 1, 1, false, later);
        assertEquals("S+", list.get(0).grade);
        assertEquals(305, list.get(0).score);
        assertEquals("S", list.get(1).grade);
    }

    /** Two runs of the same hour, and one that the mod missed: any of the three could be the one that scored S. */
    @Test
    void itIsForgottenWhereItCouldBeAnotherRuns() {
        runs.finished("M7", 285, "S", NOW);
        runs.finished("M7", 305, "S+", NOW + 60_000);
        long later = NOW + HOUR;
        CroesusEntry e = entry("Floor VII", NOW, later);
        for (CroesusRuns.Run r : runs.see(List.of(e, e, e), 1, 1, false, later)) assertNull(r.grade);
    }

    @Test
    void itStaysWhenEveryRunThatItCouldBeScoredTheSame() {
        for (int i = 0; i < 3; i++) runs.finished("M7", 300 + i, "S+", NOW + i * 60_000);
        long later = NOW + HOUR;
        CroesusEntry e = entry("Floor VII", NOW, later);
        // The filter hides one of them, so it isn't certain which two these are.
        List<CroesusRuns.Run> list = runs.see(List.of(e, e), 1, 1, true, later);
        for (CroesusRuns.Run r : list) assertEquals("S+", r.grade);
    }

    /** Random play: some runs finish without the mod, and the list is looked at now and then. A grade may be missing but is never another run's. */
    @Test
    void aGradeIsNeverAnotherRuns() {
        Random random = new Random(7);
        int known = 0, all = 0;
        for (int player = 0; player < 400; player++) {
            CroesusRuns croesus = new CroesusRuns();
            List<Object[]> truth = new ArrayList<>(); // newest first: floor, when, grade, opened
            long now = NOW;
            for (int step = 0; step < 14; step++) {
                now += (long) (random.nextDouble() * 1.5 * HOUR);
                if (random.nextInt(4) > 0) {
                    boolean s = random.nextBoolean();
                    String floor = random.nextInt(4) == 0 ? "Floor VI" : "Floor VII";
                    truth.add(0, new Object[]{floor, now, s ? "S+" : "S", new ArrayList<String>()});
                    if (random.nextInt(5) > 0) croesus.finished(floor.equals("Floor VI") ? "M6" : "M7", s ? 305 : 285, s ? "S+" : "S", now);
                    continue;
                }
                long at = now;
                truth.removeIf(r -> at - (long) r[1] > 60 * HOUR);
                if (truth.isEmpty()) continue;
                List<CroesusEntry> page = truth.stream().map(r -> entry((String) r[0], (long) r[1], at, ((List<?>) r[3]).toArray(String[]::new))).toList();
                List<CroesusRuns.Run> list = croesus.see(page, 1, 1, false, now);
                for (int i = 0; i < list.size(); i++) {
                    all++;
                    if (list.get(i).grade == null) continue;
                    known++;
                    assertEquals(truth.get(i)[2], list.get(i).grade, "player " + player + ", run " + i);
                }
                // Claims a chest of one of them, which tells it apart from the others.
                int pick = random.nextInt(truth.size());
                @SuppressWarnings("unchecked") List<String> opened = (List<String>) truth.get(pick)[3];
                if (opened.isEmpty()) {
                    opened.add("Bedrock");
                    croesus.open(list.get(pick));
                    croesus.bought("Bedrock");
                }
            }
        }
        assertTrue(known > all / 3, "still known for " + known + " of " + all);
    }

    // ---- what it changes ----

    @Test
    void onlySPlusMakesTheChestsBetter() {
        assertTrue(RunChests.sPlus("S+"));
        assertTrue(RunChests.sPlus(null), "assumed until the score is seen");
        for (String grade : List.of("S", "A", "B", "C", "D")) assertFalse(RunChests.sPlus(grade));
        for (String table : List.of("M7", "F7", "M4")) {
            Settings below = s.forGrade(false);
            assertTrue(ChestQuality.quality(table, below) < ChestQuality.quality(table, s), table);
            assertEquals(ChestQuality.quality(table, s.lootBoosts(), false), ChestQuality.quality(table, below));
        }
        assertFalse(s.belowSPlus, "the player's own settings stay as they are");
    }

    private static ChestReading bedrock(double cost) {
        return new ChestReading("Bedrock", List.of(), cost, false, true, false, false, List.of());
    }

    @Test
    void theVerdictGoesByTheRunsGrade() {
        Map<String, Double> handle = new HashMap<>(Map.of("NECRON_HANDLE", 900_000_000.0, "RECOMBOBULATOR_3000", 10_000_000.0, "DUNGEON_CHEST_KEY", 500_000.0));
        s.manualPrices.putAll(handle);
        s.countEssence = false;
        s.floors.values().forEach(f -> f.rngTarget = "NONE");
        LootTables.Floor floor = LootTables.chest("M7", "Bedrock");
        RunChests chests = new RunChests();
        chests.see(floor, bedrock(2_000_000));
        // Halfway between what a fresh chest makes for both, the grade alone decides.
        double best = KismetCalculator.compute(floor, s, prices).evFresh(), less = KismetCalculator.compute(floor, s.forGrade(false), prices).evFresh();
        assertTrue(less < best);
        s.kismetManualPrice = (best + less) / 2;

        RunChests.Judgement unseen = chests.judge(floor, bedrock(2_000_000), s, prices);
        assertNull(unseen.grade());
        assertEquals(KismetCalculator.Kind.KISMET, unseen.verdict().kind());
        assertTrue(chests.first(s, prices).gradeUnseen());
        assertEquals(KismetCalculator.Kind.DONT_KISMET, chests.judgeBelowSPlus(floor, bedrock(2_000_000), s, prices).verdict().kind());

        chests.graded("S+");
        assertEquals(unseen.verdict(), chests.judge(floor, bedrock(2_000_000), s, prices).verdict());
        assertNull(chests.judgeBelowSPlus(floor, bedrock(2_000_000), s, prices), "nothing to assume");
        assertFalse(chests.first(s, prices).gradeUnseen());

        chests.graded("S");
        RunChests.Judgement scored = chests.judge(floor, bedrock(2_000_000), s, prices);
        assertEquals("S", scored.grade());
        assertEquals(KismetCalculator.Kind.DONT_KISMET, scored.verdict().kind());
        assertNull(chests.first(s, prices));

        chests.forget();
        assertNull(chests.judge(floor, bedrock(2_000_000), s, prices).grade());
    }
}
