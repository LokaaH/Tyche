package dev.lokaa.tyche.client;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import dev.lokaa.tyche.config.JsonFile;
import dev.lokaa.tyche.core.ChestEvaluator;
import dev.lokaa.tyche.core.ChestQuality;
import dev.lokaa.tyche.core.ChestReading;
import dev.lokaa.tyche.core.LootItem;
import dev.lokaa.tyche.core.LootTables;
import dev.lokaa.tyche.core.MeterOverview;
import dev.lokaa.tyche.core.RngMeterAdvisor;
import dev.lokaa.tyche.core.RngMeterNotice;
import dev.lokaa.tyche.core.RngMeterReader;
import dev.lokaa.tyche.core.RngMeterState;
import dev.lokaa.tyche.core.RngMeterTable;
import dev.lokaa.tyche.core.Settings;
import dev.lokaa.tyche.core.SlayerWatch;
import dev.lokaa.tyche.core.Slayers;
import dev.lokaa.tyche.price.PriceFetcher;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.event.Event;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;

/**
 * Keeps every floor's and slayer's RNG meter up to date without the player typing anything: exact numbers whenever an RNG
 * meter menu is open, and finished runs and slayer quests added from the chat in between. The only thing it sends to the server is
 * the command behind a chat button, when the player clicks it.
 */
public final class RngMeterTracker {

    private RngMeterTracker() {}

    /** Saved as config/tyche-meters.json. Profiles are keyed by account and SkyBlock profile id. */
    private static final class Store {
        String lastProfile = null;
        Map<String, Map<String, RngMeterState>> profiles = new HashMap<>();
    }

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final RngMeterReader.RunWatcher RUNS = new RngMeterReader.RunWatcher();
    private static final SlayerWatch QUESTS = new SlayerWatch();

    private static Path file;
    private static Store store = new Store();
    /** The floor of a run that just ended, and the ticks left before its message. */
    private static LootTables.Floor noticeFloor = null;
    private static int noticeInTicks = 0;
    /** Whether this run already has a title, about its drop. */
    private static boolean dropTold = false;
    /** How long a message may wait for prices: 30 seconds. */
    private static final int PRICE_WAIT_TICKS = 600;

    static void init(Path path) {
        file = path;
        load();
        applyToSettings(false);

        // Runs before other mods' listeners, some of which hide the end-of-run lines.
        Identifier early = Identifier.fromNamespaceAndPath(TycheClient.MOD_ID, "rng_meter");
        ClientReceiveMessageEvents.ALLOW_GAME.addPhaseOrdering(early, Event.DEFAULT_PHASE);
        ClientReceiveMessageEvents.ALLOW_GAME.register(early, (message, overlay) -> {
            if (!overlay) onChat(message.getString());
            return true;
        });
        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            // Also waits out a server change, where there is no player to tell.
            if (noticeFloor == null || --noticeInTicks > 0 || client.player == null) return;
            if (noticeInTicks > -PRICE_WAIT_TICKS && pricesMissing(noticeFloor)) return;
            LootTables.Floor floor = noticeFloor;
            noticeFloor = null;
            notifyAfterRun(floor);
        });
    }

    /** Reads the menu while it is open; it changes in place when a drop is clicked. */
    static void watch(AbstractContainerScreen<?> screen) {
        int[] ticks = {0};
        ScreenEvents.afterTick(screen).register(s -> {
            if (ticks[0]++ % 5 == 0) readMenu(screen);
        });
    }

    // ---- state ----

    private static String account() {
        return Minecraft.getInstance().getUser().getProfileId().toString();
    }

    /** The account and SkyBlock profile being played, by the last profile line in the chat. */
    static String profileKey() {
        String last = store.lastProfile;
        return last != null && last.startsWith(account()) ? last : unnamed();
    }

    /** Stands for the profile until Hypixel names it. */
    static String unnamed() {
        return account() + "/unknown";
    }

    private static Map<String, RngMeterState> profile() {
        return store.profiles.computeIfAbsent(profileKey(), k -> new HashMap<>());
    }

    static RngMeterState state(String floorId) {
        return profile().computeIfAbsent(floorId, k -> new RngMeterState());
    }

    private static void load() {
        Store s = JsonFile.read(file, GSON, Store.class, RngMeterTracker::check);
        if (s != null) store = s;
    }

    private static Store check(Store s) {
        if (s.profiles == null) s.profiles = new HashMap<>();
        s.profiles.values().removeIf(Objects::isNull);
        for (Map<String, RngMeterState> p : s.profiles.values()) {
            p.values().removeIf(Objects::isNull);
            p.values().forEach(RngMeterState::normalise);
            p.forEach((id, st) -> {
                LootTables.Floor meter = RngMeterTable.meter(id);
                if (meter != null) st.recognise(meter);
            });
        }
        return s;
    }

    private static void save() {
        JsonFile.write(file, GSON, store);
    }

    /** Feeds the captured meters of the profile being played to the reroll maths, and switches to its loot boosts. */
    static void applyToSettings(boolean resetUnread) {
        if (TycheClient.settings().useProfile(profileKey(), unnamed())) {
            TycheClient.saveSettings();
            ChestQuality.warmUp(TycheClient.settings());
        }
        for (LootTables.Floor floor : LootTables.all().values()) {
            RngMeterState st = state(floor.id());
            Settings.FloorSettings fs = TycheClient.settings().floor(floor.id());
            if (!st.known()) {
                if (resetUnread) {
                    fs.rngTarget = "NONE";
                    fs.rngPct = 0;
                }
                continue;
            }
            LootItem it = st.hasSelection() ? floor.item(st.selected) : null;
            fs.rngTarget = it == null ? "NONE" : it.key();
            fs.rngRequired = it == null ? 0 : st.required(floor.id(), it.tag());
            fs.rngRunScore = st.runScore;
            fs.rngPct = st.percent(fs.rngRequired);
        }
        Overlay.invalidate();
    }

    private static void changed() {
        save();
        applyToSettings(false);
    }

    // ---- menus ----

    private static void readMenu(AbstractContainerScreen<?> screen) {
        String title = screen.getTitle().getString();
        List<ChestReading.ChestItem> items = items(screen);
        boolean changed = false;
        String floorId = RngMeterReader.floorOfMenu(title);
        if (floorId != null) {
            RngMeterState st = state(floorId);
            RngMeterReader.FloorReading r = RngMeterReader.readFloorMenu(title, items, st);
            if (r != null) changed = RngMeterReader.apply(st.afterChat(r, System.currentTimeMillis()), st);
            if (r != null && Slayers.of(floorId) != null) changed |= st.offered.addAll(RngMeterReader.offered(RngMeterTable.meter(floorId), items));
        } else {
            for (ChestReading.ChestItem ci : items) {
                RngMeterReader.FloorReading r = RngMeterReader.readFloorListItem(ci, RngMeterTracker::state);
                if (r == null) continue;
                RngMeterState st = state(r.floor());
                changed |= RngMeterReader.apply(st.afterChat(r, System.currentTimeMillis()), st);
            }
        }
        if (!changed) return;
        changed();
        if (LootTables.floor(floorId) != null) ChestQuality.warmUp(TycheClient.settings(), floorId, null);
    }

    private static List<ChestReading.ChestItem> items(AbstractContainerScreen<?> screen) {
        List<ChestReading.ChestItem> items = new ArrayList<>();
        int top = Math.min(ChestScanner.rows(screen) * 9, screen.getMenu().slots.size());
        for (int i = 0; i < top; i++) {
            ItemStack stack = screen.getMenu().slots.get(i).getItem();
            if (!stack.isEmpty()) items.add(item(stack));
        }
        return items;
    }

    /**
     * The player clicked "Reset RNG Drop". Where the selected drop is on the menu's other page, nothing on this one changes that would show it, so
     * the click has to.
     */
    public static void onSlotClick(int containerId, int slotId) {
        if (!(Minecraft.getInstance().gui.screen() instanceof AbstractContainerScreen<?> screen) || screen.getMenu().containerId != containerId) return;
        String title = screen.getTitle().getString();
        String floorId = RngMeterReader.floorOfMenu(title);
        Slot reset = floorId == null ? null : resetSlot(screen);
        if (reset == null || reset.index != slotId) return;
        RngMeterState st = state(floorId);
        RngMeterReader.FloorReading r = RngMeterReader.readFloorMenu(title, items(screen), st);
        if (!st.hasSelection() || r == null || r.selected() != null) return;
        st.selected = "NONE";
        st.selectedName = null;
        changed();
    }

    /** The slot of the button that deselects the drop, or null when the menu has none. */
    static Slot resetSlot(AbstractContainerScreen<?> screen) {
        int top = Math.min(ChestScanner.rows(screen) * 9, screen.getMenu().slots.size());
        for (int i = 0; i < top; i++) {
            Slot slot = screen.getMenu().slots.get(i);
            if (!slot.getItem().isEmpty() && RngMeterReader.isReset(slot.getItem().getHoverName().getString())) return slot;
        }
        return null;
    }

    private static ChestReading.ChestItem item(ItemStack stack) {
        return new ChestReading.ChestItem(ChestScanner.skyblockId(stack), stack.getHoverName().getString().trim(),
                ChestScanner.lore(stack), stack.getCount());
    }

    /** The slot holding a drop in the open floor menu, or null when it is on another page. */
    static Slot slotOf(AbstractContainerScreen<?> screen, LootTables.Floor floor, LootItem wanted) {
        int top = Math.min(ChestScanner.rows(screen) * 9, screen.getMenu().slots.size());
        for (int i = 0; i < top; i++) {
            Slot slot = screen.getMenu().slots.get(i);
            if (slot.getItem().isEmpty()) continue;
            ChestReading.ChestItem ci = item(slot.getItem());
            LootItem it = ChestEvaluator.identify(floor, ci);
            if (it == null ? RngMeterReader.clean(ci.name()).equals(wanted.name()) : it == wanted) return slot;
        }
        return null;
    }

    // ---- chat ----

    private static void onChat(String message) {
        TycheClient.runReroll().chat(message);
        BoostGuide.onChat(message);
        SoundWatcher.chat(message);
        String profile = RngMeterReader.profileId(message);
        if (profile != null) {
            String id = account() + "/" + profile;
            if (id.equals(store.lastProfile)) return;
            boolean first = store.lastProfile == null;
            store.lastProfile = id;
            // Anything read before the first profile line belongs to the profile being played.
            Map<String, RngMeterState> early = store.profiles.remove(unnamed());
            if (early != null) store.profiles.putIfAbsent(id, early);
            KismetCount.named(unnamed(), id);
            CroesusWatcher.named(unnamed(), id);
            TrackerWatcher.kuudra().named(unnamed(), id);
            save();
            applyToSettings(!first);
            return;
        }
        RngMeterReader.Reselected re = RngMeterReader.reselected(message);
        if (re != null && RngMeterTable.meter(re.floor()) != null) {
            LootTables.Floor floor = RngMeterTable.meter(re.floor());
            RngMeterState st = state(floor.id());
            LootItem it = ChestEvaluator.identify(floor, new ChestReading.ChestItem(null, re.item(), List.of(), 1));
            st.dropReselected(st.required(floor.id(), it == null ? re.item() : it.tag()), System.currentTimeMillis());
            st.selected = it == null ? "?" : it.key();
            st.selectedName = it == null ? re.item() : it.name();
            st.lastSelected = st.chosen();
            st.lastNotice = null;
            changed();
            if (Slayers.of(floor.id()) == null) SoundWatcher.reselected();
            return;
        }
        RngMeterReader.Chosen chosen = RngMeterReader.chosen(message);
        if (chosen != null) {
            LootTables.Floor floor = RngMeterTable.meter(chosen.floor());
            LootItem it = chosen.item() == null ? null : ChestEvaluator.identify(floor, new ChestReading.ChestItem(null, chosen.item(), List.of(), 1));
            // The Riftstalker drops two bundles of this name. Only the menu tells which one it is.
            if (it == null && "Enchanted Book Bundle".equals(chosen.item())) state(floor.id()).selected = null;
            else state(floor.id()).choose(it, chosen.item(), System.currentTimeMillis());
            changed();
            if (Slayers.of(floor.id()) == null) ChestQuality.warmUp(TycheClient.settings(), floor.id(), null);
            return;
        }
        if (slayerChat(message)) return;
        RngMeterReader.RunEnd run = RUNS.accept(message);
        if (run == null) return;
        LootTables.Floor floor = LootTables.floor(run.floor());
        if (floor == null) return;
        TycheClient.runEnded(floor.id(), run.score(), run.grade());
        RngMeterState st = state(floor.id());
        st.addRun(run.score(), run.grade(), TycheClient.settings().boosts.meterFill());
        changed();
        ChestQuality.warmUp(TycheClient.settings(), floor.id(), run.grade());
        SoundWatcher.runEnded(floor.id(), run.score(), run.grade(), describe(floor, st), st.known() && st.hasSelection() ? dropName(floor, st) : null);
        dropTold = false;
        // Waits for the rest of the summary, and for a "Reselected" line if the drop was in this run.
        noticeFloor = floor;
        noticeInTicks = 60;
        // Also has the averages ready for the next look at the meter.
        if (st.known()) loadPrices(floor, rank(floor));
    }

    static void sidebar(List<String> lines) {
        QUESTS.sidebar(lines);
        SlayerWatch.Quest quest = SlayerWatch.quest(lines);
        if (quest != null && MeterOverview.quest(quest.slayer(), RngMeterTracker::state, System.currentTimeMillis())) save();
    }

    /** What a line says about slayers. Returns whether it was about them. */
    private static boolean slayerChat(String message) {
        if (message.contains("Magic Find")) {
            QUESTS.sidebar(TycheClient.sidebar());
            SlayerWatch.Quest quest = QUESTS.last();
            int magicFind = quest == null ? -1 : SlayerWatch.magicFind(quest.slayer(), message);
            if (magicFind < 0) return false;
            RngMeterState st = state(quest.slayer().id());
            if (st.magicFind != magicFind) {
                st.magicFind = magicFind;
                changed();
            }
            return true;
        }
        SlayerWatch.Done done = QUESTS.accept(message);
        if (done == null) return false;
        Slayers.Slayer slayer = done.slayer();
        RngMeterState st = state(slayer.id());
        if (done.stored() != null) {
            if (st.storedNow(done.stored())) changed();
            return true;
        }
        QUESTS.sidebar(TycheClient.sidebar());
        SlayerWatch.Quest quest = QUESTS.last();
        int tier = quest != null && quest.slayer() == slayer ? quest.tier() : 0;
        st.level = done.level();
        MeterOverview.quest(slayer, RngMeterTracker::state, System.currentTimeMillis());
        double xp = slayer.xp(tier);
        if (xp > 0) st.tier = tier;
        // The line with the exact number comes right after this one, if it does.
        st.addBoss(xp * TycheClient.settings().boosts.meterFill());
        changed();
        // The low tiers don't fill the meter, so there is nothing to say after them.
        if (tier > 0 && xp == 0 || !TycheClient.settings().slayerMeters) return true;
        noticeFloor = slayer.meter();
        noticeInTicks = 60;
        dropTold = false;
        if (st.known()) loadPrices(slayer.meter(), rank(slayer.meter()));
        return true;
    }

    /** Name of the selected drop, else of the last one selected, or null. */
    private static String dropName(LootTables.Floor floor, RngMeterState st) {
        LootItem it = floor.item(st.chosen());
        return it == null ? st.chosen() : it.name();
    }

    /** The sounds of the run that just ended say that the selected drop fell: takes it off the meter and tells the player. */
    static void dropped(RngMeterNotice n) {
        if (noticeFloor != null) takeOff(noticeFloor);
        if (Minecraft.getInstance().player == null || !TycheClient.settings().rngDropAlert) return;
        say(null, n);
        if (!TycheClient.settings().rngAlerts) return;
        alert(n, ChatFormatting.LIGHT_PURPLE);
        dropTold = true;
    }

    private static void takeOff(LootTables.Floor floor) {
        RngMeterState st = state(floor.id());
        // With a score but no drop selected, what the mod read is out of date and it can't tell how much to take off.
        if (st.stored >= 0 && !st.hasSelection()) return;
        LootItem it = st.hasSelection() ? floor.item(st.selected) : null;
        String tag = it == null ? st.chosen() : it.tag();
        st.dropHeard(tag == null ? 0 : st.required(floor.id(), tag), System.currentTimeMillis());
        st.lastNotice = null;
        changed();
    }

    /** The selected drop and how full the meter is, for the sound log. */
    private static String describe(LootTables.Floor floor, RngMeterState st) {
        if (!st.known()) return "not read yet";
        LootItem it = floor.item(st.chosen());
        String drop = dropName(floor, st);
        String text = st.hasSelection() ? drop + " selected" : "nothing selected" + (drop == null ? "" : ", last was " + drop);
        double required = it == null ? 0 : st.required(floor.id(), it.tag());
        return text + String.format(Locale.ROOT, ", %,.0f", st.stored) + (required > 0 ? String.format(Locale.ROOT, " of %,.0f", required) : "");
    }

    /** Whether prices the messages need are still on their way. */
    private static boolean pricesMissing(LootTables.Floor floor) {
        RngMeterState st = state(floor.id());
        // They say whether the selected drop is the right one.
        return st.known() && loadPrices(floor, rank(floor)) > 0;
    }

    /** How many drops that could be the best have no price because it failed to load. */
    static int pricesFailed(RngMeterAdvisor.Ranking ranking) {
        Settings s = TycheClient.settings();
        return TycheClient.prices().pricesFailed(s, RngMeterAdvisor.contenders(ranking, s, TycheClient.book()));
    }

    private static RngMeterAdvisor.Ranking rank(LootTables.Floor floor) {
        return RngMeterAdvisor.rank(floor, state(floor.id()), TycheClient.settings(), TycheClient.book());
    }

    /**
     * Has the average prices of a floor's drops looked up where they are missing, the likeliest best drops first, and
     * returns how many can still change which one is best, at least 1 while their odds aren't worked out. Nothing starts before the Bazaar has answered, so this has
     * to be called again.
     */
    static int loadPrices(LootTables.Floor floor, RngMeterAdvisor.Ranking ranking) {
        Settings s = TycheClient.settings();
        PriceFetcher prices = TycheClient.prices();
        List<LootItem> first = RngMeterAdvisor.contenders(ranking, s, TycheClient.book());
        prices.refreshAverages(s, first, RngMeterAdvisor.drops(floor, state(floor.id())).stream().map(Slayers::sold).toList());
        int left = prices.averagesLoading(s, first);
        if (ranking.ready()) return left;
        ChestQuality.warmUpMeter(floor, s);
        return Math.max(1, left);
    }

    /** Tells the player when the wrong drop is selected, and when the meter should be switched off, claimed or switched back on. */
    private static void notifyAfterRun(LootTables.Floor floor) {
        Settings s = TycheClient.settings();
        if (!s.rngMessages) return;
        RngMeterState st = state(floor.id());
        RngMeterAdvisor.Ranking ranking = rank(floor);
        RngMeterNotice n = RngMeterNotice.afterRun(floor, st, ranking, pricesMissing(floor) || pricesFailed(ranking) > 0);
        save();
        if (n == null) return;
        ChatFormatting color = switch (n.kind()) {
            case WRONG_DROP, DESELECT -> ChatFormatting.GOLD;
            case FULL, FULL_SELECTED -> ChatFormatting.GREEN;
            case NOTHING_SELECTED -> ChatFormatting.YELLOW;
            case UNREAD -> ChatFormatting.GRAY;
            case DROPPED -> ChatFormatting.LIGHT_PURPLE;
        };
        say(floor, n);
        // The title about the drop is still on screen then, and matters more.
        if (n.title() != null && s.rngAlerts && !dropTold) alert(n, color);
    }

    private static void say(LootTables.Floor floor, RngMeterNotice n) {
        int color = switch (n.kind()) {
            case WRONG_DROP, DESELECT, NOTHING_SELECTED, UNREAD -> Chat.WARN;
            case FULL, FULL_SELECTED, DROPPED -> Chat.GOOD;
        };
        Chat line = Chat.line().text(n.text(), n.news(), color);
        if (n.button() != null) {
            String hover = "Open the " + Slayers.label(floor) + " RNG meter" + (n.drop() == null ? "" : " and click " + n.drop());
            line.text(" ").button(n.button(), "/tyche rng open " + floor.id(), hover);
        }
        line.send();
    }

    /** A ding and a title in the middle of the screen. */
    private static void alert(RngMeterNotice n, ChatFormatting color) {
        Minecraft mc = Minecraft.getInstance();
        mc.gui.hud.setTimes(5, 60, 15);
        mc.gui.hud.setSubtitle(Component.literal(n.subtitle()));
        mc.gui.hud.setTitle(Component.literal(n.title()).withStyle(color));
        float pitch = n.kind() == RngMeterNotice.Kind.DESELECT || n.kind() == RngMeterNotice.Kind.WRONG_DROP ? 1.0f : 1.5f;
        mc.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.NOTE_BLOCK_PLING.value(), pitch, 1.0f));
    }

    /** Opens a floor's or slayer's meter with Hypixel's own command. Runs only when the player clicks or types it. */
    static void open(LootTables.Floor floor) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) return;
        if (Slayers.of(floor.id()) != null) mc.player.connection.sendCommand("rng slayer " + floor.id().toLowerCase(Locale.ROOT));
        else mc.player.connection.sendCommand("rng cata " + (floor.id().startsWith("M") ? floor.id() : floor.id().substring(1)));
    }
}
