package dev.lokaa.tyche.core;

/**
 * What the panel marks in the menu of a run at Croesus.
 *
 * @param reroll the chest to reroll first, or null
 * @param open   the one to open, or null
 * @param key    whether a chest of the run was opened before, so that any other takes a Dungeon Chest Key
 * @param why    why there is none to open, or null
 */
public record RunPlan(Target reroll, Target open, boolean key, String why) {

    /** A chest in a run's menu. */
    public record Target(int slot, String chest) {}

    /**
     * A run in Croesus's list.
     *
     * @param run      tells it from the others
     * @param worthKey it has an opened chest, and a second one that is worth its key
     */
    public record Listed(int slot, Object run, boolean unopened, boolean worthKey) {}
}
