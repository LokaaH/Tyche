package dev.lokaa.tyche.gametest;

import dev.lokaa.tyche.testclock.TestClock;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.minecraft.client.InactivityFpsLimit;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.LevelLoadingScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.util.Util;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.function.BooleanSupplier;

/**
 * Skips the time between two ticks in which the game would only wait. Minecraft ticks 20 times a second, so a test that
 * waits 10 ticks takes half a second even when the computer needs a tenth of that. Here each frame is followed by the
 * next tick at once, and the clock of the game and the mod is put forward by what was left of the 50 ms. For both of them
 * nothing changes: 20 ticks are still a second, and what the mod does every 250 ms it still does every fifth tick.
 *
 * <p>Whatever answers in real time needs real time to do so, which here is only the price lookups. While the game waits
 * for one, it runs at its normal speed.
 *
 * <p>Without a graphics card most of a frame's time goes into its pixels, which nothing looks at but the screenshots. So
 * only one frame of each menu gets them, another one every second, and every screenshot, which draws its own. All that the
 * mod does for a frame it still does in each one: reading menus, laying out its panels and handing over what to draw.
 */
public final class GameClock implements AutoCloseable {

    private static final Logger LOG = LoggerFactory.getLogger("game-clock");
    /**
     * A tick here is a hair longer than its 50 ms, never shorter. A test that waits 20 ticks for something that takes the mod
     * a second would otherwise miss it now and then by a fraction of a millisecond.
     */
    private static final long MS = 1_000_000, TICK = 51 * MS;
    /** A new menu gets its pixels in this frame, when the mod has read it, and then again after so many. */
    private static final int FIRST_PIXELS = 5, PIXELS_EVERY = 20;

    /** The one in use, null while the game runs at its normal speed. */
    private static volatile GameClock current;
    private static volatile boolean realTime = false;
    /** Whether the game is laying out a frame, and not a screenshot. */
    private static boolean layingOut = false;

    private final BooleanSupplier waiting;
    /** When the last frame began, on the game's clock. */
    private long last;
    private long frames = 0, realNanos = 0;
    private Screen screen = null;
    private long pixelsIn = FIRST_PIXELS;
    private final long start = System.nanoTime(), skipped = TestClock.skipped();

    private GameClock(BooleanSupplier waiting) {
        this.waiting = waiting;
    }

    /**
     * Skips idle time from now until this is closed, except while {@code waiting} for something outside the game. That is
     * asked on the client thread before each frame.
     */
    public static GameClock skipIdleTime(ClientGameTestContext context, BooleanSupplier waiting) {
        GameClock clock = new GameClock(waiting);
        context.waitTicks(40); // the world is drawn by other threads, so it gets two real seconds first
        context.runOnClient(mc -> {
            // Both only slow the test down: they hold a frame back, the second one when nothing was pressed for a minute.
            mc.options.framerateLimit().set(260);
            mc.options.inactivityFpsLimit().set(InactivityFpsLimit.MINIMIZED);
            clock.last = Util.getNanos();
            current = clock;
        });
        return clock;
    }

    /** Runs steps that wait for something outside the game which {@code waiting} doesn't know of. */
    public static void inRealTime(Runnable steps) {
        realTime = true;
        try {
            steps.run();
        } finally {
            realTime = false;
        }
    }

    @Override
    public void close() {
        current = null;
        LOG.info("TIME {} s for {} frames, of which {} s at normal speed. {} s skipped", seconds(System.nanoTime() - start), frames,
                seconds(realNanos), seconds(TestClock.skipped() - skipped));
    }

    private static String seconds(long nanos) {
        return String.format("%.1f", nanos / 1e9);
    }

    /** Whether the frame that is being drawn gets its pixels. */
    public static boolean drawsPixels() {
        GameClock clock = current;
        return clock == null || clock.pixelsIn <= 0;
    }

    /** Whether what is being laid out needs the world behind the menus: all but a frame without pixels do. */
    public static boolean laysOutWorld() {
        return !layingOut || drawsPixels();
    }

    /** Runs the step in which the game lays out a frame. */
    public static void layOut(Runnable frame) {
        layingOut = true;
        try {
            frame.run();
        } finally {
            layingOut = false;
        }
    }

    /** Called by the client before each frame. */
    public static void nextFrame() {
        GameClock clock = current;
        if (clock != null) clock.next();
    }

    private void next() {
        long now = Util.getNanos();
        frames++;
        Screen open = Minecraft.getInstance().gui.screen();
        if (open != screen) pixelsIn = FIRST_PIXELS;
        else if (pixelsIn <= 0) pixelsIn = PIXELS_EVERY;
        screen = open;
        pixelsIn--;
        // A world is loaded and drawn by other threads, which take as long as they take.
        boolean loadingWorld = open instanceof LevelLoadingScreen;
        if (loadingWorld) pixelsIn = 0;
        if (realTime || loadingWorld || waiting.getAsBoolean()) {
            realNanos += now - last;
            last = now;
            return;
        }
        // The game counts in whole milliseconds, so stay clear of the edge of one.
        long due = (last + TICK) / MS * MS + MS / 3;
        if (due > now) TestClock.skip(due - now);
        last = Math.max(now, due);
    }
}
