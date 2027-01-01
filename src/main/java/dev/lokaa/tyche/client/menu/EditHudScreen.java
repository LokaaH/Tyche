package dev.lokaa.tyche.client.menu;

import com.mojang.blaze3d.platform.InputConstants;
import dev.lokaa.tyche.client.DragBind;
import dev.lokaa.tyche.client.GameInput;
import dev.lokaa.tyche.client.HudPreview;
import dev.lokaa.tyche.client.HudPreview.Element;
import dev.lokaa.tyche.client.TycheClient;
import dev.lokaa.tyche.client.draw.Canvas;
import dev.lokaa.tyche.config.SettingsCopy;
import dev.lokaa.tyche.core.Argb;
import dev.lokaa.tyche.core.HudSnap;
import dev.lokaa.tyche.core.Settings;
import dev.lokaa.tyche.core.TrackerSpot.Area;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Moves and resizes everything the mod draws on screen: the chest panel, the profit tracker and the unclaimed chests. */
public final class EditHudScreen extends Screen {

    /** How near an edge has to come to a line to jump to it, in GUI pixels. */
    private static final int NEAR = 4, GRID = 10;
    private static final String[][] KEYS = {{"Drag", "Move"}, {"Scroll", "Resize"}, {"Arrows", "Nudge, faster with Shift"}, {"C", "Centre"},
            {"R", "Reset"}, {"Right-click", "Open settings"}, {"G", "Grid"}, {"S", "Snap"}, {"Ctrl+Z", "Undo"}, {"H", "Hide keys"}, {"Esc", "Done"}};

    /** These stay as they were set while the game runs. */
    private static boolean grid = false, snap = true, help = true;

    private final Screen parent;
    private final Motion motion = new Motion();
    private final Map<Element, Area> places = new EnumMap<>(Element.class);
    private Element selected = null, dragging = null;
    private double grabX, grabY;
    private boolean moved = false;
    /** The lines that what is dragged has jumped to, or -1. */
    private int lineX = -1, lineY = -1;
    /** How it was before each change, the latest last. */
    private final List<Runnable> undo = new ArrayList<>();
    private float[] doneButton = {0, 0, 0, 0}, helpButton = {0, 0, 0, 0};

    public EditHudScreen(Screen parent) {
        super(Component.literal("Edit HUD"));
        this.parent = parent;
    }

    // ---- Drawing

    @Override
    public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
        super.extractRenderState(g, mouseX, mouseY, delta);
        motion.frame();
        if (dragging != null) drag(mouseX, mouseY);
        Canvas c = new Canvas(g);
        g.fill(0, 0, width, height, 0x50000000);
        float shown = motion.fade("grid", grid, 0.12f);
        if (shown > 0) grid(c, shown);
        HudPreview.sampleChest(g, width, height);
        Settings s = TycheClient.settings();
        for (Element e : Element.values()) places.put(e, e.draw(g, width, height));
        c.above();
        Element over = dragging != null ? dragging : at(mouseX, mouseY);
        for (Element e : Element.values()) frame(c, e, over, s);
        if (dragging != null) {
            if (lineX >= 0) c.upright(lineX, 0, height, Theme.accentText());
            if (lineY >= 0) c.rule(0, lineY, width, Theme.accentText());
        }
        bar(c, mouseX, mouseY);
        if (help) keys(c);
    }

    private void grid(Canvas c, float shown) {
        for (int x = GRID; x < width; x += GRID) c.upright(x, 0, height, Argb.fade(x % (GRID * 5) == 0 ? 0x30FFFFFF : 0x14FFFFFF, shown));
        for (int y = GRID; y < height; y += GRID) c.rule(0, y, width, Argb.fade(y % (GRID * 5) == 0 ? 0x30FFFFFF : 0x14FFFFFF, shown));
        c.upright(width / 2f, 0, height, Argb.fade(0x60FFFFFF, shown));
        c.rule(0, height / 2f, width, Argb.fade(0x60FFFFFF, shown));
    }

    /** The outline and the name of an element. One that is turned off is dark. */
    private void frame(Canvas c, Element e, Element over, Settings s) {
        Area a = places.get(e);
        boolean on = e.shown(s), is = e == selected;
        if (!on) c.fill(a.x(), a.y(), a.w(), a.h(), Canvas.PANEL_RADIUS * (float) e.scale(s), 0xB0101218);
        float around = Canvas.PANEL_RADIUS * (float) e.scale(s) + 2;
        float lit = motion.fade(e + ":lit", is || e == over, 0.1f);
        if (is) c.outline(a.x() - 2, a.y() - 2, a.w() + 4, a.h() + 4, around, 1.4f, Theme.accentText());
        else c.outline(a.x() - 2, a.y() - 2, a.w() + 4, a.h() + 4, around, 0.8f, Argb.lerp(0x50FFFFFF, 0xC0FFFFFF, lit));
        if (lit <= 0 && on) return;
        String name = e.title + (on ? "" : ", turned off"), more = is ? "  " + a.x() + ", " + a.y() + "  " + String.format(Locale.ROOT, "%.1f", e.scale(s)) + "x" : "";
        float nw = c.width(name, 8, true), w = nw + c.width(more, 8, false) + 12, h = 13;
        float x = Math.clamp(a.x() - 2, 2, Math.max(2, width - w - 2)), y = a.y() - h - 5 >= 0 ? a.y() - h - 5 : a.y() + a.h() + 5;
        c.push(0, 0, 1, on ? lit : Math.max(lit, 0.8f));
        c.fill(x, y, w, h, 4, is ? Theme.accent() : 0xF01D2230);
        int ink = is ? Argb.textOn(Theme.accent()) : Theme.TEXT;
        c.text(name, x + 6, y + h / 2, 8, true, ink);
        c.text(more, x + 6 + nw, y + h / 2, 8, false, ink);
        c.pop();
    }

    /** The two buttons at the bottom. */
    private void bar(Canvas c, int mouseX, int mouseY) {
        float w = 62, h = 18, y = height - h - 8;
        doneButton = new float[]{width / 2f + 3, y, w, h};
        helpButton = new float[]{width / 2f - w - 3, y, w, h};
        button(c, helpButton, help ? "Hide keys" : "Show keys", false, in(helpButton, mouseX, mouseY));
        button(c, doneButton, "Done", true, in(doneButton, mouseX, mouseY));
    }

    private void button(Canvas c, float[] at, String label, boolean primary, boolean over) {
        c.fill(at[0], at[1], at[2], at[3], 5, primary ? Argb.lerp(Theme.accent(), 0xFFFFFFFF, over ? 0.12f : 0) : over ? 0xF0303749 : 0xF01D2230);
        c.outline(at[0], at[1], at[2], at[3], 5, 0.7f, Theme.EDGE);
        c.centered(label, at[0], at[2], at[1] + at[3] / 2, 8.2f, true, primary ? Argb.textOn(Theme.accent()) : Theme.TEXT);
    }

    private static boolean in(float[] at, double x, double y) {
        return x >= at[0] && x < at[0] + at[2] && y >= at[1] && y < at[1] + at[3];
    }

    /** The list of keys, in the corner that covers the least. */
    private void keys(Canvas c) {
        float step = 10.5f, w = 0, h = KEYS.length * step + 10, first = 0;
        String[][] shown = new String[KEYS.length][];
        for (int i = 0; i < KEYS.length; i++) {
            shown[i] = KEYS[i].clone();
            if (i == 0 && !DragBind.isButton(InputConstants.MOUSE_BUTTON_LEFT)) shown[i][0] = "Drag or " + DragBind.shown();
            if (shown[i][0].equals("G")) shown[i][1] += grid ? ": on" : ": off";
            if (shown[i][0].equals("S")) shown[i][1] += snap ? ": on" : ": off";
            first = Math.max(first, c.width(shown[i][0], 7.4f, true));
        }
        for (String[] k : shown) w = Math.max(w, first + 8 + c.width(k[1], 7.4f, false) + 14);
        float[] best = null;
        long least = Long.MAX_VALUE;
        for (float[] corner : new float[][]{{6, height - h - 6}, {width - w - 6, height - h - 6}, {width - w - 6, 6}, {6, 6}}) {
            long covered = 0;
            for (Area a : places.values()) {
                covered += (long) (Math.max(0, Math.min(corner[0] + w, a.x() + a.w() + 4) - Math.max(corner[0], a.x() - 4))
                        * Math.max(0, Math.min(corner[1] + h, a.y() + a.h() + 4) - Math.max(corner[1], a.y() - 18)));
            }
            if (covered >= least) continue;
            least = covered;
            best = corner;
        }
        float x = motion.follow("keysX", best[0]), y = motion.follow("keysY", best[1]);
        c.push(0, 0, 1, dragging != null ? 0.25f : 1);
        c.fill(x, y, w, h, 6, 0xE8161A25);
        c.outline(x, y, w, h, 6, 0.7f, Theme.EDGE);
        for (int i = 0; i < shown.length; i++) {
            float middle = y + 5 + step * (i + 0.5f);
            c.text(shown[i][0], x + 7, middle, 7.4f, true, Theme.accentText());
            c.text(shown[i][1], x + 7 + first + 8, middle, 7.4f, false, Theme.SOFT);
        }
        c.pop();
    }

    // ---- Changing things

    /** The topmost element there, or null. */
    private Element at(double x, double y) {
        Element[] all = Element.values();
        for (int i = all.length - 1; i >= 0; i--) {
            Area a = places.get(all[i]);
            if (a != null && x >= a.x() - 2 && x < a.x() + a.w() + 2 && y >= a.y() - 2 && y < a.y() + a.h() + 2) return all[i];
        }
        return null;
    }

    private void keep() {
        undo.add(SettingsCopy.keepLayout(TycheClient.settings()));
        if (undo.size() > 100) undo.removeFirst();
    }

    private void drag(double mouseX, double mouseY) {
        Area a = places.get(dragging);
        int x = (int) Math.round(mouseX - grabX), y = (int) Math.round(mouseY - grabY);
        if (!moved && x == a.x() && y == a.y()) return;
        if (!moved) {
            keep();
            moved = true;
        }
        List<Area> others = new ArrayList<>();
        others.add(HudPreview.chest(width, height));
        for (Element e : Element.values()) if (e != dragging && e.shown(TycheClient.settings())) others.add(places.get(e));
        HudSnap.Spot spot = HudSnap.at(x, y, a.w(), a.h(), width, height, others, snap ? NEAR : -1, grid ? GRID : 0);
        lineX = spot.lineX();
        lineY = spot.lineY();
        put(dragging, spot.x(), spot.y());
    }

    private void put(Element e, int x, int y) {
        Area a = places.get(e);
        e.place(Math.clamp(x, 0, Math.max(0, width - a.w())), Math.clamp(y, 0, Math.max(0, height - a.h())), e.scale(TycheClient.settings()));
        places.put(e, new Area(Math.clamp(x, 0, Math.max(0, width - a.w())), Math.clamp(y, 0, Math.max(0, height - a.h())), a.w(), a.h()));
    }

    private boolean grab(double x, double y) {
        Element e = at(x, y);
        selected = e;
        if (e == null) return false;
        dragging = e;
        moved = false;
        lineX = lineY = -1;
        grabX = x - places.get(e).x();
        grabY = y - places.get(e).y();
        return true;
    }

    private void drop() {
        if (dragging != null && moved) TycheClient.saveSettings();
        dragging = null;
    }

    /** Changes the size and keeps the middle where it is. */
    private void resize(Element e, double by) {
        Settings s = TycheClient.settings();
        Area a = places.get(e);
        // From the size on screen, which is smaller than the saved one where there is little room.
        double saved = e.scale(s), before = e.shownScale(s), after = Math.clamp(Math.round((by > 0 ? Math.max(saved, before + by) : before + by) * 10) / 10.0, 0.5, 3.0);
        if (after == saved) return;
        keep();
        if (e == Element.PANEL && s.overlayPosition != Settings.OverlayPosition.CUSTOM) {
            // Beside the chest it keeps its place there.
            s.overlayScale = after;
        } else {
            int w = (int) Math.round(a.w() * after / before), h = (int) Math.round(a.h() * after / before);
            e.place(Math.clamp(a.x() + (a.w() - w) / 2, 0, Math.max(0, width - w)), Math.clamp(a.y() + (a.h() - h) / 2, 0, Math.max(0, height - h)), after);
        }
        TycheClient.saveSettings();
    }

    // ---- Input

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubled) {
        if (dragging != null) return true;
        boolean left = event.button() == InputConstants.MOUSE_BUTTON_LEFT;
        if (left && in(doneButton, event.x(), event.y())) {
            onClose();
            return true;
        }
        if (left && in(helpButton, event.x(), event.y())) {
            help = !help;
            return true;
        }
        if (left || DragBind.isButton(event.button())) return grab(event.x(), event.y()) || super.mouseClicked(event, doubled);
        if (event.button() == InputConstants.MOUSE_BUTTON_RIGHT) {
            Element e = at(event.x(), event.y());
            if (e != null) {
                minecraft.gui.setScreen(TycheMenu.at(this, e.setting));
                return true;
            }
        }
        return super.mouseClicked(event, doubled);
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent event) {
        if (dragging == null || event.button() != InputConstants.MOUSE_BUTTON_LEFT && !DragBind.isButton(event.button())) return super.mouseReleased(event);
        // Where the right button drags too, only a click without a drag opens the settings.
        Element clicked = event.button() == InputConstants.MOUSE_BUTTON_RIGHT && !moved ? dragging : null;
        drop();
        if (clicked != null) minecraft.gui.setScreen(TycheMenu.at(this, clicked.setting));
        return true;
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double horizontal, double vertical) {
        Element e = at(mouseX, mouseY);
        if (e == null || vertical == 0 || dragging != null) return false;
        selected = e;
        resize(e, vertical > 0 ? 0.1 : -0.1);
        return true;
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        // It repeats while held.
        if (DragBind.isKey(event) && (dragging != null || grab(DragBind.mouseX(), DragBind.mouseY()))) return true;
        if (GameInput.letter(event) == 'z' && event.hasControlDown()) {
            if (!undo.isEmpty()) undo.removeLast().run();
            TycheClient.saveSettings();
            return true;
        }
        // By their letters, so that they are where the player's keyboard has them.
        switch (GameInput.letter(event)) {
            case 'g' -> grid = !grid;
            case 's' -> snap = !snap;
            case 'h' -> help = !help;
            default -> {
                return changeSelected(event) || super.keyPressed(event);
            }
        }
        return true;
    }

    private boolean changeSelected(KeyEvent event) {
        Element e = selected;
        if (e == null || dragging != null) return false;
        Area a = places.get(e);
        int by = event.hasShiftDown() ? 10 : 1;
        int x = a.x(), y = a.y();
        if (GameInput.letter(event) == 'c') {
            x = (width - a.w()) / 2;
            y = (height - a.h()) / 2;
        } else if (GameInput.letter(event) == 'r') {
            keep();
            e.reset(TycheClient.settings());
            TycheClient.saveSettings();
            return true;
        } else switch (event.key()) {
            case InputConstants.KEY_LEFT -> x -= by;
            case InputConstants.KEY_RIGHT -> x += by;
            case InputConstants.KEY_UP -> y -= by;
            case InputConstants.KEY_DOWN -> y += by;
            default -> {
                return false;
            }
        }
        keep();
        put(e, x, y);
        TycheClient.saveSettings();
        return true;
    }

    @Override
    public boolean keyReleased(KeyEvent event) {
        if (dragging == null || !DragBind.isKey(event)) return super.keyReleased(event);
        drop();
        return true;
    }

    @Override
    public void onClose() {
        minecraft.gui.setScreen(parent);
    }

    @Override
    public void removed() {
        drop();
        super.removed();
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
