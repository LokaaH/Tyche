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
import java.util.stream.IntStream;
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
    /** The list names whole hours, so runs this far apart can still be mixed up through one between them. */
    private static final long ALIKE = 3_600_000;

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
        /** Whether there may be others, because these were looked at one by one and the run's menu wasn't. */
        public boolean partly = false;
        /** Whether one was rerolled and nobody saw yet what it holds since. */
        public boolean rerollUnseen = false;
        /** Whether the chat said that your class milestone is too low for its chests. */
        public boolean refused = false;

        /** What its colour in the list said last of a second chest, or null. Only {@link RunVerdicts} uses it. */
        Verdict shown;

        /** That, to tell whether it changed and has to be saved. */
        public Verdict shown() {
            return shown;
        }

        /** Whether none of its chests can be opened, by all that is known: your class milestone is too low. It stays without an opened chest then. */
        public boolean tooLow() {
            return state == CroesusReader.RunState.UNOPENED && (refused || !chests.isEmpty() && chests.values().stream().allMatch(ChestReading::tooLow));
        }

        /** Whether what its other chests hold is known. */
        boolean allSeen() {
            return !partly && !rerollUnseen;
        }

        /** For a list with a filter: what it says of a run that could be this one or another. Always the same, for whoever remembers it. And the run that this one is that for. */
        private transient Run standIn, standsFor;

        private Run standIn() {
            if (standIn == null) {
                standIn = new Run();
                standIn.standsFor = this;
            }
            return standIn;
        }

        /** Something changed in this run that could be any of several, so one of them counts as it. */
        private void settle() {
            standsFor.startAnew();
            standsFor.floor = floor;
            standsFor.players = players;
            standsFor.from = from;
            standsFor.to = to;
            standsFor.state = state;
            standsFor.rerolled = rerolled;
            standsFor.opened = new ArrayList<>(opened);
        }

        /** Forgets all but which of its chests were written down. */
        private void startAnew() {
            floor = players = grade = rerolledChest = meter = null;
            score = null;
            rerolled = partly = rerollUnseen = refused = false;
            opened = new ArrayList<>();
            chests = new LinkedHashMap<>();
            shown = null;
        }

        private long middle() {
            return from / 2 + to / 2;
        }
    }

    /**
     * What a run's colour said of a second chest, never {@link Second#UNKNOWN}.
     *
     * @param at when that still held
     * @param of the hash of all that it hangs on but the prices
     */
    public record Verdict(Second second, long at, int of) {}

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
    /** Its chest that was open last, or null. */
    private transient String openedLast = null;

    /** Puts a loaded file in order. */
    public CroesusRuns normalise() {
        if (runs == null) runs = new ArrayList<>();
        runs.removeIf(Objects::isNull);
        for (Run r : runs) {
            if (r.state == null) r.state = CroesusReader.RunState.UNOPENED;
            if (r.opened == null) r.opened = new ArrayList<>();
            if (r.chests == null) r.chests = new LinkedHashMap<>();
            if (r.shown != null && r.shown.second() == null) r.shown = null;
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
        open(r);
    }

    /** The run whose chests are being opened, or null. */
    public Run open() {
        return open;
    }

    /** The chests of this run of the list come next, or with null of none. */
    public void open(Run run) {
        open = run;
        openedLast = null;
    }

    /** A chest of the open run was claimed. */
    public void bought(String chest) {
        if (open == null) return;
        if (open.opened.contains(chest)) return;
        open.opened.add(chest);
        open.refused = false;
        // What it held doesn't matter for a second one.
        if (chest.equals(open.rerolledChest)) open.rerollUnseen = false;
        // The list may not have named the first one.
        open.state = CroesusEntry.isKuudra(open.floor) || open.state != CroesusReader.RunState.UNOPENED ? CroesusReader.RunState.DONE : CroesusReader.RunState.OPENED;
        open.chests.remove(chest);
        if (open.state == CroesusReader.RunState.DONE) open.chests.clear();
        settle();
    }

    /**
     * Something changed in the open run. When it could be any of several, this may make a later page pair those that look like it
     * otherwise, so none of them keeps its chests.
     */
    private void settle() {
        if (open.standsFor == null) return;
        for (Run r : runs) {
            boolean alike = Objects.equals(r.floor, open.floor) && Objects.equals(r.players, open.players) && r.from <= open.to + ALIKE && r.to >= open.from - ALIKE;
            if (alike) r.chests.clear();
        }
        open.settle();
    }

    /** The chat said that your class milestone is too low for the chests of the open run. Returns whether that is news. */
    public boolean refused() {
        if (open == null || open.refused || open.state != CroesusReader.RunState.UNOPENED || CroesusEntry.isKuudra(open.floor)) return false;
        open.refused = true;
        open.chests.replaceAll((name, chest) -> chest.withTooLow());
        return true;
    }

    /**
     * A chest of the open run was rerolled. Without knowing which, none of them can be trusted.
     *
     * @param chest the one that is open, or null when its menu was closed before the chat said so. It is the one that was open last then
     */
    public void rerolled(String chest) {
        if (open == null) return;
        if (chest == null) chest = openedLast;
        open.rerolled = true;
        open.rerolledChest = chest;
        // A warp can come before its new loot.
        open.rerollUnseen = true;
        if (chest == null) open.chests.clear();
        else open.chests.remove(chest);
        settle();
    }

    /**
     * Remembers what a chest of the open run holds. Returns whether that is news.
     *
     * @param floor the floor by the run's menu, which lists all its chests, or null for a chest that is open itself
     */
    public boolean saw(String floor, ChestReading chest) {
        if (open == null || floor != null && open.floor != null && !floor.equals(open.floor)) return false;
        if (floor == null) openedLast = chest.title();
        if (open.state == CroesusReader.RunState.DONE || chest.alreadyOpened() || chest.items().isEmpty() || open.opened.contains(chest.title())) return false;
        // Books without an id have their enchantment in the lore. Nothing else there matters.
        List<ChestReading.ChestItem> items = chest.items().stream().map(i -> new ChestReading.ChestItem(i.skyblockId(), i.name(),
                i.skyblockId() == null && i.name().contains("Enchanted Book") ? List.copyOf(i.lore()) : List.of(), i.count())).toList();
        // Only the open chest says that the meter's drop is locked in, not the run's menu.
        ChestReading last = open.chests.get(chest.title());
        boolean locked = chest.meterLocked() || last != null && last.meterLocked();
        // The run's menu says of each whether it can be opened. The open chest may not.
        boolean tooLow = chest.tooLow() || open.refused || floor == null && last != null && last.tooLow();
        ChestReading kept = new ChestReading(chest.title(), items, chest.shownCost(), false, false, false, false, List.of(), locked, tooLow);
        boolean partly = floor == null && (open.partly || open.chests.isEmpty());
        boolean unseen = open.rerollUnseen && floor == null && !(chest.alreadyRerolled() && chest.title().equals(open.rerolledChest));
        boolean news = !kept.equals(open.chests.put(chest.title(), kept));
        // One by one they can be all there are as well.
        partly &= !seenOneByOne(open);
        news |= partly != open.partly || unseen != open.rerollUnseen;
        open.partly = partly;
        open.rerollUnseen = unseen;
        return news;
    }

    /** Whether each chest that its floor can have was looked at or opened. */
    private static boolean seenOneByOne(Run run) {
        return LootTables.floor(run.floor) != null && LootTables.tables().stream().filter(t -> t.id().equals(run.floor))
                .allMatch(t -> run.chests.containsKey(t.chestName()) || run.opened.contains(t.chestName()));
    }

    /**
     * A page that may not be all there yet. What it lists is found or added, and like with a filter nothing that it lacks is forgotten.
     * The parameters are those of {@link #see}.
     */
    public List<Run> seeEarly(List<CroesusEntry> listed, int page, int of, boolean filtered, boolean kuudra, long now) {
        return see(listed, page, of, filtered, true, kuudra, now);
    }

    /** A page of Croesus's list. The parameters are those of the longer one. */
    public List<Run> see(List<CroesusEntry> listed, int page, int of, boolean filtered, long now) {
        return see(listed, page, of, filtered, false, false, now);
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
        return see(listed, page, of, filtered, false, kuudra, now);
    }

    private List<Run> see(List<CroesusEntry> listed, int page, int of, boolean filtered, boolean early, boolean kuudra, long now) {
        prune(now);
        Set<Run> unclaimed = unopened();
        int count = count();
        if (!kuudra) {
            pagesSeen = sameVisit(of, now);
            pages = of;
            lastLook = now;
        }
        int n = listed.size();
        Pairs pairs = pair(listed, page, of, filtered, early, kuudra, pagesSeen);
        boolean arrived = pairs.arrived(), partial = pairs.partial(), shifted = pairs.anyShifted();
        int[][] match = pairs.match();
        int first = pairs.first();
        List<Run> out = new ArrayList<>(), certain = new ArrayList<>();
        Set<Run> alike = new HashSet<>();
        // Before any of them starts anew.
        String[] grades = new String[n];
        for (int i = 0; i < n; i++) {
            if (pairs.sure(i) != Pairs.UNSURE) continue;
            Set<Run> these = could(listed.get(i), match, i);
            if (!pairs.shifted()[i] && match[0][i] >= 0 && match[1][i] >= 0 && these.stream().map(c -> c.grade).distinct().count() == 1) grades[i] = these.iterator().next().grade;
            alike.addAll(these);
        }
        for (int i = 0; i < n; i++) {
            int a = match[0][i];
            boolean sure = pairs.sure(i) != Pairs.UNSURE;
            Run r = a >= 0 ? runs.get(a) : new Run();
            if (!sure) {
                // What was known is true of one of those that it could be, so here it would only mislead. Where the page leaves others out, they all keep it.
                if (a >= 0) r = partial && !arrived ? r.standIn() : r;
                r.startAnew();
                r.grade = grades[i];
                alike.add(r);
            }
            update(r, listed.get(i), !sure || a < 0);
            out.add(r);
            if (sure) certain.add(r);
        }
        // None of them may be written down twice, so each has what any of them has.
        Set<String> logged = new TreeSet<>();
        for (Run r : alike) if (r.logged != null) logged.addAll(r.logged);
        if (!logged.isEmpty()) for (Run r : alike) r.logged = new ArrayList<>(logged);

        if (partial) {
            // Vesuvius says nothing about the dungeon runs, but a Kuudra run that he doesn't have is gone.
            if (arrived) dropKuudra(out, match[0], page, of);
            // Otherwise the page leaves others out, and one that could be any of several is known already.
            insert(arrived ? out : certain);
        } else {
            replace(out, match[0], first, page, of);
        }
        int found = count(match[0]);
        if (found < n && (partial || page == 1)) pagesSeen.clear(); // new runs moved the others to other pages
        if (!partial) {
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
     * @param shifted the entries that would be another run if more newer runs aren't known than it seems
     */
    private record Pairs(int[][] match, int first, boolean arrived, boolean partial, boolean[] shifted) {
        static final int UNSURE = -2;

        /** The place of the known run that an entry surely is, -1 for one that surely isn't known, or {@link #UNSURE}. */
        int sure(int entry) {
            return !shifted[entry] && match[0][entry] == match[1][entry] ? match[0][entry] : UNSURE;
        }

        boolean anyShifted() {
            for (boolean s : shifted) if (s) return true;
            return false;
        }
    }

    /** Finds the runs of a page and changes nothing. The parameters are those of {@link #see}, and the pages that were read on this visit. */
    private Pairs pair(List<CroesusEntry> listed, int page, int of, boolean filtered, boolean early, boolean kuudra, Map<Integer, List<Run>> seen) {
        // The tab list has as many unclaimed runs as are known, so there are none that the mod missed.
        boolean counted = tab != null && extra == 0;
        // A page before the last is full, or not all of it arrived yet.
        boolean arrived = !filtered && !early && (page >= of || listed.size() >= PAGE);
        boolean partial = kuudra || !arrived;
        // A full page of all runs has those that belong on it, also when it was hardly looked at. Without that the last ones on it could be any
        // later ones that look the same.
        boolean full = !kuudra && !filtered && listed.size() >= PAGE || !partial;
        int before = (page - 1) * PAGE;
        if (counted && complete && !kuudra && inPlace(listed, before, of)) {
            int[] there = IntStream.range(before, before + listed.size()).toArray();
            return new Pairs(new int[][]{there, there.clone()}, before, arrived, partial, new boolean[listed.size()]);
        }
        // The page before it was just read, so its runs aren't on this one.
        int first = full && seen.containsKey(page - 1) ? Math.min(before, runs.size()) : 0;
        // New runs only ever push a run down.
        boolean top = page == 1 || first > 0;
        int[][] match = align(listed, first, full ? before : Integer.MAX_VALUE, full, top);
        if (full) {
            int[][] loose = align(listed, first, Integer.MAX_VALUE, true, top);
            if (count(loose[0]) > count(match[0])) match = loose;
        }
        // On the first page of a visit others may be new too, with the known ones that many places further down.
        boolean[] shifted = !partial && page == 1 && of > 1 && !seen.containsKey(1) && !counted ? shifted(listed, match[0]) : new boolean[listed.size()];
        return new Pairs(match, first, arrived, partial, shifted);
    }

    /**
     * Whether a page lists just the known runs that belong on it, each in its place. When none is missing, they are the ones, however many others
     * look the same. That holds as well for a page that was turned to before the one in front of it was read.
     *
     * @param before how many runs are on the pages before
     */
    private boolean inPlace(List<CroesusEntry> listed, int before, int of) {
        if (runs.size() <= (of - 1) * PAGE || runs.size() > of * PAGE || listed.size() != Math.min(PAGE, runs.size() - before)) return false;
        // A filter can show as many others instead, which then say something else than what is known.
        return IntStream.range(0, listed.size()).allMatch(i -> fits(listed.get(i), runs.get(before + i)) && listed.get(i).state() == runs.get(before + i).state);
    }

    /**
     * The runs that a page will turn out to list, for what is only shown until {@link #see} may read it. It changes nothing but that what has
     * expired is gone. Null stands for a run that isn't known, that could be another one, or of which the page says something new.
     * The parameters are those of {@link #see}.
     */
    public List<Run> guess(List<CroesusEntry> listed, int page, int of, boolean filtered, boolean kuudra, long now) {
        prune(now);
        Pairs pairs = pair(listed, page, of, filtered, false, kuudra, kuudra ? pagesSeen : sameVisit(of, now));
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
                while (at < end && runs.get(at).middle() >= r.middle()) at++;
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
     * Pairs the entries with the known runs in the same order, as many as possible, and of those ways the ones that leave out the fewest known runs in
     * between: new runs come on top and the oldest go, but none goes from the middle. Of all that are left it returns the one
     * with the newest runs and the one with the oldest: where they agree, the run is certain. -1 is a run that wasn't known.
     *
     * @param first  the newest run that may be on this page
     * @param before how many runs are on the pages before; none can have moved up
     * @param all    whether the page leaves no run out. Otherwise any may be missing in between
     * @param top    whether the known runs from {@code first} on have to start with the page
     */
    private int[][] align(List<CroesusEntry> listed, int first, int before, boolean all, boolean top) {
        int n = listed.size(), m = Math.max(0, runs.size() - first);
        boolean[][] fits = new boolean[n][m], back = new boolean[n][m];
        for (int i = 0; i < n; i++) {
            for (int j = 0; j < m; j++) back[n - 1 - i][m - 1 - j] = fits[i][j] = (long) first + j <= (long) before + i && fits(listed.get(i), runs.get(first + j));
        }
        int[] newest = pairs(fits, m, all && top ? 1 : 0, all ? 1 : 0, 0), last = pairs(back, m, 0, all ? 1 : 0, all && top ? 1 : 0);
        int[] oldest = new int[n];
        for (int i = 0; i < n; i++) {
            if (newest[i] >= 0) newest[i] += first;
            oldest[i] = last[n - 1 - i] < 0 ? -1 : first + m - 1 - last[n - 1 - i];
        }
        return new int[][]{newest, oldest};
    }

    /**
     * The best way to pair rows with columns in the same order, with the first possible column for each row.
     *
     * @param lead    what a column costs that is left out before the first pair
     * @param between and between two
     * @param trail   and after the last one. A pair is always worth more than all of these
     * @return the column of each row, or -1
     */
    private static int[] pairs(boolean[][] fits, int m, int lead, int between, int trail) {
        int n = fits.length, pair = m + 1;
        int[][] later = new int[n + 1][m + 1], start = new int[n + 1][m + 1];
        for (int i = n; i >= 0; i--) for (int j = m; j >= 0; j--) {
            int end = -trail * (m - j), took = i < n && j < m && fits[i][j] ? pair + later[i + 1][j + 1] : Integer.MIN_VALUE;
            later[i][j] = Math.max(Math.max(end, took), Math.max(i < n ? later[i + 1][j] : end, j < m ? later[i][j + 1] - between : end));
            start[i][j] = Math.max(Math.max(end, took), Math.max(i < n ? start[i + 1][j] : end, j < m ? start[i][j + 1] - lead : end));
        }
        int[] out = new int[n];
        Arrays.fill(out, -1);
        int[][] best = start;
        int skip = lead;
        for (int i = 0, j = 0; i < n && j < m; ) {
            if (fits[i][j] && best[i][j] == pair + later[i + 1][j + 1]) {
                out[i++] = j++;
                best = later;
                skip = between;
            } else if (best[i][j + 1] - skip == best[i][j]) {
                j++;
            } else {
                i++;
            }
        }
        return out;
    }

    /** The known runs that an entry could be, by both of the ways to pair them. See {@link #align}. */
    private Set<Run> could(CroesusEntry entry, int[][] match, int i) {
        int a = match[0][i], b = match[1][i];
        Set<Run> could = new HashSet<>();
        for (int j = Math.min(a, b); j <= Math.max(a, b); j++) if (j >= 0 && (j == a || j == b || fits(entry, runs.get(j)))) could.add(runs.get(j));
        return could;
    }

    /**
     * The entries that would be another run if the mod had missed more of its newest runs than it seems, with a page that looks the same.
     *
     * @param match which known runs it seems to list
     */
    private boolean[] shifted(List<CroesusEntry> listed, int[] match) {
        boolean[] out = new boolean[listed.size()];
        for (int by = 1; by < listed.size() && !runs.isEmpty(); by++) {
            boolean all = true;
            for (int i = by; i < listed.size() && all; i++) all = i - by < runs.size() && fits(listed.get(i), runs.get(i - by));
            if (all) for (int i = 0; i < listed.size(); i++) out[i] |= match[i] != (i < by ? -1 : i - by);
        }
        return out;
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
        open(null);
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

    /**
     * Where the oldest unclaimed run is in the list, from 1, or 0 without one. Opened runs in front of it count, because they take up places too. One
     * whose chests your class milestone is too low for has nothing to lose, so it isn't meant here.
     */
    public int oldestPlace() {
        for (int i = runs.size(); i > 0; i--) if (runs.get(i - 1).state == CroesusReader.RunState.UNOPENED && !runs.get(i - 1).tooLow()) return i;
        return 0;
    }

    /** The same, also counting unclaimed runs that only the tab list knows of. */
    public int place() {
        int count = count() - (int) runs.stream().filter(Run::tooLow).count();
        return count <= 0 ? 0 : Math.max(oldestPlace(), count);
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

    // ---- a second chest ----

    private static List<CroesusProfits.Seen> chests(Run run) {
        List<CroesusProfits.Seen> out = new ArrayList<>();
        // Stands for the chest that is open, so that the others take a key.
        out.add(new CroesusProfits.Seen(-1, new ChestReading(run.opened.isEmpty() ? "" : run.opened.get(0), List.of(), null, false, false, false, true, List.of())));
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
        boolean known = run.allSeen() && !now.keyUnpriced() && now.rows().stream().noneMatch(r -> r.partial() || r.state() == CroesusProfits.State.LOADING || r.state() == CroesusProfits.State.FAILED);
        Second not = known ? Second.NOT_WORTH_KEY : Second.UNKNOWN;
        if (run.rerolled) return not;
        if (Stream.concat(tags(run).stream(), tables(run).stream()).anyMatch(t -> loading.test(t) || unchecked.test(t))) return Second.UNKNOWN;
        RunChests.First first = rerolls(run).first(s, prices);
        double key = RunChests.keyPrice(s, prices);
        return first != null && first.after() - key > 0 && first.after() - key >= s.keyMinProfit ? Second.WORTH_KEY : not;
    }

    /**
     * Whether no second chest can turn out to be worth a key, whatever the prices that are still on their way turn out to be. Only what a reroll
     * could bring may be among those.
     *
     * @param range those prices, see {@link PriceRange}. The other parameters are those of {@link #second}
     */
    static boolean neverWorthKey(Run run, Settings s, PriceBook prices, PriceRange range, Predicate<String> loading, Predicate<String> failed, Predicate<String> unchecked) {
        if (run.rerolled || tags(run).stream().anyMatch(t -> loading.test(t) || unchecked.test(t))) return false;
        Run asItIs = new Run();
        asItIs.floor = run.floor;
        asItIs.state = run.state;
        asItIs.opened = run.opened;
        asItIs.chests = run.chests;
        asItIs.partly = !run.allSeen();
        asItIs.rerolled = true;
        return second(asItIs, s, prices, loading, failed, unchecked) == Second.NOT_WORTH_KEY && !rerolls(run).worthKey(s, range.most());
    }

    /** The chests of a claimed run, to see what its reroll does for them. */
    private static RunChests rerolls(Run run) {
        RunChests chests = new RunChests();
        chests.graded(run.grade);
        chests.bought(run.opened.isEmpty() ? "" : run.opened.get(0));
        for (ChestReading c : run.chests.values()) {
            LootTables.Floor table = LootTables.chest(run.floor, c.title());
            if (table != null) chests.list(table, c);
        }
        return chests;
    }
}
