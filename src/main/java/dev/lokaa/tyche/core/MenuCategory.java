package dev.lokaa.tyche.core;

/** The categories of the menu, in the order of its sidebar. */
public enum MenuCategory {
    GENERAL("General", "The basics"),
    VERDICT("Reroll Verdict", "When to reroll"),
    PRICES("Prices", "What everything counts at"),
    CROESUS("Croesus", "Your runs and their chests"),
    RNG_METER("RNG Meter", "Reminders and progress"),
    SLAYERS("Slayers", "Their RNG meters"),
    TRACKER("Profit Trackers", "What your dungeon and Kuudra chests made"),
    LOOK("Menu and Colours", "Sizes and colours"),
    ADVANCED("Advanced", "Backups, logs and price sources");

    public final String title, about;

    MenuCategory(String title, String about) {
        this.title = title;
        this.about = about;
    }

    /** Whether a thin line sets it apart from the one before it in the sidebar. */
    public boolean startsGroup() {
        return this == VERDICT || this == CROESUS || this == LOOK;
    }
}
