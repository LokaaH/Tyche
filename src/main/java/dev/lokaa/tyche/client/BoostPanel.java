package dev.lokaa.tyche.client;

import dev.lokaa.tyche.client.draw.Canvas;
import dev.lokaa.tyche.client.draw.Icon;
import dev.lokaa.tyche.client.menu.Theme;
import net.minecraft.client.gui.GuiGraphicsExtractor;

import java.util.ArrayList;
import java.util.List;

/** The boost check's text with buttons in it, laid out once and then drawn every frame. */
final class BoostPanel {

    private static final float PAD = Hud.PAD, LINE = 11.5f;
    private static final float BUTTON_H = 13, ROW = BUTTON_H + 3;
    /** Between a step and its buttons, and between two buttons. */
    private static final float APART = 10, GAP = 3;
    /** Where the text of a step starts, after its mark. */
    private static final float STEP = 12;
    private static final double SMALLEST = 0.5;

    /** A button is drawn at the right end of its line. */
    record Button(String text, Runnable click) {}

    /** What stands before a step. */
    enum Mark { NONE, DONE, NOW, LATER }

    record Line(Mark mark, String text, int color, List<Button> buttons) {
        Line(String text, int color, Button... buttons) {
            this(Mark.NONE, text, color, List.of(buttons));
        }

        static Line step(Mark mark, String text, int color, Button... buttons) {
            return new Line(mark, text, color, List.of(buttons));
        }
    }

    private record Text(String text, float x, float middle, float size, boolean bold, int color) {}

    private record Sign(Mark mark, float middle) {}

    /** A button in the panel's own pixels, before scaling. */
    private record Placed(Button button, float x, float y, float w) {}

    private final List<Text> texts = new ArrayList<>();
    private final List<Sign> signs = new ArrayList<>();
    private final List<Placed> buttons = new ArrayList<>();
    private int w;
    private int h;
    private float scale = 1;
    /** Where it was last drawn. */
    private int x, y;

    private BoostPanel() {}

    /** Fits the lines into this space: long ones wrap, and all of it shrinks when that isn't enough. */
    static BoostPanel fit(List<Line> lines, int maxW, int maxH) {
        for (double size = 1; ; size = Math.max(SMALLEST, size - 0.1)) {
            BoostPanel p = new BoostPanel();
            p.scale = (float) Hud.scale(size);
            p.place(lines, maxW / p.scale - PAD * 2);
            if (p.width() <= maxW && p.height() <= maxH || size <= SMALLEST) return p;
        }
    }

    private void place(List<Line> lines, float maxW) {
        float density = Hud.density(scale), width = 0, top = 5;
        for (Line line : lines) {
            boolean title = line.color() == Overlay.INDIGO, small = line.color() == Overlay.GREY && line.mark() == Mark.NONE;
            boolean bold = title || line.mark() == Mark.NOW;
            float size = title ? Hud.TITLE : small ? Hud.SMALL : Hud.TEXT, in = line.mark() == Mark.NONE ? 0 : STEP;
            float textW = in + Canvas.width(line.text(), size, bold, density), buttonsW = 0;
            for (Button b : line.buttons()) buttonsW += buttonW(b, density) + GAP;
            // Beside the text where there is room, else on a row of their own.
            boolean beside = !line.buttons().isEmpty() && textW + APART + buttonsW - GAP <= maxW;
            float step = beside ? ROW : title ? LINE + 2 : LINE;
            if (line.mark() != Mark.NONE) signs.add(new Sign(line.mark(), top + step / 2));
            for (String part : textW <= maxW ? List.of(line.text()) : Canvas.wrap(line.text(), size, bold, Math.max(40, maxW - in), density)) {
                texts.add(new Text(part, PAD + in, top + step / 2, size, bold, line.color()));
                width = Math.max(width, in + Canvas.width(part, size, bold, density));
                top += step;
            }
            if (line.buttons().isEmpty()) continue;
            if (beside) top -= step;
            width = Math.max(width, beside ? textW + APART + buttonsW - GAP : buttonsW - GAP);
            float bx = GAP - buttonsW;
            for (Button b : line.buttons()) {
                float bw = buttonW(b, density);
                buttons.add(new Placed(b, bx, top + (ROW - BUTTON_H) / 2, bw));
                bx += bw + GAP;
            }
            top += ROW;
        }
        w = (int) Math.ceil(width + PAD * 2);
        h = (int) Math.ceil(top + 5);
        // They were placed from the right edge, which is only known now.
        buttons.replaceAll(b -> new Placed(b.button(), w - PAD + b.x(), b.y(), b.w()));
    }

    private static float buttonW(Button b, float density) {
        return Canvas.width(Hud.label(b.text()), Theme.CONTROL, true, density) + 12;
    }

    int width() {
        return Math.round(w * scale);
    }

    int height() {
        return Math.round(h * scale);
    }

    void draw(GuiGraphicsExtractor g, int atX, int atY, int mouseX, int mouseY) {
        x = atX;
        y = atY;
        Canvas c = new Canvas(g);
        c.push(x, y, scale, 1);
        Hud.panel(c, w, h, Hud.OPACITY, Theme.EDGE);
        for (Text t : texts) c.text(t.text(), t.x(), t.middle(), t.size(), t.bold(), Hud.ink(t.color()));
        for (Sign s : signs) {
            switch (s.mark()) {
                case DONE -> c.icon(Icon.CHECK, PAD - 1, s.middle() - 4.5f, 9, Overlay.GREEN);
                case NOW -> c.icon(Icon.CHEVRON, PAD - 1, s.middle() - 4.5f, 9, Theme.accentText());
                default -> c.fill(PAD + 2, s.middle() - 1.5f, 3, 3, 1.5f, Overlay.GREY);
            }
        }
        for (Placed b : buttons) Hud.button(c, Hud.label(b.button().text()), b.x(), b.y(), b.w(), BUTTON_H, false, over(b, mouseX, mouseY), 0);
        c.pop();
    }

    boolean contains(double mouseX, double mouseY) {
        return mouseX >= x && mouseX < x + width() && mouseY >= y && mouseY < y + height();
    }

    /** The button under the mouse, or null. */
    Button at(double mouseX, double mouseY) {
        for (Placed b : buttons) if (over(b, mouseX, mouseY)) return b.button();
        return null;
    }

    private boolean over(Placed b, double mouseX, double mouseY) {
        double mx = (mouseX - x) / scale, my = (mouseY - y) / scale;
        return mx >= b.x() && mx < b.x() + b.w() && my >= b.y() && my < b.y() + BUTTON_H;
    }

    /** The middle of the button with this text in the n-th place from the top, for the tests. Null when there is none. */
    double[] middleOf(String text, int n) {
        for (Placed b : buttons) {
            if (b.button().text().equals(text) && n-- == 0) return new double[] {x + (b.x() + b.w() / 2.0) * scale, y + (b.y() + BUTTON_H / 2.0) * scale};
        }
        return null;
    }
}
