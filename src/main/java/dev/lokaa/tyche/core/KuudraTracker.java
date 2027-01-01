package dev.lokaa.tyche.core;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.function.LongSupplier;
import java.util.function.Predicate;
import java.util.function.Supplier;

import dev.lokaa.tyche.core.SeenChests.Chest;
import dev.lokaa.tyche.core.TrackerStats.Bucket;
import dev.lokaa.tyche.core.TrackerStats.Kind;
import dev.lokaa.tyche.core.TrackerStats.Run;

/**
 * Counts Kuudra's reward chests, Kismets, keys and what they made, for each SkyBlock profile. It has nothing to do with the sums of the
 * dungeons' {@link ProfitTracker}. Like that one it is told what happens and never looks by itself.
 *
 * <p>A chest counts when Hypixel says in chat that you claimed it, once, whether at the end of the fight or later at Croesus or Vesuvius.
 * Its loot counts as in the panel beside it. A Kuudra Key unlocks the Paid Chest, so its cost counts with that and not with the fight.
 * A run counts with its chest: you claim either the Free or the Paid one. A Kismet counts when it is used, whatever you claim then.
 *
 * <p>A run is one fight you are at, or one run's menu opened from the list of runs.
 */
public final class KuudraTracker {

    private static final String PAID = "Paid";

    /** The statistics of every profile, as saved in config/tyche-kuudra-tracker.json. */
    public static final class Store {
        public int version = 1;
        /** By account and SkyBlock profile, as the RNG meters. The keys in each are tiers, such as "INFERNAL". */
        Map<String, TrackerStats> profiles = new TreeMap<>();

        /** Puts a loaded file in order. Throws when its numbers can't be right, so that the file is kept aside. */
        public Store check() {
            if (profiles == null) throw new IllegalStateException("no profiles in it");
            for (TrackerStats s : profiles.values()) {
                if (s == null) throw new IllegalStateException("a profile without statistics");
                s.check();
            }
            return this;
        }
    }

    private final Store store;
    private final Supplier<String> profile;
    private final Supplier<Settings> settings;
    private final PriceBook book;
    private final Predicate<String> medianLoading;
    private final LongSupplier clock;
    private final Runnable save;
    /** The sums of each profile that was played or has saved ones. */
    private final Map<String, TrackerCounts> counts = new HashMap<>();

    /** The tier of the fight you are at, or null anywhere else, and that fight. */
    private String area = null;
    private Run fight = null;
    private boolean over = false;
    /** The run whose chests are open at Croesus or Vesuvius, or null. */
    private Run visit = null;
    private final SeenChests chests = new SeenChests(KuudraTracker::showsCost, this::rerolled);
    /** Whether the reward chest that was open last is one of Kuudra's, for the chat line of a Kismet, which is the same in dungeons. */
    private boolean ours = false;
    private final StackedLines lines = new StackedLines();
    /** What the Archfiend Helmet did, for the profile that claimed a chest last. */
    private final Map<String, DoubleOrNothing> helmets = new HashMap<>();

    /**
     * @param profile       the account and SkyBlock profile being played
     * @param medianLoading whether what an item usually sells for is still on its way
     * @param save          saves the store
     */
    public KuudraTracker(Store store, Supplier<String> profile, Supplier<Settings> settings, PriceBook book, Predicate<String> medianLoading,
                         LongSupplier clock, Runnable save) {
        this.store = store;
        this.profile = profile;
        this.settings = settings;
        this.book = book;
        this.medianLoading = medianLoading;
        this.clock = clock;
        this.save = save;
        store.profiles.keySet().forEach(this::counts);
    }

    public Store store() {
        return store;
    }

    private TrackerCounts counts(String id) {
        return counts.computeIfAbsent(id, k -> new TrackerCounts(store.profiles.computeIfAbsent(k, n -> new TrackerStats()), (kind, tag) ->
                // What the Emissary asks for a key differs by profile, and only the one being played has it at hand.
                kind == Kind.KEY && !k.equals(profile.get()) ? null : TrackerPrices.kuudraUnit(kind, tag, settings.get(), book, medianLoading, clock.getAsLong()), clock, save));
    }

    /** The sums of the profile being played. */
    private TrackerCounts counts() {
        return counts(profile.get());
    }

    /** What the player chose to look at, on the profile being played. */
    public Bucket view() {
        Settings s = settings.get();
        TrackerCounts mine = counts.get(profile.get());
        return mine == null ? new Bucket() : mine.view(s.kuudraTrackerPeriod, s.trackedTiers(), s.sellMode);
    }

    /** What all choices of tiers and periods have between them, see {@link TrackerCounts#everything}. */
    public Bucket everything() {
        TrackerCounts mine = counts.get(profile.get());
        return mine == null ? new Bucket() : mine.everything();
    }

    /** Hypixel named the profile, so what was counted before that belongs to it. */
    public void named(String unnamed, String id) {
        TrackerCounts early = counts.remove(unnamed);
        store.profiles.remove(unnamed);
        if (early == null) return;
        counts(id).take(early);
        save.run();
    }

    // ---- where you are ----

    /** You changed servers. */
    public void worldChanged() {
        area = null;
        fight = null;
        over = false;
        list();
    }

    /** @param tier the tier that the sidebar says you fight, or null when it says none */
    public void sidebar(String tier) {
        if (tier != null) area = tier;
    }

    /** The fight is won. Its chests come next. */
    public void fightWon() {
        over = true;
    }

    /** Whether a fight was won here and you haven't left yet. */
    public boolean afterFight() {
        return over;
    }

    /** The list of runs is open, at Croesus or Vesuvius. */
    public void list() {
        visit = null;
        ours = false;
        chests.forget();
    }

    /** The menu with one run's chests is open. Going back to it from a chest is the same visit. */
    public void runMenu(String tier) {
        if (visit == null || !tier.equals(visit.floor)) visit = visit(tier);
    }

    private Run visit(String tier) {
        chests.forget();
        Run run = new Run();
        run.floor = tier;
        return run;
    }

    /** The menu with one run's chests shows this Free Chest, or null for none. Its loot is what a Paid Chest has to beat. */
    public void freeChest(ChestReading free) {
        saw(here(), free);
    }

    /** Whether the run's menu can tell what a reroll changed. */
    public boolean unjudged() {
        return chests.unjudged();
    }

    /** The run's menu lists its Paid Chest. */
    public void listedPaid(ChestReading paid) {
        chests.listed(PAID, paid);
    }

    private static void saw(Run run, ChestReading free) {
        if (free != null && !free.alreadyOpened() && !free.items().isEmpty()) run.free = free;
    }

    /** The run a chest opened now belongs to. */
    private Run here() {
        if (visit != null) return visit;
        if (area == null) return visit = visit(null);
        if (fight == null) fight = new Run();
        return fight;
    }

    // ---- chests ----

    /** A reward chest was opened. */
    public void opened(boolean kuudra) {
        ours = kuudra;
    }

    /**
     * One of Kuudra's reward chests is open. Call it as often as you like.
     *
     * @param chest "Free" or "Paid"
     * @param menu  the open menu itself; another one means the chest was opened again
     */
    public void look(String chest, ChestReading reading, Object menu) {
        if (reading.openLore().isEmpty()) return; // not all here yet, or some other menu with that title
        if (chests.look(chest, reading, menu, this::here)) countRerolls(chests.current().run, reading);
        if (!chest.equals(PAID)) saw(chests.current().run, reading);
    }

    private static boolean showsCost(ChestReading r) {
        return r.shownCost() != null || KuudraKey.asked(r.openLore());
    }

    /** The open chest's feather is clicked. */
    public void rerollClicked() {
        chests.rerollClicked();
    }

    /** One line of Hypixel's chat. */
    public void chat(String line) {
        helmet().chat(line, clock.getAsLong());
        String claimed = CroesusEntry.boughtKuudra(line);
        boolean kismet = TrackerText.usedKismet(line);
        // The dungeons' Kismets too, because a count goes on from them.
        int times = claimed != null || kismet ? lines.news(line) : 0;
        if (claimed != null && times > 0) {
            claim(claimed);
            for (int i = 1; i < times; i++) unseen(claimed);
        } else if (ours && kismet && times > 0) useKismet(times);
        else if (CroesusEntry.finishesKuudra(line)) fightWon();
    }

    private void useKismet(int times) {
        Chest open = chests.current();
        Run run = open != null ? open.run : here();
        run.chatRerolls += times;
        countRerolls(run, open == null ? null : open.lastSeen());
        chests.rerolled();
    }

    /** The chat and the feather tell of the same reroll, so it is one of the two and never their sum. */
    private void countRerolls(Run run, ChestReading reading) {
        String tier = key(tier(run, reading));
        while (run.countedRerolls < Math.max(run.chatRerolls, run.sawRerolled ? 1 : 0)) {
            run.countedRerolls++;
            for (Bucket b : counts().buckets(tier)) b.rerolls++;
            counts().count(tier, Kind.KISMET, TrackerPrices.KISMET, 1);
            save.run();
        }
    }

    private DoubleOrNothing helmet() {
        return helmets.computeIfAbsent(profile.get(), k -> new DoubleOrNothing(counts(k)));
    }

    /** A chest was seen before and after its reroll. You could have taken the Free Chest either way. */
    private void rerolled(Chest c, ChestReading before, ChestReading after) {
        KuudraTables.Tier tier = KuudraTables.tier(tier(c.run, after));
        if (tier == null || !c.name.equals(PAID)) return;
        TrackerStats.Side was = side(tier, before), is = side(tier, after), free = free(tier, c.run.free);
        if (was != null && is != null && free != null) counts().swap(tier.id(), was, is, free);
    }

    /** What a Paid Chest held, with its key, or null when something in it can't be told. */
    private TrackerStats.Side side(KuudraTables.Tier tier, ChestReading r) {
        List<TrackerStats.Part> parts = new ArrayList<>(List.of(new TrackerStats.Part(Kind.KEY, tier.id(), 1)));
        for (KuudraCalculator.Amount a : KuudraCalculator.paid(tier, settings.get(), book, r)) {
            if (a.tag() == null) return null;
            add(parts, a);
        }
        return new TrackerStats.Side(parts, 0);
    }

    /** What the run's Free Chest held, or the tier's average one if it wasn't seen, as for the verdict. Null when something in it can't be told. */
    private TrackerStats.Side free(KuudraTables.Tier tier, ChestReading r) {
        List<TrackerStats.Part> parts = new ArrayList<>();
        if (r == null) {
            if (tier.freeEssence() > 0) parts.add(new TrackerStats.Part(Kind.LOOT, KuudraCalculator.CRIMSON_ESSENCE, tier.freeEssence()));
            return new TrackerStats.Side(parts, 0);
        }
        for (KuudraCalculator.Amount a : KuudraCalculator.free(r)) {
            if (a.tag() == null) return null;
            add(parts, a);
        }
        return new TrackerStats.Side(parts, 0);
    }

    private void add(List<TrackerStats.Part> parts, KuudraCalculator.Amount loot) {
        for (KuudraCalculator.Amount p : KuudraSalvage.counted(loot, settings.get())) parts.add(new TrackerStats.Part(Kind.LOOT, p.tag(), p.count()));
    }

    /** Tells the helmet what was in the chest, each item in the amounts it was counted at. */
    private void helmet(String key, ChestReading r, List<KuudraCalculator.Amount> loot) {
        DoubleOrNothing helmet = helmet();
        helmet.bought(key, clock.getAsLong());
        List<KuudraCalculator.Amount> left = new ArrayList<>(loot);
        for (ChestReading.ChestItem i : r.items()) {
            String tag = ChestEvaluator.extraTag(i);
            KuudraCalculator.Amount a = left.stream().filter(l -> l.tag() != null && l.tag().equals(tag)).findFirst().orElse(null);
            if (a == null) continue;
            left.remove(a);
            helmet.add(i, KuudraSalvage.counted(a, settings.get()).stream().map(p -> new DoubleOrNothing.Part(p.tag(), p.count())).toList());
        }
    }

    private void claim(String name) {
        Chest c = chests.get(name);
        boolean open = c != null && !c.bought;
        Run run = open ? c.run : here();
        if (!run.bought.isEmpty()) {
            if (run.bought.contains(name) && (!open || !c.seen())) return; // the same line again
            // You can claim only one of a run's two, so this is another run whose beginning was missed.
            Run next = new Run();
            if (run == visit) visit = next;
            else fight = next;
            run = next;
        }
        run.bought.add(name);
        if (open) chests.judge(c);
        ChestReading r = open ? c.reading() : null;
        KuudraTables.Tier tier = KuudraTables.tier(tier(run, open ? c.lastSeen() : null));
        String key = key(tier == null ? null : tier.id());
        boolean paid = name.equals(PAID);
        TrackerCounts sums = counts();
        sums.run(run, key, true);
        for (Bucket b : sums.buckets(key)) {
            b.chests++;
            b.paid = (b.paid == null ? 0 : b.paid) + (paid ? 1 : 0);
        }
        if (r == null) {
            sums.missing(key); // claimed without its contents ever being seen
        } else {
            // Without its tier the amounts are taken as shown.
            List<KuudraCalculator.Amount> loot = paid && tier != null ? KuudraCalculator.paid(tier, settings.get(), book, r) : KuudraCalculator.free(r);
            for (KuudraCalculator.Amount a : loot) {
                if (a.tag() == null) sums.missing(key);
                else for (KuudraCalculator.Amount part : KuudraSalvage.counted(a, settings.get())) sums.count(key, Kind.LOOT, part.tag(), part.count());
            }
            helmet(key, r, loot);
        }
        // Every Paid Chest takes one, whether its button was read or not.
        if (paid && tier == null) sums.missing(key);
        else if (paid) sums.count(key, Kind.KEY, tier.id(), 1);
        if (open) c.bought = true;
        save.run();
    }

    /** A chest of some other run was claimed, as only a chat mod's count tells. Each run has one, so it is a run too, of a tier and with loot nobody saw. */
    private void unseen(String name) {
        for (Bucket b : counts().buckets(TrackerStats.UNKNOWN)) {
            b.runs++;
            b.chests++;
            b.paid = (b.paid == null ? 0 : b.paid) + (name.equals(PAID) ? 1 : 0);
        }
        counts().missing(TrackerStats.UNKNOWN);
        save.run();
    }

    /** The tier of a run by its chest's key or book, else by its menu or the fight you are at, or null. */
    private String tier(Run run, ChestReading reading) {
        KuudraCalculator.TierPick own = reading == null ? null : KuudraCalculator.detectTier(reading, null);
        String tier = own != null && !own.guessed() ? own.tier().id() : run.floor != null ? run.floor : run == fight ? area : null;
        if (tier != null) run.floor = tier;
        return tier;
    }

    /** Where a tier's sums are. One that nothing named is only in the sum of all. */
    private static String key(String tier) {
        return KuudraTables.tier(tier) == null ? TrackerStats.UNKNOWN : tier;
    }

    // ---- prices ----

    /** Fills in prices that have loaded since, on every profile. What already has one keeps it. */
    public void fillPrices() {
        for (DoubleOrNothing helmet : helmets.values()) if (helmet.tick(clock.getAsLong())) save.run();
        counts.values().forEach(TrackerCounts::fillPrices);
    }

    /** Whether something was counted without a price recently enough to load prices for it. */
    public boolean waiting() {
        return counts.values().stream().anyMatch(TrackerCounts::waiting);
    }

    /** Ids of the loot in the open chest and of everything that still waits for a price. */
    public Set<String> lootTags() {
        Set<String> tags = new TreeSet<>();
        for (ChestReading.ChestItem i : chests.open()) {
            String tag = ChestEvaluator.extraTag(i);
            if (tag != null) tags.add(tag);
        }
        for (TrackerCounts c : counts.values()) if (c.waiting()) tags.addAll(c.waitingLoot());
        return tags;
    }

    /** The ones of them to look up on the Auction House. */
    public TreeSet<String> auctionTags(boolean bazaarLoaded) {
        return TrackerPrices.onlyAuctions(lootTags(), book, bazaarLoaded);
    }

    // ---- resets ----

    /** What a helmet did to the last chest belongs to the statistics that chest is in, and not to the ones that start now. */
    private void settle() {
        if (helmet().settle()) save.run();
    }

    /** Starts the session's statistics of this profile over. Lifetime stays. */
    public void resetSession() {
        settle();
        counts().resetSession();
        for (Run run : new Run[]{fight, visit}) if (run != null) run.countedInSession = false;
    }

    /** Starts the lifetime statistics of this profile over. The session's stay. */
    public void resetLifetime() {
        settle();
        for (Run run : new Run[]{fight, visit}) if (run != null) run.counted = false;
        counts().resetLifetime();
    }
}
