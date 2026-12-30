package dev.lokaa.tyche.core;

/** Where the profit tracker goes beside a reward chest or a Croesus menu, so that it covers neither the menu nor the chest panel. */
public record TrackerSpot(int x, int y, double scale) {

    private static final int GAP = 4;

    public record Area(int x, int y, int w, int h) {
        public boolean overlaps(Area o) {
            return x < o.x + o.w && o.x < x + w && y < o.y + o.h && o.y < y + h;
        }
    }

    /**
     * The free place nearest to its own, at its own size if there is any room for that, or null when there is none.
     *
     * @param x      its own place, for a tracker of {@code w} x {@code h} pixels at scale 1
     * @param panel  the chest panel, or null when it isn't shown
     */
    public static TrackerSpot beside(int screenW, int screenH, int x, int y, int w, int h, double scale, Area chest, Area panel) {
        for (double s = scale; s > 0.45; s -= 0.1) {
            int sw = (int) Math.ceil(w * s), sh = (int) Math.ceil(h * s);
            if (sw > screenW || sh > screenH) continue;
            // The saved place may be off a smaller screen.
            int ownX = Math.clamp(x, 0, screenW - sw), ownY = Math.clamp(y, 0, screenH - sh);
            if (free(new Area(ownX, ownY, sw, sh), chest, panel)) return new TrackerSpot(ownX, ownY, s);
            // The nearest free place touches the edge of the chest or the panel, in one direction or both.
            Area best = null;
            long bestDistance = Long.MAX_VALUE;
            for (int left : edges(ownX, sw, chest.x, chest.w, panel == null ? chest.x : panel.x, panel == null ? chest.w : panel.w)) {
                for (int top : edges(ownY, sh, chest.y, chest.h, panel == null ? chest.y : panel.y, panel == null ? chest.h : panel.h)) {
                    long dx = left - ownX, dy = top - ownY, distance = dx * dx + dy * dy;
                    if (distance >= bestDistance || left < 0 || top < 0 || left + sw > screenW || top + sh > screenH) continue;
                    Area a = new Area(left, top, sw, sh);
                    if (!free(a, chest, panel)) continue;
                    best = a;
                    bestDistance = distance;
                }
            }
            if (best != null) return new TrackerSpot(best.x, best.y, s);
        }
        return null;
    }

    /** Its own place along one direction, and those just before and after the chest and the panel. */
    private static int[] edges(int own, int size, int chest, int chestSize, int panel, int panelSize) {
        return new int[]{own, chest - GAP - size, chest + chestSize + GAP, panel - GAP - size, panel + panelSize + GAP};
    }

    private static boolean free(Area a, Area chest, Area panel) {
        return !a.overlaps(chest) && (panel == null || !a.overlaps(panel));
    }
}
