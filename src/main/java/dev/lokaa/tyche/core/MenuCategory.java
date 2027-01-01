package dev.lokaa.tyche.core;

import java.util.Arrays;
import java.util.List;

/** The categories of the menu, in the order of its sidebar. */
public enum MenuCategory {
    GENERAL("General", "The basics"),
    VERDICT("Reroll Verdict", "When to reroll"),
    PRICES("Prices", "What everything counts at"),
    CROESUS("Croesus", "Your runs and their chests"),
    /** For {@link ExtraSetting}s that belong on a page of their own. It has no name, and the menu leaves it out, until one is given with {@link #call}. */
    EXTRA(null, null),
    RNG_METER("RNG Meter", "Reminders and progress"),
    SLAYERS("Slayers", "Their RNG meters"),
    TRACKER("Profit Trackers", "What your dungeon and Kuudra chests made"),
    LOOK("Menu and Colours", "Sizes and colours"),
    ADVANCED("Advanced", "Backups, logs and price sources");

    public String title, about;

    MenuCategory(String title, String about) {
        this.title = title;
        this.about = about;
    }

    /** Gives {@link #EXTRA} its name, before the menu is first opened, or takes it away with null. */
    public static void call(String title, String about) {
        EXTRA.title = title;
        EXTRA.about = about;
    }

    /** Whether the menu has it. */
    public boolean shown() {
        return title != null;
    }

    /** The ones that the menu has. */
    public static List<MenuCategory> all() {
        return Arrays.stream(values()).filter(MenuCategory::shown).toList();
    }

    /** Whether a thin line sets it apart from the one before it in the sidebar. */
    public boolean startsGroup() {
        return this == VERDICT || this == CROESUS || this == LOOK;
    }
}
