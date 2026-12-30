package dev.lokaa.tyche.core;

import java.util.List;

/**
 * What the mod read from an open reward chest screen, with no Minecraft types in it.
 *
 * @param title          which chest it is, as {@link ChestDetector} names it
 * @param items          loot shown in the chest
 * @param shownCost      coins in the "Open Reward Chest" lore, or null if not found
 * @param needsChestKey  the lore also lists a Dungeon Chest Key
 * @param rerollButton   a Kismet reroll button is on the screen
 * @param alreadyRerolled the reroll button says the chest was already rerolled
 * @param alreadyOpened  the chest says it has been opened already
 * @param openLore       plain lore lines of the "Open Reward Chest" button, which name the key a Kuudra chest costs
 * @param meterLocked    the reroll button says "RNG Meter locked!": the drop selected in the meter is in this chest
 */
public record ChestReading(String title, List<ChestItem> items, Double shownCost, boolean needsChestKey,
                           boolean rerollButton, boolean alreadyRerolled, boolean alreadyOpened,
                           List<String> openLore, boolean meterLocked) {

    public ChestReading(String title, List<ChestItem> items, Double shownCost, boolean needsChestKey,
                        boolean rerollButton, boolean alreadyRerolled, boolean alreadyOpened, List<String> openLore) {
        this(title, items, shownCost, needsChestKey, rerollButton, alreadyRerolled, alreadyOpened, openLore, false);
    }

    /** Why this chest can't be rerolled whatever it is worth, or null. The game allows one reroll. */
    public String noRerollReason() {
        return alreadyOpened ? "Chest already opened." : alreadyRerolled ? "Already rerolled once."
                : meterLocked ? "Your RNG meter drop is locked in." : null;
    }

    /**
     * @param skyblockId the SkyBlock id from the item's custom data, or null
     * @param name       the plain display name
     * @param lore       plain lore lines
     * @param count      stack size
     * @param stars      how often it was upgraded with essence
     */
    public record ChestItem(String skyblockId, String name, List<String> lore, int count, int stars) {

        /** With the stars that its name shows. From the sixth on a name shows no more of them, only other colours. */
        public ChestItem(String skyblockId, String name, List<String> lore, int count) {
            this(skyblockId, name, lore, count, name == null ? 0 : (int) name.chars().filter(c -> c == '\u272a').count());
        }
    }
}
