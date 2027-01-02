package dev.lokaa.tyche.client.draw;

import dev.lokaa.tyche.core.Argb;
import dev.lokaa.tyche.core.TextSizes;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.renderer.state.gui.GuiElementRenderState;
import net.minecraft.world.item.ItemStack;
import org.joml.Matrix3x2f;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Smooth shapes and text for the mod's own screens. This package is the only place that touches Minecraft's rendering types, which
 * change with most of its versions. Places and sizes are in units of the pose and may be fractions.
 */
public final class Canvas {

    /** How tall a capital letter is, as a share of the text's size. */
    public static final float CAPITAL = 0.727f;

    private final GuiGraphicsExtractor g;
    private final Deque<Float> fades = new ArrayDeque<>();
    private float fade = 1;

    public Canvas(GuiGraphicsExtractor g) {
        this.g = g;
    }

    /** Has the game know what the mod draws with. That has to happen while it starts. */
    public static void register() {
        Paint.register();
    }

    // ---- Where things are drawn

    /** Moves and scales what is drawn until {@link #pop}, and has it that see-through on top of what already applies. */
    public void push(float x, float y, float scale, float opacity) {
        g.pose().pushMatrix();
        g.pose().translate(x, y);
        g.pose().scale(scale, scale);
        fades.push(fade);
        fade *= Math.clamp(opacity, 0, 1);
    }

    public void pop() {
        g.pose().popMatrix();
        fade = fades.pop();
    }

    public void rotate(float radians) {
        g.pose().rotate(radians);
    }

    /** Draws nothing outside this area until {@link #unclip}. */
    public void clip(float x, float y, float w, float h) {
        g.enableScissor((int) Math.floor(x), (int) Math.floor(y), (int) Math.ceil(x + w), (int) Math.ceil(y + h));
    }

    public void unclip() {
        g.disableScissor();
    }

    /** Has everything from here on lie above what was drawn before. */
    public void above() {
        g.nextStratum();
    }

    /** Screen pixels in one unit. */
    public float density() {
        float across = g.pose().m00(), down = g.pose().m01();
        return (float) (Math.sqrt(across * across + down * down) * Minecraft.getInstance().getWindow().getGuiScale());
    }

    // ---- Shapes

    /** The shapes drawn since {@link #together}, or null while each goes to the game by itself. */
    private List<Shape> group = null;

    private void add(Shape shape) {
        if (shape == null) return;
        if (group != null) group.add(shape);
        else g.guiRenderState.addGuiElement(shape);
    }

    /** Hands all the shapes that this draws to the game as one. It draws nothing else, and doesn't change the clip. */
    private void together(Runnable shapes) {
        if (group != null) {
            shapes.run();
            return;
        }
        GuiElementRenderState all = collect(shapes);
        if (all != null) g.guiRenderState.addGuiElement(all);
    }

    /** All the shapes that this draws as one, or null when nothing of them shows. */
    private GuiElementRenderState collect(Runnable shapes) {
        List<Shape> all = group = new ArrayList<>();
        try {
            shapes.run();
        } finally {
            group = null;
        }
        return all.isEmpty() ? null : all.size() == 1 ? all.getFirst() : Shape.Group.of(all);
    }

    /** A picture of many shapes, and all that decides how it comes out on the screen. */
    private record Picture(Object what, int color, float fade, Matrix3x2f pose, double guiScale, ScreenRectangle clip) {}

    /** More than a menu shows at once. One takes about 5 kB. */
    private static final int PICTURES_KEPT = 64;
    private static final Map<Picture, GuiElementRenderState> PICTURES = new LinkedHashMap<>(16, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<Picture, GuiElementRenderState> eldest) {
            return size() > PICTURES_KEPT;
        }
    };

    /** Like {@link #together}, for shapes that only change with their colour and place. They are kept, as most pictures stay as they are. */
    private void picture(Object what, int color, Runnable shapes) {
        if (group != null) {
            shapes.run();
            return;
        }
        Picture wanted = new Picture(what, color, fade, new Matrix3x2f(g.pose()), Minecraft.getInstance().getWindow().getGuiScale(), g.scissorStack.peek());
        GuiElementRenderState known = PICTURES.get(wanted);
        if (known == null) {
            known = collect(shapes);
            if (known == null) return;
            PICTURES.put(wanted, known);
        }
        g.guiRenderState.addGuiElement(known);
    }

    private int ink(int color) {
        return fade >= 1 ? color : Argb.fade(color, fade);
    }

    public void fill(float x, float y, float w, float h, float radius, int color) {
        fill(x, y, w, h, new float[]{radius, radius, radius, radius}, color);
    }

    /** With a radius of its own for each corner: top left, top right, bottom right, bottom left. */
    public void fill(float x, float y, float w, float h, float[] radii, int color) {
        add(Shape.of(g, density(), x, y, w, h, radii, 0, false, ink(color)));
    }

    /** Changes from one colour to the next, at even distances from left to right or from top to bottom. */
    public void gradient(float x, float y, float w, float h, float radius, boolean down, int... colors) {
        int[] inks = new int[colors.length];
        for (int i = 0; i < inks.length; i++) inks[i] = ink(colors[i]);
        add(Shape.of(g, density(), x, y, w, h, new float[]{radius, radius, radius, radius}, 0, down, inks));
    }

    /** An outline just inside the edge. */
    public void outline(float x, float y, float w, float h, float radius, float width, int color) {
        if (!(width > 0)) return;
        float in = width / 2, r = Math.max(0, radius - in);
        add(Shape.of(g, density(), x + in, y + in, w - width, h - width, new float[]{r, r, r, r}, width, false, ink(color)));
    }

    /** A box with a line along its edge. */
    public void framed(float x, float y, float w, float h, float radius, int color, float width, int edge) {
        together(() -> {
            fill(x, y, w, h, radius, color);
            outline(x, y, w, h, radius, width, edge);
        });
    }

    /** A bar with round ends, filled from the left up to {@code share}, from 0 to 1. */
    public void bar(float x, float y, float w, float h, float share, int track, int color) {
        together(() -> {
            fill(x, y, w, h, h / 2, track);
            // Shorter than it is high, its round ends would be cut off.
            if (share > 0) fill(x, y, Math.max(h, w * share), h, h / 2, color);
        });
    }

    /** Corners of the panels that the mod draws over the game. */
    public static final float PANEL_RADIUS = 5;

    /**
     * The background of such a panel, from the pose's origin.
     *
     * @param edge colour of a line around it, or 0 for none
     */
    public void panel(float w, float h, int top, int bottom, int edge) {
        panel(w, h, PANEL_RADIUS, top, bottom, edge);
    }

    /** The same with corners of its own. */
    public void panel(float w, float h, float radius, int top, int bottom, int edge) {
        together(() -> {
            gradient(0, 0, w, h, radius, true, top, bottom);
            outline(0, 0, w, h, radius, 0.8f, edge);
        });
    }

    /** A thin line across, a whole number of screen pixels thick and sharp wherever it is. */
    public void rule(float x, float y, float w, int color) {
        float density = density(), thick = Math.max(1, Math.round(density * 0.4f)) / density;
        float at = g.pose().m11() * y + g.pose().m21();
        float gui = (float) Minecraft.getInstance().getWindow().getGuiScale();
        float snapped = Math.round(at * gui) / gui;
        fill(x, y + (snapped - at) / g.pose().m11(), w, thick, 0, color);
    }

    /** The same from top to bottom. */
    public void upright(float x, float y, float h, int color) {
        float density = density(), thick = Math.max(1, Math.round(density * 0.4f)) / density;
        float at = g.pose().m00() * x + g.pose().m20();
        float gui = (float) Minecraft.getInstance().getWindow().getGuiScale();
        float snapped = Math.round(at * gui) / gui;
        fill(x + (snapped - at) / g.pose().m00(), y, thick, h, 0, color);
    }

    /** A soft shadow around a box and a little lower than it, that has faded out {@code size} away from it. */
    public void shadow(float x, float y, float w, float h, float radius, float size, float strength) {
        if (size > 0) add(Shape.of(g, density(), x, y + size * 0.2f, w, h, new float[]{radius, radius, radius, radius}, -size, false, ink(Argb.alpha(0xFF000000, strength))));
    }

    public void line(float x1, float y1, float x2, float y2, float width, int color) {
        float length = (float) Math.hypot(x2 - x1, y2 - y1);
        g.pose().pushMatrix();
        g.pose().translate(x1, y1);
        g.pose().rotate((float) Math.atan2(y2 - y1, x2 - x1));
        // The ends are round and stick out by half the width, so lines that meet have no gap at the corner.
        fill(-width / 2, -width / 2, length + width, width, width / 2, color);
        g.pose().popMatrix();
    }

    public void icon(Icon icon, float x, float y, float size, int color) {
        push(x, y, size / Icon.GRID, 1);
        picture(icon, color, () -> icon.draw(this, color));
        pop();
    }

    /** The mod's own icon, in its own colours. */
    public void logo(float x, float y, float size) {
        Logo.draw(g, density(), x, y, size, ink(0xFFFFFFFF));
    }

    /** A wooden chest with gold bands and a lock, in its own colours, {@code size} wide and high with a little air around it. */
    public void chest(float x, float y, float size) {
        int dark = 0xFF3A2212, gold = 0xFFF5C451;
        push(x, y, size / 24, 1);
        picture("chest", 0, () -> {
            // The dark shape behind it is its outline and the gap below the lid.
            fill(1.5f, 2.75f, 21, 18.5f, new float[]{5.5f, 5.5f, 2.5f, 2.5f}, dark);
            gradient(3, 4.25f, 18, 7, 3.5f, true, 0xFFD9954A, 0xFFB06F2E);
            fill(3, 8.25f, 18, 3, 0, 0xFFB06F2E);
            gradient(3, 12.75f, 18, 7, 1.2f, true, 0xFFB8752F, 0xFF8A5220);
            for (float band : new float[]{5.6f, 16}) {
                fill(band, 4.25f, 2.4f, 7, 0, gold);
                fill(band, 12.75f, 2.4f, 7, 0, gold);
            }
            fill(9.2f, 9.15f, 5.6f, 6.6f, 1.6f, dark);
            fill(10.2f, 9.95f, 3.6f, 5, 1, 0xFFFFE9A6);
        });
        pop();
    }

    /** An item as the game draws it in a slot, {@code size} wide and high. The game can't fade it. */
    public void item(ItemStack stack, float x, float y, float size) {
        push(x, y, size / 16, 1);
        g.fakeItem(stack, 0, 0);
        pop();
    }

    // ---- Text

    /**
     * Writes a text.
     *
     * @param x      its left end
     * @param middle the height of the middle of its capital letters
     * @param size   the height of its font, of which capital letters are {@link #CAPITAL}
     */
    public void text(String text, float x, float middle, float size, boolean bold, int color) {
        float density = density(), pixels = size * density;
        int ink = ink(color);
        if (text.isEmpty() || !(pixels > 0) || ink >>> 24 == 0) return;
        float enlarged = TextSizes.enlarged(pixels);
        Letters.of(TextSizes.nearest(pixels), bold).draw(g, line(x, middle + size * CAPITAL / 2, density).scale(enlarged), enlarged, text, ink);
    }

    /** From screen pixels to the game's units, for a line of text that starts here. */
    private Matrix3x2f line(float x, float y, float density) {
        Matrix3x2f place = new Matrix3x2f(g.pose()).translate(x, y);
        boolean turned = place.m01 != 0 || place.m00 <= 0 || place.m10 != 0 || place.m11 <= 0;
        if (turned) return place.scale(1 / density);
        // It starts on a whole pixel, as all of its letters are whole pixels.
        float gui = (float) Minecraft.getInstance().getWindow().getGuiScale();
        float startX = Math.round(place.m20 * gui), startY = Math.round(place.m21 * gui);
        return place.identity().scale(1 / gui).translate(startX, startY);
    }

    /**
     * With a dark copy a little below and to the right, for a text that lies on the game itself.
     *
     * @param strength from 0, for none, to 1
     */
    public void shaded(String text, float x, float middle, float size, boolean bold, int color, float strength) {
        // Whole pixels, so that it is as far away in every place.
        float density = density(), away = Math.max(1, Math.round(size * density * 0.08f)) / density;
        if (strength > 0) text(text, x + away, middle + away, size, bold, Argb.alpha(0xFF000000, 0.9f * strength));
        text(text, x, middle, size, bold, color);
    }

    /** In the middle of a space that starts at {@code x} and is {@code w} wide. */
    public void centered(String text, float x, float w, float middle, float size, boolean bold, int color) {
        text(text, x + (w - width(text, size, bold)) / 2, middle, size, bold, color);
    }

    /** Ends at {@code right}. */
    public void right(String text, float right, float middle, float size, boolean bold, int color) {
        text(text, right - width(text, size, bold), middle, size, bold, color);
    }

    public float width(String text, float size, boolean bold) {
        return width(text, size, bold, density());
    }

    /** The same before anything is drawn, for a place with that many screen pixels in a unit. */
    public static float width(String text, float size, boolean bold, float density) {
        float pixels = size * density;
        if (text.isEmpty() || !(pixels > 0)) return 0;
        return Letters.of(TextSizes.nearest(pixels), bold).width(text) * TextSizes.enlarged(pixels) / density;
    }

    /** The text, or as much of its start as fits with "..." after it. */
    public String fit(String text, float size, boolean bold, float maxWidth) {
        if (width(text, size, bold) <= maxWidth) return text;
        float density = density(), pixels = size * density, enlarged = TextSizes.enlarged(pixels), room = maxWidth - width("...", size, bold);
        Letters letters = Letters.of(TextSizes.nearest(pixels), bold);
        int end = 0;
        while (end < text.length()) {
            int letter = text.codePointAt(end);
            room -= letters.width(letter) * enlarged / density;
            if (!(room >= 0)) break;
            end += Character.charCount(letter);
        }
        return text.substring(0, end).stripTrailing() + "...";
    }

    /** The text in lines that fit, broken at its spaces. A word that is too wide by itself stays whole. */
    public List<String> wrap(String text, float size, boolean bold, float maxWidth) {
        return wrap(text, size, bold, maxWidth, density());
    }

    public static List<String> wrap(String text, float size, boolean bold, float maxWidth, float density) {
        List<String> lines = new ArrayList<>();
        float pixels = size * density, enlarged = TextSizes.enlarged(pixels), space = width(" ", size, bold, density), used = 0;
        Letters letters = pixels > 0 ? Letters.of(TextSizes.nearest(pixels), bold) : null;
        int start = 0;
        for (int at = 0; at < text.length(); ) {
            int end = text.indexOf(' ', at);
            if (end < 0) end = text.length();
            float word = letters == null ? 0 : letters.width(text, at, end) * enlarged / density;
            if (at > start && used + space + word > maxWidth) {
                lines.add(text.substring(start, at - 1));
                start = at;
                used = word;
            } else {
                used += at > start ? space + word : word;
            }
            at = end + 1;
        }
        if (!text.isEmpty()) lines.add(text.substring(start));
        return lines;
    }
}
