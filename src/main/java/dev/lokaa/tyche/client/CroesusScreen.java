package dev.lokaa.tyche.client;

import dev.lokaa.tyche.core.ChestDetector;
import dev.lokaa.tyche.core.ChestReading;
import dev.lokaa.tyche.core.CroesusEntry;
import dev.lokaa.tyche.core.CroesusProfits;
import dev.lokaa.tyche.core.CroesusReader;
import dev.lokaa.tyche.core.CroesusRuns;
import dev.lokaa.tyche.core.Every;
import dev.lokaa.tyche.core.KuudraCalculator;
import dev.lokaa.tyche.core.KuudraProfits;
import dev.lokaa.tyche.core.KuudraTables;
import dev.lokaa.tyche.core.LootItem;
import dev.lokaa.tyche.core.LootTables;
import dev.lokaa.tyche.core.Milestone;
import dev.lokaa.tyche.core.PriceBook;
import dev.lokaa.tyche.core.PriceRange;
import dev.lokaa.tyche.core.RunChests;
import dev.lokaa.tyche.core.RunPlan;
import dev.lokaa.tyche.core.RunReroll;
import dev.lokaa.tyche.core.RunVerdicts;
import dev.lokaa.tyche.core.Settings;
import dev.lokaa.tyche.core.TrackerText;
import dev.lokaa.tyche.price.PriceFetcher;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.ItemLore;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Predicate;

import static dev.lokaa.tyche.core.KismetCalculator.fmtCoins;

/**
 * Croesus's menus. In a run's menu the panel lists every chest's profit. The one to reroll first has a gold slot, and the one to
 * open a green one, or a light blue one when it takes a key. In the list of runs each slot's colour says whether there is a chest to
 * open or a second one that is worth a key, and a feather that its reroll is used. The panel there warns about unclaimed runs.
 * It only draws.
 */
final class CroesusScreen {

    private CroesusScreen() {}

    private static final long REFRESH_MS = 250, VALUE_MS = 1000;
    /**
     * How long the list has to stay the same before all of it counts as there, and how long when a run is clicked, whose player
     * sees it already. Until then it is looked at more often, or a quick click would come before the runs are known.
     */
    private static final long ARRIVED_MS = 250, CLICKED_MS = 100, ARRIVING_MS = 20;

    /** A slot's colour behind its item, 0 for none, and whether it gets a feather. */
    private record Mark(Slot slot, int color, boolean feather) {}

    private static List<Mark> marks = List.of();
    private static AbstractContainerScreen<?> marked = null;
    private static long markedAt = 0;
    private static ItemStack feather = null;

    /**
     * What the list of runs shows.
     *
     * @param stacks   the items that it was read off. A server that changes a slot puts another stack there
     * @param items    how many of them weren't empty. One that you take is emptied in its place
     * @param entries  the runs by slot
     * @param filtered whether a filter leaves some out
     * @param empty    whether it says that there are none
     * @param buttons  the ones that it has to close it and to turn the page
     */
    private record Page(List<ItemStack> stacks, long items, Map<Integer, CroesusEntry> entries, boolean filtered, boolean empty, Set<String> buttons) {
        boolean sameStacks(List<Slot> slots) {
            if (slots.size() != stacks.size()) return false;
            for (int i = 0; i < slots.size(); i++) if (slots.get(i).getItem() != stacks.get(i)) return false;
            return items(stacks) == items;
        }

        static long items(List<ItemStack> stacks) {
            return stacks.stream().filter(s -> !s.isEmpty()).count();
        }

        /** Whether nothing else changed than the item in this slot, which a click took out. */
        boolean sameBut(int taken, List<Slot> slots) {
            if (slots.size() != stacks.size()) return false;
            for (int i = 0; i < slots.size(); i++) if (i != taken && slots.get(i).getItem() != stacks.get(i)) return false;
            return true;
        }

        boolean says(Page other) {
            return entries.equals(other.entries) && filtered == other.filtered && empty == other.empty;
        }

        /** Whether its buttons are those of this page. They still are the ones of the page before it, or missing, while its items arrive. */
        boolean isPage(int number, int of) {
            return buttons.contains(CLOSE) && buttons.contains(NEXT) == number < of && buttons.contains(PREVIOUS) == number > 1;
        }
    }

    private static final String CLOSE = "Close", NEXT = "Next Page", PREVIOUS = "Previous Page";

    /** The runs on the page by slot, once the page stayed the same for a while and so has arrived. */
    private static Map<Integer, CroesusRuns.Run> runs = Map.of();
    /**
     * The runs that the page seems to have, by slot, as soon as it looks whole, or null before that. Only the colours go by it, and only until {@link #runs}
     * are there. Without it they would come a quarter of a second after the items.
     */
    private static Map<Integer, CroesusRuns.Run> guessed = null;
    private static Page lastPage = null;
    private static boolean pageKnown = false;
    private static long pageSince = 0;
    private static long openedAt = 0;
    /** What the colours say of each run on the page. They keep what they said while newer prices load, so nothing else goes by them. */
    private static Map<CroesusRuns.Run, CroesusRuns.Second> shown = Map.of();
    private static long valuedAt = 0;

    /** What the panel says to do in the run's menu that is open, or null while it waits for prices. */
    private static RunPlan plan = null;

    /** How long the server may take to answer a click on a chest before the panel goes by what the menu shows without it. */
    private static final long TAKEN_MS = 5000;

    /** The slot that was clicked last in the menu that is open, or null, and when that was. In the list only a run's counts. */
    private static Slot taken = null;
    private static long takenAt = 0;

    static RunPlan plan() {
        return plan;
    }

    /**
     * A slot of a run's menu, or a run in the list, is about to be clicked. The game takes its item out at once, and only the server's answer brings
     * it back or opens what was clicked. Until then the chest or the run isn't gone.
     */
    static void taking(AbstractContainerScreen<?> screen, Slot slot) {
        if (screen == marked && !holds(screen) && !slot.getItem().isEmpty()) {
            taken = slot;
            takenAt = System.currentTimeMillis();
        }
    }

    /** Whether the panel and the marks of this menu stay as they are, because a click took an item out that the server hasn't answered yet. */
    static boolean holds(AbstractContainerScreen<?> screen) {
        return taken != null && screen == marked && taken.getItem().isEmpty() && !Every.due(System.currentTimeMillis(), takenAt, TAKEN_MS);
    }

    static void forgetPlan() {
        plan = null;
    }

    /** How many runs without an opened chest there are on all pages, or -1 when that isn't known or the page that is open leaves some out. */
    static int unclaimed(AbstractContainerScreen<?> screen) {
        CroesusRuns all = CroesusWatcher.runs();
        boolean whole = screen == marked && pageKnown && !lastPage.filtered() && !CroesusEntry.isKuudraOnly(screen.getTitle().getString());
        return whole && all.exact() ? all.count() : -1;
    }

    /** Hooks up a menu that was just opened. A Kuudra run's is only known by its items, which can arrive later. */
    static void opened(AbstractContainerScreen<?> screen) {
        String title = screen.getTitle().getString();
        boolean list = TrackerText.isCroesus(title);
        marks = List.of();
        plan = null;
        taken = null;
        marked = screen;
        markedAt = valuedAt = 0;
        runs = Map.of();
        guessed = null;
        shown = Map.of();
        lastPage = null;
        pageKnown = false;
        openedAt = System.currentTimeMillis();
        if (list) CroesusWatcher.open(null);
        // Behind the items, but in front of the menu's picture.
        ScreenEvents.afterBackground(screen).register((s, g, mouseX, mouseY, delta) -> {
            if (list) lookAtRuns(screen);
            if (screen == marked) drawColors(screen, g);
        });
        ScreenEvents.afterForeground(screen).register((s, g, mouseX, mouseY, delta) -> {
            if (screen == marked) drawIcons(screen, g);
        });
        ScreenEvents.remove(screen).register(s -> {
            if (list) CroesusWatcher.save();
            if (screen != marked) return;
            marks = List.of();
            marked = null;
            taken = null;
            lastPage = null;
        });
    }

    // ---- the list of runs ----

    private static void lookAtRuns(AbstractContainerScreen<?> screen) {
        long now = System.currentTimeMillis();
        if (screen != marked || !Every.due(now, markedAt, pageKnown ? REFRESH_MS : ARRIVING_MS)) return;
        markedAt = now;
        // Without the clicked run it would look like another page, whose runs have no colours yet, and a slow answer would have that run forgotten.
        if (holds(screen) && lastPage.sameBut(taken.index, ChestScanner.slots(screen))) return;
        Settings s = TycheClient.settings();
        Map<Integer, CroesusEntry> page = readPage(screen, now, false);
        if (!pageKnown && guessed == null && runs.isEmpty() && looksWhole(screen, now)) {
            guessed = guess(screen, now);
            valuedAt = 0;
        }
        // All colours of a page come at once, so none does before its runs are known.
        if (!pageKnown && guessed == null && runs.isEmpty()) {
            marks = List.of();
            return;
        }
        if (Every.due(now, valuedAt, VALUE_MS)) {
            valuedAt = now;
            valueRuns(s);
        }
        List<Mark> out = new ArrayList<>();
        if (s.enabled && (s.croesusRuns || s.croesusKeys)) {
            for (Map.Entry<Integer, CroesusEntry> e : page.entrySet()) {
                Slot slot = screen.getMenu().slots.get(e.getKey());
                if (tooLow(e.getKey())) {
                    // It looks like one that is done, because there is nothing to do in either.
                    if (s.croesusRuns) out.add(new Mark(slot, Marks.done(Marks.RUN), e.getValue().rerolled()));
                    continue;
                }
                CroesusRuns.Run run = onPage().get(e.getKey());
                if (s.croesusRuns) out.add(new Mark(slot, color(e.getValue().state(), run, s), e.getValue().rerolled()));
                else if (second(run) == CroesusRuns.Second.WORTH_KEY) out.add(new Mark(slot, Marks.key(Marks.CHEST), false));
            }
        }
        marks = out;
    }

    /** What a run is marked with. */
    private static int color(CroesusReader.RunState state, CroesusRuns.Run run, Settings s) {
        if (state == CroesusReader.RunState.DONE) return Marks.done(Marks.RUN);
        if (state == CroesusReader.RunState.UNOPENED) return Marks.open(Marks.RUN);
        CroesusRuns.Second second = second(run);
        if (second == CroesusRuns.Second.WORTH_KEY) return Marks.key(Marks.CHEST);
        // Without a colour it isn't known yet whether there is another chest to open.
        return !s.croesusKeys || second == CroesusRuns.Second.NOT_WORTH_KEY ? Marks.done(Marks.RUN) : 0;
    }

    /** What the colours say of a run's second chest. The run is null when it isn't known. */
    private static CroesusRuns.Second second(CroesusRuns.Run run) {
        return run == null ? CroesusRuns.Second.UNKNOWN : shown.getOrDefault(run, CroesusRuns.Second.UNKNOWN);
    }

    /** Whether the run in this slot is known to have only chests that can't be opened. */
    private static boolean tooLow(int slot) {
        CroesusRuns.Run run = onPage().get(slot);
        return run != null && run.tooLow();
    }

    /** The runs by slot that the colours go by. */
    private static Map<Integer, CroesusRuns.Run> onPage() {
        return runs.isEmpty() && guessed != null ? guessed : runs;
    }

    /**
     * Whether the page looks as if all of it is there, which is good enough for its colours: its buttons are, and as many runs as it must have. Hypixel
     * sends the runs and then the buttons, within about 50 ms. With a filter or fewer runs than are known, it has to stay the same for a moment.
     */
    private static boolean looksWhole(AbstractContainerScreen<?> screen, long now) {
        String title = screen.getTitle().getString();
        int[] number = CroesusEntry.page(title);
        if (lastPage.entries().isEmpty() || !lastPage.isPage(number[0], number[1])) return false;
        return Every.due(now, pageSince, CLICKED_MS)
                || !lastPage.filtered() && CroesusWatcher.runs().listsAll(lastPage.entries().size(), number[0], number[1], CroesusEntry.isKuudraOnly(title), now);
    }

    /** The runs of the page by slot, as far as they are certain, without telling {@link CroesusRuns} that it was read. */
    private static Map<Integer, CroesusRuns.Run> guess(AbstractContainerScreen<?> screen, long now) {
        String title = screen.getTitle().getString();
        int[] number = CroesusEntry.page(title);
        List<CroesusRuns.Run> found = CroesusWatcher.runs().guess(List.copyOf(lastPage.entries().values()), number[0], number[1], lastPage.filtered(),
                CroesusEntry.isKuudraOnly(title), now);
        Map<Integer, CroesusRuns.Run> bySlot = new HashMap<>();
        int i = 0;
        for (int slot : lastPage.entries().keySet()) {
            CroesusRuns.Run run = found.get(i++);
            if (run != null) bySlot.put(slot, run);
        }
        return bySlot;
    }

    /**
     * Reads the page that is open and finds its runs among the ones the mod knows. Returns its runs by slot.
     *
     * @param clicked whether one of them is being clicked. The page has to have stayed the same for less long then, so some of its
     *                runs may still be missing, and it is read again if it stays open
     */
    private static Map<Integer, CroesusEntry> readPage(AbstractContainerScreen<?> screen, long now, boolean clicked) {
        List<Slot> slots = ChestScanner.slots(screen);
        Page page = lastPage != null && lastPage.sameStacks(slots) ? lastPage : look(slots);
        boolean same = lastPage != null && page.says(lastPage);
        if (!same) {
            pageKnown = false;
            pageSince = now;
            runs = Map.of(); // another run may be in a slot now, and a click there must not count for the old one
            guessed = null;
        }
        lastPage = page;
        Map<Integer, CroesusEntry> entries = page.entries();
        // Who clicks a run before that still saw it, and its chests come next.
        boolean there = same && Every.due(now, pageSince, clicked ? CLICKED_MS : ARRIVED_MS) || clicked && looksWhole(screen, now);
        if (same && pageKnown || !there || entries.isEmpty() && (!page.empty() || page.filtered())) return entries;
        String title = screen.getTitle().getString();
        int[] number = CroesusEntry.page(title);
        List<CroesusEntry> listed = List.copyOf(entries.values());
        boolean kuudra = CroesusEntry.isKuudraOnly(title);
        List<CroesusRuns.Run> found = clicked ? CroesusWatcher.runs().seeEarly(listed, number[0], number[1], page.filtered(), kuudra, now)
                : CroesusWatcher.runs().see(listed, number[0], number[1], page.filtered(), kuudra, now);
        Map<Integer, CroesusRuns.Run> bySlot = new HashMap<>();
        int i = 0;
        for (int slot : entries.keySet()) bySlot.put(slot, found.get(i++));
        runs = bySlot;
        pageKnown = !clicked;
        valuedAt = 0;
        CroesusWatcher.changed();
        return entries;
    }

    /** Reads every item of the page. */
    private static Page look(List<Slot> slots) {
        Map<Integer, CroesusEntry> entries = new LinkedHashMap<>();
        boolean filtered = false, empty = false;
        Set<String> buttons = new HashSet<>();
        for (Slot slot : slots) {
            if (slot.getItem().isEmpty()) continue;
            String name = ChestDetector.plain(slot.getItem().getHoverName().getString());
            List<String> lore = lore(slot.getItem());
            if (name.equalsIgnoreCase("No Treasures!")) empty = true;
            if (CroesusEntry.isFiltering(name, lore)) filtered = true;
            if (name.equals(CLOSE) || name.equals(NEXT) || name.equals(PREVIOUS)) buttons.add(name);
            CroesusEntry entry = CroesusEntry.read(name, lore, usedKismet(slot.getItem()), openedAt);
            if (entry != null) entries.put(slot.index, entry);
        }
        List<ItemStack> stacks = slots.stream().map(Slot::getItem).toList();
        return new Page(stacks, Page.items(stacks), entries, filtered, empty, buttons);
    }

    /** Works out which runs of the page are worth a key at today's prices. */
    private static void valueRuns(Settings s) {
        shown = Map.of();
        if (!s.enabled || !s.croesusKeys) return;
        PriceBook book = TycheClient.book();
        PriceFetcher prices = TycheClient.prices();
        Collection<CroesusRuns.Run> page = onPage().values();
        Set<String> tags = new LinkedHashSet<>(), tables = new LinkedHashSet<>();
        Map<CroesusRuns.Run, Set<String>> held = new HashMap<>();
        Map<CroesusRuns.Run, List<String>> needed = new HashMap<>();
        for (CroesusRuns.Run run : page) {
            Set<String> chests = CroesusRuns.tags(run);
            held.put(run, chests);
            tags.addAll(chests);
            List<String> all = new ArrayList<>(chests);
            Set<String> table = CroesusRuns.tables(run);
            tables.addAll(table);
            all.addAll(table);
            needed.put(run, all);
        }
        boolean loaded = true;
        if (!tags.isEmpty()) {
            prices.refreshIfStale(s, null, auctionTags(tags), false);
            loaded = prices.bazaarLoaded();
            if (loaded) {
                // The run that is opened next needs its prices more.
                prices.refreshMedians(s, List.of(), tags);
                // What a run holds that is opened next still comes before these.
                prices.loadShown(s, tables);
            }
        }
        long now = System.currentTimeMillis();
        Predicate<String> unchecked = tag -> prices.medianLoading(s, tag);
        Map<CroesusRuns.Run, CroesusRuns.Second> verdicts = new HashMap<>();
        for (CroesusRuns.Run run : page) {
            CroesusRuns.Second second = !loaded ? CroesusRuns.Second.UNKNOWN
                    : CroesusRuns.second(run, s, book, prices::loading, prices::failed, unchecked);
            CroesusRuns.Verdict before = run.shown();
            PriceRange range = loaded && second == CroesusRuns.Second.UNKNOWN ? prices.range(s, held.get(run), needed.get(run)) : null;
            verdicts.put(run, RunVerdicts.of(run, second, s, book, loaded, range, prices::loading, prices::failed, unchecked, now));
            if (run.shown() != before) CroesusWatcher.changed();
        }
        shown = verdicts;
    }

    /** A slot of the list was clicked, so its run's chests come next. */
    static void picked(AbstractContainerScreen<?> screen, Slot slot) {
        if (screen == marked && !pageKnown) readPage(screen, System.currentTimeMillis(), true);
        CroesusRuns.Run run = runs.get(slot.index);
        CroesusWatcher.open(run);
        TycheClient.runReroll().picked(usedKismet(slot.getItem()) || run != null && run.rerolled, run == null ? null : run.grade);
        if (screen == marked && lastPage != null && lastPage.entries().containsKey(slot.index)) taking(screen, slot);
    }

    /** The panel beside the list: whether an unclaimed run is about to be lost. {@link UnclaimedWidget} has the count. */
    static void buildList(List<Overlay.Line> out, Settings s) {
        if (!s.croesusCounter || !pageKnown) return;
        CroesusRuns all = CroesusWatcher.runs();
        if (all.nearLimit()) row(out, "Oldest unclaimed is number", all.placeText() + " of " + CroesusRuns.LIMIT);
        long left = all.oldestLeft(System.currentTimeMillis());
        if (left >= 0 && left < CroesusRuns.EXPIRES_SOON && all.complete()) {
            row(out, "Oldest unclaimed expires in", left < 3_600_000 ? "under 1h" : left / 3_600_000 + "h");
        }
    }

    private static void row(List<Overlay.Line> out, String text, String value) {
        out.add(new Overlay.Line(Component.literal(text), Overlay.WHITE, Component.literal(value), Overlay.AMBER, 0));
    }

    /** Croesus crosses out the "Kismet Feather" line of a run once its reroll is used. */
    private static boolean usedKismet(ItemStack stack) {
        ItemLore lore = stack.get(DataComponents.LORE);
        if (lore == null) return false;
        for (Component line : lore.lines()) {
            if (!ChestDetector.plain(line.getString()).equals("Kismet Feather")) continue;
            if (line.getString().contains("§m")) return true;
            return line.visit((style, text) -> style.isStrikethrough() && text.contains("Kismet") ? Optional.of(true) : Optional.empty(),
                    Style.EMPTY).isPresent();
        }
        return false;
    }

    // ---- the chests of a run ----

    static List<CroesusProfits.Seen> chests(AbstractContainerScreen<?> screen) {
        List<CroesusProfits.Seen> chests = new ArrayList<>();
        for (Slot slot : ChestScanner.slots(screen)) {
            if (slot.getItem().isEmpty()) continue;
            ChestReading chest = CroesusReader.chest(slot.getItem().getHoverName().getString(), lore(slot.getItem()));
            if (chest != null) chests.add(new CroesusProfits.Seen(slot.index, chest));
        }
        return chests;
    }

    /** The menu says which run it is, so a floor set by hand doesn't matter here. */
    private static String floor(AbstractContainerScreen<?> screen) {
        String floor = TrackerText.runFloor(screen.getTitle().getString());
        return floor != null ? floor : TrackerWatcher.tracker().visitedFloor();
    }

    /** A slot was clicked in a menu that may be a dungeon run's. A quick click can come before the panel has read its chests. */
    static void clicked(AbstractContainerScreen<?> screen) {
        if (!TycheClient.settings().enabled || !TrackerText.isCroesusRun(screen.getTitle().getString())) return;
        String floor = floor(screen);
        if (LootTables.floor(floor) != null) CroesusWatcher.sawChests(floor, chests(screen));
    }

    /** The panel's lines in a run's menu, best chest first. Also decides which slots are marked. */
    static void build(List<Overlay.Line> out, AbstractContainerScreen<?> screen, Settings s) {
        marks = List.of();
        List<CroesusProfits.Seen> chests = chests(screen);
        if (chests.isEmpty()) return;
        String floor = floor(screen);
        if (TrackerText.ENTRANCE.equals(floor)) { // no loot table
            plan = new RunPlan(null, null, false, "I have no odds for the Entrance's chests.");
            return;
        }
        if (LootTables.floor(floor) == null) {
            plan = new RunPlan(null, null, false, "Couldn't tell which floor this run is from.");
            if (s.croesusProfits) Overlay.add(out, "Couldn't tell which floor this run is from.", Overlay.GREY);
            return;
        }

        PriceBook book = TycheClient.book();
        // The list of runs needs them to tell which run is worth a key, with or without the profits here.
        CroesusWatcher.sawChests(floor, chests);
        // So does the panel of each open chest, to tell which ones can't be opened.
        chests = TycheClient.runReroll().chests().withTooLow(chests);
        if (!s.croesusProfits) return;
        if (chests.stream().allMatch(c -> c.reading().tooLow())) {
            // Certain without any price.
            CroesusProfits none = CroesusProfits.of(floor, chests, s, book, tag -> false, tag -> false, tag -> false);
            list(out, screen, none, null, null, Set.of(), s);
            plan = plan(none, null, null, false);
            return;
        }
        Set<String> tags = CroesusProfits.tags(floor, chests);
        if (!loadPrices(out, tags, s)) return;
        PriceFetcher prices = TycheClient.prices();
        Predicate<String> unchecked = tag -> prices.medianLoading(s, tag);
        CroesusProfits profits = CroesusProfits.of(floor, chests, s, book, prices::loading, prices::failed, unchecked);
        Reroll reroll = firstReroll(floor, chests, s, tags, !loading(profits));
        // Opening a chest gives the run's reroll away, so the one for when nothing is worth opening waits until none is worth that either.
        CroesusProfits.Row toOpen = profits.best() != null ? profits.best() : reroll.first() == null && !reroll.waiting() ? profits.free() : null;
        list(out, screen, profits, toOpen, reroll.first(), tags, s);
        boolean key = chests.stream().anyMatch(c -> c.reading().alreadyOpened() || c.reading().needsChestKey());
        if (!reroll.waiting() && !loading(profits)) plan = plan(profits, toOpen, reroll.first(), key);
    }

    /** Whether what one of the chests holds still waits for a price. That comes before what a reroll could bring, which takes far longer. */
    private static boolean loading(CroesusProfits profits) {
        return profits.rows().stream().anyMatch(r -> r.state() == CroesusProfits.State.LOADING);
    }

    /**
     * @param first   the chest to reroll first, or null for none
     * @param waiting a price that could change that is on its way
     */
    private record Reroll(RunChests.First first, boolean waiting) {}

    /**
     * Remembers the run's chests for the panel of each, and says which one to reroll first.
     *
     * @param contents ids of what they hold
     * @param settled the prices of what they hold are there
     */
    private static Reroll firstReroll(String floor, List<CroesusProfits.Seen> chests, Settings s, Set<String> contents, boolean settled) {
        RunReroll run = TycheClient.runReroll();
        Set<String> tags = new LinkedHashSet<>();
        for (CroesusProfits.Seen c : chests) {
            LootTables.Floor table = LootTables.chest(floor, c.reading().title());
            if (table == null) continue;
            run.chests().list(table, c.reading());
            tags.addAll(table.soldTags());
        }
        if (run.used()) return new Reroll(null, false);
        if (!settled) return new Reroll(null, true);
        PriceFetcher prices = TycheClient.prices();
        prices.refreshIfStale(s, null, auctionTags(tags), false);
        prices.refreshMedians(s, List.of(), tags);
        if (prices.waiting(s, tags)) {
            PriceRange open = prices.range(s, contents, tags);
            if (open == null || !run.chests().settled(null, null, s, open)) return new Reroll(null, true);
        }
        return new Reroll(run.chests().first(s, TycheClient.book()), false);
    }

    /**
     * Whether this is the menu of a Kuudra run, going by its items: it has a Free or Paid Chest, and isn't one of them itself. Reads them
     * all, so ask {@link ChestScanner#isKuudraRun}, which remembers it.
     */
    static boolean looksLikeKuudraRun(AbstractContainerScreen<?> screen) {
        if (TrackerText.isKuudraChest(screen.getTitle().getString())) return false;
        boolean found = false;
        for (Slot slot : ChestScanner.slots(screen)) {
            if (slot.getItem().isEmpty()) continue;
            String name = ChestDetector.plain(slot.getItem().getHoverName().getString());
            if (ChestDetector.isOpenButton(name)) return false;
            // Asked of every chest menu, so only a chest's lore is read.
            found |= TrackerText.isKuudraChest(name) && CroesusReader.kuudraChest(name, lore(slot.getItem())) != null;
        }
        return found;
    }

    /** The Free and the Paid Chest that a Kuudra run's menu lists. */
    static List<CroesusProfits.Seen> kuudraChests(AbstractContainerScreen<?> screen) {
        List<CroesusProfits.Seen> chests = new ArrayList<>();
        for (Slot slot : ChestScanner.slots(screen)) {
            if (slot.getItem().isEmpty()) continue;
            String name = slot.getItem().getHoverName().getString();
            ChestReading chest = TrackerText.isKuudraChest(name) ? CroesusReader.kuudraChest(name, lore(slot.getItem())) : null;
            if (chest != null) chests.add(new CroesusProfits.Seen(slot.index, chest));
        }
        return chests;
    }

    /** The same lines and green slot for a Kuudra run. */
    static void buildKuudra(List<Overlay.Line> out, AbstractContainerScreen<?> screen, Settings s) {
        marks = List.of();
        List<CroesusProfits.Seen> chests = kuudraChests(screen);
        for (CroesusProfits.Seen c : chests) ChestLogger.see(c.reading());
        // The panel beside the Paid Chest weighs it against this one, with or without the list here.
        ChestReading free = KuudraProfits.free(chests);
        TycheClient.runReroll().freeChest(free);
        if (!s.croesusProfits) return;
        KuudraTables.Tier tier = KuudraProfits.tier(screen.getTitle().getString(), chests);
        if (tier == null) {
            plan = new RunPlan(null, null, false, "Couldn't tell which Kuudra tier this run is.");
            Overlay.add(out, "Couldn't tell which Kuudra tier this run is.", Overlay.GREY);
            return;
        }
        Set<String> tags = KuudraProfits.tags(chests, s);
        if (!loadPrices(out, tags, s)) return;
        PriceFetcher prices = TycheClient.prices();
        Predicate<String> unchecked = tag -> prices.medianLoading(s, tag);
        CroesusProfits profits = KuudraProfits.of(tier, chests, s, TycheClient.book(), prices::loading, prices::failed, unchecked);
        ChestReading paid = chests.stream().map(CroesusProfits.Seen::reading).filter(c -> c != free).findFirst().orElse(null);
        KuudraTables.Tier odds = paid == null ? tier : KuudraCalculator.odds(tier, s, paid);
        List<String> table = new ArrayList<>(KuudraCalculator.tags(odds, LootItem.Market.AH, s));
        table.addAll(KuudraCalculator.tags(odds, LootItem.Market.BZ, s));
        boolean settled = !TycheClient.runReroll().used() && !loading(profits) && !tags.isEmpty();
        if (settled) {
            prices.refreshKuudra(s, tier, false);
            prices.refreshMedians(s, List.of(), table);
        }
        table.addAll(tags);
        boolean ready = settled && !prices.waiting(s, table);
        if (settled && !ready) {
            PriceRange open = prices.range(s, tags, table);
            ready = open != null && chests.stream().allMatch(c -> !c.reading().title().equals(ChestDetector.PAID) || open.settles(tier, c.reading(), free, s));
        }
        RunChests.First first = ready ? KuudraProfits.first(tier, chests, s, TycheClient.book()) : null;
        list(out, screen, profits, profits.best(), first, tags, s);
        if (!loading(profits) && (ready || !settled)) plan = plan(profits, profits.best(), first, false);
        // Without ids nothing is left to open.
        if (paid != null && !tags.isEmpty()) Overlay.unreadKuudra(out, s, null, false);
    }

    /** The slots that {@link #list} marks. */
    private static RunPlan plan(CroesusProfits profits, CroesusProfits.Row toOpen, RunChests.First first, boolean key) {
        RunPlan.Target reroll = null;
        boolean failed = false;
        for (CroesusProfits.Row row : profits.rows()) {
            if (first != null && row.chest().equals(first.chest())) reroll = new RunPlan.Target(row.slot(), row.chest());
            failed |= row.state() == CroesusProfits.State.FAILED;
        }
        String why = toOpen != null ? null : profits.doubt() != null ? "The " + profits.doubt() + " Chest holds loot without a price."
                : failed ? "Some prices of this run failed to load." : profits.keyUnpriced() ? "There is no price for a Dungeon Chest Key." : null;
        if (profits.tooLow()) why = "Your class milestone was too low for this run's chests.";
        return new RunPlan(reroll, toOpen == null ? null : new RunPlan.Target(toOpen.slot(), toOpen.chest()), key, why);
    }

    /** Asks for the prices of these ids. False, with a line saying so, while there are none at all. */
    private static boolean loadPrices(List<Overlay.Line> out, Set<String> tags, Settings s) {
        TycheClient.prices().refreshIfStale(s, null, auctionTags(tags), false);
        if (Overlay.noPrices(out)) return false;
        TycheClient.prices().first(tags);
        TycheClient.prices().refreshMedians(s, tags, List.of());
        return true;
    }

    /**
     * Adds a line for each chest and marks the slots of the ones to open and to reroll.
     *
     * @param toOpen the chest to open, or null
     * @param first  the chest to reroll before anything is opened, or null
     */
    private static void list(List<Overlay.Line> out, AbstractContainerScreen<?> screen, CroesusProfits profits, CroesusProfits.Row toOpen,
                             RunChests.First first, Set<String> tags, Settings s) {
        if (profits.rows().stream().anyMatch(r -> r.state() == CroesusProfits.State.LOCKED)) Overlay.add(out, Milestone.TOO_LOW, Overlay.AMBER);
        if (first != null) Overlay.rerollFirst(out, first);
        if (first != null && first.gradeUnseen()) Overlay.add(out, Overlay.NO_SCORE, Overlay.GREY);
        List<Mark> found = new ArrayList<>();
        boolean partial = false;
        for (CroesusProfits.Row row : profits.rows()) {
            boolean known = row.state() == CroesusProfits.State.KNOWN;
            String value = switch (row.state()) {
                case KNOWN -> fmtCoins(row.profit(), true) + (row.partial() ? "*" : "");
                case LOADING -> "...";
                case FAILED -> "No price";
                case OPENED -> "Opened";
                case GONE, LOCKED -> "Can't open";
            };
            int color = !known ? Overlay.GREY : row.profit() >= 0 ? Overlay.GREEN : Overlay.RED;
            // An opened chest can't be rerolled anymore, so the reroll comes first.
            boolean reroll = first != null && row.chest().equals(first.chest()), key = row == profits.forKey(), best = row == toOpen;
            out.add(new Overlay.Line(Component.literal(row.chest() + " Chest"), row.state().compareTo(CroesusProfits.State.OPENED) >= 0 ? Overlay.GREY : color(row.chest()),
                    Component.literal(value), color, reroll ? Marks.reroll(Marks.ROW) : key ? Marks.key(Marks.ROW) : best ? Marks.open(Marks.ROW) : 0));
            if (reroll || key || best) found.add(new Mark(screen.getMenu().slots.get(row.slot()), reroll ? Marks.reroll(Marks.CHEST) : key ? Marks.key(Marks.CHEST) : Marks.open(Marks.CHEST), false));
            partial |= known && row.partial();
        }
        if (partial) Overlay.add(out, "* Some of its loot isn't counted", Overlay.GREY);
        if (profits.doubt() != null) Overlay.add(out, "None marked: " + profits.doubt() + " holds loot without a price", Overlay.AMBER);
        if (profits.keyUnpriced()) Overlay.add(out, Overlay.NO_KEY_PRICE, Overlay.AMBER);
        String problem = profits.tooLow() ? null : TycheClient.prices().problem(s, tags);
        if (problem != null) Overlay.add(out, problem, Overlay.AMBER);

        marks = found;
    }

    /** The ones the Bazaar doesn't sell. Nothing until it has answered, because it has most of them. */
    private static Set<String> auctionTags(Set<String> tags) {
        Set<String> out = new LinkedHashSet<>();
        if (!TycheClient.prices().bazaarLoaded()) return out;
        for (String tag : tags) if (TycheClient.book().soldAtAuction(tag)) out.add(tag);
        return out;
    }

    /** The chest's own colour, light enough to read on the panel. */
    private static int color(String chest) {
        return switch (chest) {
            case "Wood" -> 0xFFC68B59;
            case "Gold" -> 0xFFFACC15;
            case "Diamond" -> 0xFF67E8F9;
            case "Emerald" -> 0xFF4ADE80;
            case "Obsidian" -> 0xFFC084FC;
            case "Paid" -> 0xFFFB923C;
            default -> 0xFFA8A29E;
        };
    }

    // ---- drawing ----

    private static void drawColors(AbstractContainerScreen<?> screen, GuiGraphicsExtractor g) {
        for (Mark m : marks) {
            int x = ChestScanner.menuLeft(screen) + m.slot().x, y = ChestScanner.menuTop(screen) + m.slot().y;
            g.fill(x, y, x + 16, y + 16, m.color());
        }
    }

    /** The feather in the lower right corner. */
    private static void drawIcons(AbstractContainerScreen<?> screen, GuiGraphicsExtractor g) {
        if (marks.isEmpty()) return;
        if (feather == null) feather = new ItemStack(Items.FEATHER);
        for (Mark m : marks) {
            if (!m.feather()) continue;
            g.pose().pushMatrix();
            g.pose().translate(ChestScanner.menuLeft(screen) + m.slot().x + 6, ChestScanner.menuTop(screen) + m.slot().y + 6);
            g.pose().scale(0.7f, 0.7f);
            g.fakeItem(feather, 0, 0);
            g.pose().popMatrix();
        }
    }

    private static List<String> lore(ItemStack stack) {
        return ChestScanner.lore(stack).stream().map(ChestDetector::plain).toList();
    }
}
