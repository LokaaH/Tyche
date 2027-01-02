package dev.lokaa.tyche.core;

import java.util.regex.Pattern;

/**
 * Remembers a run's chests and whether its one reroll is used. A run is followed from its end or its Croesus screen for as
 * long as it is certainly the same one: Croesus can list several runs of a floor that look alike, so picking a run there
 * always starts over, from what the list says about its reroll. When in doubt the reroll counts as unused. A Kuudra run has one
 * chest to reroll, so there it is only remembered for the open one.
 */
public final class RunReroll {

    private static final Pattern CHEST = Pattern.compile("(?:wood|gold|diamond|emerald|obsidian|bedrock)(?: chest)?", Pattern.CASE_INSENSITIVE);

    /** What Hypixel answers to a click on the button of a chest that can't be opened any more. */
    private static final String OTHER_OPENED = "You've already opened another chest for this run!";

    private final RunChests chests = new RunChests();
    private boolean used = false;
    /** The title of the run screen the last chests were opened from, or null when the menus went elsewhere since. */
    private String run = null;
    /** The floor it names, or null when it was cut off. */
    private String floor = null;
    /** A run was just picked from the list, and its menu hasn't opened yet. */
    private boolean picked = false;
    /** The last menu's title, and whether a feather was used in it. */
    private String menu = null;
    private boolean usedHere = false;
    /** The last dungeon chest opened from the run's menu, and one that was rerolled and whose new loot that menu hasn't shown yet, or null. */
    private String lastChest = null, rerolledChest = null;
    /** The Free Chest that the Kuudra run's menu showed, or null when that wasn't seen. */
    private ChestReading freeChest = null;
    /** The chat said that this Kuudra run's Free Chest was claimed, or that another of its chests was opened. */
    private boolean freeTaken = false;

    /**
     * A chest menu opened.
     *
     * @param floor the floor when this is a run's screen at Croesus and its title names one, else null
     */
    public void menuOpened(String title, String floor) {
        // Another run's chest is only reached through other menus. The same one opens again after a reroll or a resize.
        if (!title.equals(menu)) usedHere = false;
        menu = title;
        // The run's menu says it again when it is back.
        if (!TrackerText.isKuudraChest(title)) freeChest = null;
        // From the list on, it can be about any run.
        if (TrackerText.isCroesus(title)) freeTaken = false;
        if (floor != null || TrackerText.isCroesusRun(title)) {
            // Coming back from one of its chests, it is still the same run. When it was picked from the list, that started over already.
            if (!picked && !title.equals(run)) forget();
            // Between the chat line and now, the open chest may have been read with its old loot again.
            if (rerolledChest != null) chests.changed(rerolledChest);
            rerolledChest = null;
            run = title;
            this.floor = floor;
        } else if (!CHEST.matcher(ChestDetector.plain(title)).matches()) {
            run = this.floor = null;
        }
        picked = false;
        if (TrackerText.chest(title) != null) lastChest = TrackerText.chest(title);
        else if (run == null) lastChest = null;
    }

    /**
     * A run was clicked in Croesus's list, so its menu comes next.
     *
     * @param rerolled whether the list says that its reroll is used
     * @param grade    the grade of its score, or null when that isn't known
     */
    public void picked(boolean rerolled, String grade) {
        forget();
        chests.graded(grade);
        run = floor = null;
        used = rerolled;
        picked = true;
    }

    /** A run just finished, or the player went to another server. */
    public void newRun() {
        forget();
        run = floor = null;
        usedHere = picked = false;
    }

    private void forget() {
        used = freeTaken = false;
        freeChest = null;
        lastChest = rerolledChest = null;
        chests.forget();
    }

    /** The floor of the Croesus run whose chests are being opened, or null when they weren't reached from a run's screen. */
    public String croesusFloor() {
        return floor;
    }

    /** The menu of a Kuudra run is open, and shows this Free Chest, or null for none. */
    public void freeChest(ChestReading chest) {
        freeChest = chest;
    }

    /** The Free Chest of the Kuudra run whose Paid Chest is open, or null when it wasn't seen. */
    public ChestReading freeChest() {
        return freeChest;
    }

    /**
     * Whether the Kuudra run's Free Chest was claimed, so that its Paid one can't be opened any more. At Croesus the run's menu says it,
     * and right after the fight only the chat does.
     */
    public boolean tookFree() {
        return freeTaken || freeChest != null && freeChest.alreadyOpened();
    }

    /** The run's chests that were looked at. */
    public RunChests chests() {
        return chests;
    }

    /** A chat line. Players' own messages start with their name, so they never match. */
    public void chat(String line) {
        if (ChestDetector.plain(line).startsWith("You used a Kismet Feather")) {
            used = usedHere = true;
            String chest = menu == null ? null : TrackerText.chest(menu);
            if (chest != null) rerolledChest = chest;
            else if (menu != null && menu.equals(run)) chest = lastChest; // the run's menu was back before this line
            if (chest != null) chests.changed(chest);
        }
        if (CroesusEntry.finishesKuudra(line)) freeTaken = false;
        if ("Free".equals(CroesusEntry.boughtKuudra(line)) || StackedLines.without(line).equals(OTHER_OPENED) && menu != null
                && TrackerText.isKuudraChest(menu) && TrackerText.kuudraChest(menu).equals("Paid")) freeTaken = true;
        if (Milestone.refused(line)) chests.refused();
        String bought = TrackerText.bought(line);
        if (bought != null) chests.bought(bought);
    }

    /** The open chest says it was rerolled. */
    public void rerolled() {
        used = true;
    }

    public boolean used() {
        return used;
    }

    /** Whether a feather was used in the open menu, for Kuudra's Paid Chest. */
    public boolean usedHere() {
        return usedHere;
    }
}
