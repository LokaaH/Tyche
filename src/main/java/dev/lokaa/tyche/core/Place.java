package dev.lokaa.tyche.core;

import java.util.List;

/** Where on SkyBlock the player is, as far as the count of unclaimed chests cares. */
public enum Place {
    DUNGEON_HUB, DUNGEONS, KUUDRA, ELSEWHERE;

    /** What Hypixel writes before the location on the sidebar, in the Rift another sign. */
    private static final String LOCATION = "\u23e3", RIFT = "\u0444";

    /**
     * Reads it from the sidebar and the tab list, or returns null when neither says it yet, as right after a change of server.
     * The sidebar goes first in a run, because it changes sooner.
     */
    static Place of(List<String> sidebar, List<String> tabList) {
        if (TrackerText.area(sidebar).inDungeon()) return DUNGEONS;
        if (!CroesusEntry.kuudraTier(sidebar).equals(CroesusEntry.KUUDRA)) return KUUDRA;
        if (TrackerText.inDungeonHub(sidebar, tabList)) return DUNGEON_HUB;
        for (String line : tabList) {
            String l = ChestDetector.plain(line);
            if (l.equals("Dungeon: Catacombs")) return DUNGEONS;
            if (l.startsWith("Area: ")) return l.equals("Area: Kuudra") ? KUUDRA : ELSEWHERE;
        }
        return null;
    }

    private static boolean namesLocation(List<String> sidebar) {
        return sidebar.stream().map(ChestDetector::plain).anyMatch(l -> l.contains(LOCATION) || l.contains(RIFT));
    }

    /** Follows the place through changes of server, so that what depends on it doesn't come and go while they load. */
    public static final class Finder {

        /** How long only the sidebar may name a place before that counts as elsewhere. The tab list says so at once, but comes later. */
        static final long TAB_LIST_MS = 5000;

        private Object world;
        private Place now;
        private long since = -1;

        /**
         * Call it about once a second.
         *
         * @param world the world the player is in. Another one is another server.
         * @return the place, the last one while this world doesn't say, or null when it hasn't said yet
         */
        public Place look(Object world, List<String> sidebar, List<String> tabList, long time) {
            if (world != this.world) {
                this.world = world;
                now = null;
                since = -1;
            }
            Place read = of(sidebar, tabList);
            if (read == null && namesLocation(sidebar)) {
                // In the Dungeon Hub the sidebar can name a part of it.
                if (since < 0) since = time;
                if (time - since >= TAB_LIST_MS) read = ELSEWHERE;
            } else {
                since = -1;
            }
            if (read != null) now = read;
            return now;
        }
    }
}
