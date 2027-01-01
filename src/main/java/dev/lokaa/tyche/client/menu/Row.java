package dev.lokaa.tyche.client.menu;

import dev.lokaa.tyche.client.draw.Icon;
import dev.lokaa.tyche.core.Argb;
import dev.lokaa.tyche.core.SettingInfo.Idle;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * One row of the menu: a name, help below it and a control on the right. Rows that belong to it can fold out below. It is drawn
 * anew every frame, so nothing here is kept but what it is made of and how its help was last broken into lines.
 */
abstract class Row {

    static final float PAD_X = 11, PAD_Y = 7;
    private static final float INDENT = 12;

    final MenuScreen m;
    /** For a setting the name of its field. */
    final String id;
    final String label;
    /** The rows that fold out below it. */
    final List<Row> under = new ArrayList<>();
    private String words = "", more = "";
    /** The help in lines, and what it was broken up for. A row's height is asked for several times a frame, also out of sight. */
    private List<String> wrapped = null;
    private String wrappedText = null;
    private float wrappedWidth, wrappedDensity;

    Row(MenuScreen m, String id, String label) {
        this.m = m;
        this.id = id;
        this.label = label;
    }

    /** More words that the search finds it by. */
    Row words(String more) {
        words = more;
        return this;
    }

    Row under(List<? extends Row> rows) {
        under.addAll(rows);
        return this;
    }

    /** One short line below the name, or empty. */
    String help() {
        return "";
    }

    /** What else there is to know, shown when you point at the name, or empty. */
    String detail() {
        return more;
    }

    Row more(String detail) {
        more = detail;
        return this;
    }

    /** Why it does nothing right now, or null. It is grey then, and a click goes to the setting that is to blame. */
    Idle idle() {
        return null;
    }

    /** What is wrong with what was last typed in it, or null. */
    String error() {
        return null;
    }

    /** Whether it differs from how the mod starts. */
    boolean changed() {
        return false;
    }

    void reset() {}

    /** Whether it gets the arrow back to the default, once it has changed. A setting with two values doesn't need one. */
    boolean resettable() {
        return true;
    }

    /** Whether the rows below it show. */
    boolean open() {
        return true;
    }

    /** What a click anywhere on the row does, or null. */
    Runnable press() {
        return null;
    }

    /** Room the control needs at the right. */
    abstract float controlWidth();

    abstract void control(float right, float middle);

    final boolean matches(String[] query, String more) {
        String text = text() + " " + more.toLowerCase(Locale.ROOT);
        for (String word : query) if (!text.contains(word)) return false;
        return true;
    }

    /** Whether it has any of the words itself, whatever it is under. */
    final boolean mentions(String[] query) {
        String text = text();
        for (String word : query) if (text.contains(word)) return true;
        return false;
    }

    private String text() {
        return (label + " " + help() + " " + detail() + " " + words + " " + id).toLowerCase(Locale.ROOT);
    }

    /** Whether its name alone has all the words. */
    final boolean named(String[] query) {
        String name = label.toLowerCase(Locale.ROOT);
        for (String word : query) if (!name.contains(word)) return false;
        return true;
    }

    // ---- Drawing

    private float textWidth(float w) {
        float control = controlWidth();
        // The arrow that resets it has its place even while it isn't there, so that the text doesn't jump.
        return w - PAD_X * 2 - (control > 0 ? control + 24 : 0);
    }

    private List<String> helpLines(float w, Idle idle) {
        String help = idle != null ? idle.why() : help();
        float width = textWidth(w), density = m.c.density();
        if (help.equals(wrappedText) && width == wrappedWidth && density == wrappedDensity) return wrapped;
        List<String> lines = m.c.wrap(help, Theme.HELP, false, width);
        wrappedText = help;
        wrappedWidth = width;
        wrappedDensity = density;
        return wrapped = lines.size() > 4 ? lines.subList(0, 4) : lines;
    }

    float height(float w) {
        int lines = helpLines(w, idle()).size();
        float text = Theme.NAME + 1.5f + (lines == 0 ? 0 : 2 + lines * Theme.LINE_STEP) + (error() == null ? 0 : Theme.LINE_STEP);
        return Math.max(text, MenuScreen.CONTROL_H) + PAD_Y * 2 + below();
    }

    /** The height of what it has below its text and control, or 0. */
    float below() {
        return 0;
    }

    /** Draws that, from one side of the row to the other. */
    void below(float x, float middle, float w) {}

    /** Lights up under the mouse, from edge to edge. {@code corners} are those of the card where the row is at its end. */
    void light(float x, float y, float w, float h, float[] corners) {
        float hover = m.motion.fade(id + ":row", m.over(x, y, w, h), 0.1f);
        if (hover > 0) m.c.fill(x, y, w, h, corners, Argb.fade(Theme.HOVER, hover));
    }

    void draw(float x, float y, float w, float h) {
        var c = m.c;
        Idle idle = idle();
        if (idle != null) m.click(id + ":idle", x, y, w, h, () -> m.reveal(idle.by()));
        else if (press() != null) m.click(id + ":row", x, y, w, h, press());
        if (idle == null) m.rightClick(id, x, y, w, h, () -> m.contextMenu(List.of(changed()
                ? new MenuScreen.Item("Restore default", "", Icon.RESET, false, this::reset)
                : new MenuScreen.Item("Already the default", "", Icon.CHECK, false, null))));

        h -= below();
        List<String> lines = helpLines(w, idle);
        String error = error();
        float text = Theme.NAME + (lines.isEmpty() ? 0 : 3.5f + lines.size() * Theme.LINE_STEP) + (error == null ? 0 : Theme.LINE_STEP);
        float ty = y + (h - text) / 2;
        String detail = detail(), name = c.fit(label, Theme.NAME, true, textWidth(w) - (detail.isEmpty() ? 0 : 12));
        c.text(name, x + PAD_X, ty + Theme.NAME / 2, Theme.NAME, true, idle != null ? Theme.FAINT : Theme.TEXT);
        if (!detail.isEmpty()) {
            // The sign that there is more to read, by pointing at the text.
            float sign = x + PAD_X + c.width(name, Theme.NAME, true) + 5;
            boolean reading = m.over(x, y, PAD_X + textWidth(w), h);
            int ink = Argb.lerp(Theme.FAINT, Theme.SOFT, m.motion.fade(id + ":more", reading, 0.1f));
            c.outline(sign, ty + Theme.NAME / 2 - 3.5f, 7, 7, 3.5f, 0.6f, ink);
            c.centered("i", sign, 7, ty + Theme.NAME / 2, 5.4f, true, ink);
            if (reading) m.tipSoon(id, detail);
        }
        ty += Theme.NAME + 3.5f;
        for (String line : lines) {
            c.text(line, x + PAD_X, ty + Theme.LINE_STEP / 2, Theme.HELP, false, idle != null ? Argb.alpha(Theme.WARN, 0.75f) : Theme.MUTED);
            ty += Theme.LINE_STEP;
        }
        if (error != null) c.text(c.fit(error, Theme.HELP, true, w - PAD_X * 2), x + PAD_X, ty + Theme.LINE_STEP / 2, Theme.HELP, true, Theme.BAD);

        float right = x + w - PAD_X, middle = y + h / 2;
        c.push(0, 0, 1, idle != null ? 0.35f : 1);
        m.inert(idle != null);
        control(right, middle);
        if (below() > 0) below(x + PAD_X, y + h + below() / 2 - PAD_Y / 2, w - PAD_X * 2);
        m.inert(false);
        c.pop();
        float shown = m.motion.fade(id + ":changed", resettable() && changed() && idle == null, 0.12f);
        if (shown <= 0) return;
        c.push(0, 0, 1, shown);
        m.iconButton(id + ":reset", Icon.RESET, right - controlWidth() - 17, middle - 6.5f, 13, "Restore default", this::reset);
        c.pop();
    }

    /** How far the rows below it have folded out, from 0 to 1. */
    final float fold(boolean searching) {
        return under.isEmpty() ? 0 : m.motion.slide(id + ":fold", searching || open(), 0.16f);
    }

    static float indent(int depth) {
        return INDENT * depth;
    }
}
