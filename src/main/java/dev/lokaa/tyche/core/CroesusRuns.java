package dev.lokaa.tyche.core;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.Predicate;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * The runs Croesus holds for you, newest first as in his list, with the chests of those whose menu you opened. He keeps
 * {@link #LIMIT} of them for three days, dungeon and Kuudra runs together. Vesuvius lists the Kuudra ones of the same runs.
 *
 * <p>No run has an id, so a run in his list is found again by its floor, party, expiry time and place among the others. Where two
 * could be the same one, what was in their chests is forgotten rather than guessed.
 */
public final class CroesusRuns {

    public static final int LIMIT = 60;
    /** Runs on a full page of his list. */
    public static final int PAGE = 28;
    /** From this place in the list on, a run whose chests are unclaimed is about to be pushed out. */
    public static final int NEAR_LIMIT = 55;
    /** Once this little time is left for the oldest unclaimed run, it is time to go and claim it. */
    public static final long EXPIRES_SOON = 12 * 3_600_000L;
    private static final long GRACE = 2 * 60_000;
    /** Turning pages takes less than this. After it, runs may have moved to other pages. */
    private static final long VISIT = 5 * 60_000;

    /** A run and what is known about it. The fields are saved. */
    public static final class Run {
        /** "M7", "E", a Kuudra tier's id, {@link CroesusEntry#KUUDRA} without its tier, or null. */
        public String floor;
        /** The party as the list names it, or null when the run wasn't seen there yet. */
        public String players;
        /** Between which times it expires. The list only names whole hours or so. */
        public long from, to;
        public CroesusReader.RunState state = CroesusReader.RunState.UNOPENED;
        public boolean rerolled = false;
        /** What it scored, or null when the mod didn't see that or can't tell which run did. Only S+ makes the chests better. */
        public String grade;
        /** The number of points behind that, or null. */
        public Integer score;
        /** The chest that was, or null when it isn't known which. */
        public String rerolledChest;
        /** For the {@link ChestLog} only: the meter's drop and how full it was in percent as the run ended, and the chests that are written down. */
        String meter;
        List<String> logged;
        /** Names of its opened chests, as far as known. */
        public List<String> opened = new ArrayList<>();
        /** What its unopened chests held when last seen, by name. */
        public Map<String, ChestReading> chests = new LinkedHashMap<>();
        /** Whether there may be others, or other loot, because these were looked at one by one and the run's menu wasn't, or not since a reroll. */
        public boolean partly = false;

        private long middle() {
            return from / 2 + to / 2;
        }
    }

    private List<Run> runs = new ArrayList<>();
    /** Whether these are all the runs he has, and not only those on the pages that were looked at. */
    private boolean complete = false;

    /** Unclaimed runs the tab list counts and {@link #runs} doesn't have, below 0 for ones that were claimed elsewhere. */
    private int extra = 0;
    /** Whether the count comes from the tab list and is kept up from there, and when that was read. */
    private boolean byTab = false;
    private long tabAt = 0;
    /** The number last read in the tab list since the server changed. */
    private transient Integer tab = null;

    /** The runs of each page seen since the list last changed, and out of how many pages. */
    private transient Map<Integer, List<Run>> pagesSeen = new HashMap<>();
    private transient int pages = 0;
    private transient long lastLook = 0;
    /** The run whose chests are being opened, or null. */
    private transient Run open = null;

    /** Puts a loaded file in order. */
    public CroesusRuns normalise() {
        if (runs == null) runs = new ArrayList<>();
        runs.removeIf(Objects::isNull);
        for (Run r : runs) {
            if (r.state == null) r.state = CroesusReader.RunState.UNOPENED;
            if (r.opened == null) r.opened = new ArrayList<>();
            if (r.chests == null) r.chests = new LinkedHashMap<>();
            r.chests.values().removeIf(c -> c == null || c.title() == null || c.items() == null || c.items().stream().anyMatch(i -> i == null || i.name() == null || i.lore() == null));
        }
        return this;
    }

    // ---- what happens ----

    /**
     * A run was finished with the mod watching. Croesus puts it first.
     *
     * @param floor as in {@link Run#floor}
     * @param score its points and their grade, or null for Kuudra
     */
    public void finished(String floor, Integer score, String grade, long now) {
        prune(now);
        Run r = new Run();
        r.floor = floor;
        r.score = score;
        r.grade = grade;
        r.from = now + CroesusEntry.KEPT - GRACE;
        r.to = now + CroesusEntry.KEPT + GRACE;
        runs.add(0, r);
        cut();
        pagesSeen.clear();
        open = r;
    }

    /** The run whose chests are being opened, or null. */
    public Run open() {
        return open;
    }

    /** The chests of this run of the list come next, or with null of none. */
    public void open(Run run) {
        open = run;
    }

    /** A chest of the open run was claimed. */
    public void bought(String chest) {
        if (open == null) return;
        if (open.opened.contains(chest)) return;
        open.opened.add(chest);
        // The list may not have named the first one.
        open.state = CroesusEntry.isKuudra(open.floor) || open.state != CroesusReader.RunState.UNOPENED ? CroesusReader.RunState.DONE : CroesusReader.RunState.OPENED;
        open.chests.remove(chest);
        if (open.state == CroesusReader.RunState.DONE) open.chests.clear();
    }

    /** A chest of the open run was rerolled. Without knowing which, none of them can be trusted. */
    public void rerolled(String chest) {
        if (open == null) return;
        open.rerolled = true;
        open.rerolledChest = chest;
        // What it holds now is only sure once the run's menu is seen again, which a warp can prevent.
        open.partly = true;
        if (chest == null) open.chests.clear();
        else open.chests.keySet().removeAll(List.of(chest, chest + " Chest")); // Kuudra's have the longer name
    }

    /**
     * Remembers what a chest of the open run holds. Returns whether that is news.
     *
     * @param floor the floor or Kuudra tier by the run's menu, which lists all its chests, or null for a chest that is open itself
     */
    public boolean saw(String floor, ChestReading chest) {
        if (open == null) return false;
        // The list may not have named the tier.
        if (CroesusEntry.KUUDRA.equals(open.floor) && CroesusEntry.isKuudra(floor)) open.floor = floor;
        if (floor != null && open.floor != null && !floor.equals(open.floor)) return false;
        if (TrackerText.isKuudraChest(chest.title()) && !CroesusEntry.isKuudra(open.floor)) return false;
        if (open.state == CroesusReader.RunState.DONE || chest.alreadyOpened() || chest.items().isEmpty() || open.opened.contains(chest.title())) return false;
        // Books without an id have their enchantment in the lore. Nothing else there matters.
        List<ChestReading.ChestItem> items = chest.items().stream().map(i -> new ChestReading.ChestItem(i.skyblockId(), i.name(),
                i.skyblockId() == null && i.name().contains("Enchanted Book") ? List.copyOf(i.lore()) : List.of(), i.count(), i.stars())).toList();
        // Only the open chest says that the meter's drop is locked in, not the run's menu.
        ChestReading last = open.chests.get(chest.title());
        boolean locked = chest.meterLocked() || last != null && last.meterLocked();
        ChestReading kept = new ChestReading(chest.title(), items, chest.shownCost(), false, false, false, false, List.of(), locked);
        boolean partly = floor == null && (open.partly || open.chests.isEmpty()), news = partly != open.partly;
        open.partly = partly;
        return !kept.equals(open.chests.put(chest.title(), kept)) || news;
    }

    /** A page that may not be all there yet. What it lists is found or added, and like with a filter nothing that it lacks is forgotten. */
    public List<Run> seeEarly(List<CroesusEntry> listed, int page, int of, boolean kuudra, long now) {
        return see(listed, page, of, true, kuudra, now);
    }

    /** A page of Croesus's list. The parameters are those of the longer one. */
    public List<Run> see(List<CroesusEntry> listed, int page, int of, boolean filtered, long now) {
        return see(listed, page, of, filtered, false, now);
    }

    /**
     * A page of his list, or of Vesuvius's.
     *
     * @param listed   its runs in order; none only when the list says it is empty
     * @param page     which page, from 1
     * @param of       how many there are
     * @param filtered whether a filter leaves some runs out
     * @param kuudra   whether it is Vesuvius's, which has every Kuudra run and no other
     * @return the run behind each of {@code listed}
     */
    public List<Run> see(List<CroesusEntry> listed, int page, int of, boolean filtered, boolean kuudra, long now) {
        prune(now);
        Set<Run> unclaimed = unopened();
        int count = count();
        if (!kuudra) {
            pagesSeen = sameVisit(of, now);
            pages = of;
            lastLook = now;
        }
        int n = listed.size();
        Pairs pairs = pair(listed, page, of, filtered, kuudra, pagesSeen);
        boolean arrived = pairs.arrived(), partial = pairs.partial(), shifted = pairs.shifted();
        int[][] match = pairs.match();
        int first = pairs.first();
        forgetGrades(listed, match, shifted);

        List<Run> out = new ArrayList<>();
        Set<Run> unsure = new HashSet<>();
        for (int i = 0; i < n; i++) {
            int a = match[0][i], b = match[1][i];
            if (a != b || shifted) {
                if (a >= 0) unsure.add(runs.get(a));
                if (b >= 0) unsure.add(runs.get(b));
            }
            Run r = a >= 0 ? runs.get(a) : new Run();
            if (a != b || shifted) unsure.add(r);
            update(r, listed.get(i), a < 0);
            out.add(r);
        }
        for (Run r : unsure) r.chests.clear();
        // None of them may be written down twice, so each has what any of them has.
        Set<String> logged = new TreeSet<>();
        for (Run r : unsure) if (r.logged != null) logged.addAll(r.logged);
        if (!logged.isEmpty()) for (Run r : unsure) r.logged = new ArrayList<>(logged);

        if (partial) {
            // Vesuvius says nothing about the dungeon runs, but a Kuudra run that he doesn't have is gone.
            if (arrived) dropKuudra(out, match[0], page, of);
            insert(out);
        } else {
            replace(out, match[0], first, page, of);
        }
        int found = count(match[0]);
        if (!partial) {
            if (page == 1 && found < n) pagesSeen.clear(); // new runs moved the others to other pages
            pagesSeen.put(page, out);
            // One between two pages could be on either, until both were read.
            if (pagesSeen.size() >= of) {
                Set<Run> his = pagesSeen.values().stream().flatMap(List::stream).collect(Collectors.toSet());
                runs.removeIf(r -> !his.contains(r));
            }
        }
        cut();

        if (!partial) {
            if (shifted && pagesSeen.size() < of) complete = false;
            else if (pagesSeen.size() >= of) complete = true;
            else if (page == 1 ? found == 0 : found < n) complete = false; // some between the pages are missing
            if (runs.size() <= (of - 1) * PAGE || runs.size() > Math.max(1, of) * PAGE) complete = n == 0 && of <= 1;
        }
        if (!partial && pagesSeen.size() >= of) {
            // His whole list was just read, so it is the truth.
            byTab = false;
            extra = 0;
        } else if (byTab) {
            if (tab != null) {
                // The tab list has counted these runs already.
                extra = count - unclaimed();
            } else {
                // It was read on another server, maybe days ago. What wasn't known is among those it had more of, and what is
                // claimed by now among those it had fewer of. Any beyond that came or went since.
                Set<Run> still = unopened();
                if (extra > 0) extra = Math.max(0, extra - (int) still.stream().filter(r -> !unclaimed.contains(r)).count());
                else extra = Math.min(0, extra + (int) unclaimed.stream().filter(r -> !still.contains(r)).count());
            }
            // There are at least as many as on this page.
            extra = Math.max(extra, (int) out.stream().filter(r -> r.state == CroesusReader.RunState.UNOPENED).count() - unclaimed());
        }
        if (open != null && !runs.contains(open)) open = null;
        return out;
    }

    /** The pages that still count as read when a page out of so many is looked at now. */
    private Map<Integer, List<Run>> sameVisit(int of, long now) {
        return of != pages || now - lastLook > VISIT ? new HashMap<>() : pagesSeen;
    }

    /**
     * Which known runs a page lists.
     *
     * @param match   see {@link #align}
     * @param first   how many of the known runs are surely on earlier pages
     * @param arrived whether all of the page is there and no filter leaves runs out
     * @param partial whether it says nothing about the runs that it lacks
     * @param shifted there may be newer runs that aren't known, so that none on the page is certain
     */
    private record Pairs(int[][] match, int first, boolean arrived, boolean partial, boolean shifted) {
        /** The place of the known run that an entry surely is, or -1. */
        int sure(int entry) {
            return !shifted && match[0][entry] == match[1][entry] ? match[0][entry] : -1;
        }
    }

    /** Finds the runs of a page and changes nothing. The parameters are those of {@link #see}, and the pages that were read on this visit. */
    private Pairs pair(List<CroesusEntry> listed, int page, int of, boolean filtered, boolean kuudra, Map<Integer, List<Run>> seen) {
        // The tab list has as many unclaimed runs as are known, so there are none that the mod missed.
        boolean counted = tab != null && extra == 0;
        // A page before the last is full, or not all of it arrived yet.
        boolean arrived = !filtered && (page >= of || listed.size() >= PAGE);
        boolean partial = kuudra || !arrived;
        int before = (page - 1) * PAGE;
        // The page before it was just read, so its runs aren't on this one.
        int first = !partial && seen.containsKey(page - 1) ? Math.min(before, runs.size()) : 0;
        // New runs only ever push a run down.
        int[][] match = align(listed, first, partial ? Integer.MAX_VALUE : before);
        if (!partial) {
            int[][] loose = align(listed, first, Integer.MAX_VALUE);
            if (count(loose[0]) > count(match[0])) match = loose;
        }
        // On the first page of a visit others may be new too, with the known ones that many places further down.
        boolean shifted = !partial && page == 1 && of > 1 && !seen.containsKey(1) && !counted && shifts(listed);
        return new Pairs(match, first, arrived, partial, shifted);
    }

    /**
     * The runs that a page will turn out to list, for what is only shown until {@link #see} may read it. It changes nothing but that what has
     * expired is gone. Null stands for a run that isn't known, that could be another one, or of which the page says something new.
     * The parameters are those of {@link #see}.
     */
    public List<Run> guess(List<CroesusEntry> listed, int page, int of, boolean filtered, boolean kuudra, long now) {
        prune(now);
        Pairs pairs = pair(listed, page, of, filtered, kuudra, kuudra ? pagesSeen : sameVisit(of, now));
        List<Run> out = new ArrayList<>();
        for (int i = 0; i < listed.size(); i++) {
            CroesusEntry e = listed.get(i);
            Run r = pairs.sure(i) < 0 ? null : runs.get(pairs.sure(i));
            boolean news = r == null || e.state() != r.state || e.rerolled() && !r.rerolled || !r.opened.containsAll(e.opened());
            out.add(news ? null : r);
        }
        return out;
    }

    /**
     * Whether a page without a filter lists as many runs as it must have, so that none is still to come: a full page, or on the last one all that
     * are known. The parameters are those of {@link #see}.
     */
    public boolean listsAll(int listed, int page, int of, boolean kuudra, long now) {
        if (page < of) return listed >= PAGE;
        prune(now);
        long known = kuudra ? runs.stream().filter(r -> CroesusEntry.isKuudra(r.floor)).count() : runs.size();
        return (page - 1) * PAGE + listed >= known;
    }

    private static void update(Run r, CroesusEntry e, boolean fresh) {
        if (fresh || Math.max(r.from, e.from()) > Math.min(r.to, e.to())) {
            r.from = e.from();
            r.to = e.to();
        } else {
            r.from = Math.max(r.from, e.from());
            r.to = Math.min(r.to, e.to());
        }
        if (r.floor == null || CroesusEntry.KUUDRA.equals(r.floor) && e.floor() != null) r.floor = e.floor();
        if (e.players() != null) r.players = e.players();
        // Rerolled where the mod didn't see it, so one of the chests holds something else now.
        if (e.rerolled() && !r.rerolled) r.chests.clear();
        r.rerolled |= e.rerolled();
        r.state = e.state();
        for (String chest : e.opened()) if (!r.opened.contains(chest)) r.opened.add(chest);
        r.opened.forEach(r.chests::remove);
        if (r.state == CroesusReader.RunState.DONE) r.chests.clear();
    }

    /**
     * Where the known runs are that aren't on a page: 1 for one before it, -1 for one after it, 0 for nowhere, so they are gone.
     *
     * @param first how many of the known runs are surely on earlier pages
     */
    private int[] beside(List<Run> page, int[] match, int first, int number, int of) {
        int firstMatch = Integer.MAX_VALUE, lastMatch = -1;
        for (int m : match) {
            if (m < 0) continue;
            firstMatch = Math.min(firstMatch, m);
            lastMatch = Math.max(lastMatch, m);
        }
        int[] side = new int[runs.size()];
        for (int i = 0; i < side.length && !page.isEmpty(); i++) {
            Run r = runs.get(i);
            boolean isNewer = lastMatch >= 0 ? i < firstMatch : i < first || r.middle() > page.get(0).middle();
            boolean isOlder = lastMatch >= 0 ? i > lastMatch : r.middle() < page.get(page.size() - 1).middle();
            // Nothing comes before the first page or after the last.
            if (isNewer && number > 1) side[i] = 1;
            else if (isOlder && number < of) side[i] = -1;
        }
        return side;
    }

    /** Puts a page in the place of the runs that were known there. The parameters are those of {@link #beside}. */
    private void replace(List<Run> page, int[] match, int first, int number, int of) {
        int[] side = beside(page, match, first, number, of);
        Set<Run> listed = new HashSet<>(page);
        List<Run> newer = new ArrayList<>(), older = new ArrayList<>();
        for (int i = 0; i < side.length; i++) {
            if (side[i] != 0 && !listed.contains(runs.get(i))) (side[i] > 0 ? newer : older).add(runs.get(i));
        }
        List<Run> all = new ArrayList<>(newer);
        all.addAll(page);
        all.addAll(older);
        runs = all;
    }

    /** Removes the Kuudra runs that belong on a page of Vesuvius's list and aren't there. */
    private void dropKuudra(List<Run> page, int[] match, int number, int of) {
        int[] side = beside(page, match, 0, number, of);
        Set<Run> listed = new HashSet<>(page);
        List<Run> kept = new ArrayList<>();
        for (int i = 0; i < side.length; i++) {
            Run r = runs.get(i);
            if (side[i] != 0 || listed.contains(r) || !CroesusEntry.isKuudra(r.floor)) kept.add(r);
        }
        runs = kept;
    }

    /** Adds the runs of a page that weren't known, by their time and in the page's order. */
    private void insert(List<Run> page) {
        int at = 0;
        for (int i = 0; i < page.size(); i++) {
            Run r = page.get(i);
            int known = runs.indexOf(r);
            if (known < 0) {
                // The next one that is known comes after it.
                int end = page.subList(i + 1, page.size()).stream().mapToInt(runs::indexOf).filter(j -> j >= 0).findFirst().orElse(runs.size());
                while (at < end && runs.get(at).middle() > r.middle()) at++;
                runs.add(at, r);
                known = at;
            }
            at = known + 1;
        }
    }

    /** The oldest make room for new ones. */
    private void cut() {
        if (runs.size() > LIMIT) runs.subList(LIMIT, runs.size()).clear();
    }

    /** Removes what has surely expired. */
    public void prune(long now) {
        runs.removeIf(r -> r.to < now);
        // What the tab list counted has expired too by now. The runs since then are known.
        if (now - tabAt > CroesusEntry.KEPT) extra = 0;
        extra = Math.max(extra, -unclaimed());
    }

    // ---- which run is which ----

    private static int count(int[] match) {
        return (int) Arrays.stream(match).filter(m -> m >= 0).count();
    }

    /**
     * Pairs the entries with the known runs in the same order, as many as possible. Of all ways to do that it returns the one
     * with the newest runs and the one with the oldest: where they agree, the run is certain. -1 is a run that wasn't known.
     *
     * @param first  the newest run that may be on this page
     * @param before how many runs are on the pages before; none can have moved up
     */
    private int[][] align(List<CroesusEntry> listed, int first, int before) {
        int n = listed.size(), m = runs.size();
        boolean[][] fits = new boolean[n][m];
        for (int i = 0; i < n; i++) {
            for (int j = first; j < m; j++) fits[i][j] = (long) j <= (long) before + i && fits(listed.get(i), runs.get(j));
        }
        int[][] rest = new int[n + 1][m + 1], start = new int[n + 1][m + 1];
        for (int i = n - 1; i >= 0; i--) for (int j = m - 1; j >= 0; j--) {
            rest[i][j] = Math.max(Math.max(rest[i + 1][j], rest[i][j + 1]), fits[i][j] ? 1 + rest[i + 1][j + 1] : 0);
        }
        for (int i = 1; i <= n; i++) for (int j = 1; j <= m; j++) {
            start[i][j] = Math.max(Math.max(start[i - 1][j], start[i][j - 1]), fits[i - 1][j - 1] ? 1 + start[i - 1][j - 1] : 0);
        }
        int[] newest = new int[n], oldest = new int[n];
        Arrays.fill(newest, -1);
        Arrays.fill(oldest, -1);
        for (int i = 0, j = 0; i < n && j < m; ) {
            if (fits[i][j] && rest[i][j] == 1 + rest[i + 1][j + 1]) newest[i++] = j++;
            else if (rest[i][j + 1] == rest[i][j]) j++;
            else i++;
        }
        for (int i = n, j = m; i > 0 && j > 0; ) {
            if (fits[i - 1][j - 1] && start[i][j] == 1 + start[i - 1][j - 1]) oldest[--i] = --j;
            else if (start[i][j - 1] == start[i][j]) j--;
            else i--;
        }
        return new int[][]{newest, oldest};
    }

    /**
     * Forgets what a run scored where the page doesn't settle which one it is. Runs that could be mixed up but scored the same keep it.
     *
     * @param match  see {@link #align}
     * @param missed there may be newer runs that aren't known, so that none on the page is certain
     */
    private void forgetGrades(List<CroesusEntry> listed, int[][] match, boolean missed) {
        for (int i = 0; i < listed.size(); i++) {
            int a = match[0][i], b = match[1][i];
            if (a == b && !missed) continue;
            Set<Run> could = new HashSet<>();
            for (int j = Math.min(a, b); j <= Math.max(a, b); j++) if (j >= 0 && (j == a || j == b || fits(listed.get(i), runs.get(j)))) could.add(runs.get(j));
            boolean unseen = missed || a < 0 || b < 0;
            boolean same = !unseen && could.stream().map(r -> r.grade).distinct().count() == 1;
            for (Run r : could) {
                if (!same) r.grade = null;
                r.score = null;
            }
        }
    }

    /** Whether the page would look the same if the mod had missed some of its runs. */
    private boolean shifts(List<CroesusEntry> listed) {
        for (int by = 1; by < listed.size(); by++) {
            boolean all = true;
            for (int i = by; i < listed.size() && all; i++) all = i - by < runs.size() && fits(listed.get(i), runs.get(i - by));
            if (all && !runs.isEmpty()) return true;
        }
        return false;
    }

    private static boolean fits(CroesusEntry e, Run r) {
        boolean floor = e.floor() == null || r.floor == null || e.floor().equals(r.floor)
                || CroesusEntry.isKuudra(e.floor()) && CroesusEntry.isKuudra(r.floor) && (e.floor().equals(CroesusEntry.KUUDRA) || r.floor.equals(CroesusEntry.KUUDRA));
        return floor && (e.players() == null || r.players == null || e.players().equals(r.players))
                && Math.max(e.from(), r.from) <= Math.min(e.to(), r.to) + GRACE
                && e.state().compareTo(r.state) >= 0
                // A Kuudra run's item may have no feather to cross out.
                && (e.rerolled() || !r.rerolled || CroesusEntry.isKuudra(r.floor))
                && (e.opened().isEmpty() || e.opened().containsAll(r.opened));
    }

    // ---- what they add up to ----

    /**
     * The tab list of the Dungeon Hub says how many are unclaimed. It lags behind a claim or a look at the list, so only a
     * number that is new there counts, unless there is no better one.
     */
    public void tab(int unclaimed, long now) {
        if (tab != null && tab == unclaimed && exact()) return;
        prune(now);
        tab = unclaimed;
        extra = unclaimed - unclaimed();
        byTab = true;
        tabAt = now;
    }

    /** On another server the tab list is read anew. */
    public void serverChanged() {
        tab = null;
        open = null;
    }

    private Set<Run> unopened() {
        return runs.stream().filter(r -> r.state == CroesusReader.RunState.UNOPENED).collect(Collectors.toSet());
    }

    /** How many runs are unclaimed, by whichever of his list and the tab list was read last, and what happened since. */
    public int count() {
        return Math.clamp(unclaimed() + extra, 0, LIMIT);
    }

    /** Whether {@link #count} is all of them, and not only those on the pages that were looked at. */
    public boolean exact() {
        return complete || byTab;
    }

    public List<Run> runs() {
        return runs;
    }

    /** Whether every run he has is known, so that the count is exact. */
    public boolean complete() {
        return complete;
    }

    /** The known runs without an opened chest. */
    public int unclaimed() {
        return (int) runs.stream().filter(r -> r.state == CroesusReader.RunState.UNOPENED).count();
    }

    /** Where the oldest unclaimed run is in the list, from 1, or 0 without one. Opened runs in front of it count, because they take up places too. */
    public int oldestPlace() {
        for (int i = runs.size(); i > 0; i--) if (runs.get(i - 1).state == CroesusReader.RunState.UNOPENED) return i;
        return 0;
    }

    /** The same, also counting unclaimed runs that only the tab list knows of. */
    public int place() {
        int count = count();
        return count == 0 ? 0 : Math.max(oldestPlace(), count);
    }

    /** {@link #place} as text: "59", with a plus while runs that weren't seen may push it further, or "up to 59" when it may be claimed by now. */
    public String placeText() {
        return extra < 0 ? "up to " + place() : complete && extra == 0 ? String.valueOf(place()) : place() + "+";
    }

    public boolean nearLimit() {
        return place() >= NEAR_LIMIT;
    }

    /** The shortest time the oldest unclaimed run may have left, in ms, or -1 without one or when its item doesn't say. */
    public long oldestLeft(long now) {
        int place = oldestPlace();
        if (place == 0) return -1;
        Run r = runs.get(place - 1);
        return r.to - r.from > 2 * 86_400_000L ? -1 : Math.max(0, r.from - now);
    }

    /** What to say in chat after a run, or null while there is room. */
    public String warning() {
        if (!nearLimit()) return null;
        int left = LIMIT + 1 - place();
        if (left <= 1) return "Your next run pushes out your oldest unclaimed run.";
        // The tab list counts fewer, so the oldest one may be claimed already.
        if (extra < 0) return left + " or more runs until your oldest unclaimed run is pushed out.";
        // Runs that weren't seen can only leave less room.
        return complete && extra == 0 ? left + " more runs push out your oldest unclaimed run." : "At most " + left + " more runs until your oldest unclaimed run is pushed out.";
    }

    // ---- what its chests make ----

    private static List<CroesusProfits.Seen> chests(Run run) {
        List<CroesusProfits.Seen> out = new ArrayList<>();
        // Stands for the chest that is open, so that the others take a key.
        if (run.state == CroesusReader.RunState.OPENED) out.add(new CroesusProfits.Seen(-1, new ChestReading(run.opened.isEmpty() ? "" : run.opened.get(0), List.of(), null, false, false, false, true, List.of())));
        run.chests.values().forEach(c -> out.add(new CroesusProfits.Seen(-1, c)));
        return out;
    }

    private static boolean takesKey(Run run) {
        return run.state == CroesusReader.RunState.OPENED && LootTables.floor(run.floor) != null && !run.chests.isEmpty();
    }

    /** Ids of everything in the chests that a key could still open, to look their prices up. */
    public static Set<String> tags(Run run) {
        return takesKey(run) ? CroesusProfits.tags(run.floor, chests(run)) : Set.of();
    }

    /** Ids of everything that a reroll of one of those chests could bring. None once the reroll is used. */
    public static Set<String> tables(Run run) {
        if (!takesKey(run) || run.rerolled) return Set.of();
        Set<String> out = new TreeSet<>();
        for (ChestReading c : run.chests.values()) {
            LootTables.Floor table = LootTables.chest(run.floor, c.title());
            if (table != null) out.addAll(table.soldTags());
        }
        return out;
    }

    /** Ids of everything in the chests of a run that isn't done, for {@link #bigProfit}. None while that is off. */
    public static Set<String> contents(Run run, Settings s) {
        if (s.bigProfitMin <= 0 || run.state == CroesusReader.RunState.DONE || run.chests.isEmpty()) return Set.of();
        if (KuudraTables.tier(run.floor) != null) return KuudraProfits.tags(chests(run), s);
        return LootTables.floor(run.floor) == null ? Set.of() : CroesusProfits.tags(run.floor, chests(run));
    }

    /**
     * Whether one of the run's chests makes more than {@link Settings#bigProfitMin} as it is, by the profit that the run's menu shows. After
     * the first chest that has the key taken off, and the chest has to be worth one. A chest whose price is missing doesn't count, and
     * neither does what a reroll could bring. At 0 no run has one. The parameters are those of {@link CroesusProfits#of}.
     */
    public static boolean bigProfit(Run run, Settings s, PriceBook prices, Predicate<String> loading, Predicate<String> failed, Predicate<String> unchecked) {
        if (s.bigProfitMin <= 0 || run.state == CroesusReader.RunState.DONE || run.chests.isEmpty()) return false;
        KuudraTables.Tier tier = KuudraTables.tier(run.floor);
        if (tier == null && LootTables.floor(run.floor) == null) return false;
        CroesusProfits profits = tier != null ? KuudraProfits.of(tier, chests(run), s, prices, loading, failed, unchecked)
                : CroesusProfits.of(run.floor, chests(run), s, prices, loading, failed, unchecked);
        if (profits.keyUnpriced()) return false;
        double key = run.state == CroesusReader.RunState.OPENED ? s.keyMinProfit : 0;
        return profits.rows().stream().anyMatch(r -> r.state() == CroesusProfits.State.KNOWN && r.profit() > s.bigProfitMin && r.profit() >= key);
    }

    /** Whether a second chest of a claimed run is worth a Dungeon Chest Key. UNKNOWN when a price is missing or not all its chests were seen. */
    public enum Second { WORTH_KEY, NOT_WORTH_KEY, UNKNOWN }

    /**
     * What is known of a second chest, as it is or after the run's reroll. Without a claimed chest there is none yet, which counts as not
     * worth a key. The parameters are those of {@link CroesusProfits#of}.
     */
    public static Second second(Run run, Settings s, PriceBook prices, Predicate<String> loading, Predicate<String> failed, Predicate<String> unchecked) {
        // A Kuudra run gives only one of its chests.
        if (run.state != CroesusReader.RunState.OPENED || CroesusEntry.isKuudra(run.floor)) return Second.NOT_WORTH_KEY;
        if (!takesKey(run)) return Second.UNKNOWN;
        CroesusProfits now = CroesusProfits.of(run.floor, chests(run), s, prices, loading, failed, unchecked);
        if (now.best() != null) return Second.WORTH_KEY;
        // Loot without a price only ever adds to a chest.
        boolean known = !run.partly && !now.keyUnpriced() && now.rows().stream().noneMatch(r -> r.partial() || r.state() == CroesusProfits.State.LOADING || r.state() == CroesusProfits.State.FAILED);
        Second not = known ? Second.NOT_WORTH_KEY : Second.UNKNOWN;
        if (run.rerolled) return not;
        if (Stream.concat(tags(run).stream(), tables(run).stream()).anyMatch(t -> loading.test(t) || unchecked.test(t))) return Second.UNKNOWN;
        RunChests chests = new RunChests();
        chests.graded(run.grade);
        chests.bought(run.opened.isEmpty() ? "" : run.opened.get(0));
        for (ChestReading c : run.chests.values()) {
            LootTables.Floor table = LootTables.chest(run.floor, c.title());
            if (table != null) chests.list(table, c);
        }
        RunChests.First first = chests.first(s, prices);
        double key = RunChests.keyPrice(s, prices);
        return first != null && first.after() - key > 0 && first.after() - key >= s.keyMinProfit ? Second.WORTH_KEY : not;
    }
}
