package dev.lokaa.tyche.client.menu;

import com.mojang.blaze3d.platform.InputConstants;
import dev.lokaa.tyche.client.GameInput;
import dev.lokaa.tyche.client.HudPreview;
import dev.lokaa.tyche.client.TycheClient;
import dev.lokaa.tyche.client.draw.Canvas;
import dev.lokaa.tyche.client.draw.Icon;
import dev.lokaa.tyche.core.Argb;
import dev.lokaa.tyche.core.SafeClick;
import dev.lokaa.tyche.core.SettingInfo;
import dev.lokaa.tyche.core.TextEdit;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.Supplier;
import java.util.function.DoubleConsumer;
import java.util.function.Function;

/**
 * A window of the menu and the controls in it. Screens draw themselves anew every frame in {@link #body}, and each control says
 * there what a click on it does. Every control has a name, by which it remembers what it is doing and by which the tests find it.
 *
 * <p>Places are in the window's own units, from its top-left corner. One unit is a GUI pixel at the normal menu size. It gets
 * smaller where the screen has no room for the smallest window.
 */
public abstract class MenuScreen extends Screen {

    static final float MIN_W = 430, MIN_H = 260;
    private static final float MAX_W = 720, MAX_H = 470;
    static final float RADIUS = 9;
    static final float CONTROL_H = 15;

    /** @param click what a click does, or null to only swallow it */
    private record Hit(String id, float x, float y, float w, float h, int button, Runnable click) {
        boolean has(float mx, float my) {
            return mx >= x && mx < x + w && my >= y && my < y + h;
        }
    }

    /** Follows the mouse while the left button is held. */
    private record Drag(String id, String preview, Runnable move, Runnable end) {}

    /** The text box being typed in. */
    private static final class Focus {
        final String id, start;
        final TextEdit edit;
        /** Takes the text on Enter or a click elsewhere, and returns what is wrong with it, or null. */
        final Function<String, String> save;
        /** Saves on every key, as the search does. */
        final boolean live;
        /** How far the text is scrolled to the left. */
        float shift = 0;

        Focus(String id, String text, boolean live, Function<String, String> save) {
            this.id = id;
            start = text;
            edit = new TextEdit(text);
            this.live = live;
            this.save = save;
        }
    }

    /** Something that opens above the window and closes with a click beside it. */
    interface Popup {
        void draw();

        default void scroll(double by) {}
    }

    /** A line of a list that opens. {@code run} is null for one that can't be picked. */
    record Item(String label, String help, Icon icon, boolean chosen, Runnable run) {}

    protected final Screen parent;
    protected Canvas c;
    /** GUI pixels in one unit, the window's size in units and its corner in GUI pixels. */
    private float unit = 1, left, top;
    protected float winW = MIN_W, winH = MIN_H;
    /** The mouse, in the window's units. */
    protected float mx, my;
    protected final Motion motion = new Motion();
    private final List<Hit> hits = new ArrayList<>();
    private final Map<String, float[]> places = new HashMap<>();
    /** The part of the window that is scrolled, while its content is drawn: top and bottom. */
    private float clipTop = Float.NEGATIVE_INFINITY, clipBottom = Float.POSITIVE_INFINITY;
    /** What a row can't be used for is drawn without taking clicks. */
    private boolean inert = false;
    private Popup popup = null;
    private String popupId = null;
    private boolean drawingPopup = false;
    /** While the message at the bottom is drawn, which lies above a popup. */
    private boolean drawingToast = false;
    private Drag drag = null;
    private Focus focus = null;
    /** What is wrong with the text last typed in a box, by its name. */
    private final Map<String, String> errors = new HashMap<>();
    /** Takes the name of the next key or mouse button that is pressed, or null. */
    private Consumer<String> bind = null;
    private String bindId = null;
    /** The button that waits for its second click, and whether it was drawn in this frame. */
    private final SafeClick safe = new SafeClick();
    private boolean safeSeen = false;
    private String tip = null;
    /** What the mouse is on, since when, and whether it was in this frame, for {@link #tipSoon}. */
    private String resting = null;
    private long restingSince = 0;
    private boolean rests = false;
    private static final long REST_MS = 350;
    private String toast = null, toastAction = null;
    private Runnable toastRun = null;
    private long toastAt = 0;
    private static final long TOAST_MS = 6000;

    MenuScreen(String title, Screen parent) {
        super(Component.literal(title));
        this.parent = parent;
    }

    /** Draws what is in the window. */
    abstract void body();

    /** Goes to the row of a setting and marks it. */
    abstract void reveal(String field);

    // ---- The frame

    @Override
    public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
        super.extractRenderState(g, mouseX, mouseY, delta);
        motion.frame();
        layout();
        // What the player drags a slider for is drawn above the window, which fades out of the way.
        String preview = drag == null ? null : drag.preview;
        if (preview == null) HudPreview.behindMenu(g, width, height);
        mx = (mouseX - left) / unit;
        my = (mouseY - top) / unit;
        started = null;
        hits.clear();
        places.clear();
        tip = null;
        if (!rests) resting = null;
        rests = false;
        safeSeen = false;
        c = new Canvas(g);
        float open = motion.fade("open", true, 0.16f), away = motion.fade("away", preview != null, 0.12f);
        float grow = 0.98f + 0.02f * motion.slide("open-size", true, 0.16f);
        c.push(left + winW * unit * (1 - grow) / 2, top + winH * unit * (1 - grow) / 2, unit * grow, open * (1 - 0.8f * away));
        window();
        body();
        // On another page or scrolled out of sight, it starts over.
        if (!safeSeen) safe.cancel();
        if (popup != null) {
            // Anything below it only closes it.
            hits.add(new Hit("", -1e6f, -1e6f, 2e6f, 2e6f, InputConstants.MOUSE_BUTTON_LEFT, this::closePopup));
            c.above();
            drawingPopup = true;
            popup.draw();
            drawingPopup = false;
        }
        c.above();
        drawingToast = true;
        toast();
        drawingToast = false;
        if (tip != null && drag == null) tooltip(tip);
        c.pop();
        if (preview != null) HudPreview.aboveMenu(g, width, height, preview);
    }

    @Override
    protected void init() {
        super.init();
        motion.set("open", 0);
        motion.set("open-size", 0);
        closePopup();
    }

    private void layout() {
        // A window that grew while its size is dragged would move the slider away from under the mouse, which picks another size.
        if (holds("menuScale")) return;
        float gui = (float) minecraft.getWindow().getGuiScale();
        // At GUI scale 1 the small text would have too few pixels.
        float wanted = (float) TycheClient.settings().menuScale * (gui < 2 ? 1.35f : 1);
        float roomW = width - 12, roomH = height - 10;
        unit = Math.min(wanted, Math.min(roomW / MIN_W, roomH / MIN_H));
        winW = Math.clamp(width * 0.6f / unit, MIN_W, Math.max(MIN_W, Math.min(MAX_W, roomW / unit)));
        // Where the width is short, the height makes up for it.
        float tall = unit < wanted ? roomH / unit : height * 0.68f / unit;
        winH = Math.clamp(tall, MIN_H, Math.max(MIN_H, Math.min(MAX_H, roomH / unit)));
        left = Math.round((width - winW * unit) / 2 * gui) / gui;
        top = Math.round((height - winH * unit) / 2 * gui) / gui;
    }

    private void window() {
        c.shadow(0, 0, winW, winH, RADIUS, 16, 0.55f);
        c.panel(winW, winH, RADIUS, Theme.windowTop(), Theme.windowBottom(), Theme.EDGE);
    }

    // ---- Where the mouse is

    /** Whether the mouse is on this and nothing lies above it. */
    final boolean over(float x, float y, float w, float h) {
        return (popup == null || drawingPopup || drawingToast) && drag == null && !inert && mx >= x && mx < x + w && my >= Math.max(y, clipTop) && my < Math.min(y + h, clipBottom);
    }

    final void click(String id, float x, float y, float w, float h, Runnable run) {
        hit(id, x, y, w, h, InputConstants.MOUSE_BUTTON_LEFT, run);
    }

    final void rightClick(String id, float x, float y, float w, float h, Runnable run) {
        hit(id, x, y, w, h, InputConstants.MOUSE_BUTTON_RIGHT, run);
    }

    /** Keeps where something is that a click does nothing to. For the tests. */
    final void note(String id, float x, float y, float w, float h) {
        float from = Math.max(y, clipTop), to = Math.min(y + h, clipBottom);
        if (to > from) places.put(id, new float[]{x, from, w, to - from});
    }

    private void hit(String id, float x, float y, float w, float h, int button, Runnable run) {
        float from = Math.max(y, clipTop), to = Math.min(y + h, clipBottom);
        if (to <= from) return;
        if (button == InputConstants.MOUSE_BUTTON_LEFT) note(id, x, y, w, h);
        if (!inert) hits.add(new Hit(id, x, from, w, to - from, button, run));
    }

    /** Where a control was in the last frame, in GUI pixels as x, y, width and height, or null when it wasn't drawn. For the tests. */
    public final float[] place(String id) {
        float[] p = places.get(id);
        return p == null ? null : new float[]{left + p[0] * unit, top + p[1] * unit, p[2] * unit, p[3] * unit};
    }

    /** Whether something is still moving. For the tests. */
    public final boolean moving() {
        return motion.moving();
    }

    /** Has only this part of the window take clicks and be drawn on, until {@link #unclip}. */
    final void clip(float x, float y, float w, float h) {
        c.clip(x, y, w, h);
        clipTop = y;
        clipBottom = y + h;
    }

    final void unclip() {
        c.unclip();
        clipTop = Float.NEGATIVE_INFINITY;
        clipBottom = Float.POSITIVE_INFINITY;
    }

    /** Has a smaller part of the clipped one show, for a row that is folding out. */
    final float[] clipMore(float x, float y, float w, float h) {
        float[] before = {clipTop, clipBottom};
        c.clip(x, y, w, h);
        clipTop = Math.max(clipTop, y);
        clipBottom = Math.min(clipBottom, y + h);
        return before;
    }

    final void unclipMore(float[] before) {
        c.unclip();
        clipTop = before[0];
        clipBottom = before[1];
    }

    final void inert(boolean on) {
        inert = on;
    }

    // ---- Controls. Each ends at {@code right} and has its middle at {@code middle}, and returns the width it took.

    /** Shows this beside the mouse at the end of the frame. */
    final void tip(String text) {
        if (text != null && !text.isEmpty()) tip = text;
    }

    /** The same once the mouse has been on something for a moment, for what is large enough to pass over all the time. */
    final void tipSoon(String id, String text) {
        long now = System.currentTimeMillis();
        if (!id.equals(resting)) restingSince = now;
        resting = id;
        rests = true;
        if (now - restingSince >= REST_MS) tip(text);
    }

    final void button(String id, String label, Icon icon, float x, float y, float w, float h, boolean primary, Runnable run) {
        boolean over = over(x, y, w, h);
        float hover = motion.fade(id + ":hover", over, 0.1f);
        if (primary) c.fill(x, y, w, h, 4.5f, Argb.lerp(Theme.accent(), 0xFFFFFFFF, 0.12f * hover));
        else {
            c.framed(x, y, w, h, 4.5f, Argb.lerp(Theme.WELL, 0x24FFFFFF, hover), 0.7f, Theme.LINE);
        }
        int ink = primary ? Argb.textOn(Theme.accent()) : Argb.lerp(Theme.SOFT, Theme.TEXT, hover);
        float iconW = icon == null ? 0 : 9 + (label.isEmpty() ? 0 : 4);
        String shown = c.fit(label, Theme.CONTROL, true, w - iconW - 8);
        float at = x + (w - iconW - c.width(shown, Theme.CONTROL, true)) / 2;
        if (icon != null) c.icon(icon, at, y + h / 2 - 4.5f, 9, ink);
        c.text(shown, at + iconW, y + h / 2, Theme.CONTROL, true, ink);
        click(id, x, y, w, h, run);
    }

    final float buttonWidth(String label, Icon icon) {
        return c.width(label, Theme.CONTROL, true) + (icon == null ? 0 : 13) + 18;
    }

    /**
     * A button that asks for a second click, and takes that only after a countdown. See {@link SafeClick}.
     *
     * @param what tells it apart from the same button on another page
     */
    final void confirm(String id, String what, String label, float x, float y, float w, float h, Runnable run) {
        long now = System.currentTimeMillis();
        String asks = safe.label(what, now);
        if (asks == null) {
            button(id, label, null, x, y, w, h, false, () -> safe.click(what, System.currentTimeMillis()));
            return;
        }
        safeSeen = true;
        boolean ready = safe.state(what, now) == SafeClick.State.READY;
        c.framed(x, y, w, h, 4.5f, Argb.alpha(Theme.BAD, !ready ? 0.1f : over(x, y, w, h) ? 0.3f : 0.2f), 0.7f, Argb.alpha(Theme.BAD, ready ? 0.6f : 0.3f));
        c.centered(c.fit(asks, Theme.CONTROL, true, w - 6), x, w, y + h / 2, Theme.CONTROL, true, ready ? 0xFFFFD5DB : Theme.MUTED);
        click(id, x, y, w, h, () -> {
            if (safe.click(what, System.currentTimeMillis())) run.run();
        });
    }

    /** A square with only an icon, which lights up under the mouse. */
    final void iconButton(String id, Icon icon, float x, float y, float size, String help, Runnable run) {
        boolean over = over(x, y, size, size);
        float hover = motion.fade(id + ":hover", over, 0.1f);
        if (hover > 0) c.fill(x, y, size, size, 4.5f, Argb.fade(0x1CFFFFFF, hover));
        float in = size * 0.24f;
        c.icon(icon, x + in, y + in, size - in * 2, Argb.lerp(Theme.MUTED, Theme.TEXT, hover));
        if (over) tip(help);
        click(id, x, y, size, size, run);
    }

    final float toggle(String id, boolean on, float right, float middle, Runnable run) {
        float w = 25, h = 13, x = right - w, y = middle - h / 2;
        float t = motion.slide(id, on, 0.14f);
        c.fill(x, y, w, h, h / 2, Argb.lerp(0xFF3A4254, Theme.accent(), t));
        c.fill(x + 1.8f + (w - h) * t, y + 1.8f, h - 3.6f, h - 3.6f, h / 2, Argb.lerp(0xFFC3CAD6, Theme.KNOB, t));
        click(id, x - 3, y - 3, w + 6, h + 6, run);
        return w;
    }

    final float segmentsWidth(List<SettingInfo.Choice> choices) {
        float w = 3;
        for (SettingInfo.Choice ch : choices) w += c.width(ch.label(), Theme.CONTROL, true) + 14;
        return w;
    }

    /** Choices side by side. Each is named after the setting and its value, such as "sellMode:INSTA_SELL". */
    final float segments(String id, List<SettingInfo.Choice> choices, SettingInfo.Choice chosen, float right, float middle, Consumer<String> pick) {
        float w = segmentsWidth(choices), h = CONTROL_H, x = right - w, y = middle - h / 2;
        c.fill(x, y, w, h, 4.5f, Theme.WELL);
        float at = x + 1.5f;
        for (SettingInfo.Choice ch : choices) {
            float cw = c.width(ch.label(), Theme.CONTROL, true) + 14;
            if (ch.equals(chosen)) {
                // The mark slides from the choice before to this one.
                float from = motion.follow(id + ":at", at - x), width = motion.follow(id + ":w", cw);
                c.fill(x + from, y + 1.5f, width, h - 3, 3.4f, Theme.accent());
            }
            at += cw;
        }
        at = x + 1.5f;
        for (SettingInfo.Choice ch : choices) {
            float cw = c.width(ch.label(), Theme.CONTROL, true) + 14;
            boolean is = ch.equals(chosen), over = over(at, y, cw, h);
            c.centered(ch.label(), at, cw, middle, Theme.CONTROL, true, is ? Argb.textOn(Theme.accent()) : over ? Theme.TEXT : Theme.MUTED);
            if (over) tip(ch.help());
            click(id + ":" + ch.value(), at, y, cw, h, () -> pick.accept(ch.value()));
            at += cw;
        }
        return w;
    }

    /** A box that opens a list. */
    final void dropdown(String id, String shown, float x, float middle, float w, List<Item> items) {
        dropdown(id, shown, x, middle, w, () -> items, false);
    }

    /** A box that opens a list with a box to tick in front of each line. It stays open for the next one. */
    final void checklist(String id, String shown, float x, float middle, float w, Supplier<List<Item>> items) {
        dropdown(id, shown, x, middle, w, items, true);
    }

    private void dropdown(String id, String shown, float x, float middle, float w, Supplier<List<Item>> items, boolean many) {
        float h = CONTROL_H, y = middle - h / 2;
        boolean open = id.equals(popupId), over = over(x, y, w, h);
        c.framed(x, y, w, h, 4.5f, over || open ? 0x24FFFFFF : Theme.WELL, 0.7f, open ? Theme.accent() : Theme.LINE);
        c.text(c.fit(shown, Theme.CONTROL, true, w - 22), x + 7, middle, Theme.CONTROL, true, Theme.TEXT);
        c.push(x + w - 10, middle, 1, 1);
        c.rotate((float) Math.PI * (0.5f - motion.slide(id + ":arrow", open, 0.12f)));
        c.icon(Icon.CHEVRON, -4, -4, 8, Theme.MUTED);
        c.pop();
        click(id, x, y, w, h, () -> openList(id, x, y, w, h, items, many));
    }

    /**
     * Opens a list below something, or above it where there is more room.
     *
     * @param id   name of what it belongs to. Its lines are named after it and their label.
     * @param now  its lines as they are at the moment
     * @param many whether several can be ticked, so that a click doesn't close it
     */
    private void openList(String id, float x, float y, float w, float h, Supplier<List<Item>> now, boolean many) {
        motion.set(id + ":list", 0);
        popupId = id;
        popup = new Popup() {
            static final int MOST = 8;
            static final float STEP = 15;
            List<Item> items = now.get();
            int first = many ? 0 : firstShown(items);

            private int firstShown(List<Item> items) {
                for (int i = 0; i < items.size(); i++) if (items.get(i).chosen()) return Math.clamp(i - MOST / 2, 0, Math.max(0, items.size() - MOST));
                return 0;
            }

            @Override
            public void scroll(double by) {
                first = Math.clamp(first - (int) Math.signum(by), 0, Math.max(0, items.size() - MOST));
            }

            @Override
            public void draw() {
                items = now.get();
                int count = Math.min(MOST, items.size());
                boolean more = items.size() > MOST, icons = items.stream().anyMatch(i -> i.icon() != null);
                boolean left = icons || many;
                float lw = w;
                for (Item i : items) lw = Math.max(lw, c.width(i.label(), Theme.CONTROL, true) + (left ? 38 : 28));
                lw = Math.min(lw, winW - 12);
                float lh = count * STEP + 6;
                float lx = Math.clamp(x + w - lw, 6, Math.max(6, winW - lw - 6));
                boolean below = y + h + 3 + lh <= winH - 4 || y < winH / 2;
                float ly = Math.clamp(below ? y + h + 3 : y - 3 - lh, 4, Math.max(4, winH - lh - 4));
                float t = motion.fade(id + ":list", true, 0.1f);
                c.push(0, 0, 1, t);
                panel(lx, ly, lw, lh);
                for (int i = 0; i < count; i++) {
                    Item item = items.get(first + i);
                    float iy = ly + 3 + i * STEP;
                    boolean over = item.run() != null && over(lx + 3, iy, lw - 6, STEP);
                    if (over || item.chosen() && !many) c.fill(lx + 3, iy, lw - 6, STEP, 3.5f, over ? 0x1CFFFFFF : Argb.alpha(Theme.accent(), 0.18f));
                    int ink = item.run() == null ? Theme.FAINT : over || item.chosen() ? Theme.TEXT : Theme.SOFT;
                    if (item.icon() != null) c.icon(item.icon(), lx + 8, iy + STEP / 2 - 4, 8, ink);
                    c.text(c.fit(item.label(), Theme.CONTROL, true, lw - (left ? 38 : 28)), lx + (left ? 21 : 9), iy + STEP / 2, Theme.CONTROL, true, ink);
                    if (many) {
                        c.framed(lx + 8, iy + STEP / 2 - 4.5f, 9, 9, 2.5f, item.chosen() ? Theme.accent() : Theme.WELL, 0.7f, item.chosen() ? Theme.accent() : Theme.FAINT);
                        if (item.chosen()) c.icon(Icon.CHECK, lx + 9, iy + STEP / 2 - 3.5f, 7, 0xFFFFFFFF);
                    } else if (item.chosen()) c.icon(Icon.CHECK, lx + lw - 16, iy + STEP / 2 - 4, 8, Theme.accentText());
                    if (over) tip(item.help());
                    click(id + ":" + item.label(), lx + 3, iy, lw - 6, STEP, item.run() == null ? null : () -> {
                        if (!many) closePopup();
                        item.run().run();
                    });
                }
                if (more) {
                    float bar = Math.max(8, lh * count / items.size() - 6);
                    c.fill(lx + lw - 3.4f, ly + 3 + (lh - 6 - bar) * first / (items.size() - count), 1.6f, bar, 0.8f, 0x40FFFFFF);
                }
                c.pop();
            }
        };
    }

    /** The background of something that opens above the window. Clicks on it don't close it. */
    private void panel(float x, float y, float w, float h) {
        c.shadow(x, y, w, h, 5.5f, 8, 0.5f);
        c.framed(x, y, w, h, 5.5f, Theme.POPUP, 0.7f, Theme.EDGE);
        click("", x, y, w, h, null);
    }

    final void closePopup() {
        // A text box in it, such as a colour's, would go on taking the keys unseen.
        if (popup != null) finish();
        popup = null;
        popupId = null;
    }

    /** What a right click on a row opens. */
    final void contextMenu(List<Item> items) {
        openList("menu", mx, my - 2, 0, 0, () -> items, false);
    }

    /**
     * A slider with a box for its number.
     *
     * @param preview the setting whose effect is shown on the screen while it is dragged, or null
     * @param set     called for every new value while it is dragged; {@code end} when it is let go
     */
    final void slider(String id, double value, SettingInfo.Slider range, float x, float middle, float w, String preview, DoubleConsumer set, Runnable end) {
        float share = share(value, range);
        knob(x + w * share, middle, track(id, x, middle, w, 0, share));
        click(id + ":slider", x - 4, middle - 7, w + 8, 14, () -> drag = new Drag(id, preview, () -> set.accept(under(range, x, w)), end));
    }

    /**
     * A slider with a handle for each end of a range. The one that is nearer to the mouse moves, and stops at the other.
     *
     * @param set called with both ends for every new value while one is dragged; {@code end} when it is let go
     */
    final void range(String id, double low, double high, SettingInfo.Slider range, float x, float middle, float w, BiConsumer<Double, Double> set, Runnable end) {
        float from = share(low, range), to = share(high, range);
        float r = track(id, x, middle, w, from, to);
        knob(x + w * from, middle, r);
        knob(x + w * to, middle, r);
        click(id + ":slider", x - 4, middle - 7, w + 8, 14, () -> {
            float at = (mx - x) / w, middleOf = (from + to) / 2;
            // Where both lie on each other, the first move away from there tells which one it is.
            Boolean[] upper = {low == high ? null : at > middleOf};
            drag = new Drag(id, null, () -> {
                double v = under(range, x, w);
                if (upper[0] == null && v != low) upper[0] = v > low;
                if (upper[0] == null) return;
                if (upper[0]) set.accept(low, Math.max(v, low));
                else set.accept(Math.min(v, high), high);
            }, end);
        });
    }

    private static float share(double value, SettingInfo.Slider range) {
        return (float) Math.clamp((value - range.min()) / (range.max() - range.min()), 0, 1);
    }

    /** The slider's value where the mouse is. */
    private double under(SettingInfo.Slider range, float x, float w) {
        double at = range.min() + Math.clamp((mx - x) / w, 0, 1) * (range.max() - range.min());
        // The second rounding takes away what 0.1 can't hold exactly, such as in 0.7000000000000001.
        return Math.clamp(Math.round(Math.round(at / range.step()) * range.step() * 100) / 100.0, range.min(), range.max());
    }

    /** A slider's line, in colour between these shares of it. Returns how large its handles are, which grow under the mouse. */
    private float track(String id, float x, float middle, float w, float from, float to) {
        c.fill(x, middle - 1.7f, w, 3.4f, 1.7f, 0xFF3A4254);
        if (to > 0) c.fill(x + w * from, middle - 1.7f, Math.max(3.4f, w * (to - from)), 3.4f, 1.7f, Theme.accent());
        return 4.3f + 0.7f * motion.fade(id + ":hover", holds(id) || over(x - 4, middle - 7, w + 8, 14), 0.1f);
    }

    private void knob(float at, float middle, float r) {
        c.fill(at - r, middle - r, r * 2, r * 2, r, Theme.KNOB);
    }

    /**
     * A text box. While it isn't being typed in it shows the value, or the placeholder when that is empty.
     *
     * @param typed the text to start typing with
     * @param save  returns what is wrong with the text, or null
     */
    final void field(String id, String shown, String typed, String placeholder, float x, float middle, float w, boolean live, Function<String, String> save) {
        float h = CONTROL_H, y = middle - h / 2;
        boolean active = focus != null && focus.id.equals(id), wrong = errors.containsKey(id);
        c.framed(x, y, w, h, 4.5f, active ? 0x40000000 : over(x, y, w, h) ? 0x24FFFFFF : Theme.WELL, active ? 1 : 0.7f, active ? Theme.accent() : wrong ? Theme.BAD : Theme.LINE);
        if (!active) {
            boolean empty = shown.isEmpty();
            c.text(c.fit(empty ? placeholder : shown, Theme.CONTROL, !empty, w - 12), x + 6, middle, Theme.CONTROL, !empty, empty ? Theme.MUTED : Theme.TEXT);
            click(id, x, y, w, h, () -> focus(new Focus(id, typed, live, save)));
            return;
        }
        typing(id, x, y, w, h, 6);
    }

    /** The inside of the text box being typed in: its text, the cursor and what is selected. */
    final void typing(String id, float x, float y, float w, float h, float pad) {
        TextEdit e = focus.edit;
        float middle = y + h / 2, room = w - pad * 2, size = Theme.CONTROL;
        float at = c.width(e.text().substring(0, e.cursor()), size, true), all = c.width(e.text(), size, true);
        // The cursor stays in view.
        focus.shift = Math.clamp(focus.shift, Math.max(0, at - room + 1), Math.max(0, at));
        focus.shift = Math.min(focus.shift, Math.max(0, all - room + 1));
        float tx = x + pad - focus.shift;
        c.clip(x + pad - 2, y, room + 4, h);
        if (e.from() != e.to()) {
            float from = c.width(e.text().substring(0, e.from()), size, true), to = c.width(e.text().substring(0, e.to()), size, true);
            c.fill(tx + from - 0.5f, y + 2.5f, to - from + 1, h - 5, 1.5f, Argb.alpha(Theme.accent(), 0.45f));
        }
        c.text(e.text(), tx, middle, size, true, Theme.TEXT);
        if (System.currentTimeMillis() / 500 % 2 == 0) c.fill(tx + at, y + 3, 0.9f, h - 6, 0, Theme.TEXT);
        c.unclip();
        // Where the system shows its own typing windows, such as those for Chinese or Japanese. Two corners, around the cursor.
        minecraft.textInputManager().setTextInputArea(Math.round(left + (tx + at) * unit), Math.round(top + y * unit),
                Math.round(left + (tx + at + 1) * unit), Math.round(top + (y + h) * unit));
        click(id, x, y, w, h, () -> {
            Runnable select = () -> e.to(letter(e.text(), mx - tx), true);
            e.to(letter(e.text(), mx - tx), false);
            drag = new Drag(id, null, select, () -> {});
        });
    }

    /** The place between two letters that is nearest to this. */
    private int letter(String text, float x) {
        int best = 0;
        float distance = Math.abs(x);
        for (int i = 1; i <= text.length(); i++) {
            float d = Math.abs(x - c.width(text.substring(0, i), Theme.CONTROL, true));
            if (d < distance) {
                distance = d;
                best = i;
            }
        }
        return best;
    }

    /** What was wrong with the text last typed in this box, or null. */
    final String error(String id) {
        return errors.get(id);
    }

    final void clearError(String id) {
        errors.remove(id);
    }

    /** A button that takes the next key or mouse button that is pressed. Escape leaves it as it was. */
    final void bind(String id, String shown, float x, float middle, float w, Consumer<String> save) {
        boolean waiting = id.equals(bindId);
        float y = middle - CONTROL_H / 2;
        if (waiting) c.fill(x, y, w, CONTROL_H, 4.5f, Argb.alpha(Theme.accent(), 0.35f));
        button(id, waiting ? "Press a key or button" : shown, null, x, y, w, CONTROL_H, false, () -> {
            bindId = id;
            bind = save;
        });
    }

    private void bound(InputConstants.Key key) {
        Consumer<String> save = bind;
        bind = null;
        bindId = null;
        if (key != null && !key.equals(InputConstants.UNKNOWN)) save.accept(key.getName());
    }

    /** A colour that opens a picker. */
    final void swatch(String id, int color, int start, float right, float middle, Consumer<Integer> set, Runnable save) {
        float w = 64, h = CONTROL_H, x = right - w, y = middle - h / 2;
        boolean over = over(x, y, w, h), open = id.equals(popupId);
        c.framed(x, y, w, h, 4.5f, over || open ? 0x24FFFFFF : Theme.WELL, 0.7f, open ? Theme.accent() : Theme.LINE);
        c.fill(x + 3, y + 3, h - 6, h - 6, 2.8f, color);
        c.text(Argb.hex(color), x + h + 1, middle, Theme.CONTROL, true, Theme.TEXT);
        click(id, x, y, w, h, () -> {
            motion.set(id + ":list", 0);
            popupId = id;
            popup = new ColorPicker(this, id, color, start, right, y, h, set, save);
        });
    }

    /** Has the mouse move something until it is let go. */
    final void hold(String id, Runnable move, Runnable end) {
        drag = new Drag(id, null, move, end);
    }

    final boolean holds(String id) {
        return drag != null && drag.id.equals(id);
    }

    final void pickerPanel(float x, float y, float w, float h) {
        panel(x, y, w, h);
    }

    private void tooltip(String text) {
        List<String> lines = c.wrap(text, Theme.HELP, false, 180);
        float w = 0;
        for (String l : lines) w = Math.max(w, c.width(l, Theme.HELP, false));
        w += 14;
        float h = lines.size() * Theme.LINE_STEP + 7;
        float x = Math.clamp(mx + 9, 4, Math.max(4, winW - w - 4)), y = Math.clamp(my + 12 + h <= winH ? my + 12 : my - h - 6, 4, Math.max(4, winH - h - 4));
        c.above();
        c.shadow(x, y, w, h, 4.5f, 6, 0.4f);
        c.framed(x, y, w, h, 4.5f, 0xFF262C3C, 0.7f, Theme.EDGE);
        for (int i = 0; i < lines.size(); i++) c.text(lines.get(i), x + 7, y + 3.5f + Theme.LINE_STEP * (i + 0.5f), Theme.HELP, false, Theme.SOFT);
    }

    // ---- Short messages at the bottom

    /** @param action label of a button beside it, or null */
    final void say(String text, String action, Runnable run) {
        toast = text;
        toastAction = action;
        toastRun = run;
        toastAt = System.currentTimeMillis();
        motion.set("toast", 0);
    }

    private void toast() {
        if (toast == null) return;
        float shown = motion.fade("toast", System.currentTimeMillis() - toastAt < TOAST_MS, 0.15f);
        // A frame right after the last one leaves a new message at 0 too.
        if (shown <= 0 && System.currentTimeMillis() - toastAt >= TOAST_MS) {
            toast = null;
            return;
        }
        float actionW = toastAction == null ? 0 : c.width(toastAction, Theme.CONTROL, true) + 14;
        String text = c.fit(toast, Theme.CONTROL, false, winW - actionW - 50);
        float w = c.width(text, Theme.CONTROL, false) + 20 + actionW, h = 20, x = (winW - w) / 2, y = winH - h - 9;
        c.push(0, 0, 1, shown);
        c.shadow(x, y, w, h, 6, 8, 0.45f);
        c.framed(x, y, w, h, 6, 0xFF2A3042, 0.7f, Theme.EDGE);
        c.text(text, x + 10, y + h / 2, Theme.CONTROL, false, Theme.TEXT);
        if (toastAction != null) {
            float ax = x + w - actionW - 3;
            boolean over = over(ax, y + 3, actionW, h - 6);
            if (over) c.fill(ax, y + 3, actionW, h - 6, 4, 0x1CFFFFFF);
            c.centered(toastAction, ax, actionW, y + h / 2, Theme.CONTROL, true, Theme.accentText());
            Runnable run = toastRun;
            click("toast", ax, y + 3, actionW, h - 6, () -> {
                closePopup();
                toast = null;
                run.run();
            });
        }
        c.pop();
    }

    // ---- Input

    private void focus(Focus f) {
        focus = f;
        GameInput.startTyping(this);
    }

    /** Has the player type in a live box, such as the search. */
    final void type(String id, String text, Function<String, String> save) {
        finish();
        focus(new Focus(id, text, true, save));
        focus.edit.to(text.length(), false);
    }

    final boolean typingIn(String id) {
        return focus != null && focus.id.equals(id);
    }

    final void stopTyping() {
        focus = null;
        GameInput.stopTyping(this);
    }

    /** Saves the box being typed in, if its text was changed. */
    final void finish() {
        Focus f = focus;
        if (f == null) return;
        stopTyping();
        if (f.live || f.edit.text().equals(f.start)) return;
        String error = f.save.apply(f.edit.text().trim());
        if (error == null) errors.remove(f.id);
        else errors.put(f.id, error);
    }

    private void typed() {
        errors.remove(focus.id);
        if (focus.live) focus.save.apply(focus.edit.text());
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubled) {
        mx = (float) (event.x() - left) / unit;
        my = (float) (event.y() - top) / unit;
        if (bind != null) {
            // The left button only counts on the button that waits for it. Elsewhere it is a click like any other, and ends the wait.
            boolean elsewhere = event.button() == InputConstants.MOUSE_BUTTON_LEFT && hits.stream().noneMatch(h -> h.id.equals(bindId) && h.button == event.button() && h.has(mx, my));
            bound(elsewhere ? null : InputConstants.Type.MOUSE.getOrCreate(event.button()));
            if (!elsewhere) return true;
        }
        if (event.button() != InputConstants.MOUSE_BUTTON_LEFT && popup != null) {
            closePopup();
            return true;
        }
        for (int i = hits.size() - 1; i >= 0; i--) {
            Hit hit = hits.get(i);
            if (hit.button != event.button() || !hit.has(mx, my)) continue;
            if (hit.click == null) {
                finish();
                return true;
            }
            // A click in the box being typed in only moves the cursor.
            boolean inside = focus != null && hit.id.equals(focus.id);
            if (!inside) finish();
            if (inside && doubled) {
                focus.edit.selectAll();
                return true;
            }
            hit.click.run();
            if (!inside && !hit.id.isEmpty()) AbstractWidget.playButtonClickSound(minecraft.getSoundManager());
            if (drag != null) drag.move.run();
            return true;
        }
        finish();
        return super.mouseClicked(event, doubled);
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent event, double dx, double dy) {
        if (drag == null) return super.mouseDragged(event, dx, dy);
        mx = (float) (event.x() - left) / unit;
        my = (float) (event.y() - top) / unit;
        drag.move.run();
        return true;
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent event) {
        if (drag == null || event.button() != InputConstants.MOUSE_BUTTON_LEFT) return super.mouseReleased(event);
        mx = (float) (event.x() - left) / unit;
        my = (float) (event.y() - top) / unit;
        drag.move.run();
        drop();
        return true;
    }

    private void drop() {
        if (drag == null) return;
        Drag d = drag;
        drag = null;
        d.end.run();
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double horizontal, double vertical) {
        if (drag != null || vertical == 0) return true;
        if (popup != null) popup.scroll(vertical);
        else scroll(vertical);
        return true;
    }

    /** The mouse wheel was turned by this many steps, up for more than 0. */
    void scroll(double by) {}

    /** Something was added below this row, such as those that fold out of it, and should come into view. */
    void opened(String id) {}

    /** A key that nothing in the window wanted. Returns true when it was used. */
    boolean key(KeyEvent event) {
        return false;
    }

    /** A character typed while no text box was open. */
    boolean letterTyped(String text) {
        return false;
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        if (bind != null) {
            bound(event.isEscape() ? null : InputConstants.getKey(event));
            return true;
        }
        if (popup != null && event.isEscape()) {
            // The number typed in a picker is left first.
            if (focus != null) stopTyping();
            else closePopup();
            return true;
        }
        if (focus == null) return key(event) || startsTyping(event) || super.keyPressed(event);
        TextEdit e = focus.edit;
        String before = e.text();
        if (event.isEscape()) {
            if (!escapeTyping(focus.id)) stopTyping();
            return true;
        } else if (event.key() == InputConstants.KEY_RETURN || event.key() == InputConstants.KEY_NUMPADENTER) {
            finish();
            return true;
        } else if (event.isSelectAll()) {
            e.selectAll();
        } else if (event.isCopy() || event.isCut()) {
            if (!e.selected().isEmpty()) minecraft.keyboardHandler.setClipboard(e.selected());
            if (event.isCut()) e.insert("");
        } else if (event.isPaste()) {
            e.insert(minecraft.keyboardHandler.getClipboard());
        } else {
            boolean word = event.hasControlDown(), select = event.hasShiftDown();
            switch (event.key()) {
                case InputConstants.KEY_BACKSPACE -> e.backspace(word);
                case InputConstants.KEY_DELETE -> e.delete(word);
                case InputConstants.KEY_LEFT -> e.move(-1, word, select);
                case InputConstants.KEY_RIGHT -> e.move(1, word, select);
                case InputConstants.KEY_HOME -> e.to(0, select);
                case InputConstants.KEY_END -> e.to(e.text().length(), select);
                default -> {
                    return true;
                }
            }
        }
        if (!before.equals(e.text())) typed();
        return true;
    }

    /** The letter whose key just opened a text box, until the next frame. */
    private String started = null;

    /** The game sends no characters while no text box is open, so the first one comes from its key. */
    private boolean startsTyping(KeyEvent event) {
        int letter = GameInput.letter(event);
        if (popup != null || event.hasControlDownWithQuirk() || event.hasAltDown() || !Character.isLetterOrDigit(letter) || !letterTyped(Character.toString(letter))) return false;
        started = Character.toString(letter);
        return true;
    }

    /** Escape in a text box. Returns true when the box stays open. */
    boolean escapeTyping(String id) {
        return false;
    }

    @Override
    public boolean charTyped(CharacterEvent event) {
        if (focus == null) return popup == null && bind == null && letterTyped(event.codepointAsString()) || super.charTyped(event);
        // Should the system send that key's character after all, it is in the box already.
        boolean again = event.codepointAsString().equalsIgnoreCase(started);
        started = null;
        if (again) return true;
        focus.edit.insert(event.codepointAsString());
        typed();
        return true;
    }

    /** Escape and the close or back button. */
    @Override
    public void onClose() {
        minecraft.gui.setScreen(parent);
    }

    @Override
    public void removed() {
        finish();
        drop();
        safe.cancel();
        super.removed();
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
