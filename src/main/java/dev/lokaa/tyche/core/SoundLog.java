package dev.lokaa.tyche.core;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Notes the sounds around the end of every dungeon run, and what its chests held, to find out which sound Hypixel plays
 * when the selected RNG meter drop falls. It only keeps a record, to correct {@link DropSound} with.
 */
public final class SoundLog {

    /** How long before and after the score line a sound still belongs to the run, in milliseconds. */
    static final long BEFORE = 8_000, AFTER = 5_000;
    /** The latest runs, so the file and the copied text stay a size one can send. */
    static final int MAX_RUNS = 20;
    /** Most sounds kept at once, so that a flood of them can't fill the memory. A run that reached it says so. */
    static final int MAX_SOUNDS = 2_000;

    /** Saved as JSON, so fields stay simple. */
    public static final class Store {
        public List<Run> runs = new ArrayList<>();

        /** Puts a file that was read in order. */
        public Store check() {
            if (runs == null) runs = new ArrayList<>();
            runs.removeIf(r -> r == null || r.floor == null);
            for (Run r : runs) {
                if (r.sounds == null) r.sounds = new ArrayList<>();
                if (r.chests == null) r.chests = new LinkedHashMap<>();
            }
            return this;
        }
    }

    public static final class Run {
        /** When the score line came, in milliseconds since 1970. */
        public long time;
        public String floor;
        public int score;
        public String grade;
        /** The RNG meter as the run ended, in words. */
        public String meter;
        /** Seconds from the score line to the chat line that says the drop was obtained, or null while it hasn't come. */
        public Double reselected = null;
        /** What each chest opened in the dungeon held before any reroll. */
        public Map<String, String> chests = new LinkedHashMap<>();
        public List<String> sounds = new ArrayList<>();
    }

    /** @param server whether the server sent it. The rest comes from the game itself or a mod. */
    private record Sound(long at, String id, float pitch, float volume, boolean server) {
        boolean same(Sound o) {
            return Math.abs(at - o.at) < 50 && id.equals(o.id) && pitch == o.pitch && volume == o.volume && server == o.server;
        }
    }

    private final Store store;
    private final Runnable save;
    private final Deque<Sound> recent = new ArrayDeque<>();
    /** When the last sound that had to make room was heard. */
    private long lostUntil = Long.MIN_VALUE;
    /** The run whose sounds are still coming in, or null. */
    private Run open = null;
    /** The run whose chests are being opened, or null. */
    private Run current = null;

    public SoundLog(Store store, Runnable save) {
        this.store = store;
        this.save = save;
    }

    public List<Run> runs() {
        return store.runs;
    }

    public void sound(long now, String id, float pitch, float volume, boolean server) {
        if (id.endsWith(".step")) return; // footsteps would drown out the rest
        prune(now);
        if (recent.size() >= MAX_SOUNDS) lostUntil = recent.removeFirst().at;
        recent.addLast(new Sound(now, id, pitch, volume, server));
    }

    private void prune(long now) {
        // Until the run is written down, its sounds stay.
        long from = open != null ? open.time - BEFORE : now - BEFORE;
        while (!recent.isEmpty() && recent.peekFirst().at < from) recent.removeFirst();
    }

    public void runEnded(long now, String floor, int score, String grade, String meter) {
        finish();
        prune(now);
        Run r = new Run();
        r.time = now;
        r.floor = floor;
        r.score = score;
        r.grade = grade;
        r.meter = meter;
        open = current = r;
    }

    /** Writes the run down once the sounds after its score line are in. */
    public void tick(long now) {
        if (open != null && now - open.time >= AFTER) finish();
    }

    private void finish() {
        if (open == null) return;
        Run r = open;
        open = null;
        List<Sound> once = new ArrayList<>();
        List<Integer> times = new ArrayList<>();
        for (Sound s : recent) {
            if (s.at < r.time - BEFORE || s.at > r.time + AFTER) continue;
            int i = once.size() - 1;
            // Copies of a sound come within a tick of each other, with others in between.
            while (i >= 0 && s.at - once.get(i).at < 50 && !s.same(once.get(i))) i--;
            if (i >= 0 && s.same(once.get(i))) {
                times.set(i, times.get(i) + 1);
            } else {
                once.add(s);
                times.add(1);
            }
        }
        if (lostUntil >= r.time - BEFORE) {
            r.sounds.add(String.format(Locale.ROOT, "Too many sounds: those up to %+.3fs are missing", (lostUntil - r.time) / 1000.0));
        }
        for (int i = 0; i < once.size(); i++) r.sounds.add(line(once.get(i), once.get(i).at - r.time, times.get(i)));
        store.runs.add(r);
        while (store.runs.size() > MAX_RUNS) store.runs.removeFirst();
        save.run();
    }

    private static String line(Sound s, long offset, int times) {
        return String.format(Locale.ROOT, "%+.3fs %s pitch %.3f volume %.2f %s%s", offset / 1000.0, s.id, s.pitch, s.volume,
                s.server ? "server" : "client", times > 1 ? " x" + times : "");
    }

    /** The chat line that the selected drop was obtained. */
    public void reselected(long now) {
        if (current == null || current.reselected != null) return;
        current.reselected = Math.round((now - current.time) / 10.0) / 100.0;
        changed();
    }

    /** What an open chest of the run just finished holds. Called again and again while it is open. */
    public void chest(ChestReading chest) {
        if (current == null || chest.items().isEmpty()) return;
        // After a reroll the loot says nothing about the sound any more.
        if (chest.alreadyRerolled() && current.chests.containsKey(chest.title())) return;
        StringBuilder text = new StringBuilder();
        for (ChestReading.ChestItem it : chest.items()) {
            if (!text.isEmpty()) text.append(", ");
            text.append(ChestEvaluator.label(it));
        }
        if (chest.alreadyRerolled()) text.append(" (rerolled before it was read)");
        if (chest.meterLocked()) text.append(" (RNG Meter locked)");
        if (!text.toString().equals(current.chests.put(chest.title(), text.toString()))) changed();
    }

    /** The dungeon was left, so later chests and chat lines may belong to another run. */
    public void left() {
        current = null;
    }

    private void changed() {
        if (current != open) save.run(); // an open run is saved when it is written down
    }

    /** All runs as text to send to someone, the latest first. */
    public String text(ZoneId zone) {
        DateTimeFormatter time = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss", Locale.ROOT).withZone(zone);
        List<String> out = new ArrayList<>();
        for (Run r : store.runs.reversed()) {
            if (!out.isEmpty()) out.add("");
            out.add(r.floor + ", " + time.format(Instant.ofEpochMilli(r.time)) + ", score " + r.score + " (" + r.grade + ")");
            out.add("Meter: " + r.meter);
            out.add("Reselected line: " + (r.reselected == null ? "not seen" : String.format(Locale.ROOT, "%+.2fs", r.reselected)));
            if (r.chests.isEmpty()) out.add("Chests: none opened in the dungeon");
            r.chests.forEach((name, loot) -> out.add(name + ": " + loot));
            out.addAll(r.sounds);
        }
        return String.join("\n", out);
    }
}
