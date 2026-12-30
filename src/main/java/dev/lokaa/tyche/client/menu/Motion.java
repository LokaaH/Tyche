package dev.lokaa.tyche.client.menu;

import dev.lokaa.tyche.client.KismetClient;
import dev.lokaa.tyche.core.Settings.MenuMotion;

import java.util.HashMap;
import java.util.Map;

/** Values on their way to where they should be, by name. */
final class Motion {

    private final Map<String, Float> values = new HashMap<>();
    private long last = 0;
    /** Seconds since the last frame. */
    private float passed = 0;
    private boolean moving = false;

    void frame() {
        long now = System.nanoTime();
        passed = last == 0 ? 0 : Math.min(0.1f, (now - last) / 1e9f);
        last = now;
        moving = false;
    }

    /** Whether anything was still on its way in the last frame. */
    boolean moving() {
        return moving;
    }

    private static MenuMotion mode() {
        return KismetClient.settings().menuMotion;
    }

    /** A fade: 0 while off, 1 while on, and in between for that many seconds. Starts where it should be, unless it was set before. */
    float fade(String name, boolean on, float seconds) {
        return step(name, on, seconds, mode() != MenuMotion.OFF);
    }

    /** The same for something that slides or folds. Reduced motion leaves these out. */
    float slide(String name, boolean on, float seconds) {
        return step(name, on, seconds, mode() == MenuMotion.FULL);
    }

    private float step(String name, boolean on, float seconds, boolean animated) {
        float to = on ? 1 : 0, now = values.getOrDefault(name, to);
        if (!animated) now = to;
        else if (now != to) {
            now = now < to ? Math.min(to, now + passed / seconds) : Math.max(to, now - passed / seconds);
            moving = true;
        }
        values.put(name, now);
        return now * now * (3 - 2 * now);
    }

    /** Closes in on a place, fast at first. */
    float follow(String name, float to) {
        float now = values.getOrDefault(name, to);
        if (mode() != MenuMotion.FULL || Math.abs(to - now) < 0.1f) now = to;
        else {
            now += (to - now) * (1 - (float) Math.exp(-18 * passed));
            moving = true;
        }
        values.put(name, now);
        return now;
    }

    /** Puts a value somewhere, for it to start from there. */
    void set(String name, float value) {
        values.put(name, value);
    }

    void forget(String name) {
        values.remove(name);
    }
}
