package dev.lokaa.tyche.client.draw;

import net.minecraft.client.gui.navigation.ScreenRectangle;
import org.joml.Matrix3x2fc;
import org.joml.Vector2f;

/** Works out which part of the screen something is drawn on. The game uses that to keep what overlaps in order. */
final class Area {

    private Area() {
    }

    /** The whole units around a box after moving it to its place, or null where the clip leaves nothing of it. */
    static ScreenRectangle of(Matrix3x2fc place, float left, float top, float right, float bottom, ScreenRectangle clip) {
        Vector2f min = new Vector2f(Float.POSITIVE_INFINITY), max = new Vector2f(Float.NEGATIVE_INFINITY), corner = new Vector2f();
        for (int i = 0; i < 4; i++) {
            place.transformPosition((i & 1) == 0 ? left : right, (i & 2) == 0 ? top : bottom, corner);
            min.min(corner);
            max.max(corner);
        }
        int x = (int) Math.floor(min.x), y = (int) Math.floor(min.y);
        ScreenRectangle whole = new ScreenRectangle(x, y, (int) Math.ceil(max.x) - x, (int) Math.ceil(max.y) - y);
        return clip == null ? whole : whole.intersection(clip);
    }
}
