package dev.lokaa.tyche.client;

import dev.lokaa.tyche.client.TrackerBox.Kind;
import dev.lokaa.tyche.client.TrackerBox.Line;
import dev.lokaa.tyche.client.TrackerBox.Part;
import dev.lokaa.tyche.client.TrackerBox.View;
import dev.lokaa.tyche.client.draw.Icon;
import dev.lokaa.tyche.client.menu.EditHudScreen;
import dev.lokaa.tyche.client.menu.MenuScreen;
import dev.lokaa.tyche.client.menu.Theme;
import dev.lokaa.tyche.client.menu.TycheMenu;
import dev.lokaa.tyche.core.Settings;
import dev.lokaa.tyche.core.TrackerPlace;
import dev.lokaa.tyche.core.TrackerSpot;
import dev.lokaa.tyche.core.TrackerStats;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.resources.Identifier;
import net.minecraft.world.inventory.ChestMenu;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;
import java.util.function.Supplier;

import static dev.lokaa.tyche.client.TrackerBox.choice;
import static dev.lokaa.tyche.core.KismetCalculator.fmtCoins;

/**
 * Draws the profit tracker: the statistics of the dungeons or those of Kuudra, one at a time. It shows in the Dungeon Hub and the
 * Forgotten Skull, after a run or fight until you leave it, and beside reward chests. {@link TrackerWatcher#switchTracker} goes from one to
 * the other with the player. With your inventory open it also has buttons and can be dragged and resized, like the chest panel. It can be
 * set to show only in the menus about the chests, or to be one thin line while no menu is open. {@link TrackerBox} draws it.
 */
public final class TrackerHud {

    /** Of a line that only keeps its room. */
    private static final Part EMPTY = new Part("", 0);
    private static final Game DUNGEONS = new Dungeons(), KUUDRA = new Kuudra();

    private static final TrackerBox BOX = new TrackerBox(TrackerHud::lines, () -> other().buttons(),
            () -> new Draggable.Place(TycheClient.settings().trackerX, TycheClient.settings().trackerY, TycheClient.settings().trackerScale), p -> {
                TycheClient.settings().trackerX = p.x();
                TycheClient.settings().trackerY = p.y();
                TycheClient.settings().trackerScale = p.scale();
                TycheClient.saveSettings();
            }, () -> TycheMenu.tracker(null, game() == KUUDRA), () -> TycheClient.settings().trackerBackground);

    private TrackerHud() {}

    /** What the tracker says about the dungeons or about Kuudra. */
    private interface Game {

        /** What it is called on the tracker. */
        String name();

        TrackerStats.Bucket stats();

        /** What all choices of its buttons have between them. */
        TrackerStats.Bucket everything();

        /** The counts, as "14 runs". */
        List<Part> counts(TrackerStats.Bucket b);

        /** What coins were spent on, and what the rerolls gained, that the profit alone doesn't tell. What there was none of has no line. */
        List<Line> spent(TrackerStats.Bucket b);

        /** The rows of buttons. */
        List<Line> buttons();
    }

    /** While it would show what the player turned off it is gone. Edit HUD draws it all the same, with the others then. */
    private static boolean kuudra() {
        Settings s = TycheClient.settings();
        return s.tracksAny() && !s.tracksBoth() ? s.kuudraTrackerShown : s.trackerGame == Settings.TrackerGame.KUUDRA;
    }

    private static Game game() {
        return kuudra() ? KUUDRA : DUNGEONS;
    }

    private static Game other() {
        return kuudra() ? DUNGEONS : KUUDRA;
    }

    private static List<Line> lines(View view) {
        Game game = game();
        TrackerStats.Bucket b = game.stats();
        Part profit = new Part(b.profitText(), b.profit() < 0 ? TrackerBox.LOSS : TrackerBox.PROFIT);
        if (view == View.PLAYING && TycheClient.settings().trackerSlim) {
            List<Part> all = new ArrayList<>(List.of(profit));
            all.addAll(game.counts(b));
            return List.of(new Line(Kind.SLIM, false, all));
        }
        Part name = new Part(game.name(), Theme.TEXT);
        List<Line> out = new ArrayList<>(List.of(new Line(Kind.TITLE, false, view == View.BUTTONS && TycheClient.settings().tracksBoth() ? List.of(name, switching()) : List.of(name)),
                new Line(Kind.AMOUNT, false, List.of(profit)), new Line(Kind.COUNTS, true, game.counts(b))));
        List<Line> spent = game.spent(b);
        out.addAll(spent);
        boolean leftOut = b.leftOut() != null;
        if (view == View.BUTTONS) {
            // A line that another button leads to keeps its room, or the buttons would move away from the mouse.
            boolean both = TycheClient.settings().tracksBoth();
            TrackerStats.Bucket all = game.everything(), others = other().everything();
            for (int i = spent.size(), most = Math.max(game.spent(all).size(), both ? other().spent(others).size() : 0); i < most; i++) out.add(new Line(Kind.SPENT, false, List.of(EMPTY, EMPTY)));
            out.addAll(game.buttons());
            leftOut |= all.leftOut() != null || both && others.leftOut() != null;
        }
        // Last, so that nothing else moves when a price that was still loading arrives.
        if (leftOut) out.add(new Line(Kind.NOTE, false, List.of(b.leftOut() == null ? EMPTY : new Part(b.leftOut(), TrackerBox.WORDS))));
        return out;
    }

    /** The button that goes to the other one. */
    private static Part switching() {
        Settings s = TycheClient.settings();
        return new Part("Switch", Theme.TEXT, 0, Icon.SWITCH, false, () -> {
            s.trackerGame = kuudra() ? Settings.TrackerGame.DUNGEONS : Settings.TrackerGame.KUUDRA;
            TycheClient.saveSettings();
        });
    }

    /** With a minus, because it is what the profit has lost. */
    static Line spent(String name, double coins) {
        return new Line(Kind.SPENT, false, List.of(new Part(name, TrackerBox.WORDS), new Part(fmtCoins(coins > 0 ? -coins : 0, false), TrackerBox.LOSS)));
    }

    /** What the rerolls gained with their Kismets taken off, as "Reroll profit +8.40M". Nothing until one could be judged. */
    private static List<Line> gained(TrackerStats.Bucket b) {
        return b.judged == 0 ? List.of() : List.of(new Line(Kind.SPENT, false, List.of(new Part("Reroll profit", TrackerBox.WORDS),
                new Part(b.gainedText(), b.gained < 0 ? TrackerBox.LOSS : TrackerBox.PROFIT))));
    }

    private static Part count(int n, String one, String more) {
        return new Part(String.format(Locale.ROOT, "%,d %s", n, n == 1 ? one : more), Theme.TEXT);
    }

    static void init() {
        HudElementRegistry.addLast(Identifier.fromNamespaceAndPath(TycheClient.MOD_ID, "tracker"), (g, delta) -> {
            // Reward chests, Croesus, the inventory, the menu and Edit HUD draw it with their screen instead.
            Screen screen = Minecraft.getInstance().gui.screen();
            boolean alone = !Draggable.isInventory(screen) && OpenMenu.of(screen) == OpenMenu.OTHER && !(screen instanceof MenuScreen) && !(screen instanceof EditHudScreen);
            BOX.newFrame();
            if (alone && showsElsewhere() && !BOX.at.live) BOX.draw(g, g.guiWidth(), g.guiHeight(), View.PLAYING);
        });
        ScreenEvents.AFTER_INIT.register((client, screen, width, height) -> {
            if (!(screen instanceof AbstractContainerScreen<?> menu) || !(menu.getMenu() instanceof ChestMenu) && !Draggable.isInventory(screen)) return;
            OpenMenu.opened();
            BOX.closed();
            BOX.takeMouse(menu, () -> {
                BOX.closed();
                OpenMenu.opened();
            });
        });
    }

    /** Draws it with an open menu that has it, in one of two layers: behind the menu, or on top while it is dragged. */
    static void drawWith(AbstractContainerScreen<?> screen, GuiGraphicsExtractor g, int mouseX, int mouseY, boolean onTop) {
        if (BOX.at.dragging() != onTop) return;
        TrackerWatcher.switchTracker();
        boolean inventory = Draggable.isInventory(screen);
        BOX.at.live = false;
        TrackerPlace place = inventory ? TrackerPlace.ELSEWHERE : switch (OpenMenu.of(screen)) {
            // Kuudra's menus are as good as a chest: Croesus's have its runs too, far from where the tracker shows otherwise.
            case DUNGEON_CHEST, KUUDRA_CHEST, KUUDRA_LIST -> TrackerPlace.CHEST;
            case CROESUS, DUNGEON_LIST -> TrackerPlace.CHEST_LIST;
            case OTHER -> null;
        };
        // The buttons are in the inventory. If it never shows there, they are beside the chests.
        if (place != null && shows(place)) BOX.drawBeside(g, screen, mouseX, mouseY, inventory || TycheClient.settings().trackerOnlyAtChests, inventory);
    }

    private static boolean shows(TrackerPlace place) {
        Settings s = TycheClient.settings();
        return place.shows(s.tracks(s.trackerGame), s.trackerOnlyAtChests, TrackerWatcher.hasPlace());
    }

    /** Whether it shows without a menu, where the player is now. */
    static boolean showsElsewhere() {
        return shows(TrackerPlace.ELSEWHERE);
    }

    /** Draws it sharp in the menu, as it is while playing. It takes no clicks there. */
    static void drawInMenu(GuiGraphicsExtractor g, int screenW, int screenH) {
        BOX.drawInMenu(g, screenW, screenH, View.PLAYING);
    }

    /** Draws all of it for Edit HUD, also where it is a thin line while playing, and returns where it is. */
    static TrackerSpot.Area drawWhole(GuiGraphicsExtractor g, int screenW, int screenH) {
        return BOX.drawInMenu(g, screenW, screenH, View.MENU);
    }

    /** What it was last drawn at. */
    static double drawnScale() {
        return BOX.at.scale;
    }

    /** Has the next frame show what changed, such as a setting. */
    static void invalidate() {
        BOX.invalidate();
    }

    /** The period, and the arrow that resets the session. Lifetime has only the arrow's room, so that the choices stay where they are. */
    private static Line periods(Settings.TrackerPeriod now, Consumer<Settings.TrackerPeriod> set, Runnable reset) {
        return new Line(Kind.CHOICES, false, List.of(choice("[Session]", 0, now == Settings.TrackerPeriod.SESSION, () -> set.accept(Settings.TrackerPeriod.SESSION)),
                choice("[Lifetime]", 0, now == Settings.TrackerPeriod.LIFETIME, () -> set.accept(Settings.TrackerPeriod.LIFETIME)),
                new Part("Reset Session", Theme.SOFT, 1, Icon.RESET, false, now == Settings.TrackerPeriod.SESSION ? reset : null)));
    }

    private static final class Dungeons implements Game {
        @Override
        public String name() {
            return "Dungeons";
        }

        @Override
        public TrackerStats.Bucket stats() {
            return TrackerWatcher.tracker().view();
        }

        @Override
        public TrackerStats.Bucket everything() {
            return TrackerWatcher.tracker().everything();
        }

        @Override
        public List<Part> counts(TrackerStats.Bucket b) {
            return List.of(count(b.runs, "run", "runs"), count(b.chests, "chest", "chests"), count(b.rerolls, "reroll", "rerolls"));
        }

        @Override
        public List<Line> spent(TrackerStats.Bucket b) {
            List<Line> out = new ArrayList<>();
            if (b.usedKismets()) out.add(TrackerHud.spent("Kismets", b.kismets));
            out.addAll(gained(b));
            return out;
        }

        @Override
        public List<Line> buttons() {
            Settings s = TycheClient.settings();
            boolean all = s.trackedFloor() == null;
            List<Part> floors = new ArrayList<>(List.of(choice("All", 0, all, () -> s.trackerFloor = Settings.ALL_FLOORS),
                    choice("F", 1, !all && !s.trackerMaster, () -> s.trackMode(false)), choice("M", 1, !all && s.trackerMaster, () -> s.trackMode(true))));
            for (int i = 1; i <= 7; i++) {
                int floor = i;
                floors.add(choice("" + i, 2, s.tracksFloor(i), () -> s.toggleTrackedFloor(floor)));
            }
            return List.of(periods(s.trackerPeriod, p -> s.trackerPeriod = p, () -> TrackerWatcher.tracker().resetSession()), new Line(Kind.CHOICES, false, floors));
        }
    }

    private static final class Kuudra implements Game {
        @Override
        public String name() {
            return "Kuudra";
        }

        @Override
        public TrackerStats.Bucket stats() {
            return TrackerWatcher.kuudra().view();
        }

        @Override
        public TrackerStats.Bucket everything() {
            return TrackerWatcher.kuudra().everything();
        }

        @Override
        public List<Part> counts(TrackerStats.Bucket b) {
            return List.of(count(b.runs, "run", "runs"), count(b.paid == null ? 0 : b.paid, "paid", "paid"), count(b.rerolls, "reroll", "rerolls"));
        }

        @Override
        public List<Line> spent(TrackerStats.Bucket b) {
            List<Line> out = new ArrayList<>();
            if (b.costs > 0) out.add(TrackerHud.spent("Keys", b.costs));
            if (b.usedKismets()) out.add(TrackerHud.spent("Kismets", b.kismets));
            out.addAll(gained(b));
            return out;
        }

        @Override
        public List<Line> buttons() {
            Settings s = TycheClient.settings();
            List<Part> tiers = new ArrayList<>(List.of(choice("All", 0, s.trackedTier() == null, () -> s.kuudraTrackerTier = Settings.ALL_FLOORS)));
            for (int i = 1; i <= 5; i++) {
                int tier = i;
                tiers.add(choice("T" + i, 1, s.tracksTier(i), () -> s.toggleTrackedTier(tier)));
            }
            return List.of(periods(s.kuudraTrackerPeriod, p -> s.kuudraTrackerPeriod = p, () -> TrackerWatcher.kuudra().resetSession()), new Line(Kind.CHOICES, false, tiers));
        }
    }

    /** "All Floors", or the floors, as "M1/3/7". */
    public static String floorName(Settings s) {
        return s.trackedFloor() == null ? "All Floors" : s.trackedFloor();
    }

    /** "All Tiers", or the tiers, as "Infernal" or "T4/5". */
    public static String tierName(Settings s) {
        return s.trackedTier() == null ? "All Tiers" : s.trackedTier();
    }

    /** Opens the menu. The chest or inventory is closed first, as Esc would, so that the server knows. */
    static void openMenu(Supplier<Screen> menu) {
        Minecraft mc = Minecraft.getInstance();
        mc.schedule(() -> {
            if (mc.player != null && mc.gui.screen() instanceof AbstractContainerScreen<?>) mc.player.closeContainer();
            mc.gui.setScreen(menu.get());
        });
    }
}
