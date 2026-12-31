package dev.lokaa.tyche.testkit;

import net.minecraft.server.level.ServerPlayer;

/** The parts of Hypixel's sidebar that say you are on SkyBlock and where. */
final class Sidebar {

    private Sidebar() {}

    private static final String NAME = "kismet_kit";

    /** As on Hypixel, the text is the prefix and suffix of a team, split anywhere, around a meaningless member. */
    static void dungeon(ServerPlayer player, String floor) {
        show(player, " \u23e3 The Cata", "combs (" + floor + ")");
    }

    static void village(ServerPlayer player) {
        show(player, " \u23e3 Vill", "age");
    }

    static void dungeonHub(ServerPlayer player) {
        show(player, " \u23e3 Dungeo", "n Hub");
    }

    /** @param tier 1 for Basic to 5 for Infernal */
    static void kuudra(ServerPlayer player, int tier) {
        show(player, " \u23e3 Kuudra's Hol", "low (T" + tier + ")");
    }

    static void skull(ServerPlayer player) {
        show(player, " \u23e3 Forgotten ", "Skull");
    }

    /** A slayer quest. Hypixel has "Slayer Quest" above this line. */
    static void slayer(ServerPlayer player, String boss, int tier) {
        show(player, boss.substring(0, 5), boss.substring(5) + " " + Text.roman(tier));
    }

    private static void show(ServerPlayer player, String start, String end) {
        hide(player);
        run(player, "scoreboard objectives add " + NAME + " dummy \"SKYBLOCK\"");
        run(player, "scoreboard objectives setdisplay sidebar " + NAME);
        run(player, "scoreboard players set kit_line " + NAME + " 5");
        run(player, "team add " + NAME);
        run(player, "team modify " + NAME + " prefix \"" + start + "\"");
        run(player, "team modify " + NAME + " suffix \"" + end + "\"");
        run(player, "team join " + NAME + " kit_line");
    }

    static void hide(ServerPlayer player) {
        run(player, "scoreboard objectives remove " + NAME);
        run(player, "team remove " + NAME);
    }

    private static void run(ServerPlayer player, String command) {
        var server = player.level().getServer();
        server.getCommands().performPrefixedCommand(server.createCommandSourceStack().withSuppressedOutput(), command);
    }
}
