package dev.lokaa.tyche.core;

import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The wording the profit tracker listens for. The two chat lines come from Hypixel's own chat as other mods and saved logs
 * have it: "  BEDROCK CHEST REWARDS" when you buy a chest and "You used a Kismet Feather!" when a reroll goes through.
 */
public final class TrackerText {

    /** Stands for the Entrance, as on the sidebar. The tracker leaves it out. */
    public static final String ENTRANCE = "E";

    private static final Pattern TIER = Pattern.compile("(Wood|Gold|Diamond|Emerald|Obsidian|Bedrock)(?: Chest)*", Pattern.CASE_INSENSITIVE);
    private static final Pattern KUUDRA = Pattern.compile("(?:Free|Paid)(?: Chest)*", Pattern.CASE_INSENSITIVE);
    private static final Pattern REWARDS = Pattern.compile("(WOOD|GOLD|DIAMOND|EMERALD|OBSIDIAN|BEDROCK) CHEST REWARDS");
    private static final String RUN_START = "[NPC] Mort: Here, I found this map when I first entered the dungeon.";
    private static final Pattern CROESUS = Pattern.compile("(?:\\(\\d+/\\d+\\) )?(?:Croesus|Vesuvius)");
    /** Long titles have been cut off after "Flo". */
    private static final Pattern RUN_MENU = Pattern.compile("(?:Master (?:Mode )?)?(?:The )?Catacombs - (?:Flo.*|Entrance)");
    private static final Pattern KUUDRA_RUN_MENU = Pattern.compile("Kuudra - (\\w+)");
    private static final Pattern SKULL = Pattern.compile("\\W*Forgotten Skull");
    private static final Pattern RUN_ITEM = Pattern.compile("(Master Mode )?The Catacombs");
    private static final Pattern FLOOR_LINE = Pattern.compile("Floor ([IV]+)");
    private static final Pattern AREA = Pattern.compile("The Catacombs \\((E|[FM][1-7])\\)");
    private static final Pattern HUB = Pattern.compile("\\W*Dungeon Hub");
    /** "12/26/26 m153CG 830,-420": the date, the server and the room. */
    private static final Pattern SERVER = Pattern.compile("^\\d+/\\d+/\\d+ (\\w+)");

    private TrackerText() {}

    /** The dungeon reward chest a menu's title names, as "Bedrock", or null. */
    public static String chest(String title) {
        Matcher m = TIER.matcher(ChestDetector.plain(title));
        return m.matches() ? capital(m.group(1)) : null;
    }

    public static boolean isKuudraChest(String title) {
        return KUUDRA.matcher(ChestDetector.plain(title)).matches();
    }

    /** "Free" or "Paid" for the title of such a chest. */
    public static String kuudraChest(String title) {
        return ChestDetector.plain(title).toLowerCase(java.util.Locale.ROOT).startsWith("paid") ? "Paid" : "Free";
    }

    /** The chest a chat line says you bought, as "Bedrock", or null. {@link StackedLines} has how many, when a chat mod put them in one line. */
    public static String bought(String line) {
        Matcher m = REWARDS.matcher(StackedLines.without(line));
        return m.matches() ? capital(m.group(1)) : null;
    }

    public static boolean usedKismet(String line) {
        return StackedLines.without(line).equals("You used a Kismet Feather!");
    }

    public static boolean startsRun(String line) {
        return ChestDetector.plain(line).equals(RUN_START);
    }

    /** Croesus's list of runs, or that of Vesuvius, who has the Kuudra ones in the Forgotten Skull. */
    public static boolean isCroesus(String title) {
        return CROESUS.matcher(ChestDetector.plain(title)).matches();
    }

    /** The chests of one run at Croesus. */
    public static boolean isCroesusRun(String title) {
        return RUN_MENU.matcher(ChestDetector.plain(title)).matches();
    }

    /** The floor of a run's menu, {@link #ENTRANCE}, or null when the title was cut off before it. */
    public static String runFloor(String title) {
        return ChestDetector.plain(title).endsWith("- Entrance") ? ENTRANCE : FloorDetector.fromTitle(title);
    }

    /** The tier of a Kuudra run's menu, as "INFERNAL", or null for any other title. */
    public static String kuudraRun(String title) {
        Matcher m = KUUDRA_RUN_MENU.matcher(ChestDetector.plain(title));
        KuudraTables.Tier tier = m.matches() ? KuudraTables.tier(m.group(1)) : null;
        return tier == null ? null : tier.id();
    }

    /** The floor of a run in Croesus's list, or null. */
    public static String listedFloor(String name, List<String> lore) {
        Matcher run = RUN_ITEM.matcher(ChestDetector.plain(name));
        if (!run.matches()) return null;
        for (String line : lore) {
            if (ChestDetector.plain(line).equals("Entrance")) return ENTRANCE;
            Matcher m = FLOOR_LINE.matcher(ChestDetector.plain(line));
            if (m.matches()) return FloorDetector.fromTitle((run.group(1) == null ? "" : "Master ") + "Catacombs - Floor " + m.group(1));
        }
        return null;
    }

    /**
     * What the sidebar says about where you are.
     *
     * @param floor  "F7", "M7", "E" for the entrance, or null outside a dungeon
     * @param server the server's name, or null when it isn't shown
     */
    public record Area(String floor, String server) {
        public boolean inDungeon() {
            return floor != null;
        }
    }

    /**
     * Whether you are in the Dungeon Hub: by the sidebar's location, or by the tab list's "Area: Dungeon Hub", which stays the
     * same wherever you go in it.
     */
    public static boolean inDungeonHub(List<String> sidebar, List<String> tabList) {
        return sidebar.stream().anyMatch(l -> HUB.matcher(ChestDetector.plain(l)).matches())
                || tabList.stream().anyMatch(l -> ChestDetector.plain(l).equals("Area: Dungeon Hub"));
    }

    /** Whether the sidebar says you are in the Forgotten Skull, where Kuudra's fights begin and Vesuvius is. */
    public static boolean inForgottenSkull(List<String> sidebar) {
        return sidebar.stream().anyMatch(l -> SKULL.matcher(ChestDetector.plain(l)).matches());
    }

    public static Area area(List<String> sidebar) {
        String floor = null, server = null;
        for (String line : sidebar) {
            String l = ChestDetector.plain(line);
            Matcher a = AREA.matcher(l);
            if (a.find()) floor = a.group(1);
            Matcher s = SERVER.matcher(l);
            if (s.find()) server = s.group(1);
        }
        return new Area(floor, server);
    }

    private static String capital(String s) {
        return s.substring(0, 1).toUpperCase(java.util.Locale.ROOT) + s.substring(1).toLowerCase(java.util.Locale.ROOT);
    }
}
