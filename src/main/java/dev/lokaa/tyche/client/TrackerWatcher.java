package dev.lokaa.tyche.client;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import dev.lokaa.tyche.config.JsonFile;
import dev.lokaa.tyche.core.ChestDetector;
import dev.lokaa.tyche.core.ChestReading;
import dev.lokaa.tyche.core.CroesusEntry;
import dev.lokaa.tyche.core.CroesusProfits;
import dev.lokaa.tyche.core.KuudraProfits;
import dev.lokaa.tyche.core.KuudraTracker;
import dev.lokaa.tyche.core.Place;
import dev.lokaa.tyche.core.PricesAhead;
import dev.lokaa.tyche.core.ProfitTracker;
import dev.lokaa.tyche.core.ServerWatch;
import dev.lokaa.tyche.core.Settings;
import dev.lokaa.tyche.core.TrackerStats;
import dev.lokaa.tyche.core.TrackerSwitch;
import dev.lokaa.tyche.core.TrackerText;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.event.Event;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.resources.Identifier;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.item.ItemStack;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;

/**
 * Tells the {@link ProfitTracker} and the {@link KuudraTracker} what happens: chat lines, reward chest menus, Croesus's menus, the
 * sidebar and server changes. It works the same whether they are shown or not, and it never sends anything.
 */
public final class TrackerWatcher {

    private TrackerWatcher() {}

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

    private static Path file, kuudraFile;
    private static ProfitTracker tracker;
    private static KuudraTracker kuudra;
    private static final ServerWatch SERVER = new ServerWatch();
    private static final TrackerSwitch SWITCH = new TrackerSwitch();
    private static int ticks = 0;
    private static boolean skyBlock = false, dungeonHub = false, skull = false;
    private static final Place.Finder PLACE = new Place.Finder();
    /** Where on SkyBlock the player is, or null while that isn't known. */
    private static Place place = null;
    /** The open screen, once it turned out to be a reward chest of a dungeon or of Kuudra. */
    private static Screen rewardChest = null;

    /** Reads the statistics of the dungeons and of Kuudra, each from a file of its own. */
    static void init(Path path, Path kuudraPath) {
        file = path;
        kuudraFile = kuudraPath;
        TrackerStats saved = JsonFile.read(file, GSON, TrackerStats.class, TrackerStats::check);
        tracker = new ProfitTracker(saved == null ? new TrackerStats() : saved, TycheClient::settings, TycheClient.book(),
                tag -> TycheClient.prices().medianLoading(offers(), tag), System::currentTimeMillis, TrackerWatcher::save);
        KuudraTracker.Store savedKuudra = JsonFile.read(kuudraFile, GSON, KuudraTracker.Store.class, KuudraTracker.Store::check);
        kuudra = new KuudraTracker(savedKuudra == null ? new KuudraTracker.Store() : savedKuudra, RngMeterTracker::profileKey, TycheClient::settings,
                TycheClient.book(), tag -> TycheClient.prices().medianLoading(offers(), tag), System::currentTimeMillis, TrackerWatcher::saveKuudra);

        // Before other mods' listeners, some of which hide these lines.
        Identifier early = Identifier.fromNamespaceAndPath(TycheClient.MOD_ID, "tracker");
        ClientReceiveMessageEvents.ALLOW_GAME.addPhaseOrdering(early, Event.DEFAULT_PHASE);
        ClientReceiveMessageEvents.ALLOW_GAME.register(early, (message, overlay) -> {
            if (!overlay) onChat(message.getString());
            return true;
        });
        ScreenEvents.AFTER_INIT.register((client, screen, width, height) -> {
            if (screen instanceof AbstractContainerScreen<?> container && container.getMenu() instanceof ChestMenu) opened(container);
        });
        ClientTickEvents.END_CLIENT_TICK.register(TrackerWatcher::tick);
        ClientTickEvents.END_CLIENT_TICK.register(mc -> switchTracker());
    }

    public static ProfitTracker tracker() {
        return tracker;
    }

    public static KuudraTracker kuudra() {
        return kuudra;
    }

    /** Looked up once a second. */
    public static boolean onSkyBlock() {
        return skyBlock;
    }

    /** Where on SkyBlock the player is, looked up once a second, or null while a server hasn't said it yet. */
    static Place place() {
        return place;
    }

    /** Whether the tracker shows where you are: in the Dungeon Hub and the Forgotten Skull, and after a run or fight until you leave it. */
    public static boolean hasPlace() {
        return dungeonHub || skyBlock && (skull || tracker.afterRun() || kuudra.afterFight());
    }

    /** What the player is playing, or null anywhere else. The Dungeon Hub says nothing: Croesus is there, who has Kuudra's chests too. */
    private static TrackerSwitch.Playing playing() {
        if (!skyBlock) return null;
        if (skull) return TrackerSwitch.Playing.SKULL;
        if (place == Place.KUUDRA || kuudra.afterFight()) return TrackerSwitch.Playing.FIGHT;
        return place == Place.DUNGEONS || tracker.afterRun() ? TrackerSwitch.Playing.RUN : null;
    }

    /** Has the tracker show the statistics of what the player looks at or plays, when that changed. Asked before it is drawn too, so that it never shows the others first. */
    static void switchTracker() {
        Settings.TrackerGame game = SWITCH.follow(OpenMenu.of(Minecraft.getInstance().gui.screen()).game(), playing());
        if (game == null || game == TycheClient.settings().trackerGame) return;
        TycheClient.settings().trackerGame = game;
        TycheClient.saveSettings();
        TrackerHud.invalidate();
    }

    /** Whether this screen is a reward chest of a dungeon or of Kuudra, at the end of a run or from Croesus. */
    static boolean isRewardChest(Screen screen) {
        return skyBlock && screen != null && screen == rewardChest;
    }

    /** The trackers count loot at what a sell offer makes too when the player insta-sells, and only that needs the Bazaar's medians. */
    private static Settings offers() {
        return TycheClient.settings().selling(Settings.SellMode.SELL_OFFER);
    }

    private static void save() {
        JsonFile.write(file, GSON, tracker.stats());
    }

    private static void saveKuudra() {
        JsonFile.write(kuudraFile, GSON, kuudra.store());
    }

    /**
     * Starts the lifetime statistics over and keeps the old ones in a file of their own. Returns that file's name, or null
     * when it couldn't be written, and then nothing is reset.
     */
    public static String resetLifetime() {
        String kept = keep(file, tracker.stats());
        if (kept != null) tracker.resetLifetime();
        return kept;
    }

    /** The same for Kuudra's, of the profile being played. The copy has every profile's. */
    public static String resetKuudraLifetime() {
        String kept = keep(kuudraFile, kuudra.store());
        if (kept != null) kuudra.resetLifetime();
        return kept;
    }

    private static String keep(Path file, Object statistics) {
        String name = file.getFileName().toString().replace(".json", "") + "-before-reset";
        Path kept = null;
        for (int i = 1; kept == null || Files.exists(kept); i++) kept = file.resolveSibling(name + (i == 1 ? "" : "-" + i) + ".json");
        if (JsonFile.writeNow(kept, GSON, statistics)) return kept.getFileName().toString();
        TycheClient.LOG.warn("Couldn't keep the old statistics, so they weren't reset");
        return null;
    }

    private static void onChat(String line) {
        // The menu may have changed since the last look at it.
        if (TrackerText.bought(line) != null || CroesusEntry.boughtKuudra(line) != null || TrackerText.usedKismet(line)) look(Minecraft.getInstance().gui.screen());
        tracker.chat(line);
        kuudra.chat(line);
    }

    private static void opened(AbstractContainerScreen<?> screen) {
        String title = screen.getTitle().getString();
        ScreenEvents.remove(screen).register(s -> ChestLogger.close());
        if (TrackerText.isCroesus(title)) {
            tracker.croesus();
            kuudra.list();
        } else if (TrackerText.kuudraRun(title) != null) {
            kuudra.runMenu(TrackerText.kuudraRun(title));
            ScreenEvents.afterTick(screen).register(s -> {
                if (!kuudra.unjudged()) return;
                for (CroesusProfits.Seen c : CroesusScreen.kuudraChests(screen)) if (c.reading().title().equals(ChestDetector.PAID)) kuudra.listedPaid(c.reading());
            });
        } else if (TrackerText.isCroesusRun(title)) {
            tracker.croesusRun(TrackerText.runFloor(title));
            ScreenEvents.afterTick(screen).register(s -> {
                if (!tracker.unjudged()) return;
                for (CroesusProfits.Seen c : CroesusScreen.chests(screen)) tracker.listed(c.reading().title(), c.reading());
            });
        } else if (isChest(title)) {
            kuudra.opened(TrackerText.isKuudraChest(title));
            if (TrackerText.isKuudraChest(title)) tracker.kuudraChest();
            int[] age = {0};
            ScreenEvents.afterTick(screen).register(s -> {
                if (age[0]++ % 2 == 0) look(s);
            });
            ScreenEvents.remove(screen).register(s -> rewardChest = null);
        }
    }

    /** Whether a menu's title is that of a reward chest, one of Kuudra's included. */
    private static boolean isChest(String title) {
        return TrackerText.isKuudraChest(title) || TrackerText.chest(title) != null;
    }

    /** Reads a reward chest's menu. Does nothing for any other screen. */
    private static void look(Screen screen) {
        if (!(screen instanceof AbstractContainerScreen<?> container) || !(container.getMenu() instanceof ChestMenu)) return;
        String title = screen.getTitle().getString(), chest = TrackerText.chest(title);
        if (TrackerText.isKuudraChest(title)) {
            String which = TrackerText.kuudraChest(title);
            ChestReading reading = ChestScanner.read(container, which + " Chest");
            if (!reading.openLore().isEmpty()) rewardChest = screen;
            kuudra.look(which, reading, container.getMenu());
            CroesusWatcher.sawChest(reading);
            ChestLogger.see(reading);
        }
        if (chest == null) return;
        ChestReading reading = ChestScanner.read(container, chest);
        // Anyone can name a chest "Gold", but only a reward chest has this button.
        if (!reading.openLore().isEmpty()) rewardChest = screen;
        tracker.look(chest, reading, container.getMenu());
        CroesusWatcher.sawChest(reading);
        ChestLogger.see(reading);
        SoundWatcher.chest(reading);
    }

    /** Called before a click on a slot is sent, once nothing holds it back. */
    public static void onSlotClick(int containerId, int slot) {
        if (!(Minecraft.getInstance().gui.screen() instanceof AbstractContainerScreen<?> screen)) return;
        if (screen.getMenu().containerId != containerId || slot < 0 || slot >= ChestScanner.top(screen)) return;
        if (ChestScanner.isRerollSlot(screen, slot)) KismetCount.rerollClicked();
        if (TrackerText.isCroesus(screen.getTitle().getString())) {
            ItemStack stack = screen.getMenu().slots.get(slot).getItem();
            tracker.croesusPick(TrackerText.listedFloor(stack.getHoverName().getString(), ChestScanner.lore(stack)));
            CroesusScreen.picked(screen, screen.getMenu().slots.get(slot));
        } else {
            look(screen); // what is in the chest when it is bought or rerolled
            boolean kuudraRun = ChestScanner.isKuudraRun(screen);
            if (kuudraRun) kuudra.freeChest(KuudraProfits.free(CroesusScreen.kuudraChests(screen)));
            CroesusScreen.clicked(screen);
            if (kuudraRun || TrackerText.isCroesusRun(screen.getTitle().getString())) CroesusScreen.taking(screen, screen.getMenu().slots.get(slot));
            ChestLogger.close();
            if (!ChestScanner.isRerollSlot(screen, slot)) return;
            if (TrackerText.isKuudraChest(screen.getTitle().getString())) kuudra.rerollClicked();
            else if (TrackerText.chest(screen.getTitle().getString()) != null) tracker.rerollClicked();
        }
    }

    /** What the tab list shows. Hypixel writes its lines as the names of made-up players. */
    private static List<String> tabList(Minecraft mc) {
        List<String> out = new ArrayList<>();
        if (mc.getConnection() == null) return out;
        for (PlayerInfo player : mc.getConnection().getOnlinePlayers()) {
            if (player.getTabListDisplayName() != null) out.add(player.getTabListDisplayName().getString());
        }
        return out;
    }

    private static void tick(Minecraft mc) {
        if (SERVER.world(mc.level)) {
            tracker.worldChanged();
            kuudra.worldChanged();
            SWITCH.worldChanged();
            place = null;
        }
        if (mc.level == null) skyBlock = dungeonHub = skull = false;
        if (mc.level == null || ticks++ % 20 != 0) return;
        List<String> sidebar = TycheClient.sidebar();
        skyBlock = TycheClient.onSkyBlock();
        List<String> tabList = tabList(mc);
        dungeonHub = skyBlock && TrackerText.inDungeonHub(sidebar, tabList);
        skull = skyBlock && TrackerText.inForgottenSkull(sidebar);
        place = PLACE.look(mc.level, sidebar, tabList, System.currentTimeMillis());
        CroesusWatcher.tabList(tabList);
        TrackerText.Area area = TrackerText.area(sidebar);
        if (SERVER.sidebar(area)) {
            tracker.worldChanged();
            kuudra.worldChanged();
            SWITCH.worldChanged();
            CroesusWatcher.serverChanged();
        }
        tracker.sidebar(area);
        RngMeterTracker.sidebar(sidebar);
        String tier = CroesusEntry.kuudraTier(sidebar);
        kuudra.sidebar(tier.equals(CroesusEntry.KUUDRA) ? null : tier);
        tracker.fillPrices();
        kuudra.fillPrices();
        // The panel only keeps prices of the chests it has odds for up to date. This asks for nothing that is still fresh.
        boolean chestOpen = mc.gui.screen() instanceof AbstractContainerScreen<?> s && isChest(s.getTitle().getString());
        if (chestOpen || tracker.waiting() || kuudra.waiting()) {
            boolean bazaarLoaded = TycheClient.prices().bazaarLoaded();
            Set<String> tags = new TreeSet<>(tracker.auctionTags(bazaarLoaded));
            tags.addAll(kuudra.auctionTags(bazaarLoaded));
            TycheClient.prices().refreshIfStale(TycheClient.settings(), null, tags, false);
            // A Bazaar drop counts at no more than it usually sells for, and at the sold average an auction item counts at that.
            Set<String> loot = new TreeSet<>(tracker.lootTags());
            loot.addAll(kuudra.lootTags());
            TycheClient.prices().refreshMedians(offers(), List.of(), loot);
        }
        loadAhead(sidebar);
    }

    /**
     * The one place that loads prices before anything needs them, from the moment SkyBlock is joined: the Bazaar's, with the Kismet's among
     * them, and then those of the chests that come next. It runs once a second, and asks for nothing that is still fresh.
     */
    private static void loadAhead(List<String> sidebar) {
        Settings s = TycheClient.settings();
        if (!skyBlock) return;
        TycheClient.prices().refreshBazaar(s);
        if (!s.enabled) return;
        Set<String> floors = PricesAhead.floors(sidebar, dungeonHub, CroesusWatcher.runs().runs());
        TycheClient.prices().loadAhead(s, floors);
    }
}
