package dev.lokaa.tyche.client.draw;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.resources.Identifier;

/** The mod's own icon, the same picture that mod lists show. */
final class Logo {

    /** One picture for small places and one for big ones, because shrinking one to less than half its size makes its edges rough. */
    private static final int SMALL = 64, BIG = 128;
    private static final Identifier SMALL_FILE = Identifier.fromNamespaceAndPath("tyche", "icon_64.png"),
            BIG_FILE = Identifier.fromNamespaceAndPath("tyche", "icon.png");

    private Logo() {}

    static void draw(GuiGraphicsExtractor g, float density, float x, float y, float size, int color) {
        boolean small = size * density <= SMALL;
        int pixels = small ? SMALL : BIG;
        g.pose().pushMatrix();
        g.pose().translate(x, y);
        g.pose().scale(size / pixels);
        g.blit(RenderPipelines.GUI_TEXTURED, small ? SMALL_FILE : BIG_FILE, 0, 0, 0, 0, pixels, pixels, pixels, pixels, pixels, pixels, color);
        g.pose().popMatrix();
    }
}
