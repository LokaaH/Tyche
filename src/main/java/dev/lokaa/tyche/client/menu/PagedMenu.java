package dev.lokaa.tyche.client.menu;

import dev.lokaa.tyche.client.draw.Icon;
import dev.lokaa.tyche.core.Argb;
import net.minecraft.client.gui.screens.Screen;

import java.util.List;

/** A menu window with a scrolling list of rows, in cards under short headings. */
abstract class PagedMenu extends MenuScreen {

    /** Rows under one heading. {@code open}, when there is one, is what a click on the heading does. */
    record Section(String title, List<Row> rows, Runnable open) {
        Section(String title, List<Row> rows) {
            this(title, rows, null);
        }
    }

    private static final float HEADING = 17, BETWEEN = 7, CORNER = 6;
    private static final long MARK_MS = 1800;

    float scroll = 0;
    private float maxScroll = 0;
    /** The row to scroll to as soon as it is laid out, and the one that is marked since then. */
    private String wanted = null, marked = null;
    /** Where the list goes for that row, once it is known how far it scrolls, or -1. */
    private float aim = -1;
    private long markedAt = 0;
    /** The row after which something new is to come into view. */
    private String unfolded = null;
    /** Where the list still scrolls to for them, or -1. */
    private float reach = -1;
    /** The heading to scroll to, the one that was last scrolled to like that and where that left the list, and the one at the top. */
    private String wantedHeading = null, jumped = null, current = null;
    private float jumpedTo = -1;

    PagedMenu(String title, Screen parent) {
        super(title, parent);
    }

    /** Has the list show this row and marks it for a moment. */
    final void goTo(String id) {
        wanted = id;
    }

    /** Has the list show this heading at its top, or as near to it as it goes. */
    final void jumpTo(String heading) {
        wantedHeading = heading;
    }

    /**
     * The heading of what the list shows, which is the one last jumped to while it hasn't been scrolled since, and the
     * last one at the bottom of the list. Null until a new page was drawn. Public for the tests.
     */
    public final String heading() {
        return jumped != null && Math.abs(scroll - jumpedTo) < 1 ? jumped : current;
    }

    final void top() {
        jumped = current = null;
        scroll = 0;
        motion.set("scroll", 0);
    }

    @Override
    void scroll(double by) {
        reach = -1;
        jumped = null;
        scroll = Math.clamp(scroll - (float) by * 30, 0, maxScroll);
    }

    @Override
    void opened(String id) {
        unfolded = id;
    }

    /** @param searching has every row that others belong to be folded out */
    final void list(float x, float y, float w, float h, List<Section> sections, boolean searching) {
        float shown = motion.follow("scroll", scroll);
        // The scroll bar is outside the cards.
        float cards = w - 9;
        clip(x - 2, y, w + 2, h);
        float at = y - shown;
        for (int i = 0; i < sections.size(); i++) {
            Section s = sections.get(i);
            if (i > 0) at += BETWEEN;
            float top = at + shown - y;
            if (i == 0 || at <= y + HEADING) current = s.title;
            if (s.title.equals(wantedHeading)) {
                wantedHeading = null;
                reach = -1;
                jumped = s.title;
                jumpedTo = scroll = top;
            }
            if (at + HEADING > y && at < y + h) heading(s, x, at);
            at = card(s, x, at + HEADING, cards, y, y + h, shown, searching);
        }
        unclip();
        maxScroll = Math.max(0, at + shown - y - h + 8);
        // The last headings can't reach the top, so the bottom counts as the last one's.
        if (maxScroll > 0 && shown >= maxScroll - 1) current = sections.getLast().title;
        jumpedTo = Math.min(jumpedTo, maxScroll);
        // While they fold out the list is still too short to scroll that far.
        if (reach >= 0) {
            scroll = Math.min(reach, maxScroll);
            if (scroll >= reach || !motion.moving()) reach = -1;
        }
        scroll = Math.clamp(scroll, 0, maxScroll);
        if (aim >= 0) {
            scroll = Math.min(aim, maxScroll);
            motion.set("scroll", scroll);
            aim = -1;
        }
        if (wanted != null) wanted = null; // it isn't here
        if (maxScroll > 0) bar(x + w - 4, y, h, shown);
    }

    /** How high these are as a list of this width, with what is folded out. */
    final float content(List<Section> sections, float w) {
        float h = (HEADING + BETWEEN) * sections.size() - BETWEEN;
        for (Section s : sections) for (Row r : s.rows) h += r.height(w) + under(r, w, r.open() ? 1 : 0);
        return h;
    }

    private void heading(Section s, float x, float at) {
        float middle = at + HEADING / 2 - 0.5f;
        if (s.open() == null) {
            c.text(s.title, x + 2, middle, Theme.HEADING, true, Theme.accentText());
            return;
        }
        float w = c.width(s.title, Theme.HEADING, true) + 15;
        int ink = over(x, at + 1, w, HEADING - 2) ? Theme.TEXT : Theme.accentText();
        c.text(s.title, x + 2, middle, Theme.HEADING, true, ink);
        c.icon(Icon.CHEVRON, x + w - 10, middle - 4, 8, ink);
        click("heading:" + s.title, x, at + 1, w, HEADING - 2, s.open());
    }

    private float card(Section s, float x, float y, float w, float from, float to, float shown, boolean searching) {
        float total = 0;
        for (Row r : s.rows) total += r.height(w) + under(r, w, r.fold(searching));
        if (y + total > from && y < to) c.fill(x, y, w, total, CORNER, Theme.CARD);
        float at = y;
        for (int i = 0; i < s.rows.size(); i++) {
            Row r = s.rows.get(i);
            float h = r.height(w), fold = r.fold(searching), below = under(r, w, fold);
            float end = at + h + under(r, w, 1) + 6;
            reach(r, at, end, from, to, shown);
            if (i > 0 && at > from && at < to) c.rule(x + Row.PAD_X, at, w - Row.PAD_X * 2, Theme.LINE);
            boolean last = i == s.rows.size() - 1;
            float top = i == 0 ? CORNER : 0, bottom = last && below <= 0 ? CORNER : 0;
            row(r, x, at, w, h, new float[]{top, top, bottom, bottom}, from, to, shown);
            at += h;
            if (below > 0) {
                float[] before = clipMore(x, at, w, below);
                float child = at, in = Row.indent(1);
                for (Row u : r.under) {
                    float uh = u.height(w - in);
                    reach(u, child, end, from, to, shown);
                    if (child > from && child < to) c.rule(x + Row.PAD_X + in, child, w - Row.PAD_X * 2 - in, Theme.LINE);
                    // It starts further in, so only its right end can be at a corner of the card.
                    row(u, x + in, child, w - in, uh, new float[]{0, 0, last && u == r.under.getLast() ? CORNER : 0, 0}, from, to, shown);
                    child += uh;
                }
                if (at < to && at + below > from) c.fill(x + Row.PAD_X + 1, at + 4, 1.4f, Math.max(0, child - at - 8), 0.7f, Argb.alpha(Theme.accent(), 0.55f));
                unclipMore(before);
            }
            at += below;
        }
        return at;
    }

    /** Scrolls to as much of what follows this row as fits, with the row itself still at the top. */
    private void reach(Row r, float y, float end, float from, float to, float shown) {
        if (!r.id.equals(unfolded)) return;
        unfolded = null;
        if (end > to) reach = shown + Math.min(end - to, y - from);
    }

    private static float under(Row r, float w, float fold) {
        if (fold <= 0) return 0;
        float h = 0;
        for (Row u : r.under) h += u.height(w - Row.indent(1));
        return h * fold;
    }

    private void row(Row r, float x, float y, float w, float h, float[] corners, float from, float to, float shown) {
        if (r.id.equals(wanted)) {
            wanted = null;
            aim = Math.max(0, y - from + shown - (to - from - h) / 2);
            jumped = null;
            marked = r.id;
            markedAt = System.currentTimeMillis();
        }
        if (y + h <= from || y >= to) return;
        r.light(x, y, w, h, corners);
        r.draw(x, y, w, h);
        if (!r.id.equals(marked)) return;
        float left = 1 - (float) (System.currentTimeMillis() - markedAt) / MARK_MS;
        if (left <= 0) marked = null;
        else c.outline(x + 1, y + 1, w - 2, h - 2, 5, 1.2f, Argb.fade(Theme.accentText(), Math.min(1, left * 2)));
    }

    private void bar(float x, float y, float h, float shown) {
        float length = Math.max(18, h * h / (h + maxScroll)), at = y + (h - length) * Math.min(1, shown / maxScroll);
        boolean held = holds("scrollbar"), over = held || over(x - 3, y, 8, h);
        c.fill(x, y, 2.4f, h, 1.2f, 0x0AFFFFFF);
        c.fill(x, at, 2.4f, length, 1.2f, over ? 0x80FFFFFF : 0x40FFFFFF);
        click("scrollbar", x - 3, y, 8, h, () -> {
            // Pressed beside the handle, the handle comes to the mouse.
            float grab = my >= at && my < at + length ? my - at : length / 2;
            hold("scrollbar", () -> {
                jumped = null;
                scroll = Math.clamp((my - grab - y) / (h - length), 0, 1) * maxScroll;
                motion.set("scroll", scroll);
            }, () -> {});
        });
    }
}
