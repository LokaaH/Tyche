package dev.lokaa.tyche.client;

import dev.lokaa.tyche.client.draw.Canvas;
import dev.lokaa.tyche.client.menu.EditHudScreen;
import dev.lokaa.tyche.client.menu.MenuScreen;
import dev.lokaa.tyche.client.menu.Theme;
import dev.lokaa.tyche.core.CroesusRuns;
import dev.lokaa.tyche.core.Every;
import dev.lokaa.tyche.core.TrackerSpot;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.resources.Identifier;
import net.minecraft.world.inventory.ChestMenu;

/**
 * A chest and a number, in the places on SkyBlock that the player picks, with how many of Croesus's 60 places are unclaimed runs. It can be dragged and resized in
 * the inventory, in Croesus's menus and beside reward chests.
 */
public final class UnclaimedWidget {

    private UnclaimedWidget() {}

    private static final float PAD = 6, ICON = 12.5f, ICON_X = 5, TEXT = ICON_X + ICON + 3.5f;
    private static final int H = 15;
    private static final long REFRESH_MS = 250;

    private static final Draggable AT = new Draggable(
            () -> new Draggable.Place(TycheClient.settings().unclaimedX, TycheClient.settings().unclaimedY, TycheClient.settings().unclaimedScale), p -> {
                TycheClient.settings().unclaimedX = p.x();
                TycheClient.settings().unclaimedY = p.y();
                TycheClient.settings().unclaimedScale = p.scale();
                TycheClient.saveSettings();
            });
    private static String count = "";
    private static int color = Theme.TEXT;
    /** Its width at scale 1. */
    private static int w;
    private static long countedAt = 0;
    private static float countedFor = 0;
    /** The text last drawn, or null while it isn't on screen, for the tests. */
    private static String shown = null;

    static void init() {
        HudElementRegistry.addLast(Identifier.fromNamespaceAndPath(TycheClient.MOD_ID, "unclaimed"), (g, delta) -> {
            shown = null; // the first thing drawn in a frame
            Screen screen = Minecraft.getInstance().gui.screen();
            // Those draw it with their screen instead.
            if (AT.live || !visible() || Draggable.isInventory(screen) || isChest(screen) || screen instanceof MenuScreen || screen instanceof EditHudScreen) return;
            draw(g, g.guiWidth(), g.guiHeight());
        });
        // Where it lies on the tracker it is drawn last and takes the mouse first.
        Identifier onTop = Identifier.fromNamespaceAndPath(TycheClient.MOD_ID, "unclaimed");
        ScreenEvents.AFTER_INIT.register((client, screen, width, height) -> {
            if (!(screen instanceof AbstractContainerScreen<?> menu) || !(menu.getMenu() instanceof ChestMenu) && !Draggable.isInventory(screen)) return;
            closed();
            AT.takeMouse(menu, onTop, UnclaimedWidget::onClick, AT::release, UnclaimedWidget::closed);
        });
    }

    /** Draws it with an open menu that has it, in one of two layers: behind the menu, or on top while it is dragged. */
    static void drawWith(AbstractContainerScreen<?> screen, GuiGraphicsExtractor g, int mouseX, int mouseY, boolean onTop) {
        if (AT.dragging() != onTop) return;
        AT.live = false;
        boolean inventory = Draggable.isInventory(screen);
        if (!visible() || !inventory && !isChest(screen)) return;
        count();
        // Neither the menu nor the panel covers it, unless you drag it across them.
        if (!AT.placeBeside(screen, w, H, mouseX, mouseY)) {
            if (!inventory) return;
            AT.place(w, H, screen.width, screen.height, mouseX, mouseY);
        }
        paint(g, mouseX, mouseY, true);
    }

    /** Whether it shows where the player is. The screens that place it show it anywhere. */
    public static boolean visible() {
        return TrackerWatcher.onSkyBlock() && TycheClient.settings().showsUnclaimed(TrackerWatcher.place());
    }

    /** One of Croesus's menus or a reward chest, or another menu with the mod's panel beside it. */
    private static boolean isChest(Screen screen) {
        return screen instanceof AbstractContainerScreen<?> c && c.getMenu() instanceof ChestMenu && (OpenMenu.of(screen) != OpenMenu.OTHER || Overlay.area() != null);
    }

    /** Looks the count up again, but not every frame unless its size changes. */
    private static void count() {
        long now = System.currentTimeMillis();
        float density = Hud.density(Hud.scale(TycheClient.settings().unclaimedScale));
        if (!Every.due(now, countedAt, REFRESH_MS) && density == countedFor) return;
        countedAt = now;
        countedFor = density;
        color = CroesusWatcher.urgent() ? Overlay.AMBER : Theme.TEXT;
        String known = CroesusWatcher.count();
        count = known == null ? "?/" + CroesusRuns.LIMIT : known;
        w = (int) Math.ceil(TEXT + Canvas.width(count, Hud.TEXT, true, density) + PAD);
    }

    /** Draws it at its own place, where it takes no clicks. */
    private static void draw(GuiGraphicsExtractor g, int screenW, int screenH) {
        count();
        AT.place(w, H, screenW, screenH, -1, -1);
        paint(g, -1, -1, false);
    }

    /** Draws it in the menu, where it takes no clicks. Returns where it is. */
    static TrackerSpot.Area drawInMenu(GuiGraphicsExtractor g, int screenW, int screenH) {
        draw(g, screenW, screenH);
        return new TrackerSpot.Area(AT.x, AT.y, AT.w, AT.h);
    }

    /** What it was last drawn at. */
    static double drawnScale() {
        return AT.scale;
    }

    private static void paint(GuiGraphicsExtractor g, int mouseX, int mouseY, boolean live) {
        float opacity = TycheClient.settings().unclaimedBackground / 100f, shade = Hud.shade(opacity), middle = H / 2f;
        Canvas c = new Canvas(g);
        c.push(AT.x, AT.y, AT.scale, 1);
        Hud.onScreen(c, w, H, Canvas.PANEL_RADIUS, opacity, Hud.movable(AT.under(mouseX, mouseY), AT.dragging(), opacity));
        c.chest(ICON_X, middle - ICON / 2, ICON);
        c.shaded(count, TEXT, middle, Hud.TEXT, true, Hud.ink(color, shade), shade);
        c.pop();
        AT.live = live;
        shown = count;
    }

    public static boolean onClick(double mx, double my, int button) {
        if (!AT.press(mx, my, button)) return false;
        AT.grab(mx, my, button);
        return true;
    }

    public static boolean onRelease(int button) {
        return AT.release(button);
    }

    public static boolean onKeyPress(KeyEvent key) {
        return AT.press(key);
    }

    public static boolean onKeyRelease(KeyEvent key) {
        return AT.release(key);
    }

    public static boolean onScroll(double mx, double my, double amount) {
        return AT.scroll(mx, my, amount);
    }

    /** The screen it took clicks on is gone. */
    public static void closed() {
        AT.closed();
    }
}
