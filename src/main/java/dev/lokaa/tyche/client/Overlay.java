package dev.lokaa.tyche.client;

import com.mojang.blaze3d.platform.InputConstants;
import dev.lokaa.tyche.client.draw.Canvas;
import dev.lokaa.tyche.client.menu.KismetMenu;
import dev.lokaa.tyche.client.menu.Theme;
import dev.lokaa.tyche.core.Breakdown;
import dev.lokaa.tyche.core.ChestDetector;
import dev.lokaa.tyche.core.ChestDiscount;
import dev.lokaa.tyche.core.ChestEvaluator;
import dev.lokaa.tyche.core.ChestReading;
import dev.lokaa.tyche.core.ChestVerdict;
import dev.lokaa.tyche.core.ChestVerdict.Answer;
import dev.lokaa.tyche.core.Every;
import dev.lokaa.tyche.core.FloorPicker;
import dev.lokaa.tyche.core.GuaranteedLoot;
import dev.lokaa.tyche.core.KismetCalculator;
import dev.lokaa.tyche.core.KismetCalculator.Kind;
import dev.lokaa.tyche.core.KuudraCalculator;
import dev.lokaa.tyche.core.KuudraSalvage;
import dev.lokaa.tyche.core.KuudraTables;
import dev.lokaa.tyche.core.LootItem;
import dev.lokaa.tyche.core.LootTables;
import dev.lokaa.tyche.core.PriceBook;
import dev.lokaa.tyche.core.PriceRange;
import dev.lokaa.tyche.core.PriceState;
import dev.lokaa.tyche.core.RngMeterReader;
import dev.lokaa.tyche.core.RunChests;
import dev.lokaa.tyche.core.Settings;
import dev.lokaa.tyche.core.TrackerSpot;
import dev.lokaa.tyche.core.TrackerText;
import dev.lokaa.tyche.price.PriceFetcher;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.world.inventory.ChestMenu;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static dev.lokaa.tyche.core.KismetCalculator.fmtCoins;

/**
 * The reroll verdict panel beside a reward chest screen, and the list of profits beside a run's menu at Croesus. {@link #draw} is called every frame for any chest menu; the menu
 * is looked at again every 250 ms, and nothing is drawn or clickable unless {@link ChestDetector} knows the chest.
 */
public final class Overlay {

    private Overlay() {}

    static final int WHITE = Theme.TEXT;
    static final int GREY = Theme.MUTED;
    static final int GREEN = Theme.GOOD;
    static final int RED = Theme.BAD;
    static final int AMBER = Theme.WARN;
    /** Only for the verdict KISMET, and for the chest to use it on. */
    public static final int GOLD = 0xFFFFAA00;
    /** For the name of a panel. It is drawn in the accent that the player picked for the menu, see {@link Hud#ink}. */
    static final int INDIGO = 0xFFA5B4FC;

    /**
     * @param right      drawn at the panel's right edge on the same row, or null. Such a line never wraps.
     * @param background behind the row, 0 for none
     * @param setting    the row of the menu it is about, which a click on it opens, or null
     * @param detail     the row of the breakdown it is, which has its own look, or null
     */
    record Line(Component text, int color, Component right, int rightColor, int background, String setting, Breakdown.Row detail) {
        Line(Component text, int color) {
            this(text, color, null, 0, 0, null, null);
        }

        Line(Component text, int color, Component right, int rightColor, int background) {
            this(text, color, right, rightColor, background, null, null);
        }
    }

    /** Result cached between frames so the chest is re-read a few times a second, not every frame. */
    private static long lastBuilt = 0;
    private static Object lastScreen = null;
    private static List<Line> cached = List.of();
    private static int cachedBorder = INDIGO;
    private static PanelLayout layout = PanelLayout.EMPTY;

    public static void invalidate() {
        lastBuilt = 0;
    }

    /** Where the panel was last drawn, in GUI pixels, for click hit-testing. */
    private static int lastX, lastY, lastW, lastH;
    private static boolean lastVisible = false;
    /** The panel follows the mouse for as long as the left button is held on it. */
    private static boolean dragging = false;
    private static double grabDx, grabDy;
    private static int grabX, grabY;
    /** Mouse buttons pressed on the panel and not let go yet, one bit each. */
    private static int heldButtons = 0;
    /** What the last chest was taken for, and the numbers behind its profit, for /tyche status. */
    private static String lastChest = null;

    /** The verdict on the screen that is open and what it is made of, for /tyche debug. */
    private static List<String> numbers = List.of();

    static List<String> numbers() {
        return numbers;
    }

    static String lastChest() {
        return lastChest;
    }

    public static void draw(AbstractContainerScreen<?> screen, GuiGraphicsExtractor g, int mouseX, int mouseY) {
        Settings s = KismetClient.settings();
        lastVisible = false;
        if (!s.enabled) return;
        long now = System.currentTimeMillis();
        if (screen != lastScreen || Every.due(now, lastBuilt, 250)) {
            if (screen != lastScreen) {
                dragging = false;
                heldButtons = 0;
            }
            rebuild(screen, s);
            layout = PanelLayout.fit(cached, screen.width, screen.height, s.overlayScale);
            lastScreen = screen;
            lastBuilt = now;
        }
        if (cached.isEmpty()) return;

        float scale = layout.scale();
        int sw = Math.round(layout.w() * scale);
        int sh = Math.round(layout.h() * scale);

        int x, y;
        if (dragging) {
            x = Math.max(0, Math.min((int) Math.round(mouseX - grabDx), screen.width - sw));
            y = Math.max(0, Math.min((int) Math.round(mouseY - grabDy), screen.height - sh));
        } else {
            Place p = place(s, screen.width, screen.height, ChestScanner.rows(screen), sw, sh);
            x = p.x();
            y = p.y();
        }

        Canvas c = new Canvas(g);
        c.push(x, y, scale, 1);
        layout.paint(c, dragging ? Theme.accentText() : Hud.edge(cachedBorder), dragging ? null : settingAt(x, y, scale, mouseX, mouseY));
        c.pop();

        lastX = x;
        lastY = y;
        lastW = sw;
        lastH = sh;
        lastVisible = true;
    }

    /** Where the panel is, or null when it isn't shown. */
    static TrackerSpot.Area area() {
        return lastVisible ? new TrackerSpot.Area(lastX, lastY, lastW, lastH) : null;
    }

    /** Whether the panel is on screen and overlaps this area. */
    static boolean covers(int x, int y, int w, int h) {
        return lastVisible && x < lastX + lastW && lastX < x + w && y < lastY + lastH && lastY < y + h;
    }

    public record Place(int x, int y) {}

    /** Top-left corner of a panel of size {@code sw} x {@code sh} on a screen whose chest has {@code rows} rows. */
    public static Place place(Settings s, int screenW, int screenH, int rows, int sw, int sh) {
        int imageW = 176;
        int left = (screenW - imageW) / 2;
        int x, y;
        if (s.overlayPosition == Settings.OverlayPosition.CUSTOM) {
            x = s.overlayX;
            y = s.overlayY;
        } else {
            x = s.overlayPosition == Settings.OverlayPosition.LEFT ? left - sw - 4 : left + imageW + 4;
            if (x + sw > screenW - 2) x = left - sw - 4;
            y = (screenH - 114 - rows * 18) / 2;
        }
        return new Place(Math.max(0, Math.min(x, screenW - sw)), Math.max(0, Math.min(y, screenH - sh)));
    }

    /** Makes the panel bigger or smaller by {@code step}, within 0.5 to 3, and saves it. */
    public static void resize(double step) {
        Settings s = KismetClient.settings();
        s.overlayScale = Math.max(0.5, Math.min(3.0, Math.round((s.overlayScale + step) * 10) / 10.0));
        KismetClient.saveSettings();
    }

    /**
     * Called for every mouse press on a screen with the panel. Holding the button of {@link DragBind} on the panel drags it. Presses
     * on the panel, whatever the button, are kept away from the chest screen, so they can never count as a click
     * outside the chest (which would throw the held item). Returns true when handled.
     */
    public static boolean onClick(double mouseX, double mouseY, int button) {
        if (!over(mouseX, mouseY)) return false;
        heldButtons |= 1 << button;
        if (DragBind.isButton(button)) grab(mouseX, mouseY);
        return true;
    }

    /** What the line there is about when a click on it opens the menu, or null. {@code x} and {@code y} are the panel's corner. */
    private static String settingAt(int x, int y, float scale, double mouseX, double mouseY) {
        if (mouseX < x || mouseX >= x + layout.w() * scale) return null;
        PanelLayout.Row row = layout.at((mouseY - y) / scale);
        return row == null ? null : row.setting();
    }

    private static boolean over(double mouseX, double mouseY) {
        return lastVisible && mouseX >= lastX && mouseX < lastX + lastW && mouseY >= lastY && mouseY < lastY + lastH;
    }

    private static void grab(double mouseX, double mouseY) {
        dragging = true;
        grabDx = mouseX - lastX;
        grabDy = mouseY - lastY;
        grabX = lastX;
        grabY = lastY;
    }

    /** The same for a key, if that is what drags. It repeats while held. Returns true when handled. */
    static boolean onKeyPress(KeyEvent key) {
        if (!DragBind.isKey(key)) return false;
        if (dragging) return true;
        if (!over(DragBind.mouseX(), DragBind.mouseY())) return false;
        grab(DragBind.mouseX(), DragBind.mouseY());
        return true;
    }

    static boolean onKeyRelease(KeyEvent key) {
        if (!dragging || !DragBind.isKey(key)) return false;
        drop();
        return true;
    }

    /** Called for every mouse release. Drops the panel, and handles the release of any press the panel took. */
    public static boolean onRelease(int button) {
        boolean clicked = (heldButtons & 1 << button) != 0 && over(DragBind.mouseX(), DragBind.mouseY())
                && (!dragging || lastX == grabX && lastY == grabY) && button != InputConstants.MOUSE_BUTTON_MIDDLE;
        String setting = clicked ? settingAt(lastX, lastY, layout.scale(), DragBind.mouseX(), DragBind.mouseY()) : null;
        if (setting != null) TrackerHud.openMenu(() -> KismetMenu.at(null, setting));
        if (DragBind.isButton(button)) drop();
        boolean ours = (heldButtons & 1 << button) != 0;
        heldButtons &= ~(1 << button);
        return ours;
    }

    /** Ends a drag and saves where the panel is, unless it never moved. */
    static void drop() {
        if (!dragging) return;
        dragging = false;
        if (lastX == grabX && lastY == grabY) return;
        Settings s = KismetClient.settings();
        s.overlayPosition = Settings.OverlayPosition.CUSTOM;
        s.overlayX = lastX;
        s.overlayY = lastY;
        KismetClient.saveSettings();
    }

    /** The screen is gone: ends a drag and forgets the panel, so nothing of it is left for the next screen. */
    static void closed(AbstractContainerScreen<?> screen) {
        try {
            DebugReport.capture(screen, lastVisible);
        } catch (RuntimeException e) {
            KismetClient.LOG.error("Couldn't make the /tyche debug report", e);
        }
        MandibleQuestion.closed();
        failedOn = null;
        drop();
        heldButtons = 0;
        firmNo = false;
        blockedScreen = null;
        blockedUntil = 0;
        lastVisible = false;
        lastScreen = null;
        cached = List.of();
    }

    /** Mouse wheel over the panel changes its size. Returns true when handled. */
    public static boolean onScroll(double mouseX, double mouseY, double amount) {
        if (amount == 0 || !over(mouseX, mouseY)) return false;
        // Start from the size on screen, which is smaller than the saved one when the panel had to shrink.
        Settings s = KismetClient.settings();
        s.overlayScale = Math.min(s.overlayScale, layout.scale() / Hud.scale(1));
        resize(amount > 0 ? 0.1 : -0.1);
        return true;
    }

    static void addBold(List<Line> out, String text, int color) {
        out.add(new Line(Component.literal(text).withStyle(ChatFormatting.BOLD), color));
    }

    static void add(List<Line> out, String text, int color) {
        out.add(new Line(Component.literal(text), color));
    }

    /** A warning about a setting. A click on it opens the menu there. */
    static void warn(List<Line> out, String text, String setting) {
        out.add(new Line(Component.literal(text), AMBER, null, 0, 0, setting, null));
    }

    /** The last screen a reading failed on, so that it is logged once and not four times a second. */
    private static Object failedOn = null;

    /** Builds the panel. A menu the mod can't cope with must not take the game down or hold back a click. */
    private static void rebuild(AbstractContainerScreen<?> screen, Settings s) {
        try {
            build(screen, s);
        } catch (RuntimeException e) {
            firmNo = false;
            cachedBorder = INDIGO;
            cached = List.of(new Line(Component.literal("Tyche couldn't read this menu."), AMBER));
            if (failedOn != screen) KismetClient.LOG.error("Couldn't read the menu \"{}\"", screen.getTitle().getString(), e);
            failedOn = screen;
        }
    }

    private static void build(AbstractContainerScreen<?> screen, Settings s) {
        List<Line> out = new ArrayList<>();
        firmNo = false;
        numbers = List.of();
        String title = screen.getTitle().getString();
        if (RngMeterReader.isMeterMenu(title)) {
            cachedBorder = RngMeterPanel.build(out, screen, title, s);
            cached = out;
            return;
        }
        cachedBorder = INDIGO;
        if (TrackerText.isCroesus(title)) {
            CroesusScreen.buildList(out, s);
            cached = out;
            return;
        }
        if (TrackerText.isCroesusRun(title)) {
            CroesusScreen.build(out, screen, s);
            cached = out;
            return;
        }
        if (CroesusScreen.isKuudraRun(screen)) {
            CroesusScreen.buildKuudra(out, screen, s);
            cached = out;
            return;
        }
        ChestDetector.Result found = ChestScanner.detect(screen);
        if (found.state() == ChestDetector.State.UNKNOWN) {
            add(out, "Tyche", INDIGO);
            add(out, "Couldn't tell which reward chest this is.", GREY);
            add(out, "/tyche debug shows what I read.", GREY);
        }
        if (!found.supported()) {
            cached = out;
            return;
        }
        ChestReading chest = ChestScanner.read(screen, found.chest());
        if (chest.title().equals(ChestDetector.PAID)) {
            buildKuudra(out, chest, s);
            cached = out;
            return;
        }
        FloorPicker.Pick pick = KismetClient.pickFloor(chest);

        if (pick.floor() == null) {
            add(out, "Tyche", INDIGO);
            if (KismetClient.floorOverride != null) {
                warn(out, "You set the floor to " + KismetClient.floorOverride + ", which has no such chest.", "forcedFloor");
                add(out, "Use /tyche floor auto to read it again.", GREY);
            } else {
                add(out, "Couldn't tell which floor this chest is from.", GREY);
                add(out, "Use /tyche floor F1-F7 or M1-M7 to pick one.", GREY);
            }
            cached = out;
            return;
        }
        LootTables.Floor floor = pick.floor();
        lastChest = floor.id() + " " + floor.chestName() + " Chest (" + pick.how() + ")";

        PriceFetcher prices = KismetClient.prices();
        List<String> tags = KismetClient.extraAhTags(ChestEvaluator.extraTags(floor, chest));
        prices.refreshIfStale(s, floor, tags, false);
        for (LootItem it : floor.items()) if (it.market() != LootItem.Market.NONE) tags.add(it.tag());
        if (noPrices(out)) {
            cached = out;
            return;
        }

        Boolean discounted = pick.guessed() ? null : ChestDiscount.seen(floor, chest, KismetClient.settings().chestCosts.addUp());
        if (discounted != null) KismetClient.book().sawDiscount(discounted, System.currentTimeMillis());
        RunChests run = KismetClient.runReroll().chests();
        // With the floor only guessed, it isn't certain that the chests are of one run.
        if (!pick.guessed()) {
            run.see(floor, chest);
            prices.opened(floor.id());
        }
        RunChests.Judgement judged = run.judge(floor, chest, s, KismetClient.book());
        ChestEvaluator.Evaluation ev = judged.ev();
        KismetCalculator.Verdict v = judged.verdict();

        String blocked = chest.noRerollReason();
        if (chest.alreadyRerolled()) KismetClient.runReroll().rerolled();
        boolean used = KismetClient.runReroll().used();
        // One of the run's other chests. Its own button may not say so, hence the override stays.
        // A meter drop that is locked in makes no difference then.
        boolean usedElsewhere = used && !chest.alreadyOpened() && !chest.alreadyRerolled();
        ChestVerdict gone = usedElsewhere ? ChestVerdict.used(KismetClient.runReroll().usedHere()) : chest.alreadyRerolled() && !chest.alreadyOpened() ? ChestVerdict.used(true) : null;
        if (usedElsewhere) blocked = gone.headline();
        // Whether the reroll can still go to any chest of the run.
        boolean left = !used && !pick.guessed();
        // Which chest is best isn't settled either while another one's loot has no price yet.
        Map<String, String> held = new LinkedHashMap<>(ev.unpriced());
        for (ChestEvaluator.Evaluation other : judged.others()) held.putAll(other.unpriced());
        Map<String, String> drops = drops(ev);
        for (ChestEvaluator.Evaluation other : judged.others()) drops.putAll(drops(other));
        for (String shard : GuaranteedLoot.floor(floor.table()).shards()) drops.putIfAbsent(shard, "the guaranteed shard");
        List<String> inChest = List.copyOf(drops.keySet());
        tags.addAll(inChest);
        if (left) for (ChestEvaluator.Evaluation other : judged.others()) prices.refreshIfStale(s, null, lootAhTags(other), false);
        prices.refreshMedians(s, inChest, tags);
        String waiting = waitingFor(s, held, drops);
        if (blocked == null && waiting != null) {
            add(out, "Waiting for the price of " + waiting + "...", AMBER);
            cached = out;
            return;
        }
        // What another chest gains hangs on its whole table. That is many more prices, so they come after the ones waited for.
        if (left && waiting == null) {
            for (RunChests.Seen c : run.all()) {
                prices.refreshIfStale(s, c.floor(), null, false);
                for (LootItem it : c.floor().items()) if (it.market() != LootItem.Market.NONE) tags.add(it.tag());
            }
            prices.refreshMedians(s, inChest, tags);
        }
        Settings most = blocked == null ? s.otherBoosts() : null;
        PriceRange open = blocked == null && !pick.guessed() ? prices.range(s, inChest, tags) : null;
        if (open != null && !(run.settled(floor, chest, s, open) && (most == null || run.settled(floor, chest, most, open)))) open = null;
        ChestVerdict verdict = gone != null ? gone : ChestVerdict.dungeon(judged, most == null ? null : run.judge(floor, chest, most, KismetClient.book()), blocked, !pick.guessed(),
                // Which chest gains most does hang on the medians of the whole tables.
                prices.firm(s, inChest, tags, judged.instead() != null, open));
        numbers = Breakdown.debug(verdict.answer() == Answer.NONE ? "none (" + verdict.note() + ")"
                : verdict.headline() + (blocked != null && gone == null ? " (" + blocked + ")" : ""), pick, judged, s, KismetClient.book());
        headline(out, verdict, judged.profit());
        if (left && waiting == null && judged.instead() != null) rerollFirst(out, judged.instead());
        if (pick.guessed() && blocked == null) {
            profit(out, judged.profit());
            note(out, verdict.note());
            unpriced(out, ev.unknown());
            unpricedKey(out, judged);
            addNotices(out, s, List.of(), tags, null);
            cached = out;
            return;
        }
        // Once it can't be rerolled, what a reroll would bring no longer matters, only what the chest makes.
        if (blocked == null && verdict.answer() != Answer.NONE) {
            if (v.kind() != Kind.RNG_GUARANTEED) {
                netEv(out, v.delta(), judged.profit());
            } else {
                add(out, "Your RNG meter target is guaranteed and rolled.", GREY);
            }
        }

        double loot = ev.tableValue() + ev.guaranteedValue() + ev.extraValue();
        List<String> worth = new ArrayList<>();
        for (ChestEvaluator.Match mt : ev.matches()) worth.add(mt.item().name() + " " + fmtCoins(mt.afterTax(), false));
        if (ev.guaranteedValue() > 0) worth.add("guaranteed drops " + fmtCoins(ev.guaranteedValue(), false));
        if (ev.extraValue() > 0) worth.add("other loot " + fmtCoins(ev.extraValue(), false));
        lastChest += ": " + (worth.isEmpty() ? "no drops that count" : String.join(", ", worth))
                + ". Total " + fmtCoins(loot, false) + " after tax, cost " + fmtCoins(ev.cost(), false)
                + (ev.costFromChest() ? "" : " (table cost)") + (judged.keyCost() > 0 ? ", key " + fmtCoins(judged.keyCost(), false) : "");
        profit(out, judged.profit());
        if (gone != null && waiting == null && !pick.guessed() && judged.toOpen() != null) add(out, judged.toOpen(), WHITE);
        // A chest that makes coins says why it isn't OPEN.
        if (verdict.answer() == Answer.DONT_KISMET && waiting == null && !pick.guessed() && judged.whyNotOpen() != null) add(out, judged.whyNotOpen(), WHITE);
        // One reroll per run: where another chest gains more from it, this chest's own limit would only mislead.
        if (blocked == null && verdict.answer() != Answer.NONE && judged.instead() == null) {
            if (!verdict.kismet() && judged.reason() != RunChests.Reason.NONE) {
                // Says why the verdict changed after a look at another chest.
                add(out, switch (judged.reason()) {
                    case OTHER_CHEST -> "Your " + judged.other() + " chest already makes " + fmtCoins(judged.otherProfit(), true);
                    case KEY_WITHOUT_PRICE -> "No price for a Dungeon Chest Key.";
                    case KEY -> "Another chest costs you a key: " + fmtCoins(judged.key(), false);
                    default -> RunChests.ALL_CLAIMED;
                }, WHITE);
            } else {
                add(out, KismetCalculator.rerollLine(judged.rerollUnder()), WHITE);
                if (judged.reason() == RunChests.Reason.COUNTS_ON_KEY) {
                    add(out, "Counts on a Dungeon Chest Key: " + fmtCoins(judged.key(), false), WHITE);
                }
            }
        }
        if (verdict.note() != null) note(out, verdict.note());
        RunChests.Judgement below = blocked == null && verdict.answer() != Answer.NONE ? run.judgeBelowSPlus(floor, chest, s, KismetClient.book()) : null;
        if (below != null) {
            // A lower score only makes a fresh chest worse, so it can't turn a DON'T KISMET around.
            if (verdict.kismet() && below.verdict().kind() != Kind.KISMET) add(out, NO_SCORE + ". Below S+: DON'T KISMET, " + fmtCoins(below.verdict().delta(), true), AMBER);
            else add(out, NO_SCORE, GREY);
        }

        if (s.panelDetails) details(out, Breakdown.dungeon(pick, judged, blocked == null, below != null, s, KismetClient.book()));

        // A missing verdict named them already.
        if (verdict.answer() != Answer.NONE || judged.doubt() != null) unpriced(out, ev.unknown());
        if (judged.reason() != RunChests.Reason.KEY_WITHOUT_PRICE || blocked != null) unpricedKey(out, judged);
        if (blocked != null && gone == null) add(out, blocked, AMBER);
        else if (blocked == null && !chest.rerollButton()) add(out, "No reroll button seen on this screen.", GREY);
        if (pick.guessed()) warn(out, "Floor unknown, assuming " + floor.id() + ": /tyche floor <F1-M7>", "forcedFloor");
        // Set for one chest and forgotten, it would judge every later one by the wrong odds.
        if (blocked == null && KismetClient.floorOverride != null) {
            warn(out, "Floor set to " + KismetClient.floorOverride + " by you: /tyche floor auto", "forcedFloor");
        }
        if (blocked == null && discounted != null && discounted != ChestDiscount.active(s, KismetClient.book())) {
            warn(out, "Mayor Paul's discount is set to " + (discounted ? "Off, but this chest has it" : "On, but this chest hasn't got it") + ". Auto reads it", "paulDiscount");
        }
        List<String> setup = new ArrayList<>();
        // Both only change the odds of a reroll. The note says the first one itself.
        if (blocked == null && !s.boosts.qualityKnown() && verdict.note() == null) setup.add("/tyche setup");
        if (blocked == null && !RngMeterTracker.state(floor.id()).known()) setup.add(OPEN_METER + floor.id());
        List<String> named = priceNotes(out, s, drops(ev));
        addNotices(out, s, setup, without(tags, named), verdict.answer() == Answer.NONE ? null : open);
        settle(out, verdict.firm(), chest.noRerollReason() == null);
        cached = out;
    }

    /** Which chest of the run to use the reroll on, when it isn't the open one. */
    static void rerollFirst(List<Line> out, RunChests.First first) {
        add(out, "Reroll " + first.chest() + " first: " + fmtCoins(first.delta(), true), GOLD);
    }

    /** Says so when there are no live prices to judge a chest with. */
    static boolean noPrices(List<Line> out) {
        if (KismetClient.prices().bazaarLoaded()) return false;
        if (KismetClient.prices().bazaarFailed()) {
            add(out, "No verdict: live prices failed to load.", AMBER);
            add(out, "Trying again within a minute.", GREY);
        } else {
            add(out, "Waiting for live prices...", AMBER);
        }
        return true;
    }

    /**
     * The name of a drop whose price is on its way, or null. One that counts as 0 until then would make any chest look worth rerolling, and
     * without the week's median of a Bazaar drop one overpriced offer could make a chest look good. So there is no verdict before that.
     *
     * @param held  ids and names of the drops without a price. They are looked up first
     * @param drops ids and names of all of them
     */
    private static String waitingFor(Settings s, Map<String, String> held, Map<String, String> drops) {
        KismetClient.prices().first(held.keySet());
        for (Map.Entry<String, String> drop : held.entrySet()) if (KismetClient.prices().loading(drop.getKey())) return drop.getValue();
        for (Map.Entry<String, String> drop : drops.entrySet()) if (KismetClient.prices().medianLoading(s, drop.getKey())) return drop.getValue();
        return null;
    }

    /** Which of a chest's drops have their price from the Auction House. None while the Bazaar hasn't said what it sells. */
    private static List<String> lootAhTags(ChestEvaluator.Evaluation ev) {
        List<String> out = KismetClient.extraAhTags(ev.extras().stream().map(ChestEvaluator.Extra::tag).toList());
        if (!KismetClient.prices().bazaarLoaded()) return out;
        for (ChestEvaluator.Match m : ev.matches()) {
            PriceBook.Entry e = KismetClient.book().get(m.item().tag());
            if (m.item().market() != LootItem.Market.NONE && (e == null || e.market() == LootItem.Market.AH)) out.add(m.item().tag());
        }
        return out;
    }

    /** Ids and names of a chest's drops. */
    private static Map<String, String> drops(ChestEvaluator.Evaluation ev) {
        Map<String, String> out = new LinkedHashMap<>();
        for (ChestEvaluator.Match mt : ev.matches()) out.put(mt.item().tag(), mt.item().name());
        for (ChestEvaluator.Extra x : ev.extras()) out.put(x.tag(), x.name());
        return out;
    }

    /** Neither the end of the run was seen nor can it be told from another one at Croesus. */
    static final String NO_SCORE = "Score not seen, assuming S+";
    static final String NO_KEY_PRICE = "No price for a Dungeon Chest Key, counted as 0";

    /** Says so when the Profit leaves out a key, because it has no price. */
    private static void unpricedKey(List<Line> out, RunChests.Judgement judged) {
        if (judged.keyDue() && Double.isInfinite(judged.key())) add(out, NO_KEY_PRICE, AMBER);
    }

    /** Why there is no verdict, or what could turn it around. A click opens what helps. */
    private static void note(List<Line> out, String note) {
        warn(out, note, note.equals(ChestVerdict.NO_FLOOR) ? "forcedFloor" : note.equals(ChestVerdict.NO_TIER) ? "forcedTier"
                : note.endsWith("/tyche setup") ? "setup" : note.contains("Kismet Feather") ? "kismetManualPrice" : "items");
    }

    /** Says which drops of the chest count as 0, because nobody sells them, the lookup failed or the mod doesn't know them. */
    private static void unpriced(List<Line> out, List<String> names) {
        if (!names.isEmpty()) warn(out, "No price, counted as 0: " + String.join(", ", names), "items");
    }

    private static void details(List<Line> out, List<Breakdown.Row> rows) {
        for (Breakdown.Row row : rows) out.add(new Line(Component.literal(row.toString()), GREY, null, 0, 0, null, row.kind() == Breakdown.Kind.INFO ? null : row));
    }

    /**
     * The verdict, or the mod's name when there is none. KISMET is gold, whatever the chest makes. Otherwise red is only for a chest that
     * loses coins: on one that makes some, a red DON'T KISMET would look like advice to leave it closed. OPEN is always green. That a reroll is used is no
     * advice at all, so it has no such colour.
     */
    private static void headline(List<Line> out, ChestVerdict verdict, double profit) {
        if (verdict.answer() == Answer.NONE) {
            add(out, "Tyche", INDIGO);
            return;
        }
        if (!verdict.rerollUsed()) cachedBorder = verdict.kismet() ? GOLD : profit >= 0 ? GREEN : RED;
        addBold(out, verdict.headline(), verdict.rerollUsed() ? WHITE : cachedBorder);
    }

    /** What a reroll gains, or loses: that is no reason for red either while the chest itself makes coins. */
    private static void netEv(List<Line> out, double delta, double profit) {
        add(out, "Net EV of rerolling: " + fmtCoins(delta, true), delta >= 0 ? GREEN : profit >= 0 ? WHITE : RED);
    }

    private static void profit(List<Line> out, double profit) {
        add(out, "Profit: " + fmtCoins(profit, true), profit >= 0 ? GREEN : RED);
    }

    /** Whether the last built panel is a DON'T KISMET or OPEN that doesn't hang on a guess or on missing prices. */
    private static boolean firmNo = false;
    /** The screen a reroll was last held back on, and until when the panel says so. */
    private static Object blockedScreen = null;
    private static long blockedUntil = 0;
    private static final long BLOCKED_NOTE_MS = 5000;

    /** Keeps whether to hold back rerolls, and explains it below the headline after it happened. */
    private static void settle(List<Line> out, boolean no, boolean canOverride) {
        firmNo = no;
        if (!no || blockedScreen != Minecraft.getInstance().gui.screen() || System.currentTimeMillis() >= blockedUntil) return;
        out.add(1, new Line(Component.literal("Reroll blocked." + (canOverride ? " " + RerollKey.hint() : "")), AMBER));
    }

    /**
     * Called before any click on a slot is sent. Returns true when it would reroll a chest the panel says DON'T KISMET
     * or OPEN for. The chest is read again first, so the answer is about what is in it now.
     */
    public static boolean blocksReroll(int containerId, int slot) {
        Settings s = KismetClient.settings();
        if (!s.enabled || !s.blockRerolls) return false;
        if (!(Minecraft.getInstance().gui.screen() instanceof AbstractContainerScreen<?> screen)) return false;
        if (screen.getMenu().containerId != containerId || !(screen.getMenu() instanceof ChestMenu)) return false;
        if (!ChestScanner.isRerollSlot(screen, slot)) return false;
        rebuild(screen, s);
        invalidate();
        if (!firmNo || RerollKey.held()) {
            blockedUntil = 0;
            return false;
        }
        blockedScreen = screen;
        blockedUntil = System.currentTimeMillis() + BLOCKED_NOTE_MS;
        return true;
    }

    /** Says which of the chest's own drops count at a price that is old, a guess or not checked. Returns their ids. */
    private static List<String> priceNotes(List<Line> out, Settings s, Map<String, String> drops) {
        List<String> named = new ArrayList<>();
        for (Map.Entry<String, String> drop : drops.entrySet()) {
            PriceState state = KismetClient.prices().state(s, drop.getKey());
            String note = state.hasPrice() && state.kind() != PriceState.Kind.WAITING ? state.note(drop.getValue(), System.currentTimeMillis()) : null;
            if (note == null) continue;
            add(out, note, AMBER);
            named.add(drop.getKey());
        }
        return named;
    }

    private static List<String> without(List<String> tags, List<String> named) {
        return tags.stream().filter(tag -> !named.contains(tag)).toList();
    }

    /** The command for a floor's RNG meter, which the floor's name comes after. */
    private static final String OPEN_METER = "/tyche rng open ";

    /**
     * Says so when a Paid Chest's profit counts boosts as none because they weren't read. That can point to the wrong one of a run's two
     * chests, so it matters until one is opened, whether there is a reroll left or not.
     *
     * @param note what the panel says about the verdict, or null
     * @param odds whether the chest can still be rerolled, so that the odds hang on them too
     */
    static void unreadKuudra(List<Line> out, Settings s, String note, boolean odds) {
        if (s.forgesUnread() && (note == null || !note.endsWith(ChestVerdict.SET_FORGES))) {
            warn(out, "Cooled Forges counts as none until read: /tyche setup", "setup");
        }
        if (!s.boosts.essenceKnown() && note == null) warn(out, "For exact " + (odds ? "odds" : "profits") + ", run /tyche setup", "setup");
    }

    /** One line for each thing that makes the numbers less exact. They go away once dealt with. */
    private static void addNotices(List<Line> out, Settings s, List<String> setup, List<String> priceTags, PriceRange settled) {
        if (!setup.isEmpty()) {
            String first = setup.getFirst();
            warn(out, "For exact odds, run " + String.join(" and ", setup), first.startsWith(OPEN_METER) ? "meter:" + first.substring(OPEN_METER.length()) : "setup");
        }
        String problem = KismetClient.prices().problem(s, priceTags, settled);
        // Prices that only move the numbers a little are no reason to wait.
        if (problem != null) add(out, problem, problem.endsWith(PriceFetcher.STANDS) ? GREY : AMBER);
    }

    private static void buildKuudra(List<Line> out, ChestReading chest, Settings s) {
        KuudraCalculator.TierPick pick = KismetClient.pickKuudraTier(chest);
        KuudraTables.Tier tier = pick.tier();
        lastChest = "Kuudra " + tier.name() + " " + chest.title() + " (" + pick.how() + ")";
        ChestReading free = KismetClient.runReroll().freeChest();
        // Certain without any price, and a Kismet would be lost on it.
        if (KismetClient.runReroll().tookFree() && !chest.alreadyOpened()) {
            add(out, ChestVerdict.TOOK_FREE, AMBER);
            settle(out, true, true);
            return;
        }
        PriceFetcher prices = KismetClient.prices();
        prices.refreshKuudra(s, tier, false);
        if (!pick.guessed()) prices.opened(tier.id());
        if (noPrices(out)) return;
        KuudraCalculator.Result r = KuudraCalculator.evaluate(tier, s, KismetClient.book(), chest, free);
        if (!pick.guessed()) MandibleQuestion.chest(tier, r.tier());
        prices.refreshIfStale(s, null, KismetClient.extraAhTags(r.extras().stream().map(ChestEvaluator.Extra::tag).toList()), false);
        String blocked = chest.noRerollReason();
        // In case the button doesn't say so. Then only the chat did, so the override stays.
        boolean fromChat = blocked == null && KismetClient.runReroll().usedHere();
        ChestVerdict gone = fromChat || chest.alreadyRerolled() && !chest.alreadyOpened() ? ChestVerdict.used(true) : null;
        if (fromChat) blocked = gone.headline();
        Map<String, String> held = new LinkedHashMap<>(), picked = new LinkedHashMap<>();
        for (KuudraCalculator.Pick p : new KuudraCalculator.Pick[]{r.slot1(), r.slot2()}) {
            if (p == null) continue;
            for (KuudraCalculator.Amount part : p.counted(s)) {
                String name = part.tag().equals(p.item().tag()) ? p.item().name() : KuudraSalvage.name(part.tag());
                picked.put(part.tag(), name);
                if (!KismetCalculator.hasPrice(part.tag(), s, KismetClient.book())) held.put(part.tag(), name);
            }
        }
        for (ChestEvaluator.Extra x : r.extras()) {
            picked.put(x.tag(), x.name());
            if (!KismetCalculator.hasPrice(x.tag(), s, KismetClient.book())) held.put(x.tag(), x.name());
        }
        List<String> tags = new ArrayList<>(KuudraCalculator.tags(r.tier(), LootItem.Market.AH, s));
        tags.addAll(KuudraCalculator.tags(r.tier(), LootItem.Market.BZ, s));
        for (String tag : KuudraCalculator.guaranteedTags(tier, chest)) picked.putIfAbsent(tag, "the guaranteed drops");
        List<String> inChest = List.copyOf(picked.keySet());
        tags.addAll(inChest);
        prices.refreshMedians(s, inChest, tags);
        String waiting = waitingFor(s, held, picked);
        if (blocked == null && waiting != null) {
            add(out, "Waiting for the price of " + waiting + "...", AMBER);
            return;
        }
        Settings most = blocked == null ? s.otherBoosts() : null;
        PriceRange open = blocked == null && !pick.guessed() ? prices.range(s, inChest, tags) : null;
        if (open != null && !(open.settles(tier, chest, free, s) && (most == null || open.settles(tier, chest, free, most)))) open = null;
        ChestVerdict verdict = gone != null ? gone : ChestVerdict.kuudra(r, most == null ? null : KuudraCalculator.evaluate(tier, most, KismetClient.book(), chest, free), blocked,
                !pick.guessed(), prices.firm(s, inChest, tags, false, open), s.boostsRead() ? ChestVerdict.SET_FORGES : ChestVerdict.SETUP);
        headline(out, verdict, r.current());
        boolean judged = blocked == null && verdict.answer() != Answer.NONE;
        // Too small a gain isn't worth a Kismet, and beside DON'T KISMET it would look like a mistake.
        if (judged && (verdict.kismet() || r.delta() <= 0)) netEv(out, r.delta(), r.current());
        List<String> drops = new ArrayList<>();
        if (r.slot1() != null) drops.add(r.slot1().item().name() + " " + fmtCoins(r.slot1().value(), false));
        if (r.slot2() != null) drops.add(r.slot2().item().name() + " " + fmtCoins(r.slot2().value(), false));
        for (ChestEvaluator.Extra x : r.extras()) drops.add(x.name() + " " + fmtCoins(x.afterTax(), false));
        lastChest += ": " + (drops.isEmpty() ? "" : String.join(", ", drops) + ", ") + "guaranteed drops " + fmtCoins(r.guaranteed(), false) + (r.guaranteedShown() == GuaranteedLoot.Shown.ALL ? "" : r.guaranteedShown() == GuaranteedLoot.Shown.PARTLY ? " (partly table)" : " (table)")
                + ", key " + fmtCoins(r.keyCost(), false);
        profit(out, r.current());
        if (waiting == null && r.unknown().isEmpty() && !pick.guessed()) {
            if (!verdict.kismet() && !chest.alreadyOpened() && r.free() > Math.max(0, r.current())) {
                add(out, gone != null ? "Open the Free Chest instead: " + fmtCoins(r.free(), true) : "The Free Chest makes more: " + fmtCoins(r.free(), true), WHITE);
            } else if (gone != null) {
                add(out, r.current() > 0 ? RunChests.OPEN : RunChests.LEAVE, WHITE);
            }
        }
        // When a bought Kismet doesn't pay for itself, the limit is only right for one you already have.
        if (judged) {
            add(out, (r.kismetPays() ? "Reroll any chest under " : "With a spare Kismet: reroll under ") + fmtCoins(r.rerollUnder(), false)
                    + " (" + fmtCoins(r.rerollUnder() + r.keyCost(), false) + " before the key)", r.kismetPays() ? WHITE : GREY);
        }
        if (verdict.note() != null) note(out, verdict.note());
        if (s.panelDetails) details(out, Breakdown.kuudra(pick, r, blocked == null, free != null, s, KismetClient.book()));
        if (verdict.answer() != Answer.NONE || pick.guessed()) unpriced(out, r.unknown());
        if (blocked != null && gone == null) add(out, blocked, AMBER);
        if (pick.guessed() && blocked == null) add(out, "The Profit is that of " + tier.name() + ", with its key", GREY);
        else if (pick.guessed()) warn(out, "Tier unknown, assuming " + tier.name() + ": /tyche kuudra tier <tier>", "forcedTier");
        // Set for one chest and forgotten, it would judge every later one by the wrong odds.
        if (blocked == null && KismetClient.kuudraOverride != null) {
            String mine = KuudraTables.tier(KismetClient.kuudraOverride).name();
            if (pick.forced()) warn(out, "Tier set to " + mine + " by you: /tyche kuudra tier auto", "forcedTier");
            else if (!mine.equals(tier.name())) add(out, "You set the tier to " + mine + ", but this chest is " + tier.name(), GREY);
        }
        List<String> named = priceNotes(out, s, picked);
        if (!chest.alreadyOpened()) unreadKuudra(out, s, verdict.note(), blocked == null);
        addNotices(out, s, List.of(), without(tags, named), verdict.answer() == Answer.NONE ? null : open);
        settle(out, verdict.firm(), blocked == null || fromChat);
    }
}
