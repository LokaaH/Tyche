package dev.lokaa.tyche.client;

import com.mojang.blaze3d.platform.InputConstants;
import dev.lokaa.tyche.client.draw.Canvas;
import dev.lokaa.tyche.client.draw.Icon;
import dev.lokaa.tyche.client.menu.Theme;
import dev.lokaa.tyche.core.Argb;
import dev.lokaa.tyche.core.TrackerSpot;
import dev.lokaa.tyche.core.UnfoldingButton;
import net.fabricmc.fabric.api.event.Event;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.IntSupplier;
import java.util.function.Supplier;

/**
 * The tracker on screen: a box with its profit in large figures, numbers and, where it takes the mouse, buttons. Or one thin
 * line while no menu is open. It can be dragged and resized, and a right click opens its page in the menu. What it says and where it shows
 * is up to its owner.
 */
final class TrackerBox {

    /** Colours that stay bright over the game: the profit, and a loss or a cost. */
    static final int PROFIT = 0xFF55FF55, LOSS = 0xFFFF5555;
    /** Words that matter less than the numbers. */
    static final int WORDS = 0xFFE2E8F0;

    private static final float PAD = Hud.PAD;
    /** So that it doesn't change its width with every number. */
    private static final float LEAST_W = 104;
    /** Between groups of choices, above and below a line across, and least between two counts. */
    private static final float GAP = 2.5f, AROUND = 3.5f, APART = 7;
    private static final float AMOUNT = 17, NUMBER = 9.4f, ICON = 9, SWITCH = 17;
    private static final long REFRESH_MS = 250;

    /** What it is drawn for. */
    enum View {
        /** No menu is open, or the mod's own shows how it looks then. */
        PLAYING,
        /** Beside a menu, without buttons, and in Edit HUD. */
        MENU,
        BUTTONS
    }

    /**
     * A piece of a line.
     *
     * @param group  choices with the same number are in one box
     * @param icon   drawn in place of the text, at the end of a row. That of {@link Icon#RESET} unfolds over the choices before it, see {@link UnfoldingButton}.
     *               Without a click it isn't drawn and only keeps its room
     * @param picked for one of several choices
     * @param click  what a click runs, or null
     */
    record Part(String text, int color, int group, Icon icon, boolean picked, Runnable click) {
        Part(String text, int color) {
            this(text, color, 0, null, false, null);
        }
    }

    /** What a line is, which says how it is drawn. */
    enum Kind {
        /** Whose statistics these are, and the button for the others at the right. */
        TITLE(13),
        /** The profit, larger than all else. */
        AMOUNT(19),
        /** Several counts from edge to edge, as "14 runs", each with its number above its name. */
        COUNTS(22.5f),
        /** What coins were spent on, and how many. */
        SPENT(12),
        /** Groups of choices in a row. */
        CHOICES(14),
        NOTE(10.5f),
        /** All of it in one line: the profit and counts. */
        SLIM(17);

        final float h;

        Kind(float h) {
            this.h = h;
        }

        /** The least width it needs. */
        float width(List<Part> parts, float density) {
            float sum = 0;
            switch (this) {
                case TITLE -> sum = Canvas.width(parts.getFirst().text(), Hud.HEAD, true, density) + Hud.BETWEEN + SWITCH;
                case AMOUNT -> sum = Canvas.width(Hud.amount(parts.getFirst().text()), TrackerBox.AMOUNT, true, density);
                case SPENT -> sum = Canvas.width(parts.getFirst().text(), Theme.CONTROL, false, density) + Hud.BETWEEN + Canvas.width(Hud.amount(parts.getLast().text()), Hud.TEXT, true, density);
                case COUNTS -> {
                    for (Part p : parts) sum += stacked(p.text(), density);
                    sum += APART * (parts.size() - 1);
                }
                case CHOICES -> {
                    for (Part p : parts) sum += choice(p, parts, density) + 5;
                    sum += GAP * (parts.getLast().group() - parts.getFirst().group());
                }
                case NOTE -> sum = Canvas.width(parts.getFirst().text(), Hud.SMALL, false, density);
                case SLIM -> {
                    for (Part p : parts) sum += slim(p, parts, density) + APART;
                    sum += APART;
                }
            }
            return sum;
        }

        /** A count with its number above its name. */
        private static float stacked(String text, float density) {
            int space = text.indexOf(' ');
            return Math.max(Canvas.width(text.substring(0, space), NUMBER, true, density), Canvas.width(TrackerBox.name(text), Hud.SMALL, false, density));
        }

        /** The same in one line, with a bold number. */
        private static float count(String text, float density) {
            int space = text.indexOf(' ');
            return Canvas.width(text.substring(0, space), Theme.CONTROL, true, density) + Canvas.width(text.substring(space), Theme.CONTROL, false, density);
        }

        /** A choice's text, or the widest of its group, so that these are all as wide. */
        private static float choice(Part part, List<Part> parts, float density) {
            float widest = part.icon() == null ? 0 : ICON;
            for (Part p : parts) if (p.group() == part.group() && p.icon() == null) widest = Math.max(widest, Canvas.width(Hud.label(p.text()), Theme.CONTROL, true, density));
            return widest;
        }

        private static float slim(Part p, List<Part> parts, float density) {
            return p == parts.getFirst() ? Canvas.width(Hud.amount(p.text()), NUMBER, true, density)
                    : count(p.text(), density);
        }
    }

    /** "Runs", of "14 runs". */
    private static String name(String count) {
        int at = count.indexOf(' ') + 1;
        return Character.toUpperCase(count.charAt(at)) + count.substring(at + 1);
    }

    /** @param ruled whether a thin line sets it apart from what is above it */
    record Line(Kind kind, boolean ruled, List<Part> parts) {}

    /**
     * A part ready to draw, in the tracker's own pixels.
     *
     * @param text what it reads, or only the number of a count
     * @param name what a count is of, else null
     */
    private record Placed(Kind kind, Part part, String text, String name, float x, float y, float w, float h) {
        static Placed of(Kind kind, Part p, boolean first, float x, float y, float w) {
            String text = Hud.label(p.text()), name = null;
            if (kind == Kind.COUNTS || kind == Kind.SLIM && !first) {
                int space = text.indexOf(' ');
                name = kind == Kind.COUNTS ? TrackerBox.name(text) : text.substring(space);
                text = text.substring(0, space);
            } else if (kind == Kind.AMOUNT || kind == Kind.SPENT && !first || kind == Kind.SLIM && first) {
                text = Hud.amount(text);
            }
            return new Placed(kind, p, text, name, x, y, w, kind.h);
        }
    }

    /** The lines and the size they take, before scaling. {@code rules} is where the lines across are. */
    private record Layout(List<List<Placed>> lines, List<Float> rules, int w, int h, float radius, float density) {
        /** @param room lines that aren't there, but would have to fit its width */
        static Layout of(List<Line> lines, List<Line> room, float density) {
            Line only = lines.getFirst();
            if (only.kind() == Kind.SLIM) {
                int width = (int) Math.ceil(only.kind().width(only.parts(), density));
                return new Layout(List.of(place(only, width, 0, density)), List.of(), width, (int) Kind.SLIM.h, Kind.SLIM.h / 2, density);
            }
            float inner = LEAST_W;
            for (Line line : lines) inner = Math.max(inner, line.kind().width(line.parts(), density));
            for (Line line : room) inner = Math.max(inner, line.kind().width(line.parts(), density));
            int width = (int) Math.ceil(inner + PAD * 2);
            inner = width - PAD * 2;
            List<List<Placed>> out = new ArrayList<>();
            List<Float> rules = new ArrayList<>();
            float y = 5;
            Kind before = null;
            for (Line line : lines) {
                Kind kind = line.kind();
                // Boxes need some air around them, lines of text have it already.
                if (before != null && !line.ruled() && (box(kind) || box(before))) y += 3;
                if (line.ruled()) {
                    rules.add(y + AROUND - 0.5f);
                    y += AROUND * 2;
                }
                out.add(place(line, inner, y, density));
                y += kind.h;
                before = kind;
            }
            return new Layout(out, rules, width, (int) Math.ceil(y + (box(before) ? PAD : 5)), Canvas.PANEL_RADIUS, density);
        }

        private static boolean box(Kind kind) {
            return kind == Kind.CHOICES;
        }

        private static List<Placed> place(Line line, float inner, float y, float density) {
            List<Placed> out = new ArrayList<>();
            List<Part> parts = line.parts();
            int n = parts.size();
            float spare = inner - line.kind().width(parts, density), x = line.kind() == Kind.SLIM ? APART : PAD;
            for (int i = 0; i < n; i++) {
                Part p = parts.get(i);
                float w = switch (line.kind()) {
                    case COUNTS -> Kind.stacked(p.text(), density);
                    case TITLE -> i == 0 ? inner - SWITCH : SWITCH;
                    case CHOICES -> Kind.choice(p, parts, density) + 5 + spare / n;
                    case SLIM -> Kind.slim(p, parts, density);
                    default -> inner;
                };
                out.add(Placed.of(line.kind(), p, i == 0, x, y, w));
                x += switch (line.kind()) {
                    case COUNTS -> w + APART + spare / Math.max(1, n - 1);
                    case CHOICES -> w + (i + 1 < n && parts.get(i + 1).group() != p.group() ? GAP : 0);
                    case SLIM -> w + APART;
                    case TITLE -> w;
                    default -> 0;
                };
            }
            return out;
        }
    }

    private record Button(String text, int x, int y, int w, int h, Runnable click) {}

    /** What it says. */
    private final Function<View, List<Line>> lines;
    /** What it says after a click on one of its buttons, as far as that can be wider. */
    private final Supplier<List<Line>> room;
    private final Supplier<Draggable.Place> place;
    private final Supplier<Screen> menu;
    /** Of its background, in percent. */
    private final IntSupplier opacity;
    final Draggable at;
    /** The buttons of the last draw, in GUI pixels. */
    private final List<Button> buttons = new ArrayList<>();
    /** The icon that resets the session. */
    private final UnfoldingButton reset = new UnfoldingButton();
    /**
     * What was last drawn in each view, and when that was put together. It is on screen all the time in the hub, so that isn't done every
     * frame. Beside a menu without room for the buttons, two views are asked for in each.
     */
    private final Layout[] layouts = new Layout[View.values().length];
    private final long[] layoutsAt = new long[layouts.length];
    /** The one drawn last, for the tests. */
    private Layout layout = null;
    /** Whether it is on screen, for the tests. */
    private boolean shown = false;

    /**
     * @param lines what it says, in each view
     * @param room  lines that its buttons lead to, so that it is wide enough for them from the start
     * @param place its saved place and size
     * @param save  changes the settings to this and saves them
     * @param menu  its page in the menu
     * @param opacity how solid its background is, in percent
     */
    TrackerBox(Function<View, List<Line>> lines, Supplier<List<Line>> room, Supplier<Draggable.Place> place, Consumer<Draggable.Place> save, Supplier<Screen> menu, IntSupplier opacity) {
        this.lines = lines;
        this.room = room;
        this.place = place;
        this.menu = menu;
        this.opacity = opacity;
        this.at = new Draggable(place, save);
    }

    static Part choice(String text, int group, boolean chosen, Runnable set) {
        return new Part(text, Theme.MUTED, group, null, chosen, () -> {
            set.run();
            KismetClient.saveSettings();
        });
    }

    /** Before anything else is drawn in a frame. */
    void newFrame() {
        shown = false;
    }

    /** Has the next frame show what changed, such as a setting. */
    void invalidate() {
        Arrays.fill(layouts, null);
        layout = null;
    }

    private Layout layout(View view) {
        long now = System.currentTimeMillis();
        float density = Hud.density(Hud.scale(place.get().scale()));
        int i = view.ordinal();
        if (layouts[i] == null || layouts[i].density() != density || now - layoutsAt[i] >= REFRESH_MS) {
            layouts[i] = Layout.of(lines.apply(view), view == View.BUTTONS ? room.get() : List.of(), density);
            layoutsAt[i] = now;
        }
        return layouts[i];
    }

    /** Draws it at its own place, where it takes no clicks. */
    void draw(GuiGraphicsExtractor g, int screenW, int screenH, View view) {
        Layout l = layout(view);
        at.place(l.w(), l.h(), screenW, screenH, -1, -1);
        // The chest panel comes first where the two would overlap.
        if (Overlay.covers(at.x, at.y, at.w, at.h)) return;
        paint(g, l, -1, -1);
        at.live = false;
    }

    /** Draws it sharp in the menu, where it takes no clicks. Returns where it is. */
    TrackerSpot.Area drawInMenu(GuiGraphicsExtractor g, int screenW, int screenH, View view) {
        draw(g, screenW, screenH, view);
        return new TrackerSpot.Area(at.x, at.y, at.w, at.h);
    }

    /**
     * Draws it beside a menu, where neither that nor the panel covers it. A drag may cross both.
     *
     * @param withButtons to choose what it shows, if there is room for them
     * @param always      at its own place, partly behind the menu, if there is no room beside it. Else it isn't shown then
     */
    void drawBeside(GuiGraphicsExtractor g, AbstractContainerScreen<?> screen, int mouseX, int mouseY, boolean withButtons, boolean always) {
        Layout l = layout(withButtons ? View.BUTTONS : View.MENU);
        if (!at.placeBeside(screen, l.w(), l.h(), mouseX, mouseY)) {
            if (always) {
                at.place(l.w(), l.h(), screen.width, screen.height, mouseX, mouseY);
            } else {
                l = layout(View.MENU);
                if (!at.placeBeside(screen, l.w(), l.h(), mouseX, mouseY)) return;
            }
        }
        paint(g, l, mouseX, mouseY);
        at.live = true;
    }

    /** Draws the lines where x and y say. */
    private void paint(GuiGraphicsExtractor g, Layout l, int mouseX, int mouseY) {
        boolean under = at.under(mouseX, mouseY);
        float scale = at.scale, opacity = this.opacity.getAsInt() / 100f, shade = Hud.shade(opacity);
        shown = true;
        layout = l;
        Canvas c = new Canvas(g);
        c.push(at.x, at.y, scale, 1);
        Hud.onScreen(c, l.w(), l.h(), l.radius(), opacity, Hud.movable(under, at.dragging(), opacity));
        for (float y : l.rules()) c.rule(PAD, y, l.w() - PAD * 2, Theme.EDGE);
        buttons.clear();
        for (List<Placed> line : l.lines()) {
            if (line.isEmpty()) continue;
            Placed first = line.getFirst(), last = line.getLast();
            boolean mouse = under && !at.dragging();
            boolean resets = last.part().icon() == Icon.RESET;
            if (resets && last.part().click() == null) reset.close();
            else if (resets) {
                float end = last.x() + last.w();
                boolean onIcon = mouse && over(last, last.x(), last.w(), mouseX, mouseY), onAll = mouse && over(last, first.x(), end - first.x(), mouseX, mouseY);
                if (reset.update(onIcon, onAll, System.currentTimeMillis())) {
                    unfolded(c, last, first.x());
                    buttons.add(button(last, first.x(), end - first.x()));
                    continue;
                }
            }
            if (first.kind() == Kind.CHOICES) groups(c, line);
            for (Placed p : line) {
                boolean over = p.part().click() != null && mouse && over(p, p.x(), p.w(), mouseX, mouseY);
                paint(c, p, p == first, over, shade);
                if (p.part().click() != null) buttons.add(button(p, p.x(), p.w()));
            }
        }
        c.pop();
    }

    /** Whether the mouse is in this part of the line that p is in. */
    private boolean over(Placed p, float x, float w, int mouseX, int mouseY) {
        return mouseX >= at.x + x * at.scale && mouseX < at.x + (x + w) * at.scale && mouseY >= at.y + p.y() * at.scale && mouseY < at.y + (p.y() + p.h()) * at.scale;
    }

    private Button button(Placed p, float x, float w) {
        return new Button(p.part().text(), Math.round(at.x + x * at.scale), Math.round(at.y + p.y() * at.scale), Math.round(w * at.scale), Math.round(p.h() * at.scale),
                p.part().click());
    }

    /** The boxes around choices that belong together. */
    private static void groups(Canvas c, List<Placed> line) {
        for (int from = 0, i = 1; i <= line.size(); i++) {
            Placed first = line.get(from), last = line.get(i - 1);
            if (i < line.size() && line.get(i).part().group() == first.part().group()) continue;
            if (first.part().icon() == null) c.fill(first.x(), first.y(), last.x() + last.w() - first.x(), first.h(), 4, 0x26FFFFFF);
            from = i;
        }
    }

    private void paint(Canvas c, Placed at, boolean first, boolean over, float shade) {
        Part p = at.part();
        String label = at.text();
        float middle = at.y() + at.h() / 2, right = at.x() + at.w();
        switch (at.kind()) {
            case TITLE -> {
                if (first) c.shaded(label, at.x(), middle, Hud.HEAD, true, p.color(), shade);
                else {
                    c.fill(at.x(), at.y(), at.w(), at.h(), 4, Argb.lerp(Theme.accent(), 0xFFFFFFFF, over ? 0.15f : 0));
                    icon(c, at, Argb.textOn(Theme.accent()));
                }
            }
            case AMOUNT -> c.shaded(label, at.x(), middle, AMOUNT, true, p.color(), shade);
            case SPENT -> {
                if (first) c.shaded(label, at.x(), middle, Theme.CONTROL, false, p.color(), shade);
                else c.shaded(label, right - c.width(label, Hud.TEXT, true), middle, Hud.TEXT, true, p.color(), shade);
            }
            case COUNTS -> {
                c.shaded(label, at.x(), at.y() + 5, NUMBER, true, p.color(), shade);
                c.shaded(at.name(), at.x(), at.y() + 15, Hud.SMALL, false, WORDS, shade);
            }
            case CHOICES -> {
                if (p.icon() != null) {
                    if (p.click() != null) icon(c, at, over ? 0xFFFFFFFF : Theme.SOFT);
                    return;
                }
                if (p.picked()) c.fill(at.x() + 1.5f, at.y() + 1.5f, at.w() - 3, at.h() - 3, 3, Theme.accent());
                int ink = p.picked() ? Argb.textOn(Theme.accent()) : over ? 0xFFFFFFFF : Theme.SOFT;
                c.shaded(label, at.x() + (at.w() - c.width(label, Theme.CONTROL, true)) / 2, middle, Theme.CONTROL, true, ink, p.picked() ? 0 : shade);
            }
            case NOTE -> c.shaded(label, at.x(), middle, Hud.SMALL, false, p.color(), shade);
            case SLIM -> {
                if (first) c.shaded(label, at.x(), middle, NUMBER, true, p.color(), shade);
                else {
                    c.shaded(label, at.x(), middle, Theme.CONTROL, true, Theme.TEXT, shade);
                    c.shaded(at.name(), at.x() + c.width(label, Theme.CONTROL, true), middle, Theme.CONTROL, false, WORDS, shade);
                }
            }
        }
    }

    private static void icon(Canvas c, Placed at, int color) {
        c.icon(at.part().icon(), at.x() + (at.w() - ICON) / 2, at.y() + (at.h() - ICON) / 2, ICON, color);
    }

    /** An icon with what it does as a button from x on, in place of the choices there. */
    private static void unfolded(Canvas c, Placed at, float x) {
        float w = at.x() - x;
        c.fill(x, at.y(), w, at.h(), 4, 0xFF3A4159);
        c.centered(at.text(), x, w, at.y() + at.h() / 2, Theme.CONTROL, true, 0xFFFFFFFF);
        icon(c, at, 0xFFFFFFFF);
    }

    /**
     * Has a menu pass clicks and scrolls on it on to it, and keeps them from the menu then.
     *
     * @param closed run when the menu is gone
     */
    void takeMouse(AbstractContainerScreen<?> screen, Runnable closed) {
        at.takeMouse(screen, Event.DEFAULT_PHASE, this::click, this::release, closed);
    }

    private boolean click(double mx, double my, int button) {
        if (!at.press(mx, my, button)) return false;
        // Where the right button drags too, only a click without a drag opens the menu.
        if (button == InputConstants.MOUSE_BUTTON_RIGHT && !DragBind.isButton(button)) TrackerHud.openMenu(menu);
        for (Button b : button == InputConstants.MOUSE_BUTTON_LEFT ? buttons : List.<Button>of()) {
            if (mx < b.x() || mx >= b.x() + b.w() || my < b.y() || my >= b.y() + b.h()) continue;
            b.click().run();
            invalidate();
            return true;
        }
        at.grab(mx, my, button);
        return true;
    }

    /** Returns true for the release of a press it took. */
    private boolean release(int button) {
        boolean clicked = button == InputConstants.MOUSE_BUTTON_RIGHT && at.dragging() && !at.moved();
        boolean ours = at.release(button);
        if (clicked) TrackerHud.openMenu(menu);
        return ours;
    }

    /** The screen it took clicks on is gone. */
    void closed() {
        at.closed();
        reset.close();
        invalidate();
    }
}
