package dev.lokaa.tyche.core;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

/**
 * Tells from the chests of one run whether the saved loot boosts are right. A chest spends its whole quality: on its drops, on single Wither Essence
 * at 10 each, and the rest on single Undead Essence. So the loot says what the quality was. Besides it holds a few Undead Essence more, most likely
 * from the Catacombs Gobbler, and all chests of a run hold equally many of those.
 *
 * <p>The Treasure accessory adds a share of the quality, more to a better chest. When it was read wrong, those extra amounts differ, and only
 * the right one makes them equal again. Boss Luck and the Catacombs Box add the same to every chest. Too low a one looks like more from the Gobbler, so
 * only too high a one can show, by chests that hold less than they must.
 */
public final class BoostDoubt {

    private BoostDoubt() {}

    /**
     * How many chests it takes. Three always told the two apart in 636 real ones too, but four do so even if the table of one chest had its quality wrong,
     * as the wiki did for M5's Wood Chest.
     */
    static final int CHESTS = 4;

    /** What the chests say. */
    public sealed interface Finding {}

    /** They fit a Treasure accessory with this percentage and no other, and the saved one is another. */
    public record Treasure(int percent) implements Finding {}

    /** Every one of them has less quality than the saved boosts give, which nearly always means Boss Luck or the Catacombs Box. */
    public record TooHigh() implements Finding {}

    /** A chest's table and the quality that its loot took. */
    private record Spent(String table, int quality) {}

    /**
     * Compares them. It is a few sums, and some more, about a millisecond of them, only when the Treasure accessory seems wrong.
     *
     * @param run    the run that the chests are from, or null
     * @param floor  the floor that its menu names
     * @param chests all that the menu lists
     * @return null when the boosts fit, or nothing certain can be said
     */
    public static Finding find(CroesusRuns.Run run, String floor, Collection<ChestReading> chests, DropBoosts boosts) {
        if (run == null || run.grade == null || floor == null || !floor.equals(run.floor) || !boosts.qualityKnown()) return null;
        // One of its chests was rolled again, maybe with other boosts, and nothing says which.
        if (run.rerolled && run.rerolledChest == null) return null;
        // An older run can rightly have had another boost.
        if (run.from - CroesusEntry.KEPT < boosts.qualitySince) return null;
        List<Spent> spent = new ArrayList<>();
        for (ChestReading chest : chests) {
            LootTables.Floor table = LootTables.chest(floor, chest.title());
            if (table == null || chest.alreadyOpened() || chest.title().equals(run.rerolledChest)) continue;
            Integer quality = spent(table, chest);
            if (quality != null) spent.add(new Spent(table.table(), quality));
        }
        return spent.size() < CHESTS ? null : find(spent, boosts, run.grade.equals(ChestQuality.S_PLUS));
    }

    private static Finding find(List<Spent> chests, DropBoosts saved, boolean sPlus) {
        Integer extra = extra(chests, saved, sPlus);
        if (extra != null && extra >= 0) return null;
        DropBoosts other = copy(saved);
        Integer fits = null;
        for (int percent = 0; percent <= 3; percent++) {
            other.treasurePct = percent;
            // Then it may be the score that is wrong.
            if (fits(chests, other, !sPlus)) return null;
            if (percent == saved.treasurePct || !fits(chests, other, sPlus)) continue;
            if (fits != null) return null;
            fits = percent;
        }
        if (fits == null) return chests.stream().allMatch(c -> extra(c, saved, sPlus) < 0) ? new TooHigh() : null;
        return otherwise(chests, saved, sPlus) ? null : new Treasure(fits);
    }

    /** Whether the chests could also have the saved Treasure accessory with any other Boss Luck and Catacombs Box, because rounding makes up for a small difference. */
    private static boolean otherwise(List<Spent> chests, DropBoosts saved, boolean sPlus) {
        DropBoosts other = copy(saved);
        for (int luck = 0; luck <= 4; luck++) {
            other.bossLuckTier = luck;
            for (int box = 0; box <= 10; box++) {
                other.catacombsBox = box;
                // Neither echo does anything without the one before it.
                for (int boxes = 0; boxes <= (box == 0 ? 0 : 10); boxes++) {
                    other.echoOfBoxes = boxes;
                    for (int echoes = 0; echoes <= (boxes == 0 ? 0 : 10); echoes++) {
                        other.echoOfEchoes = echoes;
                        if (fits(chests, other, sPlus) || fits(chests, other, !sPlus)) return true;
                    }
                }
            }
        }
        return false;
    }

    private static boolean fits(List<Spent> chests, DropBoosts boosts, boolean sPlus) {
        Integer extra = extra(chests, boosts, sPlus);
        return extra != null && extra >= 0;
    }

    /** How much more each chest holds than these boosts give, or null when that isn't the same for all of them. */
    private static Integer extra(List<Spent> chests, DropBoosts boosts, boolean sPlus) {
        Integer extra = null;
        for (Spent c : chests) {
            int here = extra(c, boosts, sPlus);
            if (extra != null && extra != here) return null;
            extra = here;
        }
        return extra;
    }

    private static int extra(Spent chest, DropBoosts boosts, boolean sPlus) {
        return chest.quality() - ChestQuality.quality(chest.table(), boosts, sPlus);
    }

    private static DropBoosts copy(DropBoosts b) {
        DropBoosts out = new DropBoosts();
        out.treasurePct = b.treasurePct;
        out.bossLuckTier = b.bossLuckTier;
        out.catacombsBox = b.catacombsBox;
        out.echoOfBoxes = b.echoOfBoxes;
        out.echoOfEchoes = b.echoOfEchoes;
        return out;
    }

    /** The quality that a chest's loot took, or null when it holds something unknown or lacks the essence that every chest has. */
    static Integer spent(LootTables.Floor table, ChestReading chest) {
        GuaranteedLoot.Entry sure = GuaranteedLoot.floor(table.table());
        int undead = 0, wither = 0, drops = 0;
        for (ChestReading.ChestItem item : chest.items()) {
            LootItem drop = ChestEvaluator.identify(table, item);
            if (drop != null) {
                drops += ChestRolls.quality(table.table(), drop.key());
                continue;
            }
            String tag = ChestEvaluator.extraTag(item);
            if (GuaranteedLoot.UNDEAD.equals(tag)) undead += ChestEvaluator.count(item);
            else if (GuaranteedLoot.WITHER.equals(tag)) wither += ChestEvaluator.count(item);
            else if (tag == null || !sure.shards().contains(tag)) return null;
        }
        if (undead < sure.undead() || wither < sure.wither()) return null;
        return drops + ChestRolls.ESSENCE_QUALITY * (wither - sure.wither()) + undead - sure.undead();
    }
}
