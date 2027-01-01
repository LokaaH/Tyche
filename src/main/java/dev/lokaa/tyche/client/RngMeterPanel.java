package dev.lokaa.tyche.client;

import dev.lokaa.tyche.client.Overlay.Look;
import dev.lokaa.tyche.client.draw.Canvas;
import dev.lokaa.tyche.client.menu.Theme;
import dev.lokaa.tyche.core.LootItem;
import dev.lokaa.tyche.core.LootTables;
import dev.lokaa.tyche.core.MeterOverview;
import dev.lokaa.tyche.core.RngMeterAdvisor;
import dev.lokaa.tyche.core.RngMeterAdvisor.Action;
import dev.lokaa.tyche.core.RngMeterAdvisor.Option;
import dev.lokaa.tyche.core.RngMeterReader;
import dev.lokaa.tyche.core.RngMeterState;
import dev.lokaa.tyche.core.RngMeterTable;
import dev.lokaa.tyche.core.Settings;
import dev.lokaa.tyche.core.Slayers;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.inventory.Slot;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import static dev.lokaa.tyche.client.Overlay.AMBER;
import static dev.lokaa.tyche.client.Overlay.GREEN;
import static dev.lokaa.tyche.client.Overlay.GREY;
import static dev.lokaa.tyche.client.Overlay.INDIGO;
import static dev.lokaa.tyche.client.Overlay.WHITE;
import static dev.lokaa.tyche.client.Overlay.add;
import static dev.lokaa.tyche.client.Overlay.addBold;

/** What the panel says beside the RNG meter menus, and the outlines around the slots to click. */
final class RngMeterPanel {

    private RngMeterPanel() {}

    private record Mark(Slot slot, int color) {}

    /**
     * The slots to outline and the menu they are in, set each time the panel is rebuilt. Finding them means reading
     * every item in the menu, which is too slow to do on every frame.
     */
    private static AbstractContainerScreen<?> markedScreen = null;
    private static final List<Mark> MARKS = new ArrayList<>();

    /** Fills the panel and returns its border colour. */
    static int build(List<Overlay.Line> out, AbstractContainerScreen<?> screen, String title, Settings s) {
        markedScreen = screen;
        MARKS.clear();
        String floorId = RngMeterReader.floorOfMenu(title);
        // Without a line there is no panel.
        if (!s.slayerMeters && (Slayers.of(floorId) != null || RngMeterReader.isSlayerList(title))) return INDIGO;
        if (floorId == null) {
            if (RngMeterReader.isSlayerList(title)) slayerList(out);
            else floorList(out);
            return INDIGO;
        }
        LootTables.Floor floor = RngMeterTable.meter(floorId);
        Slayers.Slayer slayer = Slayers.of(floorId);
        RngMeterState st = RngMeterTracker.state(floorId);
        add(out, (slayer == null ? floorId : floor.name()) + " RNG meter", INDIGO);
        RngMeterAdvisor.Ranking ranking = RngMeterAdvisor.rank(floor, st, s, TycheClient.book());
        int loading = RngMeterTracker.loadPrices(floor, ranking);
        if (st.stored < 0) {
            add(out, "Reading your meter...", GREY);
            return INDIGO;
        }
        if (loading > 0) {
            add(out, stored(floor) + score(st), WHITE);
            add(out, ranking.ready() ? "Checking average prices (" + loading + " left)..." : "Working out the odds...", AMBER);
            return INDIGO;
        }
        if (st.known() && !st.hasSelection() && ranking.preferred() == null && ranking.best() == null && Overlay.noPrices(out)) return INDIGO;
        int failed = RngMeterTracker.pricesFailed(ranking);
        int border = INDIGO;
        RngMeterAdvisor.Advice advice = RngMeterAdvisor.advise(floor, st, ranking);
        if (advice == null) {
            // The menu has two pages, and the selected drop can be on the other one.
            add(out, st.selected == null ? "Open the other page, to see what's selected." : st.hasSelection() ? "Can't read what " + st.selectedName + " needs." : slayer != null ? "No drop here is worth anything." : "No drop here is worth more than its chest.", GREY);
        } else {
            Option target = advice.target();
            border = advice(out, screen, floor, st, ranking, advice);
            add(out, stored(floor) + score(st) + " (" + st.percent(target.required()) + "% of " + target.item().name() + ")", WHITE);
            if (st.stored < target.required()) {
                add(out, s.keeps(target.item().tag()) ? "It stays selected until it drops." : target.everOff() ? "Deselect from " + target.offPercent() + "% until it's full." : "Never worth deselecting, it fills so fast.", GREY);
            }
            if (slayer != null) countedWith(out, slayer, st, target);
            LootItem sold = Slayers.sold(target.item());
            String tag = sold.tag();
            boolean crafts = sold != target.item();
            if (crafts && ranking.preferred() == null) add(out, "Counts as the " + sold.name() + " it crafts.", GREY);
            boolean known = ranking.of(target.item().key()) != null;
            if (known && ranking.preferred() == null && failed == 0 && TycheClient.book().average(tag) == null && !s.manualPrices.containsKey(tag)) {
                add(out, TycheClient.book().get(tag) == null ? "Nobody sells " + (crafts ? "one" : "it") + " now or did this week, so it counts as 0."
                        : "No average price for " + (crafts ? "that" : "it") + ", used the current one.", AMBER);
            }
            if (!known) {
                Option best = ranking.best();
                add(out, "No value known for " + target.item().name() + (best == null ? "." : ". Best of the others: " + best.item().name() + "."), AMBER);
            }
            if (s.boosts.pity == null) Overlay.warn(out, "For exact " + Slayers.unit(floor.id()) + " counts, run /tyche setup", "setup");
        }
        if (failed > 0) add(out, failed + (failed == 1 ? " price" : " prices") + " failed to load, this may not be the best drop.", AMBER);
        if (!ranking.notCompared().isEmpty()) add(out, "Not compared: " + names(ranking.notCompared()), GREY);
        return border;
    }

    /** What the advice on a slayer's meter goes by, as far as it isn't in the menu. */
    private static void countedWith(List<Overlay.Line> out, Slayers.Slayer slayer, RngMeterState st, Option target) {
        boolean seen = slayer.xp(st.tier) > 0;
        add(out, "For tier " + slayer.tier(st) + " bosses" + (st.magicFind > 0 ? " and " + st.magicFind + " Magic Find." : "."), GREY);
        if (!seen) add(out, "That is a guess until you finish a quest.", AMBER);
        Slayers.Drop drop = slayer.drop(target.item().key());
        if (drop != null && drop.level() > 3 && st.level == 0) add(out, "Only drops from " + slayer.meter().name() + " level " + drop.level() + ".", GREY);
    }

    private static String stored(LootTables.Floor floor) {
        return Slayers.of(floor.id()) == null ? "Stored score: " : "Stored XP: ";
    }

    private static String score(RngMeterState st) {
        return String.format(Locale.ROOT, "%,.0f", st.stored);
    }

    private static int advice(List<Overlay.Line> out, AbstractContainerScreen<?> screen, LootTables.Floor floor,
                              RngMeterState st, RngMeterAdvisor.Ranking ranking, RngMeterAdvisor.Advice advice) {
        Option target = advice.target();
        String name = target.item().name();
        int left = ranking.runsTo(st, target.required());
        String next = "The meter is full: your next " + Slayers.unit(floor.id()) + " guarantees it.";
        String whenFull = " when it's full, in about " + runs(left, floor) + ".";
        boolean select = advice.action() == Action.SELECT || advice.action() == Action.CLAIM;
        String effect = advice.action() == Action.CLAIM ? next : "Switching drops keeps your " + (Slayers.of(floor.id()) == null ? "score." : "XP.");
        if (advice.wrong() != null) {
            // Only about the drop to work towards: how far the wrong one is doesn't matter.
            Option wrong = advice.wrong();
            markOff(screen, floor, wrong);
            addBold(out, "DESELECT " + upper(wrong.item().name()), AMBER);
            if (select) {
                mark(screen, floor, target, GREEN);
                add(out, "Focus on " + name + ": select it now.", WHITE);
                add(out, effect, GREY);
            } else {
                add(out, "Focus on " + name + ": select it" + whenFull, WHITE);
                add(out, "Any drop before that uses up your progress.", GREY);
            }
            return AMBER;
        }
        if (select) {
            mark(screen, floor, target, GREEN);
            addBold(out, "SELECT " + upper(name), GREEN);
            add(out, effect, GREY);
            return GREEN;
        }
        if (advice.action() == Action.KEEP) {
            mark(screen, floor, target, GREEN);
            addBold(out, "KEEP " + upper(name), GREEN);
            if (st.stored >= target.required()) add(out, next, GREEN);
            else if (target.everOff()) add(out, "Deselect in " + runs(ranking.runsTo(st, target.offScore()), floor), GREY);
            else add(out, "Full in about " + runs(left, floor) + ".", GREY);
            return GREEN;
        }
        if (advice.action() == Action.TURN_OFF) {
            boolean button = markOff(screen, floor, target);
            addBold(out, "TURN THE METER OFF", AMBER);
            add(out, button ? "Click Reset RNG Drop." : "Click " + name + " to deselect it.", WHITE);
            add(out, "Getting it now would use up your progress.", GREY);
        } else {
            addBold(out, "LEAVE THE METER OFF", AMBER);
        }
        add(out, "Select " + name + whenFull, GREY);
        return AMBER;
    }

    private static String runs(int n, LootTables.Floor floor) {
        return Slayers.count(n, floor.id());
    }

    private static String upper(String s) {
        return s.toUpperCase(Locale.ROOT);
    }

    /** The list of floors: what is stored and selected on each. */
    private static void floorList(List<Overlay.Line> out) {
        add(out, "RNG meters", INDIGO);
        for (LootTables.Floor floor : LootTables.all().values()) {
            String line = status(floor);
            if (line != null) add(out, line, WHITE);
        }
        add(out, "Open a floor to see its best drop.", GREY);
    }

    /** The list of slayers: all about the meter of the one that the player is on, and how far the others are. */
    private static void slayerList(List<Overlay.Line> out) {
        List<MeterOverview.Meter> meters = MeterOverview.of(RngMeterTracker::state);
        if (meters.isEmpty()) add(out, "RNG meters", INDIGO);
        for (MeterOverview.Meter m : meters) {
            if (m != meters.getFirst()) {
                meter(out, m.slayer(), GREY, m.inShort(), m.ready() ? GREEN : m.pct() < 0 ? GREY : Theme.SOFT, Look.REST, 0);
                continue;
            }
            meter(out, m.slayer(), INDIGO, m.progress(), m.ready() ? GREEN : WHITE, Look.LEAD, 0);
            add(out, m.drop() == null ? "No drop selected" : m.drop(), WHITE);
            if (m.pct() >= 0) meter(out, "", m.ready() ? GREEN : INDIGO, null, 0, Look.BAR, m.share());
            add(out, m.xp(), GREY);
            if (meters.size() > 1) meter(out, "", GREY, null, 0, Look.RULE, 0);
        }
        // Whoever opened one knows by now.
        if (Slayers.all().stream().allMatch(s -> RngMeterTracker.state(s.id()).offered.isEmpty())) add(out, "Open a slayer to see its best drop.", GREY);
    }

    private static void meter(List<Overlay.Line> out, String text, int color, String right, int rightColor, Look look, double share) {
        out.add(new Overlay.Line(Component.literal(text), color, right == null ? null : Component.literal(right), rightColor, 0, null, null, new Overlay.Meter(look, (float) share)));
    }

    /** One line about a floor's meter, or null when it hasn't been read. */
    static String status(LootTables.Floor floor) {
        RngMeterState st = RngMeterTracker.state(floor.id());
        if (!st.known()) return null;
        String score = score(st) + (st.runsSinceMenu > 0 ? " (estimate)" : "");
        if (!st.hasSelection()) return Slayers.label(floor) + ": off, " + score;
        LootItem it = floor.item(st.selected);
        double needed = st.needed(floor);
        return Slayers.label(floor) + ": " + (it == null ? st.selectedName : it.name()) + (it != null || needed > 0 ? " " + st.percent(needed) + "%" : "") + ", " + score;
    }

    private static String names(List<String> tags) {
        StringBuilder b = new StringBuilder();
        for (String t : tags) {
            if (!b.isEmpty()) b.append(", ");
            b.append(t.replace("ENCHANTMENT_", "").replace("ULTIMATE_", "").replace('_', ' ').toLowerCase(Locale.ROOT));
        }
        return b.length() > 45 ? tags.size() + " drops without a value" : b.toString();
    }

    private static void mark(AbstractContainerScreen<?> screen, LootTables.Floor floor, Option o, int color) {
        Slot slot = RngMeterTracker.slotOf(screen, floor, o.item());
        if (slot != null) MARKS.add(new Mark(slot, color));
    }

    /** Marks what deselects a drop: the menu's "Reset RNG Drop", else the drop itself. Returns whether it was that button. */
    private static boolean markOff(AbstractContainerScreen<?> screen, LootTables.Floor floor, Option o) {
        Slot button = RngMeterTracker.resetSlot(screen);
        if (button == null) mark(screen, floor, o, AMBER);
        else MARKS.add(new Mark(button, AMBER));
        return button != null;
    }

    /** Outlines the drops the advice is about, and the button to deselect one. Drawing only. */
    static void drawMark(AbstractContainerScreen<?> screen, GuiGraphicsExtractor g) {
        if (MARKS.isEmpty() || screen != markedScreen || !TycheClient.settings().enabled) return;
        int left = (screen.width - 176) / 2;
        int top = (screen.height - (114 + ChestScanner.rows(screen) * 18)) / 2;
        Canvas c = new Canvas(g);
        for (Mark m : MARKS) {
            int color = m.color() == GREEN ? Marks.open(Marks.OUTLINE) : m.color();
            Hud.slot(c, left + m.slot().x, top + m.slot().y, 2, color);
        }
    }
}
