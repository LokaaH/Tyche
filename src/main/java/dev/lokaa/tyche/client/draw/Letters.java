package dev.lokaa.tyche.client.draw;

import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.lokaa.tyche.core.TextSizes;
import it.unimi.dsi.fastutil.ints.Int2ObjectMap;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.font.TextRenderable;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.gui.render.TextureSetup;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FontDescription;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;
import net.minecraft.resources.Identifier;
import net.minecraft.util.FormattedCharSequence;
import org.joml.Matrix3x2fc;
import org.joml.Matrix4f;

import java.text.Bidi;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * One weight and height of the mod's font. It asks the game for each letter once and remembers where that is in the game's texture, so
 * that writing a text only means putting its letters side by side. All measures are in the pixels that the letters are made of, which
 * are screen pixels, except for a text that is smaller or larger than any height of the font.
 */
final class Letters {

    /** The game's own font is this high, and in every font it puts the line on which letters stand this far below the top. */
    private static final int GAME_HEIGHT = 8, GAME_BASELINE = 7;
    /** No letter before this one is written from right to left. */
    private static final int FIRST_BIDI = 0x590;

    private static final Int2ObjectMap<Letters> ALL = new Int2ObjectOpenHashMap<>();
    /** So many texts are remembered in each height and weight. More than that are never on screen at once, so then it starts over. */
    private static final int REMEMBERED = 256;

    private final int height;
    private final Style style;
    private final Int2ObjectMap<Letter> letters = new Int2ObjectOpenHashMap<>();
    /** The texts drawn before, because most stay the same from frame to frame. */
    private final Map<String, Line> lines = new HashMap<>();

    private Letters(int height, boolean bold) {
        this.height = height;
        style = Style.EMPTY.withFont(new FontDescription.Resource(Identifier.fromNamespaceAndPath("tyche", "text/" + (bold ? "bold_" : "regular_") + height)));
    }

    static Letters of(int height, boolean bold) {
        int key = height * 2 + (bold ? 1 : 0);
        Letters found = ALL.get(key);
        if (found == null) ALL.put(key, found = new Letters(height, bold));
        return found;
    }

    /**
     * What shows of a letter: a part of a texture, and where its corner goes, seen from the place where the letter starts on the line.
     * A letter from the game's own font has larger pixels, {@code scale} of ours each.
     */
    private record Ink(Paint.Texture texture, boolean colored, int u, int v, int uEnd, int vEnd, float x, float y, float scale) {
    }

    private record Letter(List<Ink> ink, float advance) {
        /** Whether the game has loaded its resources again since, which puts all letters in new textures. */
        boolean gone() {
            for (Ink i : ink) if (i.texture.gone()) return true;
            return false;
        }
    }

    /**
     * A part of a letter in a text.
     *
     * @param at   how far from the start of the text the letter starts
     * @param tint a colour that the text itself asks for, or null
     */
    private record Placed(Ink ink, float at, Integer tint) {
    }

    /** The parts of one text that are in the same texture. */
    private static final class Piece {
        private final Paint.Texture texture;
        private final boolean colored;
        private final List<Placed> parts;
        /** Its {@link #extent} when it was asked for last. */
        private Extent extent = null;

        Piece(Paint.Texture texture, boolean colored, int letters) {
            this.texture = texture;
            this.colored = colored;
            parts = new ArrayList<>(letters);
        }

        /** The box around all of it, kept because a text is mostly drawn at the same size every frame. */
        Extent extent(float enlarged) {
            if (extent == null || extent.enlarged != enlarged) extent = Extent.of(parts, enlarged);
            return extent;
        }
    }

    /** A box in the letters' pixels, seen from the start of the line, for letters enlarged this much. */
    private record Extent(float enlarged, float left, float top, float right, float bottom) {
        static Extent of(List<Placed> parts, float enlarged) {
            float left = Float.POSITIVE_INFINITY, top = left, right = -left, bottom = -left;
            for (Placed p : parts) {
                Ink ink = p.ink;
                float margin = margin(ink, enlarged) * ink.scale;
                left = Math.min(left, p.at + ink.x - margin);
                top = Math.min(top, ink.y - margin);
                right = Math.max(right, p.at + ink.x + (ink.uEnd - ink.u) * ink.scale + margin);
                bottom = Math.max(bottom, ink.y + (ink.vEnd - ink.v) * ink.scale + margin);
            }
            return new Extent(enlarged, left, top, right, bottom);
        }
    }

    /**
     * How many of its texels the area under a screen pixel reaches beyond that pixel's middle. A letter that doesn't start on a whole
     * pixel shows that much further than its own edge, and would be cut off there without it.
     */
    private static float margin(Ink ink, float enlarged) {
        return Math.max(1, 1 / (ink.scale * enlarged)) / 2;
    }

    /** A text with its letters side by side. */
    private record Line(List<Piece> pieces, float width) {
        /** As with a {@link Letter}. */
        boolean gone() {
            for (Piece p : pieces) if (p.texture.gone()) return true;
            return false;
        }
    }

    /** Has something for each letter from left to right. {@code tint} is a colour that the text itself asks for, or null. */
    private interface Reader {
        void letter(int letter, Integer tint);
    }

    /**
     * Goes through a text in the order in which it is written on the screen. Only a text with formatting codes, of which the colours
     * count here, or in a script that is written from right to left, needs the game to work that out.
     */
    private static void read(String text, Reader reader) {
        if (simple(text, 0, text.length())) {
            for (int i = 0; i < text.length(); ) {
                int letter = text.codePointAt(i);
                reader.letter(letter, null);
                i += Character.charCount(letter);
            }
            return;
        }
        Component.literal(text).getVisualOrderText().accept((index, style, letter) -> {
            reader.letter(letter, style.getColor() == null ? null : style.getColor().getValue());
            return true;
        });
    }

    /** Whether this part of a text is written letter by letter as it stands there. */
    private static boolean simple(String text, int from, int to) {
        for (int i = from; i < to; i++) {
            char c = text.charAt(i);
            if (c == '§') return false;
            if (c >= FIRST_BIDI) return text.indexOf('§', i, to) < 0 && !Bidi.requiresBidi(text.substring(from, to).toCharArray(), 0, to - from);
        }
        return true;
    }

    float width(String text) {
        Line known = lines.get(text);
        return known != null && !known.gone() ? known.width : width(text, 0, text.length());
    }

    /** The width of a part of a text. */
    float width(String text, int from, int to) {
        if (!simple(text, from, to)) return line(text.substring(from, to)).width;
        float sum = 0;
        for (int i = from; i < to; ) {
            int letter = text.codePointAt(i);
            sum += letter(letter).advance;
            i += Character.charCount(letter);
        }
        return sum;
    }

    float width(int letter) {
        return letter(letter).advance;
    }

    private Letter letter(int letter) {
        Letter found = letters.get(letter);
        if (found != null && found.gone()) {
            letters.clear();
            lines.clear();
            found = null;
        }
        if (found == null) letters.put(letter, found = load(letter));
        return found;
    }

    private Line line(String text) {
        Line found = lines.get(text);
        if (found != null && !found.gone()) return found;
        List<Piece> pieces = new ArrayList<>(1);
        float[] at = {0};
        read(text, (letter, tint) -> {
            Letter l = letter(letter);
            for (Ink ink : l.ink) {
                Piece same = null;
                for (Piece p : pieces) if (p.texture.equals(ink.texture)) same = p;
                if (same == null) pieces.add(same = new Piece(ink.texture, ink.colored, text.length()));
                same.parts.add(new Placed(ink, at[0], tint));
            }
            at[0] += l.advance;
        });
        if (lines.size() >= REMEMBERED) lines.clear();
        lines.put(text, found = new Line(pieces, at[0]));
        return found;
    }

    private Letter load(int letter) {
        boolean own = TextSizes.has(letter);
        float scale = own ? 1 : (float) height / GAME_HEIGHT;
        MutableComponent alone = Component.literal(Character.toString(letter));
        FormattedCharSequence line = (own ? alone.withStyle(style) : alone).getVisualOrderText();
        Font font = Minecraft.getInstance().font;
        List<Ink> ink = new ArrayList<>();
        font.prepareText(line, 0, 0, 0xFFFFFFFF, false, false, 0).visit(new Font.GlyphVisitor() {
            @Override
            public void acceptRenderable(TextRenderable part) {
                Corners corners = new Corners();
                part.render(new Matrix4f(), corners, 0, true);
                int size = part.textureView().getWidth(0);
                ink.add(new Ink(Paint.Texture.of(part), part.guiPipeline() != RenderPipelines.GUI_TEXT_GRAYSCALE, Math.round(corners.u * size), Math.round(corners.v * size),
                        Math.round(corners.uEnd * size), Math.round(corners.vEnd * size), corners.x * scale, (corners.y - GAME_BASELINE) * scale,
                        (corners.xEnd - corners.x) * scale / Math.max(1, Math.round((corners.uEnd - corners.u) * size))));
            }
        });
        // Whole pixels, also after a letter of the game's font, so that what follows stays sharp.
        return new Letter(List.copyOf(ink), Math.round(font.getSplitter().stringWidth(line) * scale));
    }

    /** Takes in the rectangle that the game would draw for a letter. */
    private static final class Corners implements VertexConsumer {
        private float x = Float.MAX_VALUE, y = x, u = x, v = x, xEnd = -x, yEnd = -x, uEnd = -x, vEnd = -x;

        @Override
        public VertexConsumer addVertex(float x, float y, float z) {
            this.x = Math.min(this.x, x);
            this.y = Math.min(this.y, y);
            xEnd = Math.max(xEnd, x);
            yEnd = Math.max(yEnd, y);
            return this;
        }

        @Override
        public VertexConsumer setUv(float u, float v) {
            this.u = Math.min(this.u, u);
            this.v = Math.min(this.v, v);
            uEnd = Math.max(uEnd, u);
            vEnd = Math.max(vEnd, v);
            return this;
        }

        @Override
        public VertexConsumer setColor(int r, int g, int b, int a) {
            return this;
        }

        @Override
        public VertexConsumer setColor(int color) {
            return this;
        }

        @Override
        public VertexConsumer setUv1(int u, int v) {
            return this;
        }

        @Override
        public VertexConsumer setUv2(int u, int v) {
            return this;
        }

        /** Only Minecraft 26.3 asks for this one, so it can't say that it overrides. */
        public VertexConsumer setUv3(float u, float v) {
            return this;
        }

        @Override
        public VertexConsumer setNormal(float x, float y, float z) {
            return this;
        }

        @Override
        public VertexConsumer setLineWidth(float width) {
            return this;
        }
    }

    // ---- Drawing

    /**
     * Writes a text.
     *
     * @param toUnits  from the letters' pixels, seen from the start of the line on which they stand, to the game's units
     * @param enlarged screen pixels in one of the letters' pixels
     */
    void draw(GuiGraphicsExtractor g, Matrix3x2fc toUnits, float enlarged, String text, int color) {
        for (Piece piece : line(text).pieces) {
            Written written = new Written(piece, color, toUnits, enlarged, g.scissorStack.peek());
            if (written.bounds != null) g.guiRenderState.addGuiElement(written);
        }
    }

    /** One piece of a text at its place on the screen. */
    private static final class Written implements Paint.Element {

        private final Piece piece;
        private final int color;
        private final Matrix3x2fc toUnits;
        private final float enlarged;
        private final ScreenRectangle clip, bounds;

        Written(Piece piece, int color, Matrix3x2fc toUnits, float enlarged, ScreenRectangle clip) {
            this.piece = piece;
            this.color = color;
            this.toUnits = toUnits;
            this.enlarged = enlarged;
            this.clip = clip;
            Extent e = piece.extent(enlarged);
            bounds = Area.of(toUnits, e.left, e.top, e.right, e.bottom, clip);
        }

        @Override
        public ScreenRectangle bounds() {
            return bounds;
        }

        @Override
        public void buildVertices(VertexConsumer out) {
            for (Placed p : piece.parts) {
                float margin = margin(p.ink, enlarged), u = p.ink.u - margin, v = p.ink.v - margin, uEnd = p.ink.uEnd + margin, vEnd = p.ink.vEnd + margin;
                corner(out, p, u, v);
                corner(out, p, u, vEnd);
                corner(out, p, uEnd, vEnd);
                corner(out, p, uEnd, v);
            }
        }

        private void corner(VertexConsumer out, Placed p, float u, float v) {
            Ink ink = p.ink;
            int ours = p.tint == null ? color : color & 0xFF000000 | p.tint;
            out.addVertexWith2DPose(toUnits, p.at + ink.x + (u - ink.u) * ink.scale, ink.y + (v - ink.v) * ink.scale)
                    .setColor(ours).setUv(u, v).setUv1(ink.u, ink.v).setUv2(ink.uEnd, ink.vEnd);
        }

        @Override
        public Paint paint() {
            return piece.colored ? Paint.COLORED_LETTERS : Paint.LETTERS;
        }

        @Override
        public TextureSetup textureSetup() {
            return piece.texture.setup();
        }

        @Override
        public ScreenRectangle scissorArea() {
            return clip;
        }
    }
}
