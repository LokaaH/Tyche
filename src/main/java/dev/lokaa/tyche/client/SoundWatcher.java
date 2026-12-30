package dev.lokaa.tyche.client;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import dev.lokaa.tyche.config.JsonFile;
import dev.lokaa.tyche.core.ChestReading;
import dev.lokaa.tyche.core.DropSound;
import dev.lokaa.tyche.core.RngMeterNotice;
import dev.lokaa.tyche.core.SoundLog;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.core.Holder;
import net.minecraft.sounds.SoundEvent;

import java.nio.file.Path;
import java.time.ZoneId;

/**
 * Tells {@link DropSound} what the server plays in a boss fight, and while its setting is on, the {@link SoundLog} everything
 * that is heard. Otherwise sounds pass without a look.
 */
public final class SoundWatcher {

    private SoundWatcher() {}

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();

    private static SoundLog log;
    private static final DropSound DROP = new DropSound();
    private static Object level = null;
    /** The game is playing a sound the server sent, which was noted with the numbers the server gave. */
    private static boolean fromServer = false;

    static void init(Path file) {
        SoundLog.Store saved = JsonFile.read(file, GSON, SoundLog.Store.class, SoundLog.Store::check);
        SoundLog.Store store = saved == null ? new SoundLog.Store() : saved;
        log = new SoundLog(store, () -> JsonFile.write(file, GSON, store));

        ClientLifecycleEvents.CLIENT_STARTED.register(client -> client.getSoundManager().addListener((sound, events, range) -> {
            // A mod may play its sounds from a thread of its own, which the log isn't made for.
            if (!on() || !client.isSameThread() || fromServer) return;
            log.sound(System.currentTimeMillis(), sound.getIdentifier().toString(), sound.getPitch(), sound.getVolume(), false);
        }));
        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            if (client.level != level) {
                level = client.level;
                log.left();
                DROP.stop();
            }
            long now = System.currentTimeMillis();
            log.tick(now);
            RngMeterNotice drop = DROP.poll(now);
            if (drop != null) RngMeterTracker.dropped(drop);
        });
    }

    private static boolean on() {
        return KismetClient.settings().recordRunSounds;
    }

    /** Notes a sound the server sent and then lets the game play it, whether or not anything can be heard of it. */
    public static void server(Holder<SoundEvent> sound, float volume, float pitch, Runnable play) {
        // The packet comes by twice: first on the network thread, which only hands it on.
        if (!Minecraft.getInstance().isSameThread()) {
            play.run();
            return;
        }
        if (on() || DROP.listening()) {
            long now = System.currentTimeMillis();
            String id = sound.value().location().toString();
            DROP.sound(now, id, pitch);
            if (on()) log.sound(now, id, pitch, volume, true);
        }
        fromServer = true;
        try {
            play.run();
        } finally {
            fromServer = false;
        }
    }

    static void chat(String line) {
        DROP.chat(line, KismetClient::inDungeon);
    }

    /** @param selected name of the drop selected in the floor's meter, or null */
    static void runEnded(String floor, int score, String grade, String meter, String selected) {
        DROP.runEnded(System.currentTimeMillis(), selected);
        if (on()) log.runEnded(System.currentTimeMillis(), floor, score, grade, meter);
        else log.left();
    }

    static void reselected() {
        log.reselected(System.currentTimeMillis());
    }

    static void chest(ChestReading chest) {
        log.chest(chest);
    }

    static int runs() {
        return log.runs().size();
    }

    /** The whole record, to copy. */
    public static String text() {
        return log.text(ZoneId.systemDefault());
    }
}
