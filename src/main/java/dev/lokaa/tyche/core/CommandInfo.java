package dev.lokaa.tyche.core;

import java.util.List;

/**
 * One line of the list of commands in the menu. The few that matter most are in /tyche help too.
 *
 * @param section   what it is about, which the search finds it by
 * @param important whether /tyche help lists it: only what most players need, so that it stays short
 */
public record CommandInfo(String section, String usage, String what, boolean important) {

    private CommandInfo(String section, String usage, String what) {
        this(section, usage, what, false);
    }

    public static final List<CommandInfo> ALL = List.of(
            new CommandInfo("Menu and settings", "/tyche or /ty", "Open the menu. /ty works in every command", true),
            new CommandInfo("Menu and settings", "/tyche commands", "Open the list of every command"),
            new CommandInfo("Menu and settings", "/tyche status", "Show settings and prices in chat", true),
            new CommandInfo("Menu and settings", "/tyche set <setting> <value>", "Change a setting, e.g. countEssence false"),
            new CommandInfo("Shortcuts", "/dh", "Warp to the Dungeon Hub", true),
            new CommandInfo("Shortcuts", "/f1-/f7, /m1-/m7, /t1-/t5", "Queue for a Catacombs floor or Kuudra tier", true),
            new CommandInfo("Chests and rerolls", "/tyche rng", "Show your RNG meters in chat", true),
            new CommandInfo("Chests and rerolls", "/tyche rng open <F1-F7|M1-M7|slayer>", "Open a floor's or slayer's RNG meter"),
            new CommandInfo("Chests and rerolls", "/tyche setup [continue|status|stop]", "Check your loot boosts", true),
            new CommandInfo("Chests and rerolls", "/tyche setup palette <yes|no>", "Say if you used up a Refractive Paint Palette"),
            new CommandInfo("Chests and rerolls", "/tyche price <ITEM_ID> <coins|clear>", "Fix an item's price by hand"),
            new CommandInfo("Chests and rerolls", "/tyche floor <F1-F7|M1-M7|auto>", "Force the floor"),
            new CommandInfo("Chests and rerolls", "/tyche overlay scale <0.5-3>", "Set the panel's size"),
            new CommandInfo("Chests and rerolls", "/tyche overlay left|right|at <x> <y>|reset", "Set the panel's place"),
            new CommandInfo("Dungeon profit tracker", "/tyche toggle", "Show or hide dungeons in the profit tracker", true),
            new CommandInfo("Dungeon profit tracker", "/tyche tracker", "Open the profit tracker's page"),
            new CommandInfo("Dungeon profit tracker", "/tyche tracker session|lifetime", "Set the period it covers"),
            new CommandInfo("Dungeon profit tracker", "/tyche tracker floor <all|M7|M1/3/7>", "Set the floors it covers"),
            new CommandInfo("Dungeon profit tracker", "/tyche tracker reset session|lifetime", "Start those statistics over"),
            new CommandInfo("Kuudra", "/tyche kuudra tier <BASIC..INFERNAL|auto>", "Set the tier of chests that don't show theirs"),
            new CommandInfo("Kuudra", "/tyche kuudra key <tier> <coins|default>", "Set what a key costs you"),
            new CommandInfo("Kuudra", "/tyche kuudra mandible <yes|no>", "Say if you unlocked the Kuudra Mandible"),
            new CommandInfo("Kuudra", "/tyche kuudra tracker", "Open Kuudra's statistics"),
            new CommandInfo("Kuudra", "/tyche kuudra tracker toggle", "Show or hide Kuudra in the profit tracker"),
            new CommandInfo("Kuudra", "/tyche kuudra tracker session|lifetime", "Set the period it covers"),
            new CommandInfo("Kuudra", "/tyche kuudra tracker tier <all|T5|T4/5>", "Set the tiers it covers"),
            new CommandInfo("Kuudra", "/tyche kuudra tracker reset session|lifetime", "Start those statistics over"),
            new CommandInfo("Logs and repairs", "/tyche refresh", "Fetch prices now"),
            new CommandInfo("Logs and repairs", "/tyche debug", "How the last chest you closed was read"),
            new CommandInfo("Logs and repairs", "/tyche sounds", "Copy your run-end sounds"),
            new CommandInfo("Logs and repairs", "/tyche log", "Open your chest log"),
            new CommandInfo("Logs and repairs", "/tyche reload", "Read the config file again"));
}
