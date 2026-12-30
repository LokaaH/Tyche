package dev.lokaa.tyche.core;

/** What is on screen where a tracker could be, and whether it shows there. */
public enum TrackerPlace {
    /** One of the reward chests that it counts. */
    CHEST,
    /** A menu that lists such chests or their runs, at Croesus. */
    CHEST_LIST,
    /** No menu, the inventory or any other menu. */
    ELSEWHERE;

    /**
     * @param on           the player wants the tracker on screen at all
     * @param onlyAtChests but only at the chests and in the menus about them
     * @param around       the player is where it belongs, such as the Dungeon Hub or the lobby after a run. A reward chest needs no more
     */
    public boolean shows(boolean on, boolean onlyAtChests, boolean around) {
        return on && (this == CHEST || around && (this == CHEST_LIST || !onlyAtChests));
    }
}
