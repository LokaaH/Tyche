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
        Vector2f corner = place.transformPosition(left, top, new Vector2f());
        float minX = corner.x, minY = corner.y, maxX = minX, maxY = minY;
        for (int i = 1; i < 4; i++) {
            place.transformPosition((i & 1) == 0 ? left : right, (i & 2) == 0 ? top : bottom, corner);
            minX = Math.min(minX, corner.x);
            minY = Math.min(minY, corner.y);
            maxX = Math.max(maxX, corner.x);
            maxY = Math.max(maxY, corner.y);
        }
        int x = (int) Math.floor(minX), y = (int) Math.floor(minY);
        ScreenRectangle whole = new ScreenRectangle(x, y, (int) Math.ceil(maxX) - x, (int) Math.ceil(maxY) - y);
        return clip == null ? whole : whole.intersection(clip);
    }
}
