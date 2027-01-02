package dev.lokaa.tyche.client;

import dev.lokaa.tyche.client.draw.Canvas;
import dev.lokaa.tyche.client.menu.Theme;
import dev.lokaa.tyche.core.Argb;
import dev.lokaa.tyche.core.Breakdown;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Panel text fitted into the space beside a chest, so the panel never covers its slots: long lines wrap, and where that
 * isn't enough or makes the panel taller than the screen, its text shrinks.
 *
 * @param w     panel size before scaling, borders included
 * @param scale the scale to draw it at, at most the player's own
 */
record PanelLayout(List<Row> rows, int w, int h, float scale) {

    static final PanelLayout EMPTY = new PanelLayout(List.of(), 0, 0, 1);
    private static final int CHEST_WIDTH = 176;
    /** Free pixels between the chest and the panel, and between the panel and the edge of the screen. */
    static final int GAP = 4;
    private static final int EDGE = 2;
    private static final double SMALLEST = 0.5;
    /** Lines wrap here even where the screen has more room, so that an amount at the right stays near its name. */
    private static final float WIDEST = 200;
    /** Space before an amount where there is too little for {@link Hud#BETWEEN}. */
    private static final float NARROW = 5;
    /** Where the rest of a wrapped line starts. */
    private static final float INDENT = 6;
    /** From the panel's edge to a verdict's band and to the colour behind a line, and how much further in the verdict is. */
    private static final float INSET = 4, HEAD_INDENT = 3;
    /** A row of the breakdown, the space above one of its headings and below its last row, and between a name and its note. */
    private static final float DETAIL = 10, GROUP = 5, NOTE = 4;
    /** How high the bar of the first meter is, and those of the others. */
    private static final float BAR = 4, THIN = 1.5f;
    /** A row of the other meters, and how much its bar adds to it. */
    private static final float REST = 11, UNDER = 3;
    /** A line that ends in an amount, such as "Profit: +1.1M". */
    private static final Pattern AMOUNT = Pattern.compile("(.*[^\\s,:]):? ([+-]?\\d[\\d.,]*[KMBT]?)");

    /**
     * One line of the panel, on several rows when it wraps.
     *
     * @param right at the panel's right edge beside the last row, or null
     * @param note  small print of the breakdown behind the last row, or below it, or null
     * @param meter the part of the slayers' meters it is, or null
     * @param step  from one row of text to the next
     * @param y     where it starts and how tall it is, in the panel's own pixels
     */
    record Row(List<String> text, float size, boolean bold, boolean head, int color, String right, int rightColor, int background, String setting,
               Note note, Overlay.Meter meter, float step, float y, float h) {

        boolean at(double py) {
            return py >= y && py < y + h;
        }

        private float indent(int i) {
            return head ? HEAD_INDENT : i > 0 ? INDENT : 0;
        }
    }

    /**
     * @param text    one line, or more where it stands below and wraps. None for a heading without small print
     * @param x       where it starts, from the panel's padding, or negative to end at the right edge
     * @param below   whether it has a row of its own under the text
     * @param heading whether it belongs to the heading of a group, which has a line above it
     */
    private record Note(List<String> text, float x, boolean below, boolean heading) {}

    /** Space on either side of the chest. */
    static int sideSpace(int screenW) {
        return (screenW - CHEST_WIDTH) / 2 - GAP - EDGE;
    }

    /** @param wanted the size that the player picked */
    static PanelLayout fit(List<Overlay.Line> lines, int screenW, int screenH, double wanted) {
        int space = sideSpace(screenW);
        for (double size = wanted; ; size = Math.max(SMALLEST, size - 0.1)) {
            float scale = (float) Hud.scale(size);
            PanelLayout l = wrap(lines, Math.min(WIDEST, (int) (space / scale) - Hud.PAD * 2), scale);
            if (l.h * scale <= screenH && l.w * scale <= space || size <= SMALLEST) return l;
        }
    }

    private static PanelLayout wrap(List<Overlay.Line> lines, float maxWidth, float scale) {
        float density = Hud.density(scale);
        List<Row> rows = new ArrayList<>();
        float width = 0, y = 5;
        boolean inGroup = false;
        for (Overlay.Line line : lines) {
            if (line.detail() != null) {
                Row row = detail(line.detail(), maxWidth, density, y);
                rows.add(row);
                y += row.h();
                width = Math.max(width, detailWidth(row, maxWidth, density));
                inGroup = true;
                continue;
            }
            if (line.meter() != null) {
                Row row = meter(line, y);
                rows.add(row);
                y += row.h();
                if (row.right() != null) width = Math.max(width, Canvas.width(row.text().getFirst(), row.size(), row.bold(), density) + Hud.BETWEEN + Canvas.width(row.right(), rightSize(row), true, density));
                else width = Math.max(width, Canvas.width(row.text().getFirst(), row.size(), row.bold(), density));
                continue;
            }
            // What follows the breakdown isn't part of its last group.
            if (inGroup) y += GROUP;
            inGroup = false;
            String text = line.text().getString(), right = line.right() == null ? null : line.right().getString();
            boolean head = line.text().getStyle().isBold(), title = line.color() == Overlay.INDIGO, small = line.color() == Overlay.GREY && right == null;
            boolean bold = head || title || right != null;
            float size = head ? Hud.HEAD : title ? Hud.TITLE : small ? Hud.SMALL : Hud.TEXT;
            int color = line.color(), rightColor = line.rightColor();
            // Grey lines only explain, and amber ones warn. In the others the amount is what matters.
            Matcher amount = right != null || head || title || small || line.color() == Overlay.AMBER ? null : AMOUNT.matcher(text);
            boolean split = amount != null && amount.matches();
            if (split) {
                text = amount.group(1);
                right = amount.group(2);
                rightColor = color;
                if (color != Overlay.GOLD) color = Theme.SOFT;
            }
            List<String> parts = List.of(text);
            if (right != null) {
                right = Hud.amount(right);
                float rightW = Canvas.width(right, size, true, density), textW = Canvas.width(text, size, bold, density);
                if (split && textW + NARROW + rightW > maxWidth) {
                    // The amount stands beside the last row.
                    parts = Canvas.wrap(text, size, bold, Math.max(40, maxWidth - INDENT - NARROW - rightW), density);
                    textW = 0;
                    for (int i = 0; i < parts.size(); i++) textW = Math.max(textW, Canvas.width(parts.get(i), size, bold, density) + (i > 0 ? INDENT : 0));
                }
                float wanted = textW + Hud.BETWEEN + rightW;
                width = Math.max(width, split ? Math.max(textW + NARROW + rightW, Math.min(maxWidth, wanted)) : wanted);
            } else {
                float in = head ? HEAD_INDENT * 2 : 0;
                if (Canvas.width(text, size, bold, density) > maxWidth - in) {
                    parts = Canvas.wrap(text, size, bold, Math.max(40, maxWidth - (head ? in : INDENT)), density);
                }
                for (int i = 0; i < parts.size(); i++) {
                    width = Math.max(width, Canvas.width(parts.get(i), size, bold, density) + (head ? in : i > 0 ? INDENT : 0));
                }
            }
            float step = head ? 12 : title ? 12.5f : small ? 10 : line.background() != 0 ? 12.5f : 11.5f;
            if (head && rows.isEmpty()) y = INSET;
            float h = step * parts.size() + (head ? 4 : 0);
            rows.add(new Row(parts, size, bold, head, color, right, rightColor, line.background(), line.setting(), null, null, step, y, h));
            y += h + (head ? 2.5f : 0);
        }
        boolean last = !rows.isEmpty() && (rows.getLast().head() || rows.getLast().background() != 0);
        return new PanelLayout(rows, (int) Math.ceil(width + Hud.PAD * 2), (int) Math.ceil(y + (last ? 4 : 5)), scale);
    }

    /** A row of the breakdown: its name, small print behind it where there is room and else below it, and the amount at the right. */
    private static Row detail(Breakdown.Row d, float maxWidth, float density, float y) {
        boolean heading = d.kind() == Breakdown.Kind.HEADING;
        float size = Hud.SMALL;
        String right = d.amount() == null ? null : Hud.amount(d.amount());
        float space = maxWidth - (right == null ? 0 : NARROW + Canvas.width(right, size, true, density));
        List<String> parts = Canvas.width(d.label(), size, heading, density) <= space ? List.of(d.label()) : Canvas.wrap(d.label(), size, heading, Math.max(40, space - INDENT), density);
        Note note = heading ? new Note(List.of(), 0, false, true) : null;
        if (d.note() != null) {
            float end = Canvas.width(parts.getLast(), size, heading, density) + (parts.size() > 1 ? INDENT : 0) + NOTE;
            boolean below = end + Canvas.width(d.note(), size, false, density) > space;
            note = new Note(below ? Canvas.wrap(d.note(), size, false, maxWidth - INDENT, density) : List.of(d.note()), below ? INDENT : heading ? -1 : end, below, heading);
        }
        float h = DETAIL * (parts.size() + (note != null && note.below() ? note.text().size() : 0)) + (heading ? GROUP : 0);
        return new Row(parts, size, heading, false, heading ? Overlay.WHITE : Theme.SOFT, right, Overlay.WHITE, 0, null, note, null, DETAIL, y, h);
    }

    /** A part of the slayers' meters. Each is one row, as their names are short. */
    private static Row meter(Overlay.Line line, float y) {
        boolean lead = line.meter().look() == Overlay.Look.LEAD;
        float h = switch (line.meter().look()) {
            case LEAD -> 14;
            case BAR -> 8;
            case RULE -> 7;
            case REST -> line.meter().share() < 0 ? REST : REST + UNDER;
        };
        return new Row(List.of(line.text().getString()), lead ? Hud.TITLE : Hud.METERS, lead, false, line.color(), line.right() == null ? null : line.right().getString(),
                line.rightColor(), 0, null, null, line.meter(), h, y, h);
    }

    private static float rightSize(Row r) {
        return r.meter().look() == Overlay.Look.LEAD ? Hud.PROGRESS : r.size();
    }

    private void paintMeter(Canvas c, Row r) {
        float middle = r.y() + r.h() / 2, across = w - Hud.PAD * 2;
        int color = Hud.ink(r.color());
        switch (r.meter().look()) {
            case BAR -> c.bar(Hud.PAD, middle - BAR / 2, across, BAR, r.meter().share(), Theme.TRACK, r.color() == Overlay.INDIGO ? Theme.accent() : color);
            case RULE -> c.fill(Hud.PAD, middle - 0.3f, across, 0.6f, 0, Theme.EDGE);
            default -> {
                if (r.meter().look() == Overlay.Look.REST) {
                    middle = r.y() + REST / 2;
                    // Quieter than the first one's, unless it is full.
                    int fill = r.rightColor() == Overlay.GREEN ? Overlay.GREEN : Argb.lerp(Theme.accent(), Theme.TRACK, 0.3f);
                    if (r.meter().share() >= 0) c.bar(Hud.PAD, r.y() + REST - 0.4f, across, THIN, r.meter().share(), Theme.TRACK, fill);
                }
                c.text(r.text().getFirst(), Hud.PAD, middle, r.size(), r.bold(), color);
                if (r.right() != null) c.right(r.right(), w - Hud.PAD, middle, rightSize(r), true, r.rightColor());
            }
        }
    }

    private static float detailWidth(Row r, float maxWidth, float density) {
        float text = 0;
        for (int i = 0; i < r.text().size(); i++) text = Math.max(text, Canvas.width(r.text().get(i), r.size(), r.bold(), density) + r.indent(i));
        float note = 0;
        if (r.note() != null) for (String line : r.note().text()) note = Math.max(note, Canvas.width(line, r.size(), false, density));
        if (note > 0 && !r.note().below()) text = r.note().x() < 0 ? text + NOTE + note : Math.max(text, r.note().x() + note);
        float right = r.right() == null ? 0 : Canvas.width(r.right(), r.size(), true, density);
        float all = right == 0 ? text : Math.max(text + NARROW + right, Math.min(maxWidth, text + Hud.BETWEEN + right));
        return r.note() != null && r.note().below() ? Math.max(all, INDENT + note) : all;
    }

    private void paintDetail(Canvas c, Row r) {
        Note note = r.note();
        float top = r.y();
        if (note != null && note.heading()) {
            c.fill(Hud.PAD, top + 2, w - Hud.PAD * 2, 0.6f, 0, Theme.EDGE);
            top += GROUP;
        }
        float middle = top + r.step() / 2, last = middle + r.step() * (r.text().size() - 1);
        for (int i = 0; i < r.text().size(); i++) c.text(r.text().get(i), Hud.PAD + r.indent(i), middle + r.step() * i, r.size(), r.bold(), r.color());
        if (r.right() != null) c.right(r.right(), w - Hud.PAD, last, r.size(), true, r.rightColor());
        if (note == null) return;
        for (int i = 0; i < note.text().size(); i++) {
            String line = note.text().get(i);
            if (note.x() < 0) c.right(line, w - Hud.PAD, last, r.size(), false, Theme.MUTED);
            else c.text(line, Hud.PAD + note.x(), last + (note.below() ? r.step() * (i + 1) : 0), r.size(), false, Theme.MUTED);
        }
    }

    /** The row at this height, in the panel's own pixels, or null. */
    Row at(double y) {
        for (Row r : rows) if (r.at(y)) return r;
        return null;
    }

    /**
     * Draws the panel from the pose's origin.
     *
     * @param edge  colour of the line around it
     * @param under the setting whose line is under the mouse, or null
     */
    void paint(Canvas c, int edge, String under) {
        Hud.panel(c, w, h, Hud.OPACITY, edge);
        for (Row r : rows) {
            if (r.note() != null) {
                paintDetail(c, r);
                continue;
            }
            if (r.meter() != null) {
                paintMeter(c, r);
                continue;
            }
            int color = Hud.ink(r.color());
            if (r.head()) Hud.band(c, INSET, r.y(), w - INSET * 2, r.h(), color);
            if (r.background() != 0) c.fill(INSET, r.y(), w - INSET * 2, r.h(), 3, r.background());
            if (r.setting() != null && r.setting().equals(under)) {
                c.fill(INSET, r.y(), w - INSET * 2, r.h(), 3, 0x1CFFFFFF);
                color = Theme.TEXT;
            }
            float middle = r.y() + (r.h() - r.step() * (r.text().size() - 1)) / 2;
            for (int i = 0; i < r.text().size(); i++) c.text(r.text().get(i), Hud.PAD + r.indent(i), middle + r.step() * i, r.size(), r.bold(), color);
            if (r.right() != null) c.right(r.right(), w - Hud.PAD, middle + r.step() * (r.text().size() - 1), r.size(), true, Hud.ink(r.rightColor()));
        }
    }
}
