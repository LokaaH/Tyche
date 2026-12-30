package dev.lokaa.tyche.client.draw;

import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import com.mojang.renderpearl.api.vertex.VertexFormat;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.gui.render.TextureSetup;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.state.gui.GuiElementRenderState;
import net.minecraft.resources.Identifier;
import org.joml.Matrix3x2f;
import org.joml.Matrix3x2fc;

import java.util.List;

/**
 * A box with round corners: filled, as an outline or as a soft shadow. It goes to the graphics card as one rectangle with its measures,
 * and the shader works out for each pixel how far that is from the box's edge, so every size, corner and fade is smooth.
 *
 * @param toUnits from screen pixels around the box's middle to the game's units
 * @param halfW   half the width in screen pixels, like all that follows
 * @param corners radius of each: top left, top right, bottom right, bottom left
 * @param edge    0 to fill the box, above 0 for the thickness of an outline along its edge, below 0 for the reach of a shadow around it
 * @param colors  one, or several at even distances from left to right, or from top to bottom if {@code down}
 */
record Shape(Matrix3x2fc toUnits, float halfW, float halfH, float[] corners, float edge, boolean down, int[] colors,
             ScreenRectangle scissorArea, ScreenRectangle bounds) implements GuiElementRenderState {

    private static final VertexFormat FORMAT = VertexFormat.builder(0)
            .addAttribute(DefaultVertexFormat.POSITION_SEMANTIC_NAME, GpuFormat.RGB32_FLOAT)
            .addAttribute(DefaultVertexFormat.COLOR_SEMANTIC_NAME, GpuFormat.RGBA8_UNORM)
            .addAttribute(DefaultVertexFormat.UV0_SEMANTIC_NAME, GpuFormat.RG32_FLOAT)
            .addAttribute(DefaultVertexFormat.UV1_SEMANTIC_NAME, GpuFormat.RG16_SINT)
            .addAttribute(DefaultVertexFormat.UV2_SEMANTIC_NAME, GpuFormat.RG16_SINT)
            .addAttribute(DefaultVertexFormat.UV3_SEMANTIC_NAME, GpuFormat.RG32_FLOAT)
            .addAttribute(DefaultVertexFormat.LINE_WIDTH_SEMANTIC_NAME, GpuFormat.R32_FLOAT)
            .build();
    private static final Identifier SHADER = Identifier.fromNamespaceAndPath("tyche", "core/shape");
    private static final RenderPipeline PIPELINE = RenderPipelines.register(RenderPipeline.builder(RenderPipelines.GUI_SNIPPET)
            .withLocation(Identifier.fromNamespaceAndPath("tyche", "pipeline/shape"))
            .withVertexShader(SHADER)
            .withFragmentShader(SHADER)
            .withVertexBinding(0, FORMAT)
            .build());

    /** Corners reach the shader as whole sixteenths of a pixel. */
    private static final int CORNER_STEPS = 16;

    /** Has the game know the shader before it loads them all. */
    static void register() {
    }

    /**
     * A box with its place and measures in units of the pose, or null when nothing of it shows.
     *
     * @param density screen pixels in one of those units
     */
    static Shape of(GuiGraphicsExtractor g, float density, float x, float y, float w, float h, float[] corners, float edge, boolean down, int... colors) {
        boolean shows = false;
        for (int color : colors) shows |= color >>> 24 != 0;
        if (!shows || !(w > 0 && h > 0 && density > 0)) return null;
        float[] pixels = new float[4];
        for (int i = 0; i < 4; i++) pixels[i] = Math.clamp(corners[i], 0, Math.min(w, h) / 2) * density;
        Matrix3x2f toUnits = new Matrix3x2f(g.pose()).translate(x + w / 2, y + h / 2).scale(1 / density);
        float halfW = w * density / 2, halfH = h * density / 2, margin = margin(edge * density);
        ScreenRectangle clip = g.scissorStack.peek(), bounds = Area.of(toUnits, -halfW - margin, -halfH - margin, halfW + margin, halfH + margin, clip);
        return bounds == null ? null : new Shape(toUnits, halfW, halfH, pixels, edge * density, down, colors, clip, bounds);
    }

    /** How far beyond the box's edge anything shows: half a pixel for smoothness, and what lies outside it. */
    private static float margin(float edge) {
        return edge < 0 ? -edge : edge / 2 + 0.5f;
    }

    @Override
    public void buildVertices(VertexConsumer out) {
        float along = down ? halfH : halfW, end = along + margin(edge);
        int first = colors[0], pieces = colors.length - 1, last = colors[pieces];
        if (pieces == 0) {
            strip(out, -end, end, first, first);
            return;
        }
        // The colours change over the box alone, and the margin keeps the one beside it.
        strip(out, -end, -along, first, first);
        for (int i = 0; i < pieces; i++) strip(out, along * (2f * i / pieces - 1), along * (2f * (i + 1) / pieces - 1), colors[i], colors[i + 1]);
        strip(out, along, end, last, last);
    }

    /** The part of the box from one place to another in the direction in which its colours change, across its whole other side. */
    private void strip(VertexConsumer out, float start, float end, int startColor, int endColor) {
        float side = (down ? halfW : halfH) + margin(edge);
        if (down) {
            corner(out, -side, start, startColor);
            corner(out, -side, end, endColor);
            corner(out, side, end, endColor);
            corner(out, side, start, startColor);
        } else {
            corner(out, start, -side, startColor);
            corner(out, start, side, startColor);
            corner(out, end, side, endColor);
            corner(out, end, -side, endColor);
        }
    }

    private void corner(VertexConsumer out, float x, float y, int color) {
        out.addVertexWith2DPose(toUnits, x, y).setColor(color).setUv(x, y)
                .setUv1(steps(corners[0]), steps(corners[1])).setUv2(steps(corners[2]), steps(corners[3])).setUv3(halfW, halfH).setLineWidth(edge);
    }

    private static int steps(float radius) {
        return Math.min(Short.MAX_VALUE, Math.round(radius * CORNER_STEPS));
    }

    /**
     * Several boxes that lie on each other in this order, for the game to take as one thing. It looks for everything that is drawn under
     * each new thing, among all that is on screen already, so an icon of twenty lines would cost as much as twenty buttons.
     */
    record Group(List<Shape> shapes, ScreenRectangle scissorArea, ScreenRectangle bounds) implements GuiElementRenderState {

        /** @param shapes at least one, all with the same clip */
        static Group of(List<Shape> shapes) {
            int left = Integer.MAX_VALUE, top = left, right = Integer.MIN_VALUE, bottom = right;
            for (Shape s : shapes) {
                left = Math.min(left, s.bounds.left());
                top = Math.min(top, s.bounds.top());
                right = Math.max(right, s.bounds.right());
                bottom = Math.max(bottom, s.bounds.bottom());
            }
            return new Group(shapes, shapes.getFirst().scissorArea, new ScreenRectangle(left, top, right - left, bottom - top));
        }

        @Override
        public void buildVertices(VertexConsumer out) {
            for (Shape s : shapes) s.buildVertices(out);
        }

        @Override
        public RenderPipeline pipeline() {
            return PIPELINE;
        }

        @Override
        public TextureSetup textureSetup() {
            return TextureSetup.noTexture();
        }
    }

    @Override
    public RenderPipeline pipeline() {
        return PIPELINE;
    }

    @Override
    public TextureSetup textureSetup() {
        return TextureSetup.noTexture();
    }
}
