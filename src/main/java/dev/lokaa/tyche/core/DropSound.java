package dev.lokaa.tyche.core;

import java.util.function.BooleanSupplier;

/**
 * Tells from the end of a run whether the drop selected in the RNG meter fell in it: Hypixel then plays one extra note,
 * right before the score. Lokaa knows it as the sound of that drop alone; its pitch and timing come from one recording.
 * It only listens in a dungeon, from the boss's first line until just after the score.
 */
public final class DropSound {

    private static final String NOTE = "minecraft:block.note_block.pling";
    /** The recorded note was at normal pitch. The nearest other notes are 6% away. */
    private static final float PITCH = 1.0f, PITCH_ERROR = 0.03f;
    /**
     * How far from the score line the note may be, in milliseconds. It was a frame before it. Every run has a higher
     * one about 2 seconds after, with the message to queue again.
     */
    static final long WINDOW = 500;

    private static final String BOSS = "[BOSS] ", WATCHER = "[BOSS] The Watcher";

    private boolean boss = false;
    /** When the note was last heard in this boss fight, or -1. */
    private long heard = -1;
    /** The selected drop of the run that just ended, or null while the mod doesn't know it. */
    private String drop = null;
    /** When the score line came, or -1 before it. */
    private long scoreAt = -1;

    /** Whether sounds matter right now. */
    public boolean listening() {
        return boss;
    }

    /**
     * A chat line. The boss room's boss speaks as you enter; the Watcher is in the Blood Room, long before it.
     *
     * @param inDungeon asked only for a boss's line, because bosses elsewhere, such as Arachne, talk in the same way
     */
    public void chat(String line, BooleanSupplier inDungeon) {
        if (boss) return;
        String l = RngMeterReader.clean(line);
        boss = l.startsWith(BOSS) && !l.startsWith(WATCHER) && inDungeon.getAsBoolean();
    }

    /** A sound the server sent. */
    public void sound(long now, String id, float pitch) {
        if (boss && Math.abs(pitch - PITCH) <= PITCH_ERROR && id.equals(NOTE)) heard = now;
    }

    /** @param selected name of the drop selected in the floor's meter, or null when the mod has read none */
    public void runEnded(long now, String selected) {
        if (!boss) return;
        drop = selected;
        scoreAt = now;
    }

    /** Returns what to tell once the note was heard with the score, otherwise null. */
    public RngMeterNotice poll(long now) {
        if (scoreAt < 0) return null;
        if (heard >= 0 && Math.abs(heard - scoreAt) <= WINDOW) {
            RngMeterNotice found = RngMeterNotice.dropped(drop);
            stop();
            return found;
        }
        if (now - scoreAt > WINDOW) stop();
        return null;
    }

    /** The run is over or was left. */
    public void stop() {
        boss = false;
        heard = -1;
        drop = null;
        scoreAt = -1;
    }
}
