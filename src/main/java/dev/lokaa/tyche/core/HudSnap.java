package dev.lokaa.tyche.core;

import dev.lokaa.tyche.core.TrackerSpot.Area;

import java.util.List;

/** Has something that is dragged jump to nearby edges, middles and grid lines. */
public final class HudSnap {

    private HudSnap() {}

    /** The space left between two things that snap side by side. */
    private static final int GAP = 4;

    /**
     * Where it goes, in GUI pixels.
     *
     * @param lineX the line across which it lined up from left to right, or -1; {@code lineY} the same from top to bottom
     */
    public record Spot(int x, int y, int lineX, int lineY) {}

    /**
     * @param x    where the mouse has it, {@code w} and {@code h} are its size
     * @param near how close an edge has to be to a line to jump there, or below 0 to leave it where it is
     * @param grid space between the grid's lines, or 0 without a grid
     */
    public static Spot at(int x, int y, int w, int h, int screenW, int screenH, List<Area> others, int near, int grid) {
        int[] across = along(x, w, screenW, near, grid, others.stream().map(a -> new int[]{a.x(), a.w()}).toList());
        int[] down = along(y, h, screenH, near, grid, others.stream().map(a -> new int[]{a.y(), a.h()}).toList());
        return new Spot(across[0], down[0], across[1], down[1]);
    }

    /** One direction: the new place and the line it lined up with. */
    private static int[] along(int at, int size, int screen, int near, int grid, List<int[]> others) {
        int now = Math.clamp(at, 0, Math.max(0, screen - size));
        if (near < 0) return new int[]{now, -1};
        int[] best = {now, -1};
        int distance = near + 1;
        // The middle of the screen, then what the others have: the same edge, the same middle or side by side.
        int[][] lines = new int[1 + others.size() * 5][];
        lines[0] = new int[]{(screen - size) / 2, screen / 2};
        int n = 1;
        for (int[] o : others) {
            lines[n++] = new int[]{o[0], o[0]};
            lines[n++] = new int[]{o[0] + o[1] - size, o[0] + o[1]};
            lines[n++] = new int[]{o[0] + (o[1] - size) / 2, o[0] + o[1] / 2};
            lines[n++] = new int[]{o[0] + o[1] + GAP, o[0] + o[1]};
            lines[n++] = new int[]{o[0] - GAP - size, o[0]};
        }
        for (int[] line : lines) {
            int d = Math.abs(line[0] - at);
            if (d >= distance || line[0] < 0 || line[0] + size > screen) continue;
            distance = d;
            best = line;
        }
        if (best[1] >= 0 || grid <= 0) return best;
        int snapped = Math.round((float) at / grid) * grid;
        return new int[]{Math.clamp(snapped, 0, Math.max(0, screen - size)), -1};
    }
}
