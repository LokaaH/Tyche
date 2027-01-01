package dev.lokaa.tyche.client;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import dev.lokaa.tyche.config.JsonFile;
import dev.lokaa.tyche.core.ChestReading;
import dev.lokaa.tyche.core.CroesusEntry;
import dev.lokaa.tyche.core.CroesusProfits;
import dev.lokaa.tyche.core.CroesusRuns;
import dev.lokaa.tyche.core.TrackerText;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents;
import net.fabricmc.fabric.api.event.Event;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.resources.Identifier;

import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Tells {@link CroesusRuns} which runs you finish and which chests you see and claim, and saves them for each SkyBlock
 * profile. It works whether anything of it is shown or not, and never sends anything.
 */
final class CroesusWatcher {

    private CroesusWatcher() {}

    /** Saved as config/tyche-croesus.json, by {@link RngMeterTracker#profileKey}. */
    private static final class Store {
        Map<String, CroesusRuns> profiles = new HashMap<>();
    }

    private static final Gson GSON = new GsonBuilder().create();
    /** The warning comes after the run's own summary: 4 seconds. */
    private static final int WARN_TICKS = 80;

    private static Path file;
    private static Store store = new Store();
    private static boolean changed = false;
    private static Object level = null;
    private static int warnInTicks = 0;

    static void init(Path path) {
        file = path;
        Store saved = JsonFile.read(file, GSON, Store.class, CroesusWatcher::check);
        if (saved != null) store = saved;

        // Before other mods' listeners, some of which hide these lines.
        Identifier early = Identifier.fromNamespaceAndPath(TycheClient.MOD_ID, "croesus");
        ClientReceiveMessageEvents.ALLOW_GAME.addPhaseOrdering(early, Event.DEFAULT_PHASE);
        ClientReceiveMessageEvents.ALLOW_GAME.register(early, (message, overlay) -> {
            if (!overlay) onChat(message.getString());
            return true;
        });
        ClientTickEvents.END_CLIENT_TICK.register(CroesusWatcher::tick);
        ClientLifecycleEvents.CLIENT_STOPPING.register(client -> save());
    }

    private static Store check(Store s) {
        if (s.profiles == null) s.profiles = new HashMap<>();
        s.profiles.values().removeIf(Objects::isNull);
        s.profiles.values().forEach(CroesusRuns::normalise);
        return s;
    }

    /** The runs of the profile being played. */
    static CroesusRuns runs() {
        return store.profiles.computeIfAbsent(RngMeterTracker.profileKey(), k -> new CroesusRuns());
    }

    /** Moves what was seen before Hypixel named the profile. */
    static void named(String unnamed, String profile) {
        CroesusRuns early = store.profiles.remove(unnamed);
        if (early == null) return;
        store.profiles.putIfAbsent(profile, early);
        changed = true;
    }

    static void changed() {
        changed = true;
    }

    static void save() {
        if (changed) JsonFile.write(file, GSON, store);
        changed = false;
    }

    /**
     * @param floor as in {@link CroesusRuns.Run#floor}
     * @param score the dungeon score and its grade, or null for Kuudra
     */
    static void finished(String floor, Integer score, String grade) {
        runs().finished(floor, score, grade, System.currentTimeMillis());
        changed = true;
        save();
        warnInTicks = WARN_TICKS;
    }

    /** The chests of this run come next, or with null of none. */
    static void open(CroesusRuns.Run run) {
        runs().open(run);
    }

    /** The chests a run's menu at Croesus lists. */
    static void sawChests(String floor, List<CroesusProfits.Seen> chests) {
        for (CroesusProfits.Seen c : chests) {
            changed |= runs().saw(floor, c.reading());
            ChestLogger.see(c.reading());
        }
    }

    /** The chests that a Kuudra run's menu lists. */
    static void sawKuudraChests(String tier, List<CroesusProfits.Seen> chests) {
        for (CroesusProfits.Seen c : chests) changed |= runs().saw(tier, c.reading());
    }

    /** An open reward chest. Looked at several times a second, so also after a reroll. */
    static void sawChest(ChestReading chest) {
        if (!chest.openLore().isEmpty()) changed |= runs().saw(null, chest);
    }

    private static void onChat(String line) {
        String chest = TrackerText.bought(line);
        String kuudra = CroesusEntry.boughtKuudra(line);
        if (chest != null || kuudra != null) {
            runs().bought(chest != null ? chest : kuudra);
            changed = true;
        } else if (TrackerText.usedKismet(line)) {
            Screen screen = Minecraft.getInstance().gui.screen();
            String title = screen == null ? "" : screen.getTitle().getString();
            runs().rerolled(TrackerText.isKuudraChest(title) ? TrackerText.kuudraChest(title) : TrackerText.chest(title));
            changed = true;
        } else if (CroesusEntry.finishesKuudra(line)) {
            finished(CroesusEntry.kuudraTier(TycheClient.sidebar()), null, null);
        }
    }

    /** The sidebar names another server, though the world is the same. */
    static void serverChanged() {
        runs().serverChanged();
    }

    private static void tick(Minecraft mc) {
        if (mc.level != level) {
            level = mc.level;
            // The chests at the end of a run stay behind.
            runs().serverChanged();
            save(); // a lost connection takes an open menu straight to another screen
        }
        if (mc.gui.screen() == null) save();
        if (warnInTicks == 0 || mc.player == null || --warnInTicks > 0) return;
        String warning = runs().warning();
        if (warning != null && TycheClient.settings().croesusCounter) {
            Chat.line().text(warning, "oldest unclaimed run", Chat.WARN).send();
        }
    }

    /** What the tab list says now. Only the Dungeon Hub's has the count. */
    static void tabList(List<String> lines) {
        Integer unclaimed = CroesusEntry.tabCount(lines);
        if (unclaimed == null) return;
        CroesusRuns runs = runs();
        int before = runs.count();
        boolean exact = runs.exact();
        runs.tab(unclaimed, System.currentTimeMillis());
        changed |= runs.count() != before || !exact;
    }

    /** The unclaimed runs, as "12/60", or "12+/60" while some may not be counted. Null when nothing is known. */
    static String count() {
        CroesusRuns runs = runs();
        runs.prune(System.currentTimeMillis());
        if (runs.exact()) return runs.count() + "/" + CroesusRuns.LIMIT;
        return runs.runs().isEmpty() ? null : runs.count() + "+/" + CroesusRuns.LIMIT;
    }

    /** Whether loot is about to be lost. */
    static boolean urgent() {
        CroesusRuns runs = runs();
        if (runs.count() == 0) return false;
        long left = runs.oldestLeft(System.currentTimeMillis());
        return runs.nearLimit() || left >= 0 && left < CroesusRuns.EXPIRES_SOON;
    }
}
