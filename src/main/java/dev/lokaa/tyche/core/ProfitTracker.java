package dev.lokaa.tyche.core;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.LongSupplier;
import java.util.function.Predicate;
import java.util.function.Supplier;

import dev.lokaa.tyche.core.SeenChests.Chest;
import dev.lokaa.tyche.core.TrackerStats.Bucket;
import dev.lokaa.tyche.core.TrackerStats.Kind;
import dev.lokaa.tyche.core.TrackerStats.Run;

/**
 * Counts dungeon runs, reward chests, Kismets and what they made. It is told what happens and never looks by itself.
 *
 * <p>A chest counts when Hypixel says in chat that you bought it, which it does once per chest. Looking into a chest only
 * remembers its contents and cost for that moment. A reroll counts when Hypixel says a Kismet was used, or when the
 * feather changes to "already rerolled" and no such line came. Kuudra's chests are left out of both, and have a {@link KuudraTracker} of their own.
 *
 * <p>A run is one dungeon you were in. A new one begins with Mort's line at the start, a run summary, or a sidebar
 * naming another floor or server. Chests opened anywhere else are from Croesus.
 *
 * <p>A run counts when its first chest is bought, right after it or at Croesus. A chest that asks for a Dungeon Chest Key
 * is its run's second one, so that run was counted before, or its first chest was bought without the mod.
 */
public final class ProfitTracker {

    private final Supplier<Settings> settings;
    private final PriceBook book;
    /** Saves the lifetime statistics. */
    private final Runnable save;
    private final TrackerStats stats;
    private final TrackerCounts counts;

    private TrackerText.Area area = new TrackerText.Area(null, null);
    /** Whether you changed servers since the current run's summary. */
    private boolean left = true;
    /** The run whose chests are open at Croesus, or null. */
    private Run visit = null;
    private String pickedFloor = null;
    private final SeenChests chests = new SeenChests(ProfitTracker::showsCost, this::rerolled);
    private boolean kuudra = false;
    private final StackedLines lines = new StackedLines();
    private final DoubleOrNothing helmet;
    private final LongSupplier clock;

    /** @param medianLoading whether what an item usually sells for is still on its way */
    public ProfitTracker(TrackerStats stats, Supplier<Settings> settings, PriceBook book, Predicate<String> medianLoading, LongSupplier clock, Runnable save) {
        this.stats = stats;
        this.settings = settings;
        this.book = book;
        this.save = save;
        this.clock = clock;
        counts = new TrackerCounts(stats, (kind, tag) -> TrackerPrices.unit(kind, tag, settings.get(), book, medianLoading, clock.getAsLong()), clock, save);
        helmet = new DoubleOrNothing(counts);
    }

    public TrackerStats stats() {
        return stats;
    }

    /** What the player chose to look at. */
    public Bucket view() {
        Settings s = settings.get();
        return counts.view(s.trackerPeriod, s.trackedFloors(), s.sellMode);
    }

    /** What all choices of floors and periods have between them, see {@link TrackerCounts#everything}. */
    public Bucket everything() {
        return counts.everything();
    }

    // ---- where you are ----

    /** You changed servers. */
    public void worldChanged() {
        area = new TrackerText.Area(null, null);
        left = true;
        visit = null;
        chests.forget();
        kuudra = false;
    }

    public void sidebar(TrackerText.Area now) {
        area = now;
        if (!now.inDungeon()) return;
        Run run = stats.run;
        if (run == null || differs(run.floor, now.floor()) || differs(run.server, now.server())) {
            begin(now.floor(), now.server());
            return;
        }
        if (run.floor == null) run.floor = now.floor();
        if (run.server == null) run.server = now.server();
    }

    private static boolean differs(String a, String b) {
        return a != null && b != null && !a.equals(b);
    }

    private Run begin(String floor, String server) {
        chests.forget();
        Run run = new Run();
        run.floor = floor;
        run.server = server;
        stats.run = run;
        return run;
    }

    public void runStarted() {
        visit = null;
        Run run = stats.run;
        if (run == null || run.ended || !run.untouched()) begin(area.floor(), area.server());
    }

    /** A run's summary is in chat. Its chests come next. */
    public void runEnded(String floor) {
        visit = null;
        left = false;
        Run run = stats.run;
        if (run == null || run.ended || !run.untouched() || differs(run.floor, floor)) run = begin(floor, area.server());
        run.floor = floor;
        run.ended = true;
    }

    /** Whether a run ended here and you are still in its lobby. */
    public boolean afterRun() {
        return !left && stats.run != null && stats.run.ended;
    }

    /** Croesus's list of runs is open. */
    public void croesus() {
        visit = null;
        pickedFloor = null;
    }

    /** A run was clicked in Croesus's list. Only needed when the title of its menu is cut off. */
    public void croesusPick(String floor) {
        pickedFloor = floor;
    }

    /** The menu with one run's chests is open. Going back to it from a chest is the same visit. */
    public void croesusRun(String floor) {
        String f = floor != null ? floor : pickedFloor;
        kuudra = false;
        if (visit == null || differs(visit.floor, f)) visit = visit(f);
    }

    /** The floor of the run whose chests are open at Croesus, or null. */
    public String visitedFloor() {
        return visit == null ? null : visit.floor;
    }

    /** The Entrance has reward chests too, but isn't one of the floors. */
    private static boolean counts(Run run) {
        return !TrackerText.ENTRANCE.equals(run.floor);
    }

    private Run visit(String floor) {
        chests.forget();
        Run run = new Run();
        run.croesus = true;
        run.floor = floor;
        return run;
    }

    /** The run a chest opened now belongs to. */
    private Run here() {
        if (visit != null) return visit;
        Run run = stats.run;
        if (area.inDungeon()) return run != null ? run : begin(area.floor(), area.server());
        if (run != null && run.ended && !left) return run;
        return visit = visit(null);
    }

    // ---- chests ----

    /** Kuudra's chests use the same chat line for a Kismet. */
    public void kuudraChest() {
        kuudra = true;
    }

    /**
     * A dungeon reward chest is open. Call it as often as you like.
     *
     * @param menu the open menu itself; another one means the chest was opened again
     */
    public void look(String chest, ChestReading reading, Object menu) {
        if (reading.openLore().isEmpty()) return; // not all here yet, or some other menu with that title
        kuudra = false;
        if (chests.look(chest, reading, menu, this::here)) countRerolls(chests.current().run);
    }

    /** Whether the run's menu can tell what a reroll changed. */
    public boolean unjudged() {
        return chests.unjudged();
    }

    /** The run's menu at Croesus lists this chest. */
    public void listed(String chest, ChestReading reading) {
        chests.listed(chest, reading);
    }

    /** A second chest that is free otherwise shows only the key. */
    private static boolean showsCost(ChestReading r) {
        return r.shownCost() != null || r.needsChestKey();
    }

    /** The open chest's feather is clicked. Its new items may come before the chat says that it was rerolled. */
    public void rerollClicked() {
        chests.rerollClicked();
    }

    /** One line of Hypixel's chat. */
    public void chat(String line) {
        helmet.chat(line, clock.getAsLong());
        String bought = TrackerText.bought(line);
        boolean kismet = TrackerText.usedKismet(line);
        // Kuudra's Kismets too, because a count goes on from them.
        int times = bought != null || kismet ? lines.news(line) : 0;
        if (bought != null && times > 0) {
            buy(bought);
            // A run has one of each chest, so the others are other runs' and nothing says what was in them.
            for (int i = 1; i < times; i++) unseen();
        } else if (kismet && times > 0) useKismet(times);
        else if (TrackerText.startsRun(line)) runStarted();
    }

    private void useKismet(int times) {
        Chest open = chests.current();
        if (kuudra || open == null && visit == null && !area.inDungeon()) return;
        Run run = open != null ? open.run : here();
        if (!counts(run)) return;
        run.chatRerolls += times;
        countRerolls(run);
        chests.rerolled();
    }

    /** The chat and the feather tell of the same reroll, so it is one of the two and never their sum. */
    private void countRerolls(Run run) {
        if (!counts(run)) return;
        while (run.countedRerolls < Math.max(run.chatRerolls, run.sawRerolled ? 1 : 0)) {
            run.countedRerolls++;
            for (Bucket b : counts.buckets(key(run.floor))) b.rerolls++;
            count(run.floor, Kind.KISMET, TrackerPrices.KISMET, 1);
            save.run();
        }
    }

    /** A chest was seen before and after its reroll. */
    private void rerolled(Chest c, ChestReading before, ChestReading after) {
        if (!counts(c.run)) return;
        TrackerStats.Side was = side(c, before), is = side(c, after);
        if (was != null && is != null) counts.swap(key(c.run.floor), was, is, null);
    }

    /** What a chest held and cost, or null when something in it or its cost can't be told. */
    private static TrackerStats.Side side(Chest c, ChestReading r) {
        if (!showsCost(r)) return null;
        List<TrackerStats.Part> parts = new ArrayList<>();
        for (ChestReading.ChestItem i : r.items()) {
            String tag = TrackerPrices.tag(i, c.run.floor, c.name);
            if (tag == null) return null;
            parts.add(new TrackerStats.Part(Kind.LOOT, tag, ChestEvaluator.count(i)));
        }
        if (r.needsChestKey()) parts.add(new TrackerStats.Part(Kind.KEY, TrackerPrices.CHEST_KEY, 1));
        return new TrackerStats.Side(parts, r.shownCost() == null ? 0 : r.shownCost());
    }

    private void buy(String name) {
        Chest c = chests.get(name);
        boolean open = c != null && !c.bought;
        Run run = open ? c.run : here();
        if (!counts(run)) return;
        if (run.bought.contains(name)) {
            if (!open || !c.seen()) return; // the same line again
            // A run has one of each, so this is another run whose beginning was missed.
            if (run.croesus) run = visit = visit(run.floor);
            else {
                run = begin(run.floor, run.server);
                run.ended = true;
            }
        }
        run.bought.add(name);
        if (open) chests.judge(c);
        // Without having seen a Croesus chest's cost, it could be either.
        boolean second = open && c.seen() ? c.lastSeen().needsChestKey() : run.croesus;
        counts.run(run, key(run.floor), !second);
        for (Bucket b : counts.buckets(key(run.floor))) b.chests++;
        ChestReading r = open ? c.reading() : null;
        if (r == null) {
            missing(run.floor); // bought without its contents ever being seen
        } else {
            helmet.bought(key(run.floor), clock.getAsLong());
            for (ChestReading.ChestItem i : r.items()) {
                String tag = TrackerPrices.tag(i, run.floor, name);
                if (tag == null) {
                    missing(run.floor);
                    continue;
                }
                count(run.floor, Kind.LOOT, tag, ChestEvaluator.count(i));
                helmet.add(i, List.of(new DoubleOrNothing.Part(tag, ChestEvaluator.count(i))));
            }
            if (!showsCost(r)) missing(run.floor);
            else if (r.shownCost() != null) for (Bucket b : counts.buckets(key(run.floor))) b.costs += r.shownCost();
            if (r.needsChestKey()) count(run.floor, Kind.KEY, TrackerPrices.CHEST_KEY, 1);
        }
        if (open) c.bought = true;
        save.run();
    }

    /** A chest of some other run was bought, as only a chat mod's count tells. Whether it was that run's first isn't known, so it adds none. */
    private void unseen() {
        for (Bucket b : counts.buckets(TrackerStats.UNKNOWN)) b.chests++;
        missing(null);
        save.run();
    }

    // ---- counting ----

    private static String key(String floor) {
        return LootTables.floor(floor) == null ? TrackerStats.UNKNOWN : floor;
    }

    private void missing(String floor) {
        counts.missing(key(floor));
    }

    private void count(String floor, Kind kind, String tag, int count) {
        counts.count(key(floor), kind, tag, count);
    }

    /** Fills in prices that have loaded since, and what a helmet did to the last chest. What already has a price keeps it. */
    public void fillPrices() {
        if (helmet.tick(clock.getAsLong())) save.run();
        counts.fillPrices();
    }

    /**
     * Whether something was counted without a price recently enough to load prices for it. After that it takes one that
     * loads for another reason.
     */
    public boolean waiting() {
        return counts.waiting();
    }

    /** Ids of the loot in the open chest and of everything that still waits for a price. */
    public Set<String> lootTags() {
        Set<String> tags = new TreeSet<>();
        for (ChestReading.ChestItem i : chests.open()) {
            // The kind of chest only matters for the names of a few drops.
            String tag = TrackerPrices.tag(i, chests.current().run.floor, chests.current().name);
            if (tag != null) tags.add(tag);
        }
        tags.addAll(counts.waitingLoot());
        return tags;
    }

    /** The ones of them to look up on the Auction House. Empty until the Bazaar has loaded, which has most of them. */
    public TreeSet<String> auctionTags(boolean bazaarLoaded) {
        return TrackerPrices.onlyAuctions(lootTags(), book, bazaarLoaded);
    }

    // ---- resets ----

    /** What a helmet did to the last chest belongs to the statistics that chest is in, and not to the ones that start now. */
    private void settle() {
        if (helmet.settle()) save.run();
    }

    /** Starts the session's statistics over. Lifetime stays. */
    public void resetSession() {
        settle();
        counts.resetSession();
        if (stats.run != null) stats.run.countedInSession = false;
    }

    /** Starts the lifetime statistics over. The session's stay. */
    public void resetLifetime() {
        settle();
        if (stats.run != null) stats.run.counted = false;
        counts.resetLifetime();
    }
}
