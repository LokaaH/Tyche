package dev.lokaa.tyche.client.draw;

/** The menu's icons, drawn as lines on a square of {@value #GRID} units. */
public enum Icon {
    CLOSE(line(6, 6, 18, 18), line(18, 6, 6, 18)),
    SEARCH(circle(10.5f, 10.5f, 6), line(15.2f, 15.2f, 20, 20)),
    CHEVRON(line(9, 5.5f, 15.5f, 12, 9, 18.5f)),
    CHECK(line(5, 12.5f, 10, 17.5f, 19.5f, 7)),
    PLUS(line(12, 5, 12, 19), line(5, 12, 19, 12)),
    /** An arrow running back round a circle. */
    RESET(arc(12, 12.5f, 7.5f, -130, 170), line(6.2f, 2.8f, 6.8f, 7.4f, 11.4f, 6.8f)),
    /** Two arrows, one each way. */
    SWITCH(line(4, 8, 20, 8), line(16.5f, 4.5f, 20, 8, 16.5f, 11.5f), line(20, 16, 4, 16), line(7.5f, 12.5f, 4, 16, 7.5f, 19.5f)),
    REFRESH(arc(12, 12, 7.5f, -160, -20), arc(12, 12, 7.5f, 20, 160), line(19.6f, 4.6f, 19.2f, 9.6f, 14.4f, 8.8f), line(4.4f, 19.4f, 4.8f, 14.4f, 9.6f, 15.2f)),
    /** Two sliders, for how the menu looks. */
    LOOK(line(4, 8, 20, 8), line(4, 16, 20, 16), circle(9, 8, 2.4f), circle(15, 16, 2.4f)),
    MOVE(line(12, 3, 12, 21), line(3, 12, 21, 12), line(9, 6, 12, 3, 15, 6), line(9, 18, 12, 21, 15, 18), line(6, 9, 3, 12, 6, 15), line(18, 9, 21, 12, 18, 15)),
    COPY(box(8.5f, 8.5f, 20, 20), line(15.5f, 8.5f, 15.5f, 4, 4, 4, 4, 15.5f, 8.5f, 15.5f)),
    TRASH(line(4, 7, 20, 7), line(9.5f, 7, 9.5f, 4, 14.5f, 4, 14.5f, 7), line(6.5f, 7, 7.5f, 20, 16.5f, 20, 17.5f, 7)),
    WARNING(line(12, 4, 21, 19.5f, 3, 19.5f, 12, 4), line(12, 10, 12, 14), line(12, 16.8f, 12, 16.9f)),

    // One for each category.
    GENERAL(circle(12, 12, 3.2f), circle(12, 12, 7), line(12, 5, 12, 2.6f), line(12, 19, 12, 21.4f), line(5, 12, 2.6f, 12), line(19, 12, 21.4f, 12),
            line(7.1f, 7.1f, 5.4f, 5.4f), line(16.9f, 16.9f, 18.6f, 18.6f), line(16.9f, 7.1f, 18.6f, 5.4f), line(7.1f, 16.9f, 5.4f, 18.6f)),
    /** The feather of a reroll. */
    FEATHER(curve(19.5f, 4.5f, 6.5f, 4.5f, 6.5f, 17.5f), curve(19.5f, 4.5f, 19.5f, 17.5f, 6.5f, 17.5f), line(3.5f, 20.5f, 14.5f, 9.5f)),
    COINS(circle(9.5f, 9.5f, 5.8f), arc(14.6f, 14.6f, 5.8f, -52, 142), line(9.5f, 7.4f, 9.5f, 11.6f)),
    CROESUS(circle(12, 7.6f, 3.8f), arc(12, 20.5f, 7.6f, 180, 360), line(4.4f, 20.5f, 19.6f, 20.5f)),
    CHEST(line(4, 11, 4, 19.5f, 20, 19.5f, 20, 11, 4, 11, 4, 8.5f, 6.5f, 5, 17.5f, 5, 20, 8.5f, 20, 11), line(12, 9.5f, 12, 14)),
    METER(arc(12, 14.5f, 8.5f, 165, 375), line(12, 14.5f, 16, 9.6f)),
    /** A sword. */
    SLAYERS(line(8.5f, 15.5f, 19.5f, 4.5f), line(5.5f, 12.5f, 11.5f, 18.5f), line(8.5f, 15.5f, 4, 20)),
    TRACKER(line(4, 4, 4, 20, 20, 20), line(7.5f, 15.5f, 11.5f, 11, 14.5f, 13.5f, 19.5f, 7)),
    ADVANCED(line(8, 7, 3.5f, 12, 8, 17), line(16, 7, 20.5f, 12, 16, 17), line(13.4f, 5.5f, 10.6f, 18.5f));

    public static final float GRID = 24;
    private static final float WIDTH = 1.9f;

    private final float[][] strokes;

    Icon(float[]... strokes) {
        this.strokes = strokes;
    }

    void draw(Canvas c, int color) {
        for (float[] s : strokes) for (int i = 0; i + 3 < s.length; i += 2) c.line(s[i], s[i + 1], s[i + 2], s[i + 3], WIDTH, color);
    }

    /** From each point to the next. */
    private static float[] line(float... points) {
        return points;
    }

    private static float[] box(float left, float top, float right, float bottom) {
        return new float[]{left, top, right, top, right, bottom, left, bottom, left, top};
    }

    private static float[] circle(float x, float y, float radius) {
        return arc(x, y, radius, 0, 360);
    }

    /** Clockwise, with 0 degrees at the right. */
    private static float[] arc(float x, float y, float radius, float from, float to) {
        int steps = Math.max(4, Math.round((to - from) / 24));
        float[] out = new float[(steps + 1) * 2];
        for (int i = 0; i <= steps; i++) {
            double angle = Math.toRadians(from + (to - from) * i / steps);
            out[i * 2] = x + radius * (float) Math.cos(angle);
            out[i * 2 + 1] = y + radius * (float) Math.sin(angle);
        }
        return out;
    }

    /** From the first point to the last, bent towards the one between them. */
    private static float[] curve(float x1, float y1, float x, float y, float x2, float y2) {
        int steps = 10;
        float[] out = new float[(steps + 1) * 2];
        for (int i = 0; i <= steps; i++) {
            float t = (float) i / steps, u = 1 - t;
            out[i * 2] = u * u * x1 + 2 * u * t * x + t * t * x2;
            out[i * 2 + 1] = u * u * y1 + 2 * u * t * y + t * t * y2;
        }
        return out;
    }
}
