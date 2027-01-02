package dev.lokaa.tyche.core;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * A run as an item of Croesus's list shows it. The wording comes from other mods, and the filters' from the wiki.
 *
 * @param floor    "M7", "E", a Kuudra tier's id, {@link #KUUDRA} when it names no tier, or null for an unknown floor
 * @param players  its party, or null when it isn't listed
 * @param from     the earliest time it may expire, going by "Chests expire in 2d 18h!" and "Completed: 5 hours ago"
 * @param to       the latest
 * @param opened   names of its opened chests, if listed
 * @param rerolled whether its Kismet Feather is crossed out
 */
public record CroesusEntry(String floor, String players, long from, long to, CroesusReader.RunState state, List<String> opened, boolean rerolled) {

    public static final String KUUDRA = "KUUDRA";
    /** How long Croesus keeps a run. */
    public static final long KEPT = 72 * 3_600_000L;

    private static final Pattern TIME = Pattern.compile("(\\d+)\\s*(d|h|m|s)[a-z]*", Pattern.CASE_INSENSITIVE);
    private static final Pattern PLAYER_LEVEL = Pattern.compile("\\s*\\(\\d+\\)$");
    private static final Pattern FLOOR_LINE = Pattern.compile("Floor [IV]+");
    private static final Pattern PAGE = Pattern.compile("\\((\\d+)/(\\d+)\\) (?:Croesus|Vesuvius)");
    private static final Pattern TAB_COUNT = Pattern.compile("Unclaimed chests: (\\d{1,4})");
    private static final Pattern KUUDRA_REWARDS = Pattern.compile("(FREE|PAID) CHEST REWARDS");
    private static final Pattern KUUDRA_AREA = Pattern.compile("Kuudra's Hollow \\(T([1-5])\\)");

    /**
     * Reads an item, or returns null when it isn't a run.
     *
     * @param name plain name
     * @param lore plain lore lines
     * @param now  when the list was opened, which its times count from
     */
    public static CroesusEntry read(String name, List<String> lore, boolean rerolled, long now) {
        CroesusReader.RunState state = CroesusReader.state(name, lore);
        if (state == null) return null;
        List<String> opened = new ArrayList<>(), players = new ArrayList<>();
        long[] expires = null, completed = null;
        boolean party = false;
        for (String line : lore) {
            String l = line.trim();
            if (l.isEmpty()) party = false;
            if (party) players.add(PLAYER_LEVEL.matcher(l).replaceFirst(""));
            if (l.equals("Players:")) party = true;
            if (l.startsWith("Chests expire in ")) expires = time(l);
            if (l.startsWith("Completed: ")) completed = time(l);
            Matcher chests = CroesusReader.OPENED.matcher(l);
            if (chests.matches()) {
                for (String chest : chests.group(1).split(",")) {
                    String c = TrackerText.chest(chest.trim());
                    if (c != null) opened.add(c);
                }
            }
        }
        long from = now, to = now + KEPT;
        if (expires != null) {
            from = now + expires[0];
            to = now + expires[1];
        }
        if (completed != null) {
            long f = now + KEPT - completed[1], t = now + KEPT - completed[0];
            if (expires == null || Math.max(from, f) <= Math.min(to, t)) {
                from = Math.max(from, f);
                to = Math.min(to, t);
            }
        }
        return new CroesusEntry(floor(name, lore), players.isEmpty() ? null : String.join(", ", players), from, to, state, List.copyOf(opened), rerolled);
    }

    /** The least and most a time such as "2d 18h" can stand for, in ms, or null. What is left over isn't shown. */
    private static long[] time(String text) {
        long sum = 0, unit = 0;
        Matcher m = TIME.matcher(text);
        while (m.find()) {
            unit = switch (Character.toLowerCase(m.group(2).charAt(0))) {
                case 'd' -> 86_400_000L;
                case 'h' -> 3_600_000L;
                case 'm' -> 60_000L;
                default -> 1000L;
            };
            sum += Long.parseLong(m.group(1)) * unit;
        }
        return unit == 0 ? null : new long[]{sum, sum + unit};
    }

    private static String floor(String name, List<String> lore) {
        if (name.startsWith("Kuudra")) {
            for (String line : lore) {
                for (KuudraTables.Tier t : KuudraTables.all().values()) if (line.trim().equalsIgnoreCase(t.name() + " Tier")) return t.id();
            }
            return KUUDRA;
        }
        String mode = name.startsWith("Master") ? "Master " : "";
        for (String line : lore) {
            String l = line.trim();
            if (l.equals("Entrance")) return TrackerText.ENTRANCE;
            if (FLOOR_LINE.matcher(l).matches()) return FloorDetector.fromTitle(mode + "Catacombs - " + l);
        }
        return null;
    }

    public static boolean isKuudra(String floor) {
        return KUUDRA.equals(floor) || floor != null && KuudraTables.all().containsKey(floor);
    }

    /** The Kuudra tier the sidebar says you are in, or {@link #KUUDRA}. */
    public static String kuudraTier(List<String> sidebar) {
        for (String line : sidebar) {
            Matcher m = KUUDRA_AREA.matcher(ChestDetector.plain(line));
            if (m.find()) return List.copyOf(KuudraTables.all().keySet()).get(Integer.parseInt(m.group(1)) - 1);
        }
        return KUUDRA;
    }

    /** The chest a chat line says you bought from a Kuudra run, "Paid" or "Free", or null. */
    public static String boughtKuudra(String line) {
        Matcher m = KUUDRA_REWARDS.matcher(StackedLines.without(line));
        return m.matches() ? (m.group(1).equals("PAID") ? "Paid" : "Free") : null;
    }

    public static boolean finishesKuudra(String line) {
        return ChestDetector.plain(line).equals("KUUDRA DOWN!");
    }

    /** The page a title such as "(2/3) Croesus" names and how many there are. */
    public static int[] page(String title) {
        Matcher m = PAGE.matcher(ChestDetector.plain(title));
        return m.matches() ? new int[]{Integer.parseInt(m.group(1)), Integer.parseInt(m.group(2))} : new int[]{1, 1};
    }

    /** Vesuvius has only the Kuudra runs. They are the same ones as Croesus's, who has all of them, and take up places among his 60. */
    public static boolean isKuudraOnly(String title) {
        return ChestDetector.plain(title).endsWith("Vesuvius");
    }

    /** Whether an item of the list is a filter that leaves runs out. An arrow marks its value, and only "All" shows every run. */
    public static boolean isFiltering(String name, List<String> lore) {
        return name.equals("Filter") && lore.stream().noneMatch(l -> l.replaceFirst("^\\W+", "").equals("All") && l.contains("▶"));
    }

    /** The number in the Dungeon Hub's tab list, "Unclaimed chests: 26", or null. */
    public static Integer tabCount(List<String> tabList) {
        for (String line : tabList) {
            Matcher m = TAB_COUNT.matcher(ChestDetector.plain(line));
            if (m.matches()) return Integer.parseInt(m.group(1));
        }
        return null;
    }
}
