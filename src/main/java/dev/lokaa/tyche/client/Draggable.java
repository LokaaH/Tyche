package dev.lokaa.tyche.client;

import dev.lokaa.tyche.core.TrackerSpot;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenKeyboardEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenMouseEvents;
import net.fabricmc.fabric.api.event.Event;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.inventory.CreativeModeInventoryScreen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.resources.Identifier;

import java.util.function.Consumer;
import java.util.function.IntPredicate;
import java.util.function.Supplier;

/**
 * Where something on screen is, and the mouse on it: a drag moves it, scrolling resizes it, and neither reaches the screen
 * below.
 */
final class Draggable {

    /** The top-left corner in GUI pixels, and the size, 0.5 to 3. */
    record Place(int x, int y, double scale) {}

    interface Click {
        /** Returns true when the click was on it. */
        boolean at(double mouseX, double mouseY, int button);
    }

    private final Supplier<Place> saved;
    private final Consumer<Place> save;

    /** As last placed, in GUI pixels. */
    int x, y, w, h;
    /** What it was last drawn at, which is smaller than {@link Hud#scale} of the saved size where there was little room. */
    float scale = 1;
    /** Whether it takes the mouse, so whether a screen that passes clicks on to it showed it in the last frame. */
    boolean live = false;
    /** The open menu that passes the mouse on to it, or null. */
    private AbstractContainerScreen<?> screen = null;
    /** The menu it was last placed beside, or null, and its own size at scale 1. */
    private AbstractContainerScreen<?> beside = null;
    private int fullW, fullH;
    private boolean dragging = false;
    private double grabX, grabY;
    private int startX, startY;
    /** Mouse buttons pressed on it and not let go yet, one bit each. */
    private int held = 0;

    /** @param save changes the settings to this and saves them */
    Draggable(Supplier<Place> saved, Consumer<Place> save) {
        this.saved = saved;
        this.save = save;
    }

    static boolean isInventory(Screen screen) {
        return screen instanceof InventoryScreen || screen instanceof CreativeModeInventoryScreen;
    }

    boolean dragging() {
        return dragging;
    }

    /** Puts it at its saved place, or under the mouse in a drag, but never off the screen. */
    void place(int width, int height, int screenW, int screenH, int mouseX, int mouseY) {
        Place at = saved.get();
        // Smaller where the screen has no room for it.
        scale = (float) Math.min(Hud.scale(at.scale), Math.min((double) screenW / width, (double) screenH / height));
        put(at.x, at.y, width, height, screenW, screenH, mouseX, mouseY);
        beside = null;
    }

    /**
     * Puts it beside a menu, where it covers neither that nor the panel. A drag may cross both. Returns false when there is no
     * room.
     */
    boolean placeBeside(AbstractContainerScreen<?> screen, int width, int height, int mouseX, int mouseY) {
        fullW = width;
        fullH = height;
        int atX = x, atY = y;
        if (!dragging) {
            Place at = saved.get();
            TrackerSpot spot = free(screen, at.x, at.y);
            if (spot == null) return false;
            scale = (float) spot.scale();
            atX = spot.x();
            atY = spot.y();
        }
        put(atX, atY, width, height, screen.width, screen.height, mouseX, mouseY);
        beside = screen;
        return true;
    }

    private void put(int atX, int atY, int width, int height, int screenW, int screenH, int mouseX, int mouseY) {
        w = Math.round(width * scale);
        h = Math.round(height * scale);
        x = Math.clamp(dragging ? Math.round(mouseX - grabX) : atX, 0, Math.max(0, screenW - w));
        y = Math.clamp(dragging ? Math.round(mouseY - grabY) : atY, 0, Math.max(0, screenH - h));
    }

    /** The free place nearest to this one beside a menu, or null. */
    private TrackerSpot free(AbstractContainerScreen<?> screen, int x, int y) {
        return TrackerSpot.beside(screen.width, screen.height, x, y, fullW, fullH, Hud.scale(saved.get().scale),
                BehindMenu.menu(screen), Overlay.area());
    }

    /**
     * Has a screen pass the mouse and the key for dragging on to it.
     *
     * @param phase the listeners' phase. Any but the default one comes first.
     * @param release says whether a release was for a press on it, which {@link #release(int)} does
     * @param closed  run when the screen is gone
     */
    void takeMouse(AbstractContainerScreen<?> screen, Identifier phase, Click click, IntPredicate release, Runnable closed) {
        this.screen = screen;
        if (phase != Event.DEFAULT_PHASE) {
            ScreenMouseEvents.allowMouseClick(screen).addPhaseOrdering(phase, Event.DEFAULT_PHASE);
            ScreenMouseEvents.allowMouseRelease(screen).addPhaseOrdering(phase, Event.DEFAULT_PHASE);
            ScreenMouseEvents.allowMouseScroll(screen).addPhaseOrdering(phase, Event.DEFAULT_PHASE);
            ScreenKeyboardEvents.allowKeyPress(screen).addPhaseOrdering(phase, Event.DEFAULT_PHASE);
            ScreenKeyboardEvents.allowKeyRelease(screen).addPhaseOrdering(phase, Event.DEFAULT_PHASE);
        }
        ScreenMouseEvents.allowMouseClick(screen).register(phase, (s, e) -> !click.at(e.x(), e.y(), e.button()));
        ScreenMouseEvents.allowMouseRelease(screen).register(phase, (s, e) -> !release.test(e.button()));
        ScreenMouseEvents.allowMouseScroll(screen).register(phase, (s, mouseX, mouseY, horizontal, vertical) -> !scroll(mouseX, mouseY, vertical));
        ScreenKeyboardEvents.allowKeyPress(screen).register(phase, (s, key) -> !press(key));
        ScreenKeyboardEvents.allowKeyRelease(screen).register(phase, (s, key) -> !release(key));
        ScreenEvents.remove(screen).register(s -> closed.run());
    }

    /** Whether the mouse is where it was last placed, and nothing of the open menu lies between them. */
    boolean under(double mx, double my) {
        return mx >= x && mx < x + w && my >= y && my < y + h && (dragging || screen == null || !BehindMenu.covered(screen, mx, my));
    }

    private boolean over(double mx, double my) {
        return live && under(mx, my);
    }

    /** Whether the press was on it. If so, no other part of the screen gets it. */
    boolean press(double mx, double my, int button) {
        if (!over(mx, my)) return false;
        held |= 1 << button;
        return true;
    }

    /** Starts a drag, if a press that was on it had the button for that. */
    void grab(double mx, double my, int button) {
        if (DragBind.isButton(button)) grab(mx, my);
    }

    private void grab(double mx, double my) {
        dragging = true;
        grabX = mx - x;
        grabY = my - y;
        startX = x;
        startY = y;
    }

    /** A key starts a drag too, if it is the one for that and the mouse is on it. It repeats while held. */
    boolean press(KeyEvent key) {
        if (!DragBind.isKey(key)) return false;
        if (dragging) return true;
        if (!over(DragBind.mouseX(), DragBind.mouseY())) return false;
        grab(DragBind.mouseX(), DragBind.mouseY());
        return true;
    }

    boolean release(KeyEvent key) {
        if (!dragging || !DragBind.isKey(key)) return false;
        drop();
        return true;
    }

    /** Whether a drag has taken it to another place. */
    boolean moved() {
        return x != startX || y != startY;
    }

    /** Returns true for the release of a press it took. */
    boolean release(int button) {
        if (DragBind.isButton(button)) drop();
        boolean ours = (held & 1 << button) != 0;
        held &= ~(1 << button);
        return ours;
    }

    /** Ends a drag and saves where it is, unless it never moved. */
    private void drop() {
        if (!dragging) return;
        dragging = false;
        if (!moved()) return;
        if (beside != null) {
            // Let go on the menu or the panel, it goes to the nearest free place and stays there.
            TrackerSpot spot = free(beside, x, y);
            if (spot == null) return;
            x = spot.x();
            y = spot.y();
        }
        save.accept(new Place(x, y, saved.get().scale));
    }

    boolean scroll(double mx, double my, double amount) {
        if (amount == 0 || !over(mx, my)) return false;
        Place at = saved.get();
        // From the size on screen, which is smaller than the saved one where there was little room.
        double shown = scale / Hud.scale(1), size = amount > 0 ? Math.max(at.scale, shown + 0.1) : Math.min(at.scale, shown) - 0.1;
        save.accept(new Place(at.x, at.y, Math.clamp(Math.round(size * 10) / 10.0, 0.5, 3.0)));
        return true;
    }

    /** The screen it was on is gone. */
    void closed() {
        drop();
        live = false;
        screen = null;
        beside = null;
        held = 0;
    }
}
