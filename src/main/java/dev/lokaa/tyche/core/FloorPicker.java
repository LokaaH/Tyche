package dev.lokaa.tyche.core;

import java.util.ArrayList;
import java.util.List;

/** Works out which floor an open dungeon chest belongs to, and says how sure that is. */
public final class FloorPicker {

    private FloorPicker() {}

    /**
     * @param floor   the table to judge the chest by, or null when nothing fits
     * @param how     where the floor came from, for /tyche status and the breakdown
     * @param guessed nothing named the floor, so this is only the default
     */
    public record Pick(LootTables.Floor floor, String how, boolean guessed) {
        Pick(LootTables.Floor floor, String how) {
            this(floor, how, false);
        }
    }

    /**
     * @param forced  the floor set with /tyche floor, or null
     * @param dungeon the floor of the dungeon you are in, from the sidebar, or null outside one
     * @param run     the floor of the Croesus run whose screen this chest was opened from, or null. Its title is certain, so
     *                neither the loot nor the time matters
     * @param last    the run last opened at Croesus or finished, or null when that was too long ago
     * @param usual   the floor to assume for a Bedrock chest that nothing else tells about
     */
    public static Pick pick(ChestReading chest, String forced, String dungeon, String run, FloorMemory.Seen last, String usual) {
        String name = chest.title();
        if (forced != null) return new Pick(LootTables.chest(forced, name), "set with /tyche floor");

        // Inside a dungeon there are no other floors' chests.
        LootTables.Floor here = LootTables.chest(dungeon, name);
        if (here != null) return new Pick(here, "from the sidebar");

        LootTables.Floor opened = LootTables.chest(run, name);
        if (opened != null) return new Pick(opened, FloorMemory.CROESUS);

        List<LootTables.Floor> all = LootTables.named(name);
        List<LootTables.Floor> fits = fitting(all, chest);
        if (fits.size() == 1 && all.size() > 1) return new Pick(fits.get(0), "from the loot");

        LootTables.Floor seen = last == null ? null : LootTables.chest(last.floor(), name);
        if (seen != null && fits.contains(seen)) return new Pick(seen, last.how());

        // How much Undead Essence a chest gets on top of its guaranteed amount isn't certain, so this is no more than a good guess.
        int undead = undead(chest);
        List<LootTables.Floor> likely = fits.stream().filter(f -> holds(f, undead)).toList();
        if (likely.size() == 1 && all.size() > 1) return new Pick(likely.get(0), "from the essence", true);

        LootTables.Floor guess = ChestDetector.BEDROCK.equals(name) ? LootTables.chest(usual, name) : null;
        if (guess != null && fits.contains(guess)) return new Pick(guess, "guessed", true);
        return new Pick(null, "unknown");
    }

    /**
     * The floors that can drop everything in the chest, as far as any floor can. Bedrock chests of M6 and M7 share most of
     * their loot, but only M7's always holds a dragon shard. No chest holds less Undead Essence than its floor guarantees.
     */
    private static List<LootTables.Floor> fitting(List<LootTables.Floor> all, ChestReading chest) {
        List<LootTables.Floor> fits = all;
        for (ChestReading.ChestItem ci : chest.items()) {
            List<LootTables.Floor> holders = new ArrayList<>();
            String tag = ChestEvaluator.extraTag(ci);
            for (LootTables.Floor f : all) if (drops(f, ci, tag)) holders.add(f);
            if (holders.isEmpty()) continue; // in no table, so it says nothing
            fits = fits.stream().filter(holders::contains).toList();
        }
        // Drops no single floor has together mean a table is out of date, so the loot proves nothing.
        if (fits.isEmpty()) fits = all;
        int shown = undead(chest);
        List<LootTables.Floor> byEssence = fits.stream().filter(f -> shown >= sure(f)).toList();
        // Less than any floor gives, or none at all, proves nothing either.
        return byEssence.isEmpty() ? fits : byEssence;
    }

    /**
     * What in the chest doesn't fit the floor's data, for /tyche debug: loot its table lacks and an amount of Undead Essence
     * it shouldn't give. Either means the floor is wrong or the data is.
     */
    public static List<String> misfits(LootTables.Floor floor, ChestReading chest) {
        List<String> out = new ArrayList<>();
        for (ChestReading.ChestItem ci : chest.items()) {
            String tag = ChestEvaluator.extraTag(ci);
            if (tag != null && GuaranteedLoot.isEssence(tag) || drops(floor, ci, tag)) continue;
            out.add(ChestEvaluator.label(ci) + " isn't in its table");
        }
        int undead = undead(chest);
        // A Music Disc can take the place of the essence, so none at all is fine.
        if (undead > 0 && !holds(floor, undead)) {
            out.add(undead + " Undead Essence isn't " + sure(floor) + " to " + most(floor));
        }
        return out;
    }

    private static int undead(ChestReading chest) {
        int undead = 0;
        for (ChestReading.ChestItem ci : chest.items()) {
            if (GuaranteedLoot.UNDEAD.equals(ChestEvaluator.extraTag(ci))) undead += ChestEvaluator.count(ci);
        }
        return undead;
    }

    /** The most Undead Essence a player's attributes add: Essence of Unliving with both echoes. */
    private static final double MOST_BONUS = 1.13;

    /**
     * Whether a floor's chest would normally hold this much Undead Essence: its guaranteed amount, plus the last 0 to 9 quality, which
     * is too little for a Wither Essence and becomes one Undead Essence each. Whether a chest shows the amount with the
     * bonus from attributes isn't known, so both fit. A real F6 Obsidian chest had 72, more than the 62 this allows,
     * most likely from a Catacombs Gobbler, so it can't rule a floor out.
     */
    private static boolean holds(LootTables.Floor f, int undead) {
        return undead >= sure(f) && undead <= most(f);
    }

    private static int sure(LootTables.Floor f) {
        return GuaranteedLoot.floor(f.table()).undead();
    }

    private static int most(LootTables.Floor f) {
        return (int) Math.ceil((sure(f) + ChestRolls.ESSENCE_QUALITY - 1) * MOST_BONUS);
    }

    /** @param tag the item's {@link ChestEvaluator#extraTag} */
    private static boolean drops(LootTables.Floor f, ChestReading.ChestItem ci, String tag) {
        return ChestEvaluator.identify(f, ci) != null || tag != null && GuaranteedLoot.floor(f.table()).shards().contains(tag);
    }
}
