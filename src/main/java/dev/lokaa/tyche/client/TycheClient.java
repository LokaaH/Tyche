package dev.lokaa.tyche.client;

import dev.lokaa.tyche.client.draw.Canvas;
import dev.lokaa.tyche.config.ConfigIO;
import dev.lokaa.tyche.config.OldFiles;
import dev.lokaa.tyche.core.ChestDetector;
import dev.lokaa.tyche.core.ChestQuality;
import dev.lokaa.tyche.core.ChestReading;
import dev.lokaa.tyche.core.FloorDetector;
import dev.lokaa.tyche.core.FloorMemory;
import dev.lokaa.tyche.core.FloorPicker;
import dev.lokaa.tyche.core.KuudraCalculator;
import dev.lokaa.tyche.core.LootData;
import dev.lokaa.tyche.core.LootItem;
import dev.lokaa.tyche.core.PriceBook;
import dev.lokaa.tyche.core.RngMeterReader;
import dev.lokaa.tyche.core.RngMeterState;
import dev.lokaa.tyche.core.RunReroll;
import dev.lokaa.tyche.core.Settings;
import dev.lokaa.tyche.core.VincentDyes;
import dev.lokaa.tyche.price.PriceFetcher;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenKeyboardEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenMouseEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.scores.DisplaySlot;
import net.minecraft.world.scores.Objective;
import net.minecraft.world.scores.PlayerScoreEntry;
import net.minecraft.world.scores.PlayerTeam;
import net.minecraft.world.scores.Scoreboard;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.ref.WeakReference;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

/**
 * Client entry point. The mod reads screens, draws on top of them and can hold back a bad reroll. It never clicks
 * in a menu or moves items. It only sends a command to the server when you type or click one: a
 * shortcut such as /m5 or /dh, or a chat link that opens a menu.
 */
public final class TycheClient implements ClientModInitializer {

    public static final String MOD_ID = "tyche";
    static final Logger LOG = LoggerFactory.getLogger(MOD_ID);

    private static Settings settings;
    private static Path configFile;
    private static final PriceBook BOOK = new PriceBook();
    private static final PriceFetcher PRICES = new PriceFetcher(BOOK);

    /** Floor set with /tyche floor for this session, or null for automatic. */
    static String floorOverride = null;
    /** Kuudra tier set with /tyche kuudra tier for this session, or null for automatic. */
    static String kuudraOverride = null;
    /** The run last opened at Croesus or just finished. */
    private static final FloorMemory FLOOR = new FloorMemory();
    private static final RunReroll REROLL = new RunReroll();
    /** The world the last run was followed in. Every dungeon is its own. */
    private static WeakReference<Object> rerollWorld = new WeakReference<>(null);

    /** True when the mod's own loot data is broken. */
    private static boolean off = false;

    @Override
    public void onInitializeClient() {
        if (!LootData.problems().isEmpty()) {
            turnOff(LootData.problems());
            return;
        }
        configFile = FabricLoader.getInstance().getConfigDir().resolve(MOD_ID + ".json");
        OldFiles.rename(configFile.getParent());
        settings = ConfigIO.load(configFile);
        ChestQuality.warmUp(settings);
        Canvas.register();
        PRICES.setLogger(LOG::warn);
        PRICES.remember(configFile.resolveSibling(MOD_ID + "-prices.json"));
        ClientLifecycleEvents.CLIENT_STOPPING.register(client -> PRICES.saveNow());
        RerollKey.register();
        BoostGuide.register();
        RngMeterTracker.init(configFile.resolveSibling(MOD_ID + "-meters.json"));
        TrackerWatcher.init(configFile.resolveSibling(MOD_ID + "-tracker.json"), configFile.resolveSibling(MOD_ID + "-kuudra-tracker.json"));
        CroesusWatcher.init(configFile.resolveSibling(MOD_ID + "-croesus.json"));
        SoundWatcher.init(configFile.resolveSibling(MOD_ID + "-sounds.json"));
        ChestLogger.init(configFile.resolveSibling(MOD_ID + "-chests.csv"));
        TrackerHud.init();
        UnclaimedWidget.init();
        BehindMenu.init();
        KismetCount.init();
        BuyButton.init();
        ClickAnywhere.init();

        ScreenEvents.AFTER_INIT.register((client, screen, scaledWidth, scaledHeight) -> {
            if (!(screen instanceof AbstractContainerScreen<?> container)) return;
            String title = screen.getTitle().getString();
            boolean meterMenu = RngMeterReader.isMeterMenu(title);
            // A meter menu names a floor too, but says nothing about which run's chest is opened next.
            String f = meterMenu ? null : FloorDetector.fromTitle(title);
            if (f != null) FLOOR.croesus(f, System.currentTimeMillis());
            runReroll().menuOpened(title, f);
            // Everything is drawn after the slots but before item tooltips, so an item's lore is always on top.
            if (BoostGuide.isBoostMenu(title)) {
                ScreenEvents.afterForeground(screen).register((scr, graphics, mouseX, mouseY, tickDelta) ->
                        BoostGuide.draw(container, graphics, mouseX, mouseY));
                ScreenMouseEvents.allowMouseClick(screen).register((scr, click) -> !BoostGuide.onClick(container, click));
                ScreenKeyboardEvents.afterKeyPress(screen).register((scr, key) -> BoostGuide.onKey(scr));
                ScreenMouseEvents.allowMouseRelease(screen).register((scr, click) -> !BoostGuide.onRelease(click.button()));
            }
            if (meterMenu) {
                RngMeterTracker.watch(container);
                ScreenEvents.afterForeground(screen).register((scr, graphics, mouseX, mouseY, tickDelta) ->
                        RngMeterPanel.drawMark(container, graphics));
            }
            if (VincentDyes.isMenu(title)) {
                ScreenEvents.afterForeground(screen).register((scr, graphics, mouseX, mouseY, tickDelta) -> VincentMenu.look(container));
            }
            // Every chest menu gets the panel's callbacks, because its title or contents may only say later what it is.
            // The panel looks a few times a second, and until it finds something it draws nothing and takes no clicks.
            if (!meterMenu && !(container.getMenu() instanceof ChestMenu)) return;
            Overlay.invalidate();
            CroesusScreen.opened(container);
            BazaarTax.opened(container);
            KismetCount.opened(container);
            ScreenEvents.afterForeground(screen).register((scr, graphics, mouseX, mouseY, tickDelta) ->
                    Overlay.draw(container, graphics, mouseX, mouseY));
            // Clicks and scrolls on the panel move or resize it and are kept from the chest screen.
            ScreenMouseEvents.allowMouseClick(screen).register((scr, click) ->
                    !Overlay.onClick(click.x(), click.y(), click.button()));
            ScreenMouseEvents.allowMouseRelease(screen).register((scr, click) -> !Overlay.onRelease(click.button()));
            ScreenMouseEvents.allowMouseScroll(screen).register((scr, mouseX, mouseY, horizontal, vertical) ->
                    !Overlay.onScroll(mouseX, mouseY, vertical));
            ScreenKeyboardEvents.allowKeyPress(screen).register((scr, key) -> !Overlay.onKeyPress(key));
            ScreenKeyboardEvents.allowKeyRelease(screen).register((scr, key) -> !Overlay.onKeyRelease(key));
            ScreenEvents.remove(screen).register(scr -> {
                Overlay.closed(container);
                ChestScanner.readKeyShop(container);
                ChestScanner.readForges(container);
            });
        });

        ClientCommandRegistrationCallback.EVENT.register((dispatcher, buildContext) -> {
            TycheCommands.register(dispatcher);
            ShortcutCommands.register(dispatcher);
        });
        LOG.info("Tyche loaded");
    }

    /** Nothing of the mod runs on broken loot data: a missing or wrong table would only show as wrong advice. Says so once in the chat. */
    private static void turnOff(List<String> problems) {
        off = true;
        settings = new Settings();
        settings.enabled = false;
        problems.forEach(p -> LOG.error("Tyche is off, its loot data is broken: {}", p));
        boolean[] told = {false};
        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            if (told[0] || client.player == null) return;
            told[0] = true;
            Chat.line().text("Tyche is off, because its loot tables are damaged (" + problems.get(0) + "). Download the mod again.",
                    "Tyche is off", Chat.BAD).send();
        });
    }

    /** For the mixins, which the game calls even while the mod is off. */
    public static boolean off() {
        return off;
    }

    /** The floor of the run last opened at Croesus or finished, if that was recent, or null. */
    static String recentFloor() {
        FloorMemory.Seen seen = FLOOR.recent(System.currentTimeMillis());
        return seen == null ? null : seen.floor();
    }

    /** Called when the chat shows a run's score. Its chests come next, whatever was opened at Croesus before. */
    static void runEnded(String floorId, int score, String grade) {
        FLOOR.runEnded(floorId, System.currentTimeMillis());
        TrackerWatcher.tracker().runEnded(floorId);
        CroesusWatcher.finished(floorId, score, grade);
        ChestLogger.finished();
        runReroll().newRun();
        runReroll().chests().graded(grade);
        Overlay.invalidate();
    }

    /** Whether the run whose chests are being opened has used its reroll. */
    static RunReroll runReroll() {
        Object world = Minecraft.getInstance().level;
        if (rerollWorld.get() != world) {
            REROLL.newRun();
            rerollWorld = new WeakReference<>(world);
        }
        return REROLL;
    }

    public static KuudraCalculator.TierPick pickKuudraTier(ChestReading chest) {
        return KuudraCalculator.pickTier(chest, kuudraOverride, settings.kuudraTier);
    }

    public static Settings settings() {
        return settings;
    }

    public static PriceBook book() {
        return BOOK;
    }

    public static PriceFetcher prices() {
        return PRICES;
    }

    /** Starts the guided boost check. */
    public static void startBoostCheck() {
        var player = Minecraft.getInstance().player;
        if (player != null) BoostGuide.start();
    }

    /** Whether the player used up a Refractive Paint Palette on this profile. */
    public static void usedPalette(boolean used) {
        BoostGuide.palette(used);
    }

    /** What is known of a floor's RNG meter on the current profile. */
    public static RngMeterState meter(String floorId) {
        return RngMeterTracker.state(floorId);
    }

    public static void saveSettings() {
        if (holding) {
            held = true;
            return;
        }
        settings.keepMandible();
        ConfigIO.save(configFile, settings);
        Overlay.invalidate();
        TrackerHud.invalidate();
    }

    private static boolean holding = false, held = false;

    /** Makes many changes that each save, and saves once after the last. */
    public static void saveOnce(Runnable changes) {
        holding = true;
        held = false;
        try {
            changes.run();
        } finally {
            holding = false;
        }
        if (held) saveSettings();
    }

    /** Returns false when the file can't be read, and then nothing changes. */
    static boolean reloadSettings() {
        Settings read = ConfigIO.reload(configFile);
        if (read == null) return false;
        settings = read;
        RngMeterTracker.applyToSettings(false);
        Overlay.invalidate();
        TrackerHud.invalidate();
        return true;
    }

    /** Which floor's table to use for this chest, and how the mod knows. */
    public static FloorPicker.Pick pickFloor(ChestReading chest) {
        return FloorPicker.pick(chest, floorOverride, dungeonFloor(), runReroll().croesusFloor(),
                FLOOR.recent(System.currentTimeMillis()), settings.bedrockDefaultFloor);
    }

    /** The floor of the dungeon the player is in, from the sidebar, or null outside one. */
    private static String dungeonFloor() {
        return FloorDetector.fromSidebar(sidebar());
    }

    /** Whether the sidebar shows a floor of the Catacombs. */
    static boolean inDungeon() {
        return dungeonFloor() != null;
    }

    /** Whether the sidebar is SkyBlock's: its title is "SKYBLOCK", or "SKYBLOCK CO-OP" and the like. */
    static boolean onSkyBlock() {
        var level = Minecraft.getInstance().level;
        Objective sidebar = level == null ? null : level.getScoreboard().getDisplayObjective(DisplaySlot.SIDEBAR);
        return sidebar != null && ChestDetector.plain(sidebar.getDisplayName().getString()).contains("SKYBLOCK");
    }

    /** The sidebar's lines, or nothing without one. */
    static List<String> sidebar() {
        List<String> lines = new ArrayList<>();
        var level = Minecraft.getInstance().level;
        if (level == null) return lines;
        Scoreboard board = level.getScoreboard();
        Objective sidebar = board.getDisplayObjective(DisplaySlot.SIDEBAR);
        if (sidebar == null) return lines;
        for (PlayerScoreEntry e : board.listPlayerScores(sidebar)) {
            // Hypixel writes a line as the prefix and suffix of a team, whose only member has a meaningless name.
            PlayerTeam team = board.getPlayersTeam(e.owner());
            if (team != null) lines.add(team.getPlayerPrefix().getString() + team.getPlayerSuffix().getString());
        }
        return lines;
    }

    /** Which of these ids of loot outside the tables have their price from the Auction House. */
    static List<String> extraAhTags(Collection<String> extras) {
        List<String> out = new ArrayList<>();
        if (!PRICES.bazaarLoaded()) return out;
        for (String tag : extras) {
            if (tag.startsWith("ESSENCE_") || tag.startsWith("ENCHANTMENT_") || tag.startsWith("SHARD_")) continue;
            PriceBook.Entry e = BOOK.get(tag);
            if (e == null || e.market() == LootItem.Market.AH) out.add(tag);
        }
        return out;
    }
}
