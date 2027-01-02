package dev.lokaa.tyche.core;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CroesusRunsTest {

    private static final long HOUR = 3_600_000, NOW = 1_800_000_000_000L;

    private final CroesusRuns runs = new CroesusRuns();
    private final Settings s = new Settings();
    private final PriceBook prices = new PriceBook();

    /** An M7 run of the same party, as the list shows it {@code hours} after it was finished. */
    private static CroesusEntry run(int hours, long now, String... opened) {
        return run("Floor VII", hours, now, opened);
    }

    private static CroesusEntry run(String floor, int hours, long now, String... opened) {
        List<String> lore = new ArrayList<>(List.of(floor, "", "Players:", " A: Archer (47)", " B: Mage (50)", "", "Completed: " + hours + " hours ago", ""));
        lore.add(opened.length == 0 ? "No chests opened yet!" : opened.length == 1 ? "Opened Chest: " + opened[0] : "No more chests to open!");
        lore.add("Chests expire in " + (71 - hours) / 24 + "d " + (71 - hours) % 24 + "h!");
        return CroesusEntry.read("Master Mode The Catacombs", lore, false, now);
    }

    private List<CroesusRuns.Run> see(long now, CroesusEntry... page) {
        return runs.see(List.of(page), 1, 1, false, now);
    }

    private static List<CroesusEntry> hourly(int from, int count) {
        List<CroesusEntry> out = new ArrayList<>();
        for (int i = 0; i < count; i++) out.add(run((from + i) % 3 == 0 ? "Floor VI" : "Floor VII", from + i, NOW));
        return out;
    }

    private static ChestReading recomb(String chest, String cost) {
        return CroesusReader.chest(chest, List.of("Contents", "Recombobulator 3000", "", "Cost", cost));
    }

    private boolean worthKey(CroesusRuns.Run run) {
        return second(run) == CroesusRuns.Second.WORTH_KEY;
    }

    private CroesusRuns.Second second(CroesusRuns.Run run) {
        return CroesusRuns.second(run, s, prices, t -> false, t -> false, t -> false);
    }

    // ---- reading ----

    @Test
    void anItemOfTheListSaysWhichRunItIs() {
        CroesusEntry e = run("Floor V", 5, NOW, "Bedrock");
        assertEquals("M5", e.floor());
        assertEquals("A: Archer, B: Mage", e.players());
        assertEquals(List.of("Bedrock"), e.opened());
        assertTrue(e.from() == NOW + 66 * HOUR && e.to() == NOW + 67 * HOUR);
        assertEquals("E", CroesusEntry.read("The Catacombs", List.of("Entrance", "No chests opened yet!"), false, NOW).floor());
        CroesusEntry kuudra = CroesusEntry.read("Kuudra's Hollow", List.of("Infernal Tier", "", "Chests expire in 1d 3h 20m!"), false, NOW);
        assertEquals("INFERNAL", kuudra.floor());
        assertEquals(NOW + 27 * HOUR + 20 * 60_000, kuudra.from());
        assertNull(CroesusEntry.read("Close", List.of(), false, NOW));
    }

    @Test
    void menusAndLinesAreRecognised() {
        assertEquals(2, CroesusEntry.page("(2/3) Croesus")[0]);
        assertEquals(3, CroesusEntry.page("(2/3) Croesus")[1]);
        assertEquals(1, CroesusEntry.page("Croesus")[1]);
        assertTrue(TrackerText.isCroesus("Vesuvius"));
        assertTrue(CroesusEntry.isKuudraOnly("(1/2) Vesuvius"));
        assertFalse(CroesusEntry.isKuudraOnly("Croesus"));
        assertFalse(CroesusEntry.isFiltering("Filter", List.of("▶ All", "  The Catacombs", "  Kuudra")));
        assertTrue(CroesusEntry.isFiltering("Filter", List.of("  All", "▶ The Catacombs", "  Kuudra")));
        assertFalse(CroesusEntry.isFiltering("Close", List.of()));
        assertEquals(26, CroesusEntry.tabCount(List.of("Info", "Area: Dungeon Hub", " Unclaimed chests: 26")));
        assertNull(CroesusEntry.tabCount(List.of("[250] Unclaimed chests: 3 fan")));
        assertEquals("Paid", CroesusEntry.boughtKuudra("  PAID CHEST REWARDS"));
        assertNull(CroesusEntry.boughtKuudra("  BEDROCK CHEST REWARDS"));
        assertTrue(CroesusEntry.finishesKuudra("               KUUDRA DOWN!"));
        assertEquals("INFERNAL", CroesusEntry.kuudraTier(List.of(" ⏣ Kuudra's Hollow (T5)")));
        assertEquals(CroesusEntry.KUUDRA, CroesusEntry.kuudraTier(List.of()));
    }

    // ---- counting ----

    @Test
    void onlyRunsWithoutAnOpenedChestCount() {
        see(NOW, run(1, NOW), run(2, NOW, "Bedrock"), run(3, NOW, "Bedrock", "Wood"), run(4, NOW));
        assertTrue(runs.complete());
        assertEquals(2, runs.unclaimed());
        assertEquals(4, runs.oldestPlace());
        runs.finished("M7", 300, "S+", NOW + HOUR);
        assertEquals(3, runs.unclaimed());
        assertTrue(runs.complete());
        see(NOW);
        assertEquals(0, runs.unclaimed());
        assertTrue(runs.complete());
        assertEquals(-1, runs.oldestLeft(NOW));
    }

    @Test
    void theCountIsExactOnceEveryPageWasSeen() {
        List<CroesusEntry> all = hourly(1, 40);
        runs.see(all.subList(0, 28), 1, 2, false, NOW);
        assertFalse(runs.complete());
        assertEquals(28, runs.unclaimed());
        runs.see(all.subList(28, 40), 2, 2, false, NOW + 5000);
        assertTrue(runs.complete());
        assertEquals(40, runs.unclaimed());
        // The first page alone is enough later on, when a new run moved the others down.
        List<CroesusEntry> next = new ArrayList<>(List.of(run(0, NOW + 1000)));
        next.addAll(all.subList(0, 27));
        runs.see(next, 1, 2, false, NOW + 1000);
        assertEquals(41, runs.unclaimed());
        assertTrue(runs.complete());
        // But not when so many are new that some may be on the pages between.
        long later = NOW + 30 * HOUR;
        List<CroesusEntry> fresh = new ArrayList<>();
        for (int i = 0; i < 28; i++) fresh.add(run(1, later));
        runs.see(fresh, 1, 2, false, later);
        assertFalse(runs.complete());
    }

    @Test
    void aPageThatIsStillLoadingOrFilteredRemovesNothing() {
        List<CroesusEntry> all = hourly(1, 40);
        runs.see(all.subList(0, 28), 1, 2, false, NOW);
        runs.see(all.subList(28, 40), 2, 2, false, NOW);
        runs.see(all.subList(0, 5), 1, 2, false, NOW);
        runs.see(all.subList(3, 9), 1, 1, true, NOW);
        assertEquals(40, runs.unclaimed());
        assertTrue(runs.complete());
    }

    /** A known run that the list no longer has where it was. Between two pages it could be on either until both were read, and then on neither. */
    @Test
    void aRunThatIsOnNoPageIsForgottenAtTheirBorderToo() {
        // Too far apart to be taken for each other.
        List<CroesusEntry> all = new ArrayList<>();
        for (int i = 0; i < 36; i++) all.add(run(2 * i, NOW));
        for (int place = 1; place <= 36; place++) {
            CroesusRuns runs = new CroesusRuns();
            List<CroesusEntry> before = new ArrayList<>(all);
            CroesusEntry was = all.get(place - 1);
            before.set(place - 1, new CroesusEntry(was.floor(), "C: Healer", was.from(), was.to(), was.state(), was.opened(), false));
            runs.see(before.subList(0, 28), 1, 2, false, NOW);
            runs.see(before.subList(28, 36), 2, 2, false, NOW);
            assertEquals(36, runs.unclaimed());
            runs.see(all.subList(0, 28), 1, 2, false, NOW + 1000);
            runs.see(all.subList(28, 36), 2, 2, false, NOW + 2000);
            assertEquals(36, runs.unclaimed(), "place " + place);
            assertTrue(runs.complete());
        }
    }

    /** A run that the mod missed moves the others down a place. The last one of the first page is then on the second, which was read before that. */
    @Test
    void aMissedRunThatAQuickClickShowsPushesNoOtherOut() {
        List<CroesusEntry> all = new ArrayList<>();
        for (int i = 0; i < 36; i++) all.add(run(2 * i, NOW));
        List<CroesusRuns.Run> known = new ArrayList<>(runs.see(all.subList(0, 28), 1, 2, false, NOW));
        known.addAll(runs.see(all.subList(28, 36), 2, 2, false, NOW));
        runs.open(known.get(27));
        runs.saw("M7", recomb("Bedrock", "2,000,000 Coins"));

        long later = NOW + 4 * 60_000;
        all.add(0, run("Floor VI", 0, later));
        runs.seeEarly(all.subList(0, 28), 1, 2, false, false, later);
        runs.see(all.subList(0, 28), 1, 2, false, later);
        assertTrue(runs.runs().contains(known.get(27)));
        assertSame(known.get(27), runs.see(all.subList(28, 37), 2, 2, false, later).get(0));
        assertEquals(1, known.get(27).chests.size());
        assertEquals(37, runs.unclaimed());
        assertTrue(runs.complete());
    }

    /** Its item may have no feather to cross out, and then doesn't say that its reroll is used. */
    @Test
    void aRerolledKuudraRunIsTheSameInTheList() {
        List<CroesusEntry> all = new ArrayList<>(hourly(1, 40));
        all.set(27, CroesusEntry.read("Kuudra's Hollow", List.of("Infernal Tier", "", "Chests expire in 1d 19h!"), false, NOW));
        CroesusRuns.Run kuudra = runs.see(all.subList(0, 28), 1, 2, false, NOW).get(27);
        runs.see(all.subList(28, 40), 2, 2, false, NOW);
        runs.open(kuudra);
        runs.rerolled("Paid");
        assertSame(kuudra, runs.see(all.subList(0, 28), 1, 2, false, NOW + 1000).get(27));
        runs.see(all.subList(28, 40), 2, 2, false, NOW + 2000);
        assertTrue(kuudra.rerolled);
        assertEquals(40, runs.unclaimed());
    }

    /** The tab list's number counts until his list is read, and the other way round. */
    /** A quick click at Croesus can come before the last rows of his list. */
    @Test
    void aClickOnHalfAPageForgetsNoRuns() {
        List<CroesusEntry> all = hourly(1, 4);
        List<CroesusRuns.Run> known = runs.see(all, 1, 1, false, NOW);
        CroesusRuns.Run third = known.get(2);
        third.grade = "S";
        third.score = 285;
        runs.open(third);
        runs.saw(null, recomb("Obsidian", "FREE"));
        assertEquals(1, third.chests.size());

        assertSame(known.get(1), runs.seeEarly(all.subList(0, 2), 1, 1, false, false, NOW).get(1), "the clicked run is known");
        assertEquals(4, runs.unclaimed());

        assertSame(third, runs.see(all, 1, 1, false, NOW).get(2));
        assertEquals("S", third.grade);
        assertEquals(1, third.chests.size());
        assertEquals(4, runs.unclaimed());
        assertTrue(runs.complete());
    }

    @Test
    void theCountFollowsTheTabList() {
        assertFalse(runs.exact());
        runs.tab(12, NOW);
        assertEquals(12, runs.count());
        assertTrue(runs.exact());
        runs.finished("M7", 300, "S+", NOW);
        assertEquals(13, runs.count());
        runs.tab(12, NOW); // not updated yet
        assertEquals(13, runs.count());
        runs.tab(13, NOW);
        assertEquals(13, runs.count());
        runs.bought("Bedrock");
        assertEquals(12, runs.count());
        runs.tab(12, NOW);
        assertEquals(12, runs.count());
        // The first page of his list has some of the 12, so there aren't more of them now.
        runs.see(hourly(1, 5), 1, 2, true, NOW);
        assertEquals(12, runs.count());
        // His whole list is exact, whatever the tab list last said.
        see(NOW, run(1, NOW), run(2, NOW), run(3, NOW));
        assertEquals(3, runs.count());
        runs.tab(12, NOW);
        assertEquals(3, runs.count());
        runs.tab(2, NOW);
        assertEquals(2, runs.count());
    }

    /** Claimed or finished on another computer: the tab list knows, also when it shows the same number as last time. */
    @Test
    void theTabListIsReadAnewOnEveryServer() {
        see(NOW, run(1, NOW), run(2, NOW));
        runs.tab(2, NOW);
        runs.finished("M7", 300, "S+", NOW);
        runs.serverChanged();
        runs.tab(2, NOW);
        assertEquals(2, runs.count());
        runs.serverChanged();
        runs.tab(0, NOW);
        assertEquals(0, runs.count());
        assertEquals(0, runs.place());
        runs.finished("M7", 300, "S+", NOW);
        assertEquals(1, runs.count());
        runs.tab(57, NOW);
        assertEquals("At most 4 more runs until your oldest unclaimed run is pushed out.", runs.warning());
        assertEquals("57+", runs.placeText());
    }

    /** One page says nothing about the others, so the tab list still counts, also when all runs were known before. */
    @Test
    void onePageDoesNotReplaceTheTabList() {
        List<CroesusEntry> all = hourly(1, 40);
        runs.see(all.subList(0, 28), 1, 2, false, NOW);
        runs.see(all.subList(28, 40), 2, 2, false, NOW);
        assertEquals(40, runs.count());
        runs.tab(38, NOW);
        assertEquals(38, runs.count());
        long later = NOW + 600_000;
        runs.see(all.subList(0, 28), 1, 2, false, later);
        assertEquals(38, runs.count());
        runs.see(all.subList(28, 40), 2, 2, false, later);
        assertEquals(40, runs.count());
        runs.tab(56, later);
        runs.see(all.subList(0, 28), 1, 2, false, later + 600_000);
        assertEquals(56, runs.count());
    }

    /** Fewer than the known runs, so the oldest of them may be one that was claimed. */
    @Test
    void aSmallerTabCountLeavesThePlaceOpen() {
        List<CroesusEntry> all = hourly(1, 57);
        runs.see(all.subList(0, 28), 1, 3, false, NOW);
        runs.see(all.subList(28, 56), 2, 3, false, NOW);
        runs.see(all.subList(56, 57), 3, 3, false, NOW);
        assertEquals("57", runs.placeText());
        runs.tab(50, NOW);
        assertEquals("up to 57", runs.placeText());
        assertEquals("4 or more runs until your oldest unclaimed run is pushed out.", runs.warning());
    }

    /** Croesus keeps runs for 72 hours, so a count from the tab list doesn't stay longer either. */
    @Test
    void theTabListsCountExpires() {
        runs.tab(12, NOW);
        long later = NOW + 71 * 3_600_000L;
        runs.finished("M7", 300, "S+", later);
        assertEquals(13, runs.count());
        runs.prune(NOW + 73 * 3_600_000L);
        assertEquals(1, runs.count());
        // Fewer than were known, which then all expire.
        see(later, run(1, later), run(2, later));
        runs.tab(1, later);
        assertEquals(1, runs.count());
        runs.finished("M7", 300, "S+", later + 80 * 3_600_000L);
        assertEquals(1, runs.count());
    }

    @Test
    void theWarningComesBeforeTheOldestIsPushedOut() {
        List<CroesusEntry> all = hourly(1, 54);
        runs.see(all.subList(0, 28), 1, 2, false, NOW);
        runs.see(all.subList(28, 54), 2, 2, false, NOW);
        assertNull(runs.warning());
        runs.finished("M7", 300, "S+", NOW);
        assertEquals("6 more runs push out your oldest unclaimed run.", runs.warning());
        for (int i = 0; i < 5; i++) runs.finished("M7", 300, "S+", NOW);
        assertEquals("Your next run pushes out your oldest unclaimed run.", runs.warning());
        runs.finished("M7", 300, "S+", NOW);
        assertEquals(60, runs.runs().size());
    }

    @Test
    void theWarningSaysWhenSomePagesWereNotSeen() {
        runs.see(hourly(1, 28), 1, 3, false, NOW);
        for (int i = 0; i < 27; i++) runs.finished("M7", 300, "S+", NOW);
        assertEquals("At most 6 more runs until your oldest unclaimed run is pushed out.", runs.warning());
        for (int i = 0; i < 5; i++) runs.finished("M7", 300, "S+", NOW);
        assertEquals("Your next run pushes out your oldest unclaimed run.", runs.warning());
    }

    /** A run the mod missed pushes the oldest one out of a full list, and so out of the count. */
    @Test
    void aMissedRunPushesTheOldestOut() {
        List<CroesusEntry> all = hourly(1, 60);
        for (int page = 1; page <= 3; page++) runs.see(all.subList(page * 28 - 28, Math.min(60, page * 28)), page, 3, false, NOW);
        assertEquals(60, runs.unclaimed());
        List<CroesusEntry> next = new ArrayList<>(List.of(run("Floor V", 0, NOW)));
        next.addAll(all.subList(0, 27));
        runs.see(next, 1, 3, false, NOW);
        assertEquals(60, runs.unclaimed());
        assertEquals(60, runs.oldestPlace());
        assertTrue(runs.complete());
        assertEquals("M5", runs.runs().get(0).floor);
    }

    @Test
    void aSecondClaimFinishesARunWhoseFirstChestIsNotNamed() {
        CroesusRuns.Run run = see(NOW, new CroesusEntry("M7", null, NOW, NOW + HOUR, CroesusReader.RunState.OPENED, List.of(), false)).get(0);
        runs.open(run);
        runs.bought("Wood");
        assertEquals(CroesusReader.RunState.DONE, run.state);
    }

    @Test
    void runsExpire() {
        see(NOW, run(1, NOW), run(70, NOW));
        assertEquals(1, runs.oldestLeft(NOW) / HOUR);
        runs.prune(NOW + 4 * HOUR);
        assertEquals(1, runs.unclaimed());
        // Without a time on the item there is nothing to say about it.
        see(NOW, CroesusEntry.read("Kuudra's Hollow", List.of("Infernal Tier"), false, NOW));
        assertEquals(-1, runs.oldestLeft(NOW));
    }

    // ---- dungeon and Kuudra runs share the 60 places ----

    /** A Kuudra run, as Croesus and Vesuvius show it {@code hours} after it was finished. */
    private static CroesusEntry kuudra(String tier, int hours, boolean opened) {
        List<String> lore = new ArrayList<>(List.of(tier + " Tier", "", "Completed: " + hours + " hours ago", ""));
        if (opened) lore.add("No more chests to open!");
        lore.add("Chests expire in " + (71 - hours) / 24 + "d " + (71 - hours) % 24 + "h!");
        return CroesusEntry.read("Kuudra's Hollow", lore, false, NOW);
    }

    private List<CroesusRuns.Run> vesuvius(CroesusEntry... page) {
        return runs.see(List.of(page), 1, 1, false, true, NOW);
    }

    private long known(boolean kuudra) {
        return runs.runs().stream().filter(r -> CroesusEntry.isKuudra(r.floor) == kuudra).count();
    }

    @Test
    void bothKindsOfRunsCountTogether() {
        see(NOW, run(1, NOW), kuudra("Infernal", 2, false), run(3, NOW), kuudra("Hot", 4, true));
        assertEquals(3, runs.count());
        runs.finished("INFERNAL", null, null, NOW);
        assertEquals(4, runs.count());
        runs.bought("Paid");
        assertEquals(3, runs.count());
        runs.finished("M7", 300, "S+", NOW);
        assertEquals(4, runs.count());
        runs.open(runs.runs().get(3));
        assertEquals("INFERNAL", runs.open().floor);
        runs.bought("Free");
        assertEquals(3, runs.count());
    }

    @Test
    void aKuudraRunPushesOutTheOldestDungeonRun() {
        List<CroesusEntry> all = new ArrayList<>();
        for (int i = 1; i <= 59; i++) all.add(i % 2 == 0 ? kuudra("Infernal", i, false) : run(i, NOW));
        for (int page = 1; page <= 3; page++) runs.see(all.subList(page * 28 - 28, Math.min(59, page * 28)), page, 3, false, NOW);
        assertEquals("2 more runs push out your oldest unclaimed run.", runs.warning());
        assertEquals("M7", runs.runs().get(58).floor);
        runs.finished("INFERNAL", null, null, NOW);
        assertEquals("Your next run pushes out your oldest unclaimed run.", runs.warning());
        runs.finished("INFERNAL", null, null, NOW);
        assertEquals(60, runs.count());
        assertEquals("INFERNAL", runs.runs().get(59).floor);
    }

    /** Claimed, expired or pushed out where the mod didn't see it. Vesuvius can't say that of a dungeon run. */
    @Test
    void vesuviusSettlesTheKuudraRunsAndLeavesTheOthers() {
        see(NOW, run(1, NOW), kuudra("Infernal", 2, false), run(3, NOW), kuudra("Hot", 4, false), kuudra("Basic", 6, false), run(8, NOW));
        assertEquals(6, runs.count());
        vesuvius(kuudra("Infernal", 1, false), kuudra("Infernal", 2, true), kuudra("Hot", 4, false));
        assertEquals(List.of("M7", "INFERNAL", "INFERNAL", "M7", "HOT", "M7"), runs.runs().stream().map(r -> r.floor).toList());
        assertEquals(5, runs.count());
        assertTrue(runs.complete());
        vesuvius();
        assertEquals(3, runs.count());
        assertEquals(0, known(true));
        assertEquals(3, known(false));
    }

    @Test
    void aFilteredOrLoadingListAtVesuviusRemovesNothing() {
        see(NOW, run(1, NOW), kuudra("Infernal", 2, false), kuudra("Hot", 4, false));
        runs.see(List.of(kuudra("Hot", 4, false)), 1, 1, true, true, NOW);
        assertEquals(3, runs.count());
        runs.see(List.of(kuudra("Infernal", 2, false)), 1, 2, false, true, NOW);
        assertEquals(3, runs.count());
    }

    @Test
    void vesuviusHasPagesToo() {
        List<CroesusEntry> all = new ArrayList<>(), kuudra = new ArrayList<>();
        for (int i = 1; i <= 50; i++) {
            CroesusEntry e = i % 5 == 0 ? run(i, NOW) : kuudra(i % 2 == 0 ? "Hot" : "Infernal", i, false);
            all.add(e);
            if (i % 5 != 0) kuudra.add(e);
        }
        runs.see(all.subList(0, 28), 1, 2, false, NOW);
        runs.see(all.subList(28, 50), 2, 2, false, NOW);
        assertEquals(50, runs.count());
        // One of each page was claimed and has run out since.
        kuudra.remove(35);
        kuudra.remove(5);
        runs.see(kuudra.subList(0, 28), 1, 2, false, true, NOW);
        assertEquals(49, runs.count());
        runs.see(kuudra.subList(28, 38), 2, 2, false, true, NOW);
        assertEquals(48, runs.count());
        assertEquals(10, known(false));
        assertTrue(runs.complete());
    }

    /** Finished in the same hour, so only the list's order tells which came first. */
    @Test
    void runsOfOneHourAreAddedOnce() {
        CroesusEntry[] page = {kuudra("Infernal", 2, false), kuudra("Hot", 2, false), kuudra("Basic", 2, false)};
        var first = vesuvius(page);
        assertFalse(runs.exact()); // he doesn't know the dungeon runs
        assertEquals(first, runs.runs());
        assertEquals(first, vesuvius(page));
        assertEquals(3, runs.count());
    }

    /** Far from the Dungeon Hub, its number may be days old. */
    @Test
    void vesuviusCorrectsWhatTheTabListSaidOnAnotherServer() {
        see(NOW, run(1, NOW), kuudra("Infernal", 2, false), kuudra("Hot", 4, false));
        runs.tab(5, NOW);
        runs.serverChanged();
        assertEquals(5, runs.count());
        // One of the two it had more of.
        vesuvius(kuudra("Infernal", 2, false), kuudra("Burning", 3, false), kuudra("Hot", 4, false));
        assertEquals(5, runs.count());
        // Claimed on another computer.
        vesuvius(kuudra("Infernal", 2, true), kuudra("Burning", 3, false));
        assertEquals(3, runs.count());
        // Two more than the one that is left of those.
        vesuvius(kuudra("Fiery", 0, false), kuudra("Fiery", 1, false), kuudra("Fiery", 1, false), kuudra("Infernal", 2, true), kuudra("Burning", 3, false));
        assertEquals(5, runs.count());
        // It had two fewer: the ones that Vesuvius then shows as claimed.
        runs.tab(3, NOW);
        runs.serverChanged();
        vesuvius(kuudra("Fiery", 0, false), kuudra("Fiery", 1, true), kuudra("Fiery", 1, true), kuudra("Infernal", 2, true), kuudra("Burning", 3, false));
        assertEquals(3, runs.count());
        assertEquals(3, runs.unclaimed());
        vesuvius(kuudra("Fiery", 0, true), kuudra("Fiery", 1, true), kuudra("Fiery", 1, true), kuudra("Infernal", 2, true), kuudra("Burning", 3, false));
        assertEquals(2, runs.count());
    }

    // ---- which run is which ----

    @Test
    void aRunIsFoundAgainAfterOthersWereAdded() {
        var first = see(NOW, run(1, NOW), run("Floor VI", 5, NOW), run(9, NOW));
        long later = NOW + 3 * HOUR;
        var second = see(later, run(0, later), run(4, later), run("Floor VI", 8, later, "Wood"), run(12, later));
        assertSame(first.get(0), second.get(1));
        assertSame(first.get(1), second.get(2));
        assertSame(first.get(2), second.get(3));
        assertFalse(first.contains(second.get(0)));
        assertEquals(CroesusReader.RunState.OPENED, first.get(1).state);
    }

    /** Three runs with one party in one hour look the same, but there are as many as before, so each is itself. */
    @Test
    void runsThatLookAlikeGoByTheirPlace() {
        var first = see(NOW, run(5, NOW), run(5, NOW), run(5, NOW));
        runs.open(first.get(1));
        assertTrue(runs.saw("M7", recomb("Bedrock", "2,000,000 Coins")));
        var again = see(NOW, run(5, NOW), run(5, NOW, "Wood"), run(5, NOW));
        assertEquals(first, again);
        assertEquals(1, again.get(1).chests.size());
    }

    /** With one more that the mod didn't see finished, any of them could be the run that was looked at. */
    @Test
    void aRunThatCouldBeAnotherIsForgottenNotGuessed() {
        var first = see(NOW, run(5, NOW), run(5, NOW));
        runs.open(first.get(1));
        runs.saw("M7", recomb("Bedrock", "2,000,000 Coins"));
        var again = see(NOW, run(5, NOW), run(5, NOW), run(5, NOW));
        assertTrue(again.stream().allMatch(r -> r.chests.isEmpty()));
        assertEquals(3, runs.unclaimed());
    }

    /** Runs of one party a few minutes apart look the same. The next page can be turned to, or a run clicked, before the first page counts as read. */
    @Test
    void aQuickTurnOfThePageMixesUpNoRuns() {
        int total = 40;
        List<CroesusRuns.Run> mine = new ArrayList<>();
        long now = NOW;
        for (int i = 0; i < total; i++) {
            now += 6 * 60_000;
            runs.finished("M7", 300, "S+", now);
            runs.saw("M7", recomb("Bedrock", i + 1 + ",000,000 Coins"));
            mine.add(0, runs.open());
        }
        List<Long> ends = mine.stream().map(r -> r.to).toList();
        now += 10 * 60_000;
        runs.tab(total, now);
        runs.see(alike(ends.subList(0, 28), now), 1, 2, false, now);
        runs.see(alike(ends.subList(28, total), now), 2, 2, false, now);
        assertEquals(mine, runs.runs());

        for (boolean clicked : new boolean[]{false, true}) {
            now += HOUR / 4; // another visit
            runs.serverChanged();
            runs.tab(total, now);
            List<CroesusEntry> first = alike(ends.subList(0, 28), now), second = alike(ends.subList(28, total), now);
            if (clicked) assertEquals(mine.subList(0, 28), runs.seeEarly(first, 1, 2, false, false, now));
            assertEquals(mine.subList(28, total), runs.guess(second, 2, 2, false, false, now));
            assertEquals(mine.subList(28, total), runs.see(second, 2, 2, false, now));
            assertEquals(mine, runs.runs());
            for (int i = 0; i < total; i++) assertEquals((total - i) * 1e6, mine.get(i).chests.get("Bedrock").shownCost());
            assertTrue(runs.complete());
        }

        // With one that the mod missed they can't be told apart, and then none keeps what may be another's.
        now += HOUR / 4;
        runs.serverChanged();
        runs.tab(total + 1, now);
        List<Long> more = new ArrayList<>(ends);
        more.add(0, now + 72 * HOUR);
        assertTrue(runs.see(alike(more.subList(28, total + 1), now), 2, 2, false, now).stream().allMatch(r -> r.chests.isEmpty()));
    }

    /** What left a few blank ones at the end of the first page: a run was clicked before the page counted as read, and the tab list hadn't said how many there are. */
    @Test
    void aQuickClickForgetsNothingOfTheRunsAfterIt() {
        int total = 60;
        List<CroesusRuns.Run> mine = new ArrayList<>();
        long now = NOW;
        for (int i = 0; i < total; i++) {
            now += 6 * 60_000;
            runs.finished("M5", 300, "S+", now);
            runs.saw("M5", recomb("Bedrock", i + 1 + ",000,000 Coins"));
            mine.add(0, runs.open());
        }
        List<CroesusEntry> page = new ArrayList<>();
        now += HOUR / 4;
        for (CroesusRuns.Run r : mine.subList(0, 28)) page.add(run("Floor V", (int) (71 - (r.to - now) / HOUR), now));
        assertEquals(mine.subList(0, 28), runs.seeEarly(page, 1, 3, false, false, now));
        assertTrue(mine.stream().allMatch(r -> r.chests.size() == 1));
        // With a filter the last one can be any of several. It gets nobody else's chests, and the known ones keep theirs.
        assertTrue(runs.seeEarly(page, 1, 3, true, false, now).get(27).chests.isEmpty());
        assertEquals(mine, runs.runs());
        assertTrue(mine.stream().allMatch(r -> r.chests.size() == 1));
        // Whoever looks again gets the same one, and only once a chest of it is opened none of those around it keeps its own.
        CroesusRuns.Run either = runs.seeEarly(page, 1, 3, true, false, now).get(27);
        assertSame(either, runs.seeEarly(page, 1, 3, true, false, now).get(27));
        runs.open(either);
        runs.bought("Bedrock");
        assertEquals(1, mine.stream().filter(r -> r.opened.equals(List.of("Bedrock"))).count());
        assertEquals(1, mine.get(0).chests.size());
        assertTrue(mine.get(27).chests.isEmpty());
        assertEquals(1, mine.get(59).chests.size());
    }

    /** Of runs that look the same the page's gets nothing that may be another's, neither chests nor a time that would mislead later. */
    @Test
    void aRunThatCouldBeEitherOfTwoStartsAnew() {
        runs.finished("M7", 300, "S+", NOW);
        runs.saw("M7", recomb("Bedrock", "2,000,000 Coins"));
        long now = NOW + 10 * 60_000;
        // One of them was done without the mod, and nothing says which.
        List<CroesusRuns.Run> seen = see(now, run(0, now), run(0, now));
        assertEquals(2, runs.unclaimed());
        for (CroesusRuns.Run r : seen) {
            assertTrue(r.chests.isEmpty());
            assertEquals(HOUR, r.to - r.from);
            assertNull(r.grade);
        }
    }

    /** After a reroll only the loot of that one chest is unknown, and not for long. */
    @Test
    void aRerollLeavesTheOtherChestsKnown() {
        CroesusRuns.Run run = see(NOW, run(5, NOW)).get(0);
        runs.open(run);
        for (String chest : List.of("Bedrock", "Obsidian", "Emerald")) runs.saw("M7", recomb(chest, "2,000,000 Coins"));
        runs.saw(null, recomb("Bedrock", "2,000,000 Coins"));
        // Closed before the chat said that it is rerolled.
        runs.rerolled(null);
        assertEquals(Set.of("Obsidian", "Emerald"), run.chests.keySet());
        assertFalse(run.allSeen());
        ChestReading before = recomb("Bedrock", "2,000,000 Coins");
        runs.saw(null, before);
        assertFalse(run.allSeen(), "It can still be the old loot");
        runs.saw(null, new ChestReading(before.title(), before.items(), before.shownCost(), false, true, true, false, List.of()));
        assertTrue(run.allSeen());

        // Or it is claimed right away.
        runs.rerolled("Bedrock");
        runs.bought("Bedrock");
        assertTrue(run.allSeen());
        assertEquals(Set.of("Obsidian", "Emerald"), run.chests.keySet());
    }

    /** At the end of a run its chests are looked at one by one. */
    @Test
    void allChestsOneByOneAreAsGoodAsTheMenu() {
        runs.finished("M7", 300, "S+", NOW);
        CroesusRuns.Run run = runs.open();
        for (String chest : List.of("Wood", "Gold", "Diamond", "Emerald", "Obsidian")) {
            runs.saw(null, recomb(chest, "1,000,000 Coins"));
            assertFalse(run.allSeen());
        }
        runs.saw(null, recomb("Bedrock", "2,000,000 Coins"));
        assertTrue(run.allSeen());
    }

    /** One run that the mod missed moves all others down by one. Where the hours show that, they are still the same runs. */
    @Test
    void oneMissedRunDoesNotMakeAllOthersUnknown() {
        List<CroesusRuns.Run> mine = new ArrayList<>();
        long now = NOW;
        for (int i = 0; i < 40; i++) {
            now += HOUR;
            runs.finished("M5", 300, "S+", now);
            runs.saw("M5", recomb("Bedrock", i + 1 + ",000,000 Coins"));
            mine.add(0, runs.open());
        }
        now += HOUR + HOUR / 2;
        List<CroesusEntry> page = new ArrayList<>(List.of(run("Floor V", 0, now)));
        for (CroesusRuns.Run r : mine.subList(0, 27)) page.add(run("Floor V", (int) (71 - (r.to - now) / HOUR), now));
        List<CroesusRuns.Run> seen = runs.see(page, 1, 2, false, now);
        assertEquals(mine.subList(0, 27), seen.subList(1, 28));
        assertTrue(mine.stream().allMatch(r -> r.chests.size() == 1));
        assertTrue(seen.get(0).chests.isEmpty());
    }

    /** What the list shows of runs of one floor and party that expire then. */
    private static List<CroesusEntry> alike(List<Long> ends, long now) {
        return ends.stream().map(end -> run((int) (71 - (end - now) / HOUR), now)).toList();
    }

    /** The first of two pages can hide that every run moved down a place, when they are all alike. */
    @Test
    void aFirstPageOfLikeRunsCanBeShifted() {
        List<CroesusEntry> all = new ArrayList<>();
        for (int i = 0; i < 40; i++) all.add(run(5, NOW));
        var first = runs.see(all.subList(0, 28), 1, 2, false, NOW);
        runs.see(all.subList(28, 40), 2, 2, false, NOW);
        assertTrue(runs.complete());
        runs.open(first.get(1));
        runs.saw("M7", recomb("Bedrock", "2,000,000 Coins"));
        // Going back to it during the same visit moves nothing.
        assertEquals(1, runs.see(all.subList(0, 28), 1, 2, false, NOW + 1000).get(1).chests.size());
        long later = NOW + HOUR / 4;
        assertTrue(runs.see(all.subList(0, 28), 1, 2, false, later).get(1).chests.isEmpty());
        assertFalse(runs.complete());
        runs.see(all.subList(28, 40), 2, 2, false, later);
        assertEquals(40, runs.unclaimed());
        assertTrue(runs.complete());
    }

    @Test
    void aFinishedRunIsTheOneTheListThenShows() {
        runs.finished("M7", 300, "S+", NOW);
        CroesusRuns.Run mine = runs.runs().get(0);
        runs.saw(null, recomb("Obsidian", "1,000,000 Coins"));
        runs.bought("Bedrock");
        var seen = see(NOW + HOUR, run(1, NOW + HOUR, "Bedrock"));
        assertSame(mine, seen.get(0));
        assertEquals(List.of("Obsidian"), List.copyOf(mine.chests.keySet()));
        // One of another floor is another run.
        assertNotSame(mine, see(NOW + HOUR, run("Floor VI", 1, NOW + HOUR)).get(0));
    }

    /** The same floor and party again at once, on whatever server: each run keeps its own chests, and what is claimed later goes to neither. */
    @Test
    void aRunRightAfterAnotherIsItsOwn() {
        runs.finished("M7", 300, "S+", NOW);
        CroesusRuns.Run first = runs.open();
        runs.saw(null, recomb("Obsidian", "1,000,000 Coins"));
        runs.bought("Bedrock");
        runs.serverChanged();
        assertFalse(runs.saw(null, recomb("Bedrock", "2,000,000 Coins")));
        runs.bought("Obsidian");
        runs.rerolled("Obsidian");
        assertEquals(List.of("Bedrock"), first.opened);
        assertFalse(first.rerolled);

        long end = NOW + 4 * 60_000;
        runs.finished("M7", 280, "S", end);
        CroesusRuns.Run second = runs.open();
        assertTrue(second.chests.isEmpty());
        runs.serverChanged();
        long later = end + 60_000;
        assertEquals(List.of(second, first), see(later, run(0, later), run(0, later, "Bedrock")));
        assertEquals("S", second.grade);
        assertEquals("S+", first.grade);
        assertEquals(List.of("Obsidian"), List.copyOf(first.chests.keySet()));
    }

    /** Three pages with claimed, half claimed and unclaimed runs, before and after a new one pushes each a place down. */
    @Test
    void runsKeepTheirChestsAcrossPages() {
        long later = NOW + HOUR;
        List<CroesusEntry> before = new ArrayList<>(), after = new ArrayList<>(List.of(run(0, later)));
        for (int i = 0; i < 59; i++) {
            String[] opened = i % 3 == 0 ? new String[0] : i % 3 == 1 ? new String[]{"Wood"} : new String[]{"Wood", "Gold"};
            before.add(run(i, NOW, opened));
            after.add(run(i + 1, later, opened));
        }
        List<CroesusRuns.Run> known = new ArrayList<>();
        for (int p = 0; p < 3; p++) known.addAll(runs.see(before.subList(p * 28, Math.min(59, p * 28 + 28)), p + 1, 3, false, NOW));
        for (int i : new int[]{0, 27, 28, 55, 57}) {
            runs.open(known.get(i));
            runs.saw("M7", recomb("Bedrock", i + 1 + ",000,000 Coins"));
        }
        runs.serverChanged();
        runs.finished("M7", 300, "S+", later);
        List<CroesusRuns.Run> now = new ArrayList<>();
        for (int p = 0; p < 3; p++) now.addAll(runs.see(after.subList(p * 28, Math.min(60, p * 28 + 28)), p + 1, 3, false, later));
        assertEquals(known, now.subList(1, 60));
        for (int i : new int[]{0, 27, 28, 55, 57}) assertEquals((i + 1) * 1e6, known.get(i).chests.get("Bedrock").shownCost());
        assertTrue(runs.complete());
        assertEquals(21, runs.unclaimed());
        // Croesus keeps them for three days, not two.
        assertTrue(runs.runs().contains(known.get(55)));
        runs.prune(later + 20 * HOUR);
        assertFalse(runs.runs().contains(known.get(55)));
        assertTrue(runs.runs().contains(known.get(28)));
    }

    // ---- worth a key ----

    private CroesusRuns.Run claimed() {
        s.countEssence = false;
        s.manualPrices.put("RECOMBOBULATOR_3000", 10_000_000.0);
        s.manualPrices.put("DUNGEON_CHEST_KEY", 1_000_000.0);
        CroesusRuns.Run run = see(NOW, run(5, NOW)).get(0);
        runs.open(run);
        runs.saw("M7", recomb("Bedrock", "2,000,000 Coins"));
        runs.saw("M7", recomb("Obsidian", "4,000,000 Coins"));
        assertFalse(worthKey(run)); // the first chest takes no key
        runs.bought("Bedrock");
        return run;
    }

    @Test
    void aClaimedRunIsWorthAKeyWhenItsNextChestPaysForIt() {
        CroesusRuns.Run run = claimed();
        // By what the run's menu says.
        var menu = CroesusProfits.of("M7", List.of(new CroesusProfits.Seen(0, CroesusReader.chest("Bedrock", List.of("Already opened!"))),
                new CroesusProfits.Seen(1, recomb("Obsidian", "4,000,000 Coins"))), s, prices, t -> false, t -> false, t -> false);
        double profit = menu.best().profit();
        assertEquals("Obsidian", menu.best().chest());
        assertTrue(CroesusRuns.tags(run).contains("RECOMBOBULATOR_3000"));

        s.keyMinProfit = profit;
        assertTrue(worthKey(run));
        s.keyMinProfit = profit + 1;
        assertFalse(worthKey(run));
        s.keyMinProfit = 0;
        s.manualPrices.put("DUNGEON_CHEST_KEY", 9_000_000.0);
        assertFalse(worthKey(run));
        s.manualPrices.remove("DUNGEON_CHEST_KEY");
        assertFalse(worthKey(run)); // no price
        s.manualPrices.put("DUNGEON_CHEST_KEY", 1_000_000.0);
        assertEquals(CroesusRuns.Second.UNKNOWN, CroesusRuns.second(run, s, prices, t -> false, t -> false, t -> true)); // still being checked
        runs.bought("Obsidian");
        assertFalse(worthKey(run));
        assertEquals(CroesusReader.RunState.DONE, run.state);
    }

    /** It has no colour of its own in the list then, because it may be done or not. */
    @Test
    void aSecondChestIsOnlyRuledOutOnceAllIsKnown() {
        CroesusRuns.Run run = claimed();
        s.keyMinProfit = 1e9;
        assertEquals(CroesusRuns.Second.NOT_WORTH_KEY, second(run));
        s.manualPrices.remove("DUNGEON_CHEST_KEY");
        assertEquals(CroesusRuns.Second.UNKNOWN, second(run));
        s.manualPrices.put("DUNGEON_CHEST_KEY", 1_000_000.0);
        s.manualPrices.remove("RECOMBOBULATOR_3000");
        assertEquals(CroesusRuns.Second.UNKNOWN, CroesusRuns.second(run, s, prices, "RECOMBOBULATOR_3000"::equals, t -> false, t -> false));
        assertEquals(CroesusRuns.Second.UNKNOWN, CroesusRuns.second(run, s, prices, t -> false, "RECOMBOBULATOR_3000"::equals, t -> false));
        assertEquals(CroesusRuns.Second.UNKNOWN, second(run), "nobody sells it, so it may be worth anything");
        s.manualPrices.put("RECOMBOBULATOR_3000", 10_000_000.0);

        // Chests that were only opened one by one say nothing about the others, until the run's menu lists all.
        run.chests.clear();
        assertEquals(CroesusRuns.Second.UNKNOWN, second(run));
        assertTrue(runs.saw(null, recomb("Obsidian", "4,000,000 Coins")));
        assertTrue(runs.saw(null, recomb("Emerald", "1,000,000 Coins")));
        assertEquals(CroesusRuns.Second.UNKNOWN, second(run));
        assertTrue(runs.saw("M7", recomb("Obsidian", "4,000,000 Coins")));
        assertFalse(runs.saw(null, recomb("Emerald", "1,000,000 Coins")));
        assertEquals(CroesusRuns.Second.NOT_WORTH_KEY, second(run));
        s.keyMinProfit = 0;
        assertEquals(CroesusRuns.Second.WORTH_KEY, second(run));
    }

    /** Warped out between the feather and the new loot, nobody knows what that chest holds now, and the others say nothing about it. */
    @Test
    void aRerollWhoseLootWasNotSeenIsNotRuledOut() {
        CroesusRuns.Run run = claimed();
        s.keyMinProfit = 1e9;
        assertEquals(CroesusRuns.Second.NOT_WORTH_KEY, second(run));
        runs.saw("M7", recomb("Emerald", "1,000,000 Coins"));
        runs.rerolled("Obsidian");
        assertEquals(CroesusRuns.Second.UNKNOWN, second(run));
        // One of the others says nothing about it, but the run's menu lists all again.
        runs.saw(null, recomb("Emerald", "1,000,000 Coins"));
        assertEquals(CroesusRuns.Second.UNKNOWN, second(run));
        runs.saw("M7", recomb("Obsidian", "4,000,000 Coins"));
        assertEquals(CroesusRuns.Second.NOT_WORTH_KEY, second(run));
    }

    // ---- before a page counts as read ----

    private List<CroesusRuns.Run> guess(long now, CroesusEntry... page) {
        return runs.guess(List.of(page), 1, 1, false, false, now);
    }

    /** The colours go by these at once, and what the list then says of the same runs has to agree with them. */
    @Test
    void aPageIsGuessedAsItIsReadLater() {
        var first = see(NOW, run(3, NOW), run(5, NOW, "Wood"), run("Floor V", 9, NOW));
        runs.open(first.get(1));
        runs.saw("M7", recomb("Obsidian", "4,000,000 Coins"));
        CroesusEntry[] page = {run(3, NOW), run(5, NOW, "Wood"), run("Floor V", 9, NOW)};
        assertEquals(first, guess(NOW, page));
        assertEquals(first, see(NOW, page));
        // Guessing alone changes nothing, whatever it is asked.
        guess(NOW, run(5, NOW, "Wood"));
        guess(NOW, run(40, NOW), run(41, NOW));
        assertEquals(first, runs.runs());
        assertEquals(1, first.get(1).chests.size());
    }

    /** A run that could be another one gets no colour of either, and neither does one that the list says something new about. */
    @Test
    void onlyACertainRunIsGuessed() {
        var first = see(NOW, run(5, NOW), run(5, NOW));
        assertEquals(first, guess(NOW, run(5, NOW), run(5, NOW)));
        // One more than are known: any of them can be the new one.
        for (CroesusRuns.Run r : guess(NOW, run(5, NOW), run(5, NOW), run(5, NOW))) assertNull(r);
        // Claimed where the mod didn't see it.
        var claimed = guess(NOW, run(5, NOW, "Wood"), run(5, NOW));
        assertNull(claimed.get(0));
        assertSame(first.get(1), claimed.get(1));
        assertNull(guess(NOW, run("Floor V", 9, NOW)).get(0));
    }

    /** While a page turns, its runs are those of the next page, not the ones in the same slots before. */
    @Test
    void theRunsOfTheNextPageAreGuessedToo() {
        List<CroesusEntry> all = hourly(0, 40);
        var first = runs.see(all.subList(0, 28), 1, 2, false, NOW);
        var second = runs.see(all.subList(28, 40), 2, 2, false, NOW);
        assertEquals(first, runs.guess(all.subList(0, 28), 1, 2, false, false, NOW));
        assertEquals(second, runs.guess(all.subList(28, 40), 2, 2, false, false, NOW));
        // Half of the last page is there.
        assertEquals(second.subList(0, 5), runs.guess(all.subList(28, 33), 2, 2, false, false, NOW));
        assertTrue(runs.complete());
        assertEquals(40, runs.runs().size());
    }

    @Test
    void aPageIsWholeWithAllTheRunsThatItMustHave() {
        List<CroesusEntry> all = hourly(0, 40);
        assertTrue(runs.listsAll(1, 1, 1, false, NOW), "nothing is known of any others");
        runs.see(all.subList(0, 28), 1, 2, false, NOW);
        runs.see(all.subList(28, 40), 2, 2, false, NOW);
        assertFalse(runs.listsAll(27, 1, 2, false, NOW));
        assertTrue(runs.listsAll(28, 1, 2, false, NOW));
        assertFalse(runs.listsAll(11, 2, 2, false, NOW));
        assertTrue(runs.listsAll(12, 2, 2, false, NOW));
        // Vesuvius has none of these.
        assertTrue(runs.listsAll(1, 1, 1, true, NOW));
        runs.finished("INFERNAL", null, null, NOW);
        runs.finished("INFERNAL", null, null, NOW);
        assertFalse(runs.listsAll(1, 1, 1, true, NOW));
        assertTrue(runs.listsAll(2, 1, 1, true, NOW));
    }

    @Test
    void theMinimumAlsoDecidesTheGreenSlots() {
        s.countEssence = false;
        s.manualPrices.put("RECOMBOBULATOR_3000", 10_000_000.0);
        s.manualPrices.put("DUNGEON_CHEST_KEY", 1_000_000.0);
        List<CroesusProfits.Seen> chests = List.of(new CroesusProfits.Seen(0, recomb("Bedrock", "2,000,000 Coins")), new CroesusProfits.Seen(1, recomb("Obsidian", "4,000,000 Coins")));
        var menu = CroesusProfits.of("M7", chests, s, prices, t -> false, t -> false, t -> false);
        double afterKey = menu.second().profit() - 1_000_000;
        s.keyMinProfit = afterKey;
        assertNotNull(CroesusProfits.of("M7", chests, s, prices, t -> false, t -> false, t -> false).second());
        s.keyMinProfit = afterKey + 1;
        menu = CroesusProfits.of("M7", chests, s, prices, t -> false, t -> false, t -> false);
        assertNull(menu.second());
        assertEquals("Bedrock", menu.best().chest()); // the first takes no key
    }

    @Test
    void aRerollReplacesWhatWasSeen() {
        CroesusRuns.Run run = claimed();
        runs.rerolled("Obsidian");
        assertFalse(worthKey(run));
        runs.saw(null, recomb("Obsidian", "4,000,000 Coins"));
        assertTrue(worthKey(run));
        // This one the mod saw, so the feather in the list is no news.
        List<String> lore = List.of("Floor VII", "Opened Chest: Bedrock");
        see(NOW, CroesusEntry.read("Master Mode The Catacombs", lore, true, NOW));
        assertTrue(worthKey(run));
        // Without having seen it, any chest may have changed.
        run.rerolled = false;
        see(NOW, CroesusEntry.read("Master Mode The Catacombs", lore, true, NOW));
        assertFalse(worthKey(run));
    }

    @Test
    void aChestOfAnotherFloorIsNotTheRuns() {
        CroesusRuns.Run run = see(NOW, run(5, NOW)).get(0);
        assertFalse(runs.saw("M7", recomb("Bedrock", "FREE"))); // none is open
        runs.open(run);
        assertFalse(runs.saw("F6", recomb("Bedrock", "FREE")));
        assertTrue(runs.saw("M7", recomb("Bedrock", "FREE")));
        assertFalse(runs.saw("M7", recomb("Bedrock", "FREE"))); // no news
    }

    @Test
    void itSurvivesASaveAndADamagedFile() {
        CroesusRuns.Run run = claimed();
        var gson = new com.google.gson.Gson();
        CroesusRuns loaded = gson.fromJson(gson.toJson(runs), CroesusRuns.class).normalise();
        assertTrue(loaded.complete());
        assertTrue(worthKey(run) && worthKey(loaded.runs().get(0)));
        loaded.see(List.of(run(5, NOW, "Bedrock")), 1, 1, false, NOW);
        assertTrue(worthKey(loaded.runs().get(0)));
        CroesusRuns odd = gson.fromJson("{\"runs\":[null,{\"chests\":{\"Wood\":{}}}]}", CroesusRuns.class).normalise();
        assertEquals(1, odd.runs().size());
        assertTrue(odd.runs().get(0).chests.isEmpty());
        assertEquals(0, gson.fromJson("{\"runs\":null}", CroesusRuns.class).normalise().unclaimed());
    }
}
