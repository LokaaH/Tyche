package dev.lokaa.tyche.testkit.test;

import com.mojang.blaze3d.platform.InputConstants;
import dev.lokaa.tyche.client.ChestScanner;
import dev.lokaa.tyche.client.Overlay;
import dev.lokaa.tyche.client.SoundWatcher;
import dev.lokaa.tyche.client.MenuData;
import dev.lokaa.tyche.client.TrackerHud;
import dev.lokaa.tyche.client.UnclaimedWidget;
import dev.lokaa.tyche.client.TrackerWatcher;
import dev.lokaa.tyche.client.TycheClient;
import dev.lokaa.tyche.client.menu.MenuScreen;
import dev.lokaa.tyche.client.menu.TycheMenu;
import dev.lokaa.tyche.config.ConfigIO;
import dev.lokaa.tyche.core.ChestReading;
import dev.lokaa.tyche.core.CroesusRuns;
import dev.lokaa.tyche.core.BoostReader;
import dev.lokaa.tyche.core.KismetCalculator;
import dev.lokaa.tyche.core.KismetStock;
import dev.lokaa.tyche.core.MenuCategory;
import dev.lokaa.tyche.core.DropBoosts;
import dev.lokaa.tyche.core.GuaranteedLoot;
import dev.lokaa.tyche.core.KuudraCalculator;
import dev.lokaa.tyche.core.KuudraKey;
import dev.lokaa.tyche.core.KuudraTables;
import dev.lokaa.tyche.core.LootItem;
import dev.lokaa.tyche.core.LootTables;
import dev.lokaa.tyche.core.PriceBook;
import dev.lokaa.tyche.core.PricesAhead;
import dev.lokaa.tyche.core.RngMeterAdvisor;
import dev.lokaa.tyche.core.RngMeterState;
import dev.lokaa.tyche.core.RngMeterTable;
import dev.lokaa.tyche.core.Settings;
import dev.lokaa.tyche.core.Slayers;
import dev.lokaa.tyche.core.TrackerStats;
import dev.lokaa.tyche.core.TrackerText;
import dev.lokaa.tyche.gametest.GameClock;
import dev.lokaa.tyche.gametest.StoredPrices;
import dev.lokaa.tyche.price.PriceFetcher;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.MouseHandler;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.input.MouseButtonInfo;
import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Avatar;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;

/**
 * Plays through the test kit in a real client with Tyche loaded, and checks what the mod shows.
 */
@SuppressWarnings("UnstableApiUsage")
public final class RunThrough implements FabricClientGameTest {

    static final Logger LOG = LoggerFactory.getLogger("run-through");
    static final List<String> CHAT = Collections.synchronizedList(new ArrayList<>());

    private static final List<Component> LINES = Collections.synchronizedList(new ArrayList<>());

    @Override
    public void runTest(ClientGameTestContext context) {
        listen();
        watchColours();
        context.getInput().resizeWindow(1280, 720);
        context.runOnClient(mc -> mc.options.guiScale().set(2));
        // The Bazaar is fetched as soon as SkyBlock is joined, but the first chests here are for when it can't be reached.
        String[] bazaar = {null};
        context.runOnClient(mc -> {
            bazaar[0] = TycheClient.settings().bazaarUrl;
            TycheClient.settings().bazaarUrl = "http://127.0.0.1:9/";
        });
        // Longer than this takes, so that no price is looked up again and changes between two looks at the same chest.
        context.runOnClient(mc -> TycheClient.settings().priceCacheMinutes = 60);
        try (TestSingleplayerContext world = context.worldBuilder().create();
             GameClock clock = GameClock.skipIdleTime(context, RunThrough::loadingPrices)) {
            context.waitTicks(40);
            command(context, "mock");
            expectScreen(context, "Tyche Test Kit");
            shot(context, "hub");
            chests(context, bazaar[0]);
            List<LootItem> averages = rngMeter(context);
            slayerMeters(context);
            slayerList(context);
            runEndSounds(context);
            // Nothing is marked while a random drop has no price.
            withSetPrices(context, () -> {
                scoreAndLog(context);
                croesus(context);
                croesusList(context);
                tooLowMilestone(context);
                kuudraRun(context);
            });
            kismetCount(context);
            rerollMark(context);
            buyButtons(context);
            boosts(context);
            wrongBoost(context);
            dyes(context);
            chatLook(context);
            commandsPage(context);
            queue(context);
            expectAverages(context, averages);
            tracker(context);
            withSetPrices(context, () -> playedTogether(context));
            withSetPrices(context, () -> kuudraTracker(context));
            withSetPrices(context, () -> kuudraArmour(context));
        }
        StoredPrices.expectAll();
    }

    /** Keeps every line of the chat. */
    static void listen() {
        ClientReceiveMessageEvents.GAME.register((message, overlay) -> {
            CHAT.add(message.getString());
            LINES.add(message);
        });
    }

    /** Whether the mod is looking up a price that something waits for, which takes real time. */
    static boolean loadingPrices() {
        boolean noBazaar = !TycheClient.prices().bazaarLoaded() || TycheClient.prices().bazaarFailed();
        // At a step's own address it fails at once, so there is nothing to wait for.
        if (noBazaar && !TycheClient.settings().bazaarUrl.startsWith("http://127.0.0.1")) return true;
        if (TycheClient.prices().ahPending() > 0) return true;
        for (Object line : (List<?>) hidden(Overlay.class, null, "cached")) {
            if (((Component) hidden(line.getClass(), line, "text")).getString().matches("(Loading|Updating|Waiting for|Checking) .*")) return true;
        }
        return false;
    }

    private static void chests(ClientGameTestContext context, String bazaar) {
        // Without live prices there is no verdict on any floor or tier, and nothing built in is passed off as one.
        if (context.computeOnClient(mc -> TycheClient.book().kismet()) != null) throw new AssertionError("A Kismet price from nowhere");
        // All opened without Croesus, because its screens name a floor that a chest further down must not have.
        for (String chest : List.of("unknown floor", "unknown tier", "reward F1 BONZO_STAFF", "reward M7 NECRON_HANDLE")) {
            command(context, "mock " + chest);
            expectPanel(context, "No verdict: live prices failed to load.");
            if (panel(context).stream().anyMatch(l -> l.contains("KISMET") || l.contains("Profit"))) {
                throw new AssertionError("Judged " + chest + " without prices");
            }
        }
        shot(context, "no-prices");
        context.runOnClient(mc -> TycheClient.settings().bazaarUrl = bazaar);
        // Hypixel's site doesn't answer every time.
        for (int tries = 0; tries < 4 && (!TycheClient.prices().bazaarLoaded() || TycheClient.prices().bazaarFailed()); tries++) {
            command(context, "tyche refresh");
            for (int i = 0; i < 20 && (!TycheClient.prices().bazaarLoaded() || TycheClient.prices().bazaarFailed()); i++) context.waitTicks(10);
        }
        if (TycheClient.prices().bazaarFailed()) throw new AssertionError("The Bazaar can't be reached");

        command(context, "mock unknown floor");
        expectPanel(context, "Floor unknown, so no verdict");
        // Without a verdict nothing is blocked.
        expectPanelWithout(context, "KISMET");
        shot(context, "unknown-floor");
        CHAT.clear();
        click(context, "Reroll Chest");
        context.waitTicks(10);
        // Not read from the panel: the new loot is random and can name F7, which gets a verdict.
        expectChat("You used a Kismet Feather!");
        command(context, "mock unknown tier");
        expectPanel(context, "Tier unknown, so no verdict");
        expectPanel(context, "The Profit is that of Infernal, with its key");
        expectPanelWithout(context, "KISMET");
        shot(context, "unknown-tier");
        command(context, "tyche kuudra tier INFERNAL");
        expectPanel(context, "Tier set to Infernal by you");
        expectPanelWithout(context, "unknown");
        shot(context, "forced-tier");
        command(context, "mock kuudra Basic");
        expectPanel(context, "You set the tier to Infernal, but this chest is Basic");
        expectLastChest(context, "Kuudra Basic Paid Chest (from the key)");
        command(context, "tyche kuudra tier auto");
        expectPanelWithout(context, "You set the tier");

        loadsAhead(context);

        // Through the menus, the way a player does it.
        command(context, "mock croesus");
        click(context, "Master Mode The Catacombs - Floor VII");
        expectScreen(context, "Master Catacombs - Floor VII");
        click(context, "Bedrock");
        expectScreen(context, "Bedrock");
        expectPanel(context, "Profit: ");
        rerollAnyway(context);
        expectScreen(context, "Bedrock");
        expectNoSecondReroll(context);
        shot(context, "m7-rerolled");

        command(context, "mock chest M7 NECRON_HANDLE");
        expectNoReroll(context);
        expectPanel(context, "Profit: +");
        expectLastChest(context, "M7 Bedrock Chest (from Croesus): Necron's Handle ");
        shot(context, "m7-handle");
        tooltipAndDrag(context);
        withSetPrices(context, () -> blockedRerolls(context));
        // A finished run beats the older run opened at Croesus. Without essence the loot of this chest doesn't tell.
        command(context, "mock croesus");
        click(context, "Master Mode The Catacombs - Floor V");
        close(context);
        command(context, "mock unknown floor");
        expectPanel(context, "Profit: ");
        expectLastChest(context, "M5 Bedrock Chest (from Croesus)");
        close(context);
        command(context, "mock run M7");
        command(context, "mock unknown floor");
        expectPanel(context, "Profit: ");
        expectLastChest(context, "M7 Bedrock Chest (from your last run)");
        priceOfADrop(context);
        endOfF6Run(context);
        withSetPrices(context, () -> oneRerollPerRun(context));
        anotherChestInHand(context);
        floorClues(context);
        breakdown(context);
        detection(context);
        essence(context);
        for (String floor : List.of("F1", "F4", "F7", "M4", "M6")) {
            command(context, "mock chest " + floor);
            expectPanel(context, "Profit: ");
            // Read once: prices still landing can change the verdict between two looks.
            List<String> lines = panel(context);
            if (lines.stream().noneMatch(l -> l.matches("Reroll any chest under [\\d.]+[KMB]?|Never reroll this chest"
                    // The run's other chests or a drop without a price can take that line's place.
                    + "|Reroll \\w+ first: .*|Your \\w+ chest already makes .*|No verdict: .*"))) {
                throw new AssertionError("No reroll line without a negative limit: " + lines);
            }
            if (lines.contains("Never reroll this chest") && !List.of("DON'T KISMET", "OPEN").contains(lines.get(0))) {
                throw new AssertionError("Never reroll it, but the headline is " + lines.get(0));
            }
            expectLastChest(context, floor + " ");
            expectNoGuess(context);
        }
        for (String tier : List.of("Basic", "Hot", "Burning", "Fiery", "Infernal")) {
            command(context, "mock kuudra " + tier);
            expectPanel(context, "Profit: ");
            expectPanelWithout(context, "fetch failed");
            expectLastChest(context, "Kuudra " + tier + " Paid Chest (from the key)");
            expectNoGuess(context);
        }
        shot(context, "kuudra-infernal");
        rerollAnyway(context);
        expectNoSecondReroll(context);
        command(context, "mock kuudra Infernal");
        infernalValue(context);
        command(context, "tyche kuudra key BASIC -1m");
        if (context.computeOnClient(mc -> TycheClient.settings().kuudraKeyCost.containsKey("BASIC"))) {
            throw new AssertionError("A key cost below 0 was saved");
        }
        // 1080p at the automatic GUI scale has this little room beside the chest.
        context.getInput().resizeWindow(960, 540);
        context.waitTicks(5);
        expectPanel(context, "Profit: ");
        shot(context, "kuudra-infernal-small");
        command(context, "mock chest M7 RECOMBOBULATOR_3000 WITHER_CATALYST");
        expectPanel(context, "Profit: ");
        shot(context, "m7-small");
        context.getInput().resizeWindow(1280, 720);
        context.waitTicks(5);
    }

    /** During a run its prices load with no chest open. No step before asks for F2's, and none after needs them missing. */
    private static void loadsAhead(ClientGameTestContext context) {
        close(context);
        waitForAuctions(context);
        Set<String> ah = PricesAhead.tags(Set.of("F2"), LootItem.Market.AH, TycheClient.settings());
        if (context.computeOnClient(mc -> ah.stream().allMatch(tag -> TycheClient.book().get(tag) != null))) {
            throw new AssertionError("F2's prices were there already");
        }
        command(context, "mock sidebar F2");
        context.waitFor(mc -> ah.stream().allMatch(tag -> TycheClient.book().get(tag) != null), 2400); // with -PlivePrices Coflnet can be slow
        if (context.computeOnClient(mc -> mc.gui.screen() != null)) throw new AssertionError("A menu was open");
        command(context, "mock sidebar none");
    }

    /**
     * Both chests at the end of an F6 run, opened without Croesus: the first ones the mod met on Hypixel, where it
     * showed nothing. The loot is on M6 too, so the floor has to come from the run.
     */
    private static void endOfF6Run(ClientGameTestContext context) {
        close(context);
        command(context, "mock run F6");
        command(context, "mock reward F6 ENCHANTMENT_ULTIMATE_WISE_2 ENCHANTMENT_ULTIMATE_WISDOM_2 ENCHANTMENT_ULTIMATE_BANK_3 ENCHANTMENT_REJUVENATE_3");
        expectScreen(context, "Bedrock");
        waitForPrices(context);
        expectPanel(context, "Net EV of rerolling: ");
        expectPanel(context, "Profit: ");
        expectNoGuess(context);
        expectLastChest(context, "F6 Bedrock Chest (from your last run): ");
        shot(context, "f6-bedrock");
        close(context);
        if (!panel(context).isEmpty()) throw new AssertionError("Closing the chest left the panel behind: " + panel(context));
        command(context, "mock reward F6 OBSIDIAN RECOMBOBULATOR_3000 SOULWEAVER_GLOVES");
        expectScreen(context, "Obsidian");
        waitForPrices(context);
        expectPanel(context, "Net EV of rerolling: ");
        expectPanel(context, "Profit: ");
        expectNoGuess(context);
        expectLastChest(context, "F6 Obsidian Chest (from the loot): Recombobulator 3000 ");
        shot(context, "f6-obsidian");
        // From Croesus, by clicking through.
        command(context, "mock croesus");
        click(context, "Master Mode The Catacombs - Floor VI");
        click(context, "Obsidian");
        expectScreen(context, "Obsidian");
        expectPanel(context, "Profit: ");
        expectLastChest(context, "M6 Obsidian Chest (from");
        // Every cheaper chest gets a verdict too, at the end of a run and from Croesus.
        command(context, "mock run F6");
        for (String chest : List.of("Wood", "Gold", "Diamond", "Emerald")) {
            command(context, "mock reward F6 " + chest.toUpperCase());
            expectScreen(context, chest);
            waitForPrices(context);
            // What rolled may be something nobody sells right now.
            if (panel(context).stream().noneMatch(l -> l.startsWith("No verdict: "))) expectPanel(context, "Net EV of rerolling: ");
            expectPanel(context, "Profit: ");
            expectNoGuess(context);
            expectLastChest(context, "F6 " + chest + " Chest (from ");
            shot(context, "f6-" + chest.toLowerCase());
            command(context, "mock croesus");
            click(context, "The Catacombs - Floor IV");
            click(context, chest);
            expectScreen(context, chest);
            expectPanel(context, "Profit: ");
            expectLastChest(context, "F4 " + chest + " Chest (from");
            command(context, "mock run F6");
        }
        // A floor set by hand that has no such chest gets no verdict.
        command(context, "tyche floor F1");
        command(context, "mock reward F6");
        expectPanel(context, "You set the floor to F1, which has no such chest.");
        expectPanelWithout(context, "KISMET");
        command(context, "tyche floor auto");
        // Neither does the last run count for a chest its floor doesn't have.
        close(context);
        command(context, "mock run F1");
        command(context, "mock reward F7 RECOMBOBULATOR_3000");
        expectPanel(context, "Profit: ");
        expectLastChest(context, "F7 Bedrock Chest (from the essence)");
    }

    /** Opens a chest of the F6 run with the same loot each time, or the best chest could change between two looks. */
    private static void rewardF6(ClientGameTestContext context, String chest) {
        String drop = LootTables.chest("F6", chest).items().stream().filter(LootItem::rngEligible).findFirst().orElseThrow().key();
        command(context, "mock reward F6 " + (chest.equals("Bedrock") ? "" : chest.toUpperCase() + " ") + drop);
        waitForPrices(context);
    }

    /** What a run scored decides its chests' quality, and a chest is only written down with the log on. */
    private static void scoreAndLog(ClientGameTestContext context) {
        String unseen = "Score not seen, assuming S+";
        Path log = FabricLoader.getInstance().getConfigDir().resolve("tyche-chests.csv");
        kismetPrice(context, -1e12); // a KISMET whatever the chest holds
        command(context, "mock run F3 285");
        command(context, "mock reward F3");
        waitForPrices(context);
        expectHeadline(context, "KISMET");
        expectPanelWithout(context, unseen);
        close(context);
        expectReport(context, "Score: S, without the S+ bonus");
        // The mod didn't see this run of the list end.
        command(context, "mock croesus");
        click(context, "The Catacombs - Floor II");
        rerollFirst(context);
        expectPanel(context, unseen);
        shot(context, "croesus-score-not-seen");
        click(context, "Gold");
        waitForPrices(context);
        expectPanel(context, unseen);
        shot(context, "score-not-seen");
        command(context, "tyche set panelDetails true");
        command(context, "mock croesus");
        click(context, "The Catacombs - Floor II");
        click(context, "Gold");
        expectPanel(context, "Average fresh chest: ");
        expectPanel(context, unseen);
        expectPanelWithout(context, "Score: ");
        shot(context, "breakdown-score-not-seen");
        command(context, "tyche set panelDetails false");
        close(context);

        // A click soon after the list opened still counts for its run, whose score the mod saw.
        command(context, "mock run F3 285");
        command(context, "mock croesus");
        clickNow(context, "The Catacombs - Floor III");
        context.waitTicks(6);
        click(context, "Gold");
        waitForPrices(context);
        expectPanel(context, "Profit");
        expectPanelWithout(context, unseen);
        close(context);

        // Every step so far had the log off, as it is for a new player.
        command(context, "tyche log");
        if (Files.exists(log)) throw new AssertionError("There is a chest log although it is off");
        command(context, "tyche set chestLog true");
        command(context, "mock run F3 285");
        for (int look = 0; look < 2; look++) {
            command(context, "mock reward F3");
            waitForPrices(context);
            close(context);
        }
        command(context, "tyche log"); // counts the lines, and for that writes the ones that wait
        shot(context, "chest-log");
        command(context, "tyche set chestLog false");
        try {
            List<String> lines = Files.readAllLines(log);
            LOG.info("CHESTS {}", lines);
            if (lines.size() != 2 || !lines.get(1).contains(",F3,") || !lines.get(1).contains(",285,S,no,")) throw new AssertionError("The chest log has " + lines);
            Files.delete(log);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        command(context, "mock run F3");
        command(context, "mock reward F3");
        waitForPrices(context);
        close(context);
        context.waitTicks(20);
        if (Files.exists(log)) throw new AssertionError("The chest log goes on although it is off again");
        kismetPrice(context, null);
    }

    /** How a good chest in hand, a key and a bought chest change the verdict of the run's Bedrock chest. */
    private static void anotherChestInHand(ClientGameTestContext context) {
        command(context, "tyche price RECOMBOBULATOR_3000 1000m");
        kismetPrice(context, 100_000.0);
        command(context, "tyche price DUNGEON_CHEST_KEY 2000m");
        command(context, "mock run F6");
        command(context, "mock reward F6 OBSIDIAN RECOMBOBULATOR_3000");
        waitForPrices(context);
        String bedrock = "mock reward F6 ENCHANTMENT_REJUVENATE_3";
        command(context, bedrock);
        waitForPrices(context);
        expectHeadline(context, "DON'T KISMET");
        expectPanel(context, "Your Obsidian chest already makes +");
        expectPanelWithout(context, "Never reroll");
        shot(context, "other-chest-already-makes");
        kismetPrice(context, 1e12); // not worth it on its own either, so that isn't the other chest's doing
        expectPanel(context, "Never reroll this chest");
        expectPanelWithout(context, "already makes");
        // Both make coins now, so only the better one says OPEN and the other names it.
        command(context, "tyche price ENCHANTMENT_REJUVENATE_3 500m");
        expectHeadline(context, "DON'T KISMET");
        expectPanel(context, "Your Obsidian chest makes more: +");
        shot(context, "other-chest-makes-more");
        command(context, "mock reward F6 OBSIDIAN RECOMBOBULATOR_3000");
        waitForPrices(context);
        expectHeadline(context, "OPEN");
        expectPanelWithout(context, "makes more");
        shot(context, "open");
        clickFeather(context);
        expectPanel(context, "Reroll blocked.");
        command(context, bedrock);
        waitForPrices(context);
        command(context, "tyche price ENCHANTMENT_REJUVENATE_3 clear");
        kismetPrice(context, 100_000.0);
        // At a fair price for a key, both are worth claiming.
        command(context, "tyche price DUNGEON_CHEST_KEY 450k");
        expectHeadline(context, "KISMET");
        expectPanel(context, "Reroll any chest under ");
        expectPanel(context, "Counts on a Dungeon Chest Key: 450.0K");
        shot(context, "counts-on-a-key");
        command(context, "tyche price DUNGEON_CHEST_KEY clear");

        command(context, "mock reward F6 OBSIDIAN RECOMBOBULATOR_3000");
        waitForPrices(context);
        click(context, "Open Reward Chest");
        command(context, bedrock);
        waitForPrices(context);
        expectHeadline(context, "KISMET"); // a second chest, for a key
        command(context, "tyche price DUNGEON_CHEST_KEY 2000m");
        expectPanel(context, "Another chest costs you a key: 2.00B");
        expectPanel(context, "Profit: -2.00B");
        command(context, "tyche price DUNGEON_CHEST_KEY clear");
        click(context, "Open Reward Chest");
        command(context, "tyche price SADAN_BROOCH 1,000,000,000");
        command(context, "mock reward F6 EMERALD ENCHANTMENT_FEATHER_FALLING_6");
        waitForPrices(context);
        expectPanel(context, "You already claimed this run's chests.");
        // Also where no reroll would have paid anyway, on a chest that makes coins.
        kismetPrice(context, 1e12);
        command(context, "mock reward F6 EMERALD SADAN_BROOCH");
        waitForPrices(context);
        expectHeadline(context, "DON'T KISMET");
        expectPanel(context, "Profit: +");
        expectPanel(context, "You already claimed this run's chests.");
        command(context, "tyche price SADAN_BROOCH clear");
        command(context, "tyche price RECOMBOBULATOR_3000 clear");
        kismetPrice(context, null);
    }

    /** Rerolling one chest settles the run's other one, but not one of another run of the same floor. */
    private static void oneRerollPerRun(ClientGameTestContext context) {
        kismetPrice(context, -1e12); // so that only the run's other chests can make it a DON'T KISMET
        // Every chest is worth rerolling at that price, but only one says so.
        command(context, "mock run F6");
        List<String> chests = List.of("Wood", "Gold", "Diamond", "Emerald", "Obsidian", "Bedrock");
        String kismet = null;
        for (int look = 0; look < 2; look++) {
            for (String chest : chests) {
                rewardF6(context, chest);
                if (look == 0) continue;
                if (panel(context).get(0).equals("KISMET")) {
                    expectPanelWithout(context, " first: +");
                    if (kismet != null) throw new AssertionError("Both the " + kismet + " and the " + chest + " chest say KISMET");
                    kismet = chest;
                } else {
                    expectPanel(context, " first: +");
                    if (kismet != null) expectPanel(context, "Reroll " + kismet + " first: +");
                    clickFeather(context);
                    expectPanel(context, "Reroll blocked.");
                    expectPanel(context, "Net EV of rerolling: ");
                    shot(context, "reroll-another-chest");
                }
            }
        }
        if (kismet == null) throw new AssertionError("No chest of the run says KISMET");
        // Its own reroll goes through, and then the run has none left.
        rewardF6(context, kismet);
        expectHeadline(context, "KISMET");
        clickFeather(context);
        expectNoSecondReroll(context);
        expectWhatToOpen(context);
        shot(context, "already-rerolled");
        rewardF6(context, kismet.equals("Wood") ? "Gold" : "Wood");
        expectWhatToOpen(context);
        expectHeadline(context, "REROLL USED");
        // Left open, that chest would be taken for one of the new run, and could be the one to reroll.
        close(context);
        command(context, "mock run F6");
        command(context, "mock reward F6");
        waitForPrices(context);
        clickFeather(context);
        expectNoSecondReroll(context);
        close(context);
        command(context, "mock reward F6 OBSIDIAN");
        expectHeadline(context, "REROLL USED");
        expectPanelWithout(context, "Net EV");
        clickFeather(context);
        expectPanel(context, "Reroll blocked. Hold Left Control to reroll anyway.");
        shot(context, "reroll-used-on-other-chest");

        // At Croesus the run's menu says it, and the chests it lists count without being opened.
        command(context, "mock croesus");
        click(context, "The Catacombs - Floor VI");
        // A run whose best chests no fresh one can beat gains nothing from any reroll at this price. Then the chests are all alike and each
        // may say KISMET. Wood is the first of them in the menu, so it is only named when that could be so, and another run is looked at.
        for (int i = 0; i < 30 && rerollFirst(context).equals("Wood"); i++) {
            command(context, "mock run F6");
            command(context, "mock croesus");
            click(context, "The Catacombs - Floor VI");
        }
        String first = rerollFirst(context), other = "Wood";
        if (first.equals(other)) throw new AssertionError("30 runs in a row say to reroll the Wood chest first");
        if (!marks(context).contains(first + " REROLL false")) throw new AssertionError(first + " isn't gold: " + marks(context));
        shot(context, "croesus-reroll-first");
        click(context, other);
        waitForPrices(context);
        expectHeadline(context, "DON'T KISMET");
        expectPanel(context, "Reroll " + first + " first: +");
        shot(context, "reroll-first");
        click(context, "Go Back");
        click(context, first);
        waitForPrices(context);
        expectHeadline(context, "KISMET");
        clickFeather(context);
        expectNoSecondReroll(context);
        click(context, "Go Back");
        context.waitTicks(10);
        expectPanelWithout(context, " first: ");
        click(context, other);
        expectHeadline(context, "REROLL USED");
        // The list crosses its feather out, so the run is still known when it is picked again.
        command(context, "mock croesus");
        context.waitTicks(8);
        click(context, "The Catacombs - Floor VI");
        context.waitTicks(10);
        expectPanelWithout(context, " first: ");
        click(context, other);
        expectHeadline(context, "REROLL USED");
        // Another run hasn't used its own.
        command(context, "mock croesus");
        context.waitTicks(8);
        click(context, "The Catacombs - Floor V");
        rerollFirst(context);

        // Hypixel's chat line is enough when the button says nothing, for Kuudra's chest as well.
        command(context, "mock quiet on");
        command(context, "mock kuudra Infernal");
        waitForPrices(context);
        expectHeadline(context, "KISMET");
        clickFeather(context);
        expectNoSecondReroll(context);
        clickFeather(context);
        expectPanel(context, "Reroll blocked. Hold Left Control to reroll anyway.");
        context.getInput().resizeWindow(960, 540);
        context.waitTicks(5);
        expectHeadline(context, "ALREADY REROLLED");
        context.getInput().resizeWindow(1280, 720);
        context.waitTicks(5);
        // Another run of the same tier.
        click(context, "Go Back");
        click(context, "Paid Chest");
        waitForPrices(context);
        expectHeadline(context, "KISMET");
        command(context, "mock quiet off");

        // A Kismet that costs just what a free one gains, so that it isn't worth using. The panel rounds that by far less than the margin.
        kismetPrice(context, 0.0);
        command(context, "mock kuudra Infernal AURORA_BOOTS WHEEL_OF_FATE");
        waitForPrices(context);
        expectPanel(context, "Net EV of rerolling: +");
        String gain = panel(context).stream().filter(l -> l.startsWith("Net EV")).findFirst().orElseThrow().substring("Net EV of rerolling: +".length());
        // The same chest stays open, because another one can hold another number of Kraken Shards.
        command(context, "tyche set kismetManualPrice " + (long) ConfigIO.parseCoins(gain));
        expectNoReroll(context);
        expectPanelWithout(context, "Net EV of rerolling: +");
        shot(context, "kuudra-little-gain");
        rerollAnyway(context);
        expectNoSecondReroll(context);
        expectWhatToOpen(context);
        expectPanel(context, "For exact profits, run /tyche setup");
        shot(context, "kuudra-rerolled");
        kismetPrice(context, null);
        context.getInput().setCursorPos(2, 2);
    }

    /** Waits for the line of a run's menu that says which chest to reroll first, and returns the chest. */
    static String rerollFirst(ClientGameTestContext context) {
        for (int i = 0; i < 60; i++) {
            context.waitTicks(10);
            for (String l : panel(context)) if (l.matches("Reroll \\w+ first: \\+.*")) return l.split(" ")[1];
        }
        throw new AssertionError("No chest to reroll first: " + panel(context));
    }

    /** Guaranteed shards and essence tell the floors apart, and in a dungeon the sidebar settles it whatever was opened before. */
    private static void floorClues(ClientGameTestContext context) {
        command(context, "mock croesus");
        click(context, "Master Mode The Catacombs - Floor VI");
        // Straight from a run's screen the run settles it, even when the loot can only be another floor's.
        command(context, "mock reward M7 RECOMBOBULATOR_3000");
        expectPanel(context, "Profit: ");
        expectLastChest(context, "M6 Bedrock Chest (from Croesus)");
        close(context);
        debug(context);
        expectReport(context, "Doesn't fit M6: ");
        command(context, "mock croesus");
        // After any other menu the run is only the last one seen, which the loot can rule out.
        click(context, "Master Mode The Catacombs - Floor VI");
        command(context, "mock");
        command(context, "mock reward M7 RECOMBOBULATOR_3000");
        expectPanel(context, "Profit: ");
        expectLastChest(context, "M7 Bedrock Chest (from the loot)");
        command(context, "mock reward M6 RECOMBOBULATOR_3000");
        expectPanel(context, "Profit: ");
        expectLastChest(context, "M6 Bedrock Chest (from Croesus)");
        close(context);
        command(context, "mock sidebar F6");
        command(context, "mock reward F6 RECOMBOBULATOR_3000");
        expectPanel(context, "Profit: ");
        expectLastChest(context, "F6 Bedrock Chest (from the sidebar)");
        command(context, "mock sidebar off");
    }

    /** A lowest BIN far above what the item sells for counts, and the panel says so. */
    private static void oddPrice(ClientGameTestContext context) {
        double real = context.computeOnClient(mc -> TycheClient.book().listing("WITHER_HELMET"));
        context.runOnClient(mc -> {
            long now = System.currentTimeMillis();
            TycheClient.book().putAh("WITHER_HELMET", 18_000_000, null, now);
            TycheClient.book().putAverage("WITHER_HELMET", new PriceBook.Entry(900_000, 900_000, 900_000, LootItem.Market.AH, "Week", now), 50);
        });
        command(context, "mock chest M7 RECOMBOBULATOR_3000 WITHER_HELMET");
        expectPanel(context, "Odd price: Wither Helmet's lowest BIN is 18.00M, but it sells for 900.0K");
        shot(context, "odd-price");
        context.runOnClient(mc -> {
            TycheClient.book().noAverage("WITHER_HELMET", System.currentTimeMillis());
            TycheClient.book().putAh("WITHER_HELMET", real, null, System.currentTimeMillis());
        });
    }

    /** Off by default, and with it on every number behind the verdict has a line. */
    private static void breakdown(ClientGameTestContext context) {
        command(context, "mock chest M7 RECOMBOBULATOR_3000 WITHER_HELMET");
        waitForPrices(context);
        for (String line : List.of("Floor: ", "Opening cost", "Average fresh chest", "Kismet: ")) expectPanelWithout(context, line);
        command(context, "tyche set panelDetails true");
        command(context, "mock chest M7 RECOMBOBULATOR_3000 WITHER_HELMET");
        for (String line : List.of("Floor: M7 (from ", "Recombobulator 3000: ", "This chest (Bazaar, ", "Rerolling", "Wither Helmet: ",
                "Essence and shards: ", "Opening cost: -", "Average fresh chest: ", "(insta-buy)")) expectPanel(context, line);
        // An auction item counts at its lowest BIN, or at the median when nobody lists it, and which one that is today depends on the market.
        List<String> lines = panel(context);
        if (lines.stream().noneMatch(l -> l.startsWith("Wither Helmet: ") && (l.contains("(lowest BIN, ") || l.contains("(7-day sold median, ")))) {
            throw new AssertionError("The helmet's price doesn't say where it is from: " + lines);
        }
        shot(context, "breakdown-m7");
        oddPrice(context);
        // A rolled Mandible would prove that it is unlocked.
        command(context, "tyche kuudra mandible no");
        command(context, "mock kuudra Infernal AURORA_BOOTS WHEEL_OF_FATE");
        for (String line : List.of("Tier: Infernal (from the key)", "Guaranteed drops: ", "(calculated)", "Free Chest: ", "Kuudra Mandible: not counted", "Average fresh chest: ")) expectPanel(context, line);
        shot(context, "breakdown-kuudra");
        command(context, "mock kuudra Infernal AURORA_BOOTS KUUDRA_MANDIBLE");
        expectPanel(context, "Kuudra Mandible: counted");
        mandibleQuestion(context);
        command(context, "tyche kuudra key INFERNAL 1m");
        command(context, "mock kuudra Infernal");
        expectPanel(context, "Key: -1.00M (your price)");
        command(context, "tyche kuudra key INFERNAL default");
        command(context, "mock emissary");
        shot(context, "emissary");
        // The next menu replaces the shop, which is when its prices are kept.
        command(context, "mock kuudra Infernal");
        expectPanel(context, "(calculated)");
        Double coins = context.computeOnClient(mc -> TycheClient.settings().kuudraShopCoins.get("INFERNAL"));
        if (coins == null || coins != 2_328_000) throw new AssertionError("The Emissary's Infernal key was read as " + coins);
        // 1080p at the automatic GUI scale.
        context.getInput().resizeWindow(960, 540);
        context.waitTicks(5);
        command(context, "mock chest M7 RECOMBOBULATOR_3000 WITHER_HELMET");
        expectPanel(context, "Opening cost: -");
        shot(context, "breakdown-small");
        context.getInput().resizeWindow(1280, 720);
        context.waitTicks(5);
        command(context, "tyche set panelDetails false");
    }

    /**
     * A drop without a price would make its chest look worthless. While the price is on its way there is no verdict, and
     * when it can't be had the panel says so. The sword is F4's and M4's. This comes
     * before anything opens one of those floors at Croesus, where the menu loads the price of whatever rolled.
     */
    private static void priceOfADrop(ClientGameTestContext context) {
        ServerSocket silent;
        try {
            silent = new ServerSocket(0, 50, InetAddress.getLoopbackAddress());
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        waitForAuctions(context);
        String url = context.computeOnClient(mc -> {
            String old = TycheClient.settings().coflBaseUrl;
            // Never answers, so a lookup lasts until its timeout.
            TycheClient.settings().coflBaseUrl = "http://127.0.0.1:" + silent.getLocalPort();
            return old;
        });
        // At the end of a run only the chests opened here are known, not what else Croesus would list.
        close(context);
        command(context, "mock run F4");
        command(context, "mock reward F4 SPIRIT_SWORD");
        context.waitTicks(10);
        List<String> lines = panel(context);
        LOG.info("PANEL {}", lines);
        if (!lines.equals(List.of("Waiting for the price of Spirit Sword..."))) throw new AssertionError("Not waiting for the sword: " + lines);
        // The run's other chests wait too, or the wrong one could be picked.
        command(context, "mock reward F4 WOOD ENCHANTMENT_INFINITE_QUIVER_6");
        context.waitTicks(10);
        List<String> wood = panel(context);
        LOG.info("PANEL {}", wood);
        if (!wood.equals(lines)) throw new AssertionError("The Wood chest isn't waiting for the sword: " + wood);
        command(context, "mock reward F4 SPIRIT_SWORD");
        context.runOnClient(mc -> TycheClient.settings().coflBaseUrl = "http://127.0.0.1:9");
        for (int i = 0; i < 60 && panel(context).stream().anyMatch(l -> l.contains("Waiting")); i++) context.waitTicks(20);
        // It could be worth more than any reroll brings, so not even a free Kismet makes this a KISMET.
        kismetPrice(context, -1e12);
        expectPanel(context, "No verdict: no price for Spirit Sword");
        expectPanelWithout(context, "KISMET");
        shot(context, "no-verdict");
        // Never blocks on that.
        kismetPrice(context, 1e12);
        expectPanel(context, "No price, counted as 0: Spirit Sword");
        expectHeadline(context, "DON'T KISMET");
        // The run's other chest makes coins, but the sword could be worth more. It says so in place of OPEN.
        command(context, "tyche price FUMING_POTATO_BOOK 1000m");
        command(context, "mock reward F4 EMERALD FUMING_POTATO_BOOK");
        context.waitTicks(20);
        expectPanel(context, "Profit: +");
        expectHeadline(context, "DON'T KISMET");
        expectPanel(context, "chest holds loot without a price");
        shot(context, "other-chest-without-a-price");
        command(context, "tyche price FUMING_POTATO_BOOK clear");
        command(context, "mock reward F4 SPIRIT_SWORD");
        expectPanel(context, "No price, counted as 0: Spirit Sword");
        clickFeather(context);
        expectPanel(context, "ALREADY REROLLED");
        kismetPrice(context, null);
        context.runOnClient(mc -> TycheClient.settings().coflBaseUrl = url);
        try {
            silent.close();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        command(context, "tyche refresh");
        context.getInput().setCursorPos(2, 2);
    }

    /** Titles that aren't quite right, contents that come late, and menus that are none of the mod's business. */
    private static void detection(ClientGameTestContext context) {
        // A new run, whose reroll isn't used yet. With the rerolled chest still open it would count as used again.
        close(context);
        command(context, "mock run F6");
        command(context, "tyche floor F6");
        command(context, "mock late");
        context.waitTicks(10);
        expectNothing(context);
        command(context, "mock late");
        expectPanel(context, "Profit: ");
        expectLastChest(context, "F6 Bedrock Chest (set with /tyche floor): Recombobulator 3000 ");
        expectPanel(context, "Floor set to F6 by you: /tyche floor auto");
        // The mock chest costs the full price, whoever is mayor.
        command(context, "tyche set paulDiscount ON");
        expectPanel(context, "Mayor Paul's discount is set to On, but this chest hasn't got it");
        shot(context, "wrong-discount");
        clickWarning(context, "paulDiscount", "paulDiscount:ON");
        command(context, "tyche set paulDiscount AUTO");
        for (String title : List.of("Bedrock Chest", "&8&lBedrock", "Dungeon Reward - Bedrock")) {
            command(context, "mock title " + title);
            expectPanel(context, "Profit: ");
        }
        command(context, "mock title Something Else");
        expectPanel(context, "Couldn't tell which reward chest this is.");
        expectPanelWithout(context, "KISMET");
        // Straight from a chest with a panel to menus without one.
        for (String other : List.of("mock title Free Chest", "mock storage", "mock")) {
            command(context, "mock reward F6");
            expectPanel(context, "Profit: ");
            command(context, other);
            context.waitTicks(10);
            expectNothing(context);
        }
        close(context);
        context.runOnClient(mc -> mc.gui.setScreen(new InventoryScreen(mc.player)));
        context.waitTicks(10);
        expectNothing(context);
        context.runOnClient(mc -> mc.gui.setScreen(null));

        command(context, "mock reward F6 RECOMBOBULATOR_3000");
        expectPanel(context, "Profit: ");
        close(context);
        LINES.clear();
        CHAT.clear();
        debug(context);
        for (String line : List.of("Title: \"Bedrock\"", "54 of them the chest's", "Detected: Bedrock (SUPPORTED)", "Chest panel: on, shown",
                "Floor: F6, manual", "Verdict: ", "Paul's chest discount: off, from a chest's cost", "Average fresh chest: ", "Recombobulator 3000 [RECOMBOBULATOR_3000]")) expectReport(context, line);
        command(context, "tyche floor auto");
        command(context, "mock storage");
        close(context);
        debug(context);
        expectReport(context, "Detected: no supported chest (OTHER), because the title fits, but it has none of a reward chest's buttons");
        expectReport(context, "Chest panel: on, not shown");
    }

    private static void debug(ClientGameTestContext context) {
        context.waitTicks(4);
        command(context, "tyche debug");
        LOG.info("DEBUG {}", report(context));
    }

    private static List<String> report(ClientGameTestContext context) {
        return context.computeOnClient(mc -> {
            try {
                Method last = Class.forName("dev.lokaa.tyche.client.DebugReport").getDeclaredMethod("last");
                last.setAccessible(true);
                List<String> out = new ArrayList<>();
                for (Object line : (List<?>) last.invoke(null)) out.add((String) line);
                return out;
            } catch (ReflectiveOperationException e) {
                throw new AssertionError("DebugReport changed, update RunThrough", e);
            }
        });
    }

    private static void expectReport(ClientGameTestContext context, String text) {
        List<String> lines = report(context);
        if (lines.stream().noneMatch(l -> l.contains(text))) throw new AssertionError("No \"" + text + "\" in the report: " + lines);
    }

    /** No panel, and no click or scroll kept from the menu wherever it lands. */
    private static void expectNothing(ClientGameTestContext context) {
        List<String> lines = panel(context);
        if (!lines.isEmpty()) throw new AssertionError("A panel where there should be none: " + lines);
        context.runOnClient(mc -> {
            for (int x = 0; x < mc.gui.screen().width; x += 5) {
                for (int y = 0; y < mc.gui.screen().height; y += 5) {
                    if (Overlay.onClick(x, y, 0) || Overlay.onScroll(x, y, 1)) throw new AssertionError("Took a click at " + x + ", " + y);
                }
            }
        });
    }

    /** The first Infernal chest asks once it is closed, and only until there is an answer. */
    private static void mandibleQuestion(ClientGameTestContext context) {
        if (!context.computeOnClient(mc -> TycheClient.settings().kuudraMandible)) throw new AssertionError("A Mandible in the chest proved nothing");
        neverAsked(context);
        judgedInfernal(context);
        CHAT.clear();
        close(context);
        expectChat("[TY] Kuudra Mandible unlocked? [Yes] [No]");
        shot(context, "mandible-question");
        CHAT.clear();
        judgedInfernal(context);
        close(context);
        if (CHAT.stream().anyMatch(l -> l.contains("Mandible"))) throw new AssertionError("Asked twice: " + CHAT);
        command(context, "tyche setup status");
        shot(context, "mandible-status");
        for (boolean yes : new boolean[]{true, false}) {
            neverAsked(context);
            judgedInfernal(context);
            CHAT.clear();
            close(context);
            // Otherwise the click would go to the question of the time before.
            expectChat("[TY] Kuudra Mandible unlocked? [Yes] [No]");
            clickChat(context, "[TY] Kuudra Mandible unlocked?", yes ? "[Yes]" : "[No]");
            close(context);
            if (context.computeOnClient(mc -> TycheClient.settings().mandibleUnknown() || TycheClient.settings().kuudraMandible != yes)) {
                throw new AssertionError("The answer " + (yes ? "yes" : "no") + " wasn't kept");
            }
        }
    }

    /** Opens an Infernal chest and waits until the panel judged it. While the machine is busy, that takes longer than a command does. */
    private static void judgedInfernal(ClientGameTestContext context) {
        context.runOnClient(mc -> hide(Overlay.class, "cached", List.of()));
        command(context, "mock kuudra Infernal AURORA_BOOTS WHEEL_OF_FATE");
        for (int i = 0; i < SLOW_TICKS && panel(context).stream().noneMatch(l -> l.startsWith("Profit: ")); i++) context.waitTicks(1);
        expectPanel(context, "Profit: ");
    }

    private static void neverAsked(ClientGameTestContext context) {
        // An Infernal chest that is still open would ask as soon as the next one opens.
        close(context);
        context.runOnClient(mc -> {
            TycheClient.settings().kuudraMandible = false;
            TycheClient.settings().boosts.mandible = null;
            try {
                hide(Class.forName("dev.lokaa.tyche.client.MandibleQuestion"), "asked", false);
            } catch (ClassNotFoundException e) {
                throw new AssertionError(e);
            }
        });
    }

    /** M5 has no guaranteed shard, so without essence nothing guaranteed is left to count. */
    private static void essence(ClientGameTestContext context) {
        command(context, "mock chest M5 RECOMBOBULATOR_3000");
        for (boolean count : new boolean[]{false, true}) {
            command(context, "tyche set countEssence " + count);
            expectPanel(context, "Profit: ");
            String last = lastChest(context);
            if (last.contains("guaranteed drops") != count) throw new AssertionError("countEssence " + count + ", but: " + last);
        }
    }

    /** With every auction price in, the average Infernal chest has to be worth a believable amount. */
    private static void infernalValue(ClientGameTestContext context) {
        waitForAuctions(context);
        context.runOnClient(mc -> {
            int pending = TycheClient.prices().ahPending();
            KuudraTables.Tier tier = KuudraTables.tier("INFERNAL");
            for (KuudraTables.SlotItem it : tier.slot1()) {
                PriceBook.Entry e = TycheClient.book().get(it.tag());
                LOG.info("INFERNAL {} {}", it.tag(), e == null ? "no price" : Math.round(e.sellOffer()));
            }
            double ev = KuudraCalculator.evaluate(tier, TycheClient.settings(), TycheClient.book(),
                    new ChestReading("Paid Chest", List.of(), null, false, true, false, false, List.of())).rerollEv();
            LOG.info("INFERNAL fresh chest {}, {} prices pending", Math.round(ev), pending);
            if (ev <= 0 || ev > 40_000_000) throw new AssertionError("A fresh Infernal chest is worth " + ev);
        });
        expectPanel(context, "Profit: ");
        shot(context, "kuudra-infernal-priced");
    }

    /** Hovers the feather with the panel under its tooltip, then drags the panel with the left button held. */
    private static void tooltipAndDrag(ClientGameTestContext context) {
        int gui = 2;
        double[] feather = feather(context);
        int x = context.computeOnClient(mc -> overlayInt("lastX")), y = context.computeOnClient(mc -> overlayInt("lastY"));
        // Without the button held, a click leaves the panel where it is.
        context.getInput().setCursorPos((x + 10) * gui, (y + 10) * gui);
        context.waitTicks(2);
        context.getInput().pressMouse(InputConstants.MOUSE_BUTTON_LEFT);
        context.waitTicks(2);
        context.getInput().setCursorPos((x + 40) * gui, (y + 50) * gui);
        context.waitTicks(2);
        expectAt(context, x, y);
        if (context.computeOnClient(mc -> TycheClient.settings().overlayPosition) != Settings.OverlayPosition.RIGHT) {
            throw new AssertionError("A click without moving changed the panel's position setting");
        }
        // The right button doesn't move it either.
        context.getInput().setCursorPos((x + 10) * gui, (y + 10) * gui);
        context.getInput().holdMouse(InputConstants.MOUSE_BUTTON_RIGHT);
        context.waitTicks(2);
        context.getInput().setCursorPos((x + 20) * gui, (y + 20) * gui);
        context.waitTicks(2);
        context.getInput().releaseMouse(InputConstants.MOUSE_BUTTON_RIGHT);
        expectAt(context, x, y);
        // Held, it follows the mouse and stays where it is let go.
        context.getInput().setCursorPos((x + 10) * gui, (y + 10) * gui);
        context.waitTicks(2);
        context.getInput().holdMouse(InputConstants.MOUSE_BUTTON_LEFT);
        context.waitTicks(2);
        context.getInput().setCursorPos((x + 10) * gui, (y + 90) * gui);
        context.waitTicks(2);
        expectAt(context, x, y + 80);
        context.getInput().releaseMouse(InputConstants.MOUSE_BUTTON_LEFT);
        context.waitTicks(2);
        context.getInput().setCursorPos(feather[0] * gui, feather[1] * gui);
        context.waitTicks(4);
        expectAt(context, x, y + 80);
        shot(context, "feather-tooltip");
        context.runOnClient(mc -> {
            TycheClient.settings().overlayPosition = Settings.OverlayPosition.RIGHT;
            TycheClient.saveSettings();
        });
        context.getInput().setCursorPos(2, 2);
    }

    /** The middle of the reroll feather, in GUI pixels. */
    private static double[] feather(ClientGameTestContext context) {
        return slot(context, "Reroll Chest");
    }

    /** The middle of the menu item with this name. */
    private static double[] slot(ClientGameTestContext context, String name) {
        return context.computeOnClient(mc -> {
            AbstractContainerScreen<?> screen = (AbstractContainerScreen<?>) mc.gui.screen();
            int rows = (screen.getMenu().slots.size() - 36) / 9;
            for (int i = 0; i < rows * 9; i++) {
                var slot = screen.getMenu().slots.get(i);
                if (!slot.getItem().getHoverName().getString().equals(name)) continue;
                return new double[]{(screen.width - 176) / 2.0 + slot.x + 8, (screen.height - 114 - rows * 18) / 2.0 + slot.y + 8};
            }
            throw new AssertionError("No " + name);
        });
    }

    /** The feather only works on DON'T KISMET with the key held. Uses the real mouse and keyboard. */
    private static void blockedRerolls(ClientGameTestContext context) {
        // A Kismet nobody could afford, then one that pays you, so the verdict is known.
        kismetPrice(context, 1e12);
        for (String chest : List.of("chest M7 NECRON_HANDLE", "chest F6 OBSIDIAN RECOMBOBULATOR_3000", "kuudra Basic", "kuudra Burning", "kuudra Fiery", "kuudra Infernal")) {
            command(context, "mock " + chest);
            waitForPrices(context);
            expectNoReroll(context);
            // The dearest drop there is, so no other chest of the run makes more.
            if (chest.contains("NECRON_HANDLE")) expectHeadline(context, "OPEN");
            clickFeather(context);
            expectPanel(context, "Reroll blocked. Hold Left Control to reroll anyway.");
            // The only sign that the block rests on odds without the RNG meter or boosts.
            expectPanel(context, chest.startsWith("chest") ? "For exact odds, run /tyche setup and /tyche rng open " + chest.substring(6, 8) : "For exact odds, run /tyche setup");
            expectPanelWithout(context, "ALREADY REROLLED");
            shot(context, "blocked-" + chest.replace(' ', '-'));
            // Pressing a number key on it would count as a click too.
            context.getInput().pressKey(InputConstants.KEY_1);
            context.waitTicks(6);
            expectPanelWithout(context, "ALREADY REROLLED");
            context.getInput().holdKey(InputConstants.KEY_LCONTROL);
            clickFeather(context);
            context.getInput().releaseKey(InputConstants.KEY_LCONTROL);
            expectNoSecondReroll(context);
            expectPanelWithout(context, "Reroll blocked");
        }

        // With the key held since before the chest opened.
        close(context);
        context.getInput().holdKey(InputConstants.KEY_LCONTROL);
        command(context, "mock chest M7 NECRON_HANDLE");
        waitForPrices(context);
        clickFeather(context);
        context.getInput().releaseKey(InputConstants.KEY_LCONTROL);
        expectNoSecondReroll(context);

        // Turned off.
        context.runOnClient(mc -> TycheClient.settings().blockRerolls = false);
        command(context, "mock chest M7 NECRON_HANDLE");
        waitForPrices(context);
        clickFeather(context);
        expectNoSecondReroll(context);
        context.runOnClient(mc -> TycheClient.settings().blockRerolls = true);

        // Worth it. At the end of a run, where none of the other chests is known.
        kismetPrice(context, -1e12);
        // Left open, the rerolled chest would count as one of the new run.
        close(context);
        command(context, "mock run M7");
        command(context, "mock reward M7 NECRON_HANDLE");
        waitForPrices(context);
        expectHeadline(context, "KISMET");
        clickFeather(context);
        expectNoSecondReroll(context);
        kismetPrice(context, null);
        context.getInput().setCursorPos(2, 2);

        // The key still sprints outside menus.
        close(context);
        context.getInput().holdKey(InputConstants.KEY_LCONTROL);
        context.waitTicks(2);
        if (!context.computeOnClient(mc -> mc.options.keySprint.isDown())) throw new AssertionError("Left Ctrl no longer sprints");
        context.getInput().releaseKey(InputConstants.KEY_LCONTROL);
    }

    static void kismetPrice(ClientGameTestContext context, Double coins) {
        context.runOnClient(mc -> TycheClient.settings().kismetManualPrice = coins);
    }

    /**
     * Runs steps that expect a blocked reroll. The mod rightly blocks nothing on a price it couldn't look up or check, so
     * with live prices they would fail whenever Coflnet doesn't answer. Every drop is priced by hand instead, at its
     * current price where there is one.
     */
    static void withSetPrices(ClientGameTestContext context, Runnable steps) {
        Set<String> tags = new LinkedHashSet<>();
        for (LootTables.Floor floor : LootTables.tables()) {
            for (LootItem it : floor.items()) if (it.market() != LootItem.Market.NONE) tags.add(it.tag());
            tags.addAll(GuaranteedLoot.floor(floor.table()).shards());
        }
        for (KuudraTables.Tier tier : KuudraTables.all().values()) {
            tags.addAll(KuudraCalculator.tags(tier, LootItem.Market.AH, TycheClient.settings()));
            tags.addAll(KuudraCalculator.tags(tier, LootItem.Market.BZ, TycheClient.settings()));
            for (KuudraTables.Guaranteed g : tier.guaranteed()) tags.add(g.tag());
        }
        context.runOnClient(mc -> {
            for (String tag : tags) {
                PriceBook.Entry e = TycheClient.book().get(tag);
                TycheClient.settings().manualPrices.put(tag, e == null ? 1_000_000 : e.sellOffer());
            }
        });
        steps.run();
        context.runOnClient(mc -> TycheClient.settings().manualPrices.keySet().removeAll(tags));
    }

    private static void waitForPrices(ClientGameTestContext context) {
        context.waitTicks(10);
        for (int i = 0; i < 120 && panel(context).stream().anyMatch(l -> l.contains("Loading") || l.contains("Waiting")); i++) context.waitTicks(10);
        LOG.info("PRICES {}", panel(context));
        expectPanelWithout(context, "Loading");
        expectPanelWithout(context, "failed to load");
    }

    /**
     * Lets every auction lookup finish. Needed before Coflnet is cut off, or those still queued for other floors fail and
     * aren't tried again for a minute, which a later step then trips over.
     */
    private static void waitForAuctions(ClientGameTestContext context) {
        for (int i = 0; i < 150 && context.computeOnClient(mc -> TycheClient.prices().ahPending()) > 0; i++) context.waitTicks(20);
    }

    private static void clickFeather(ClientGameTestContext context) {
        mouseClick(context, "Reroll Chest");
    }

    /** Clicks the menu item with this name with the real mouse, so anything that holds clicks back gets its chance. */
    private static void mouseClick(ClientGameTestContext context, String name) {
        double[] at = slot(context, name);
        context.getInput().setCursorPos(at[0] * 2, at[1] * 2);
        context.waitTicks(2);
        context.getInput().pressMouse(InputConstants.MOUSE_BUTTON_LEFT);
        context.waitTicks(6);
    }

    /** Rerolls whatever the verdict is. */
    private static void rerollAnyway(ClientGameTestContext context) {
        context.getInput().holdKey(InputConstants.KEY_LCONTROL);
        click(context, "Reroll Chest");
        context.getInput().releaseKey(InputConstants.KEY_LCONTROL);
    }

    private static void expectHeadline(ClientGameTestContext context, String text) {
        context.waitTicks(10);
        List<String> lines = panel(context);
        if (!lines.get(0).equals(text)) throw new AssertionError("The headline is " + lines.get(0) + ", not " + text);
        expectRerollMark(context);
    }

    /** Neither OPEN nor DON'T KISMET rerolls the chest. A chest that makes coins says OPEN, or else why not. */
    private static void expectNoReroll(ClientGameTestContext context) {
        context.waitTicks(10);
        List<String> lines = panel(context);
        boolean open = lines.get(0).equals("OPEN"), gain = lines.stream().anyMatch(l -> l.startsWith("Profit: +"));
        if (!open && !lines.get(0).equals("DON'T KISMET")) throw new AssertionError("The headline is " + lines.get(0));
        boolean why = lines.stream().anyMatch(l -> l.matches("(Your|The) (\\w+|Free) (chest|Chest) .*(makes|holds) .*|Reroll \\w+ first: .*|No price.*|With every .*|.*prices?.*"));
        if (open ? !gain || lines.stream().anyMatch(l -> l.contains("makes more")) : gain && !why) throw new AssertionError("The wrong headline: " + lines);
    }

    private static void expectAt(ClientGameTestContext context, int x, int y) {
        context.runOnClient(mc -> {
            int px = overlayInt("lastX"), py = overlayInt("lastY");
            if (px != x || py != y) throw new AssertionError("The panel is at " + px + ", " + py + ", not " + x + ", " + y);
        });
    }

    /** A chest can be rerolled once, so after that the panel only says so and what the chest makes. */
    private static void expectNoSecondReroll(ClientGameTestContext context) {
        expectHeadline(context, "ALREADY REROLLED");
        expectPanel(context, "Profit: ");
        for (String text : List.of("Net EV", "eroll any", "eroll under", "Never reroll", "DON'T KISMET", "Already rerolled once.")) {
            expectPanelWithout(context, text);
        }
    }

    /** With the reroll gone, the panel still says what to do with the run's chests. */
    private static void expectWhatToOpen(ClientGameTestContext context) {
        context.waitTicks(10);
        List<String> lines = panel(context);
        if (lines.stream().noneMatch(l -> l.equals("Open this chest") || l.equals("Not worth opening") || l.matches("Open (the Free Chest|\\w+) instead: \\+.*"))) {
            throw new AssertionError("It doesn't say what to open: " + lines);
        }
    }

    private static void expectNoGuess(ClientGameTestContext context) {
        expectPanelWithout(context, "unknown");
    }

    private static void expectPanelWithout(ClientGameTestContext context, String text) {
        List<String> lines = panel(context);
        if (lines.stream().anyMatch(l -> l.contains(text))) throw new AssertionError("\"" + text + "\" is in the panel: " + lines);
    }

    private static String lastChest(ClientGameTestContext context) {
        return context.computeOnClient(mc -> {
            try {
                Field f = Overlay.class.getDeclaredField("lastChest");
                f.setAccessible(true);
                return (String) f.get(null);
            } catch (ReflectiveOperationException e) {
                throw new AssertionError("Overlay changed, update RunThrough", e);
            }
        });
    }

    /** A known floor or tier is not on the panel, only in /tyche status. */
    private static void expectLastChest(ClientGameTestContext context, String start) {
        String last = lastChest(context);
        LOG.info("LAST CHEST {}", last);
        if (last == null || !last.startsWith(start)) throw new AssertionError("Expected " + start + ", but the chest was read as " + last);
    }

    /**
     * While Coflnet can't be reached, the panel has to say that its pick is shaky, and recover on its own. On M3,
     * because its auction prices aren't loaded by any chest opened before. The wait before another try is cut from a
     * minute to 10 seconds here.
     */
    private static void averagesDown(ClientGameTestContext context) {
        waitForAuctions(context);
        long retry = retryAfter(context, 10_000);
        String url = context.computeOnClient(mc -> {
            String old = TycheClient.settings().coflBaseUrl;
            TycheClient.settings().coflBaseUrl = "http://127.0.0.1:9";
            return old;
        });
        command(context, "mock meter M3 100");
        String warning = "failed to load, this may not be the best drop";
        for (int i = 0; i < 40 && panel(context).stream().noneMatch(l -> l.contains(warning)); i++) context.waitTicks(20);
        expectPanel(context, warning);
        shot(context, "rng-prices-failed");
        context.runOnClient(mc -> TycheClient.settings().coflBaseUrl = url);
        // A drop nobody sold this week still needs its current price after the retry, so the warning goes before the wait does.
        String checking = "Checking average prices";
        for (int i = 0; i < 120 && panel(context).stream().anyMatch(l -> l.contains(warning) || l.contains(checking)); i++) context.waitTicks(20);
        expectPanelWithout(context, warning);
        expectPanelWithout(context, checking);
        LOG.info("AVERAGE recovered: {}", panel(context));
        retryAfter(context, retry);
    }

    /** Changes how long the mod waits before it looks up a failed price again, and returns what it was. */
    private static long retryAfter(ClientGameTestContext context, long ms) {
        return context.computeOnClient(mc -> {
            try {
                Field f = PriceFetcher.class.getDeclaredField("retryMs");
                f.setAccessible(true);
                long old = f.getLong(TycheClient.prices());
                f.setLong(TycheClient.prices(), ms);
                return old;
            } catch (ReflectiveOperationException e) {
                throw new AssertionError("PriceFetcher changed, update RunThrough.retryAfter", e);
            }
        });
    }

    /**
     * Waits for the advice on the open meter, then has the average prices of every meter's drops looked up. That takes
     * about a minute, so the play-through goes on meanwhile and {@link #expectAverages} checks them.
     */
    private static List<LootItem> averages(ClientGameTestContext context) {
        for (int i = 0; i < 40 && panel(context).stream().anyMatch(l -> l.contains("Checking average prices")); i++) context.waitTicks(20);
        expectPanelWithout(context, "Checking average prices");
        LOG.info("AVERAGE advice is in: {}", panel(context));
        Map<String, LootItem> byTag = new LinkedHashMap<>();
        for (LootTables.Floor floor : LootTables.all().values()) {
            for (LootItem it : RngMeterAdvisor.drops(floor, new RngMeterState())) byTag.putIfAbsent(it.tag(), it);
        }
        List<LootItem> drops = List.copyOf(byTag.values());
        context.runOnClient(mc -> TycheClient.prices().refreshAverages(TycheClient.settings(), drops, List.of()));
        return drops;
    }

    /** Waits for the real average prices of these drops and compares them with the current ones. */
    private static void expectAverages(ClientGameTestContext context, List<LootItem> drops) {
        GameClock.inRealTime(() -> {
            // Asked again and again, as an open meter does: after averagesDown the lookups rest for a minute, and what was asked for then is dropped.
            for (int i = 0; i < 200 && context.computeOnClient(mc -> {
                TycheClient.prices().refreshAverages(TycheClient.settings(), drops, List.of());
                return TycheClient.prices().averagesLoading(TycheClient.settings(), drops) > 0
                        || drops.stream().filter(it -> TycheClient.book().average(it.tag()) != null).count() < drops.size() * 3 / 4;
            }); i++) context.waitTicks(20);
        });
        context.runOnClient(mc -> {
            PriceBook book = TycheClient.book();
            int found = 0;
            for (LootItem it : drops) {
                PriceBook.Entry week = book.average(it.tag()), now = book.get(it.tag());
                if (week != null) found++;
                LOG.info("AVERAGE {} week {} now {}", it.tag(), week == null ? "none" : week.market() + " "
                        + Math.round(week.sellOffer()) + "/" + Math.round(week.instaSell()),
                        now == null ? "none" : now.market() + " " + Math.round(now.sellOffer()) + "/" + Math.round(now.instaSell()));
            }
            if (found < drops.size() * 3 / 4) throw new AssertionError("Only " + found + " of " + drops.size() + " average prices");
        });
    }

    /** Returns the drops whose average prices are still being looked up. */
    private static List<LootItem> rngMeter(ClientGameTestContext context) {
        command(context, "rng");
        expectScreen(context, "Catacombs RNG Meter");
        expectPanel(context, "RNG meters");
        averagesDown(context);
        command(context, "mock meter M7 30000");
        expectScreen(context, "(1/2) Catacombs (M7) RNG Meter");
        expectPanel(context, "30,000");
        List<LootItem> averages = averages(context);
        oddsNotReady(context);
        // Fixed, so that the real prices of the day don't decide which drop is best.
        command(context, "tyche price NECRON_HANDLE 5b");
        rarestDrops(context);
        click(context, "Necron's Handle");
        context.waitTicks(15);
        expectPanel(context, "KEEP NECRON'S HANDLE");
        if (panel(context).stream().noneMatch(l -> l.matches("Deselect in \\d+ runs"))) {
            throw new AssertionError("Doesn't say when to deselect: " + panel(context));
        }
        expectPanelWithout(context, "Best drops");
        expectPanel(context, "For exact run counts, run /tyche setup");
        shot(context, "rng-m7");
        command(context, "mock meter M7 200000");
        expectPanel(context, "TURN THE METER OFF");
        expectPanel(context, "Click Reset RNG Drop.");
        expectMenuMeter(context, "M7", "deselect it until it's full");
        shot(context, "rng-m7-off");
        close(context);
        CHAT.clear();
        command(context, "mock run M7");
        context.waitTicks(80);
        expectLine("Meter is at \\d+%, deselect for \\d+ runs? \\[Deselect]");
        expectTitle(context, "Deselect meter");
        shot(context, "rng-alert-deselect");
        clickChat(context, "[Deselect]");
        expectScreen(context, "(1/2) Catacombs (M7) RNG Meter");
        // Every further run with the drop still selected says so again, but without another title.
        close(context);
        context.waitTicks(80);
        CHAT.clear();
        command(context, "mock run M7");
        context.waitTicks(80);
        expectLine("Meter is at \\d+%, deselect for \\d+ runs? \\[Deselect]");
        expectTitle(context, "nothing");
        resetDrop(context);
        selectAndClose(context);
        // Fill it with nothing selected: the next run says to claim, and the button opens the same menu.
        command(context, "mock meter M7 900000");
        context.waitTicks(15);
        close(context);
        CHAT.clear();
        command(context, "mock run M7");
        context.waitTicks(80);
        expectLine("Meter is full, select to claim \\[Select]");
        expectTitle(context, "Meter full");
        shot(context, "rng-alert-full");
        clickBesideChat(context);
        expectScreen(context, "(1/2) Catacombs (M7) RNG Meter");
        expectPanel(context, "SELECT NECRON'S HANDLE");
        expectMenuMeter(context, "M7", "full, select Necron's Handle");
        // Unclaimed it is said again after the next run, here in chat alone.
        close(context);
        context.waitTicks(80);
        context.runOnClient(mc -> TycheClient.settings().rngAlerts = false);
        CHAT.clear();
        command(context, "mock run M7");
        context.waitTicks(80);
        expectLine("Meter is full, select to claim \\[Select]");
        expectTitle(context, "nothing");
        context.runOnClient(mc -> TycheClient.settings().rngAlerts = true);
        command(context, "tyche rng open M7");
        rarestDrops(context);
        click(context, "Necron's Handle");
        context.waitTicks(15);
        preferDye(context);
        command(context, "tyche price NECRON_HANDLE clear");
        wrongDrop(context);
        command(context, "tyche rng open F1");
        expectScreen(context, "Catacombs (F1) RNG Meter");
        command(context, "mock meter M7 200305");
        context.waitTicks(15);
        close(context);
        command(context, "rng");
        expectPanel(context, "200,305");
        close(context);
        command(context, "mock run M7 drop");
        context.waitTicks(80);
        // From the chat line alone, outside a dungeon where the mod doesn't listen, and before a menu corrects it.
        claimHandle(context);
        expectMeter(context, "after its drop was claimed", 0);
        command(context, "rng");
        expectPanel(context, "M7: Necron's Handle 0%");
        return averages;
    }

    /** From M7's meter to its second page, which has the rarest drops. */
    private static void rarestDrops(ClientGameTestContext context) {
        click(context, "Next Page");
        expectScreen(context, "(2/2) Catacombs (M7) RNG Meter");
    }

    /** Opens M7's meter and deselects the Handle with the menu's button, from the page that doesn't show it. */
    private static void resetDrop(ClientGameTestContext context) {
        command(context, "tyche rng open M7");
        expectScreen(context, "(1/2) Catacombs (M7) RNG Meter");
        expectPanel(context, "TURN THE METER OFF");
        click(context, "Reset RNG Drop");
        context.waitTicks(15);
        expectPanel(context, "LEAVE THE METER OFF");
        rarestDrops(context);
        context.waitTicks(15);
        expectPanel(context, "LEAVE THE METER OFF");
        click(context, "Previous Page");
        expectScreen(context, "(1/2) Catacombs (M7) RNG Meter");
        context.waitTicks(15);
        expectPanel(context, "LEAVE THE METER OFF");
    }

    /** Selects and resets the Handle, and closes the menu each time before the mod reads it again: the chat lines have to do. */
    private static void selectAndClose(ClientGameTestContext context) {
        for (String button : List.of("Necron's Handle", "Reset RNG Drop")) {
            command(context, "tyche rng open M7");
            expectScreen(context, "(1/2) Catacombs (M7) RNG Meter");
            if (!button.startsWith("Reset")) rarestDrops(context);
            clickNow(context, button);
            close(context);
            context.waitTicks(6);
            String expected = button.startsWith("Reset") ? "NONE" : "NECRON_HANDLE";
            String selected = context.computeOnClient(mc -> TycheClient.meter("M7").selected);
            if (!expected.equals(selected)) throw new AssertionError("After " + button + " and closing the menu, the mod has " + selected);
        }
    }

    /** With the setting on, the dye is the drop to go for although the Handle is priced far above it. */
    private static void preferDye(ClientGameTestContext context) {
        // The other floor's switch changes nothing here.
        command(context, "tyche set preferLividDye true");
        command(context, "mock meter M7 30000");
        expectPanel(context, "KEEP NECRON'S HANDLE");
        command(context, "tyche set preferLividDye false");
        command(context, "tyche set preferNecronDye true");
        expectPanel(context, "DESELECT NECRON'S HANDLE");
        expectPanel(context, "Focus on Necron Dye: select it now.");
        expectMenuMeter(context, "M7", "Go for Necron Dye");
        shot(context, "rng-prefer-dye");
        command(context, "tyche set preferNecronDye false");
        expectPanel(context, "KEEP NECRON'S HANDLE");
    }

    /** Clicks the middle of the screen with the chat open, far from any text. Another click there finds nothing left to press. */
    private static void clickBesideChat(ClientGameTestContext context) {
        context.getInput().pressKey(options -> options.keyChat);
        context.waitTicks(3);
        // While a message is being typed it does nothing.
        context.getInput().typeChars("gg");
        double[] middle = context.computeOnClient(mc -> new double[]{mc.getWindow().getScreenWidth() * 0.75, mc.getWindow().getScreenHeight() * 0.3});
        context.getInput().setCursorPos(middle[0], middle[1]);
        context.waitTicks(2);
        context.getInput().pressMouse(InputConstants.MOUSE_BUTTON_LEFT);
        context.waitTicks(8);
        if (!context.computeOnClient(mc -> mc.gui.screen() instanceof ChatScreen)) throw new AssertionError("A click threw away the message being typed");
        for (int i = 0; i < 2; i++) context.getInput().pressKey(InputConstants.KEY_BACKSPACE);
        context.getInput().pressMouse(InputConstants.MOUSE_BUTTON_LEFT);
        context.waitTicks(8);
    }

    /** With a boost just read, the open meter gives no advice until its odds are worked out. */
    private static void oddsNotReady(ClientGameTestContext context) {
        Integer before = context.computeOnClient(mc -> TycheClient.settings().boosts.bossLuckTier);
        // Put together at once, because the odds are worked out from the first time it asks for them, and can be there before the next.
        List<String> first = context.computeOnClient(mc -> {
            TycheClient.settings().boosts.bossLuckTier = 1;
            try {
                Method rebuild = Overlay.class.getDeclaredMethod("rebuild", AbstractContainerScreen.class, Settings.class);
                rebuild.setAccessible(true);
                rebuild.invoke(null, mc.gui.screen(), TycheClient.settings());
            } catch (ReflectiveOperationException e) {
                throw new AssertionError("Overlay changed, update RunThrough.oddsNotReady", e);
            }
            return ((List<?>) hidden(Overlay.class, null, "cached")).stream().map(line -> ((Component) hidden(line.getClass(), line, "text")).getString()).toList();
        });
        LOG.info("PANEL {}", first);
        if (first.stream().noneMatch(l -> l.contains("Working out the odds..."))) throw new AssertionError("Doesn't say that the odds aren't ready: " + first);
        if (first.stream().anyMatch(l -> l.contains("Deselect from"))) throw new AssertionError("Gives advice before the odds are ready: " + first);
        GameClock.inRealTime(() -> {
            for (int i = 0; i < 120 && panel(context).stream().anyMatch(l -> l.contains("Working out the odds")); i++) context.waitTicks(10);
        });
        expectPanel(context, "Deselect from");
        context.runOnClient(mc -> TycheClient.settings().boosts.bossLuckTier = before);
        context.waitTicks(8);
    }

    /** The RNG Meter page of the mod's own menu says the same as the panel. */
    private static void expectMenuMeter(ClientGameTestContext context, String floor, String todo) {
        String said = "";
        // It is worked out again once a second.
        for (int i = 0; i < 5 && !said.equals(todo); i++) {
            context.waitTicks(10);
            said = context.computeOnClient(mc -> MenuData.meter(RngMeterTable.meter(floor)).todo());
        }
        if (!said.equals(todo)) throw new AssertionError("The menu says \"" + said + "\" about " + floor + ", not \"" + todo + "\"");
    }

    /** With the wrong drop selected, the menu and the chat only say to deselect it and which drop to focus on. */
    private static void wrongDrop(ClientGameTestContext context) {
        command(context, "tyche price RECOMBOBULATOR_3000 50m");
        command(context, "tyche price BONZO_MASK 1m");
        command(context, "mock meter M1 1000");
        click(context, "Bonzo's Mask");
        for (int i = 0; i < 60 && panel(context).stream().noneMatch(l -> l.contains("DESELECT BONZO'S MASK")); i++) context.waitTicks(20);
        expectPanel(context, "DESELECT BONZO'S MASK");
        expectPanel(context, "Focus on Recombobulator 3000: select it now.");
        if (panel(context).stream().anyMatch(l -> l.contains("% of Bonzo's Mask"))) throw new AssertionError("Still guides the mask: " + panel(context));
        expectMenuMeter(context, "M1", "Go for Recombobulator 3000");
        shot(context, "rng-wrong-drop");
        close(context);
        CHAT.clear();
        command(context, "mock run M1");
        context.waitTicks(80);
        expectLine("Deselect Bonzo's Mask, select Recombobulator 3000 \\[Switch]");
        expectTitle(context, "Wrong meter drop");
        // Two drops' names take two lines of chat, which clickChat can't aim at. The button is the same as the others'.
        command(context, "tyche rng open M1");
        expectScreen(context, "Catacombs (M1) RNG Meter");
        click(context, "Recombobulator 3000");
        context.waitTicks(15);
        expectPanel(context, "KEEP RECOMBOBULATOR 3000");
        expectMenuMeter(context, "M1", "the right drop");
        click(context, "Recombobulator 3000");
        context.waitTicks(15);
        command(context, "tyche price RECOMBOBULATOR_3000 clear");
        command(context, "tyche price BONZO_MASK clear");
        close(context);
    }

    /** Every slayer's menu is read, and a quest's chat fills the meter and says when to act. */
    private static void slayerMeters(ClientGameTestContext context) {
        // Fixed, so that nothing has to be looked up that decides which drop is best.
        List<LootItem> all = Slayers.all().stream().flatMap(s -> s.drops().stream().map(Slayers.Drop::sold)).toList();
        context.runOnClient(mc -> {
            var own = TycheClient.settings().manualPrices;
            for (LootItem it : all) own.put(it.tag(), 1000.0);
            own.put("WARDEN_HEART", 200e6);
            own.put("SCYTHE_BLADE", 10e6);
            own.put("ENCHANTMENT_ULTIMATE_THE_ONE_4", 80e6);
            own.put("RUNE_ENCHANT", 40e6);
        });
        command(context, "rng slayer");
        expectScreen(context, "Slayer RNG Meters");
        expectPanel(context, "Open a slayer to see its best drop.");
        expectSlayers(context, "Zombie", "No drop selected", "0 XP stored", "", "Spider: 0 XP, off", "Wolf: 0 XP, off", "Enderman: 0 XP, off", "Vampire: 0 XP, off", "Blaze: 0 XP, off",
                "Open a slayer to see its best drop.");
        shot(context, "rng-slayers-new");
        close(context);
        for (Slayers.Slayer s : Slayers.all()) {
            command(context, "tyche rng open " + s.id().toLowerCase(Locale.ROOT));
            expectScreen(context, s.boss() + " RNG Meter");
            context.waitTicks(15);
            expectPanel(context, s.meter().name() + " RNG meter");
            expectPanel(context, "SELECT ");
            expectPanel(context, "That is a guess until you finish a quest.");
            int offered = context.computeOnClient(mc -> TycheClient.meter(s.id()).offered.size());
            if (offered != s.drops().size()) throw new AssertionError("Read " + offered + " of " + s.drops().size() + " drops of " + s.boss());
            close(context);
        }
        command(context, "rng slayer vampire");
        context.waitTicks(15);
        expectPanel(context, "SELECT THE ONE IV BOOK");
        click(context, "Enchanted Book Bundle"); // the first of the two, which is the wrong one
        context.waitTicks(60);
        expectPanel(context, "DESELECT QUANTUM III BOOK");
        vampirePartAndBurger(context);
        command(context, "rng slayer enderman");
        context.waitTicks(15);
        expectPanel(context, "SELECT ENCHANT RUNE I");
        command(context, "rng slayer zombie");
        context.waitTicks(15);
        expectPanel(context, "SELECT WARDEN HEART");
        shot(context, "rng-slayer");
        click(context, "Scythe Blade");
        context.waitTicks(15);
        expectPanel(context, "DESELECT SCYTHE BLADE");
        expectMenuMeter(context, "ZOMBIE", "Go for Warden Heart");
        shot(context, "rng-slayer-wrong");
        click(context, "Warden Heart");
        context.waitTicks(15);
        expectPanel(context, "KEEP WARDEN HEART");
        close(context);
        CHAT.clear();
        command(context, "mock slayer zombie 5 drop");
        context.waitTicks(120);
        expectSlayer(context, 0, 5, 240);
        // Nothing is said about a meter that is right.
        expectNoLine(".*(Meter is|Deselect|Open your).*");
        command(context, "mock slayer zombie 5");
        context.waitTicks(120);
        // The kit's meters fill 5% faster, as the chat says.
        expectSlayer(context, 1575, 5, 240);
        command(context, "mock slayer zombie stored 2000000");
        context.waitTicks(15);
        expectPanel(context, "TURN THE METER OFF");
        expectPanel(context, "For tier 5 bosses and 240 Magic Find.");
        shot(context, "rng-slayer-off");
        close(context);
        CHAT.clear();
        command(context, "mock slayer zombie 5");
        context.waitTicks(120);
        expectLine("Meter is at \\d+%, deselect for \\d+ bosses \\[Deselect]");
        clickChat(context, "[Deselect]");
        expectScreen(context, "Revenant Horror RNG Meter");
        click(context, "Warden Heart");
        close(context);
        CHAT.clear();
        // What costs progress isn't said after every boss.
        command(context, "mock slayer zombie stored 2600000");
        context.waitTicks(15);
        expectPanel(context, "The meter is full: your next boss guarantees it.");
        close(context);
        command(context, "mock slayer zombie 5");
        context.waitTicks(120);
        expectLine("Meter is full, select to claim \\[Select]");
        CHAT.clear();
        command(context, "mock slayer zombie 5");
        context.waitTicks(120);
        expectNoLine(".*Meter is full.*");
        command(context, "rng slayer");
        expectScreen(context, "Slayer RNG Meters");
        // The one that the quests were of, though nothing is selected there.
        expectPanel(context, "No drop selected");
        expectPanelWithout(context, "Open a slayer");
        shot(context, "rng-slayer-list");
        close(context);
        command(context, "tyche set slayerMeters false");
        for (String menu : List.of("rng slayer", "rng slayer zombie")) {
            command(context, menu);
            context.waitTicks(25);
            if (!panel(context).isEmpty()) throw new AssertionError("A panel without the slayers' advice: " + panel(context));
            shot(context, menu.equals("rng slayer") ? "rng-slayer-list-none" : "rng-slayer-none");
            close(context);
        }
        command(context, "mock slayer zombie stored 2000000");
        context.waitTicks(15);
        click(context, "Warden Heart");
        context.waitTicks(15);
        close(context);
        CHAT.clear();
        // It would say to deselect the drop, as it did above.
        command(context, "mock slayer zombie 5");
        context.waitTicks(120);
        expectNoLine(".*(Meter is|deselect|Open your).*");
        // What the boss gave counts all the same: the kit's meters fill 5% faster.
        expectSlayer(context, 2_001_575, 5, 240);
        command(context, "tyche set slayerMeters true");
        command(context, "rng slayer zombie");
        context.waitTicks(15);
        expectPanel(context, "TURN THE METER OFF");
        // Leaves nothing selected, as before.
        click(context, "Warden Heart");
        context.waitTicks(15);
        close(context);
        command(context, "tyche set preferSlayerDyes zombie,vampire");
        command(context, "rng slayer zombie");
        context.waitTicks(15);
        expectPanel(context, "SELECT MATCHA DYE");
        click(context, "Matcha Dye");
        context.waitTicks(15);
        expectPanel(context, "KEEP MATCHA DYE");
        command(context, "mock slayer zombie stored 24000000");
        context.waitTicks(15);
        expectPanel(context, "TURN THE METER OFF");
        command(context, "tyche set keepDyeSelected true");
        context.waitTicks(15);
        expectPanel(context, "KEEP MATCHA DYE");
        expectPanel(context, "It stays selected until it drops.");
        shot(context, "rng-slayer-kept-dye");
        click(context, "Matcha Dye");
        command(context, "tyche set keepDyeSelected false");
        command(context, "tyche set preferSlayerDyes none");
        command(context, "mock slayer zombie stored 2600000");
        context.waitTicks(15);
        close(context);
        // Tier IV has no Warden Heart.
        command(context, "mock slayer zombie 4");
        context.waitTicks(120);
        expectMenuMeter(context, "ZOMBIE", "full, select Scythe Blade");
        command(context, "tyche");
        context.waitTicks(10);
        close(context);
        context.runOnClient(mc -> all.forEach(it -> TycheClient.settings().manualPrices.remove(it.tag())));
        command(context, "mock sidebar off");
    }

    /** The Vampire's open meter, with the Quantum III book selected: the part counts as the relic it crafts, and a switch goes for the burger. */
    private static void vampirePartAndBurger(ClientGameTestContext context) {
        context.runOnClient(mc -> TycheClient.settings().manualPrices.put("VAMPIRE_DENTIST_RELIC", 200e6));
        context.waitTicks(15);
        expectPanel(context, "Focus on Unfanged Vampire Part");
        click(context, "Unfanged Vampire Part");
        context.waitTicks(60);
        expectPanel(context, "KEEP UNFANGED VAMPIRE PART");
        expectPanel(context, "Counts as the Vampire Dentist Relic it crafts.");
        expectPanel(context, "Not compared: mcgrubber's burger");
        expectMenuMeter(context, "VAMPIRE", "the right drop");
        shot(context, "rng-slayer-vampire-part");
        command(context, "tyche set preferBurger true");
        command(context, "tyche set preferSlayerDyes vampire");
        context.waitTicks(15);
        expectPanel(context, "DESELECT UNFANGED VAMPIRE PART");
        expectPanel(context, "Focus on McGrubber's Burger");
        expectPanelWithout(context, "Not compared");
        click(context, "Unfanged Vampire Part");
        context.waitTicks(60);
        expectPanel(context, "SELECT MCGRUBBER'S BURGER");
        expectMenuMeter(context, "VAMPIRE", "select McGrubber's Burger");
        shot(context, "rng-slayer-burger");
        click(context, "McGrubber's Burger");
        context.waitTicks(60);
        expectPanel(context, "KEEP MCGRUBBER'S BURGER");
        shot(context, "rng-slayer-burger-kept");
        command(context, "tyche set preferBurger false");
        context.waitTicks(15);
        expectPanel(context, "DESELECT MCGRUBBER'S BURGER");
        command(context, "tyche set preferSlayerDyes none");
        context.waitTicks(15);
        // Now the most profit counts, and the burger makes none.
        expectPanel(context, "DESELECT MCGRUBBER'S BURGER");
        expectPanel(context, "Focus on Unfanged Vampire Part");
        shot(context, "rng-slayer-burger-off");
        click(context, "McGrubber's Burger");
        context.waitTicks(60);
        expectPanel(context, "SELECT UNFANGED VAMPIRE PART");
    }

    /** The panel beside the list of slayers, with what Lokaa had in his meters on 2 January 2027. */
    private static void slayerList(ClientGameTestContext context) {
        Map<String, String> selected = new LinkedHashMap<>();
        selected.put("zombie 5355250", "Matcha Dye");
        selected.put("spider 38463", "Shriveled Wasp");
        selected.put("wolf 339638", "Packmaster Shard");
        selected.put("enderman 157250", "Judgement Core");
        selected.put("vampire 820", "McGrubber's Burger");
        selected.put("blaze 2483250", "Flame Dye");
        selected.forEach((meter, drop) -> {
            command(context, "mock slayer " + meter.replace(" ", " stored "));
            expectScreen(context, Slayers.of(meter.substring(0, meter.indexOf(' '))).boss() + " RNG Meter");
            context.waitTicks(10);
            if (!drop.equals(context.computeOnClient(mc -> TycheClient.meter(meter.substring(0, meter.indexOf(' ')).toUpperCase(Locale.ROOT)).selectedName))) click(context, drop);
            context.waitTicks(15);
            close(context);
        });
        // Without any quest so far, the fullest is on top.
        context.runOnClient(mc -> Slayers.all().forEach(s -> TycheClient.meter(s.id()).lastQuest = 0));
        command(context, "rng slayer");
        expectScreen(context, "Slayer RNG Meters");
        context.waitTicks(10);
        expectSlayers(context, "Wolf: Ready", "Packmaster Shard", "", "340K XP stored", "", "Enderman: 23%", "Zombie: 21%", "Spider: 15%", "Blaze: 9%", "Vampire: 9%");
        shot(context, "rng-slayers-none");
        close(context);
        command(context, "mock slayer enderman 4");
        context.waitTicks(120);
        command(context, "mock slayer enderman stored 157250");
        context.waitTicks(10);
        close(context);
        command(context, "rng slayer");
        expectScreen(context, "Slayer RNG Meters");
        context.waitTicks(10);
        expectSlayers(context, "Enderman: 23%", "Judgement Core", "", "157K XP stored, about 509K to go", "", "Wolf: Ready", "Zombie: 21%", "Spider: 15%", "Blaze: 9%", "Vampire: 9%");
        shot(context, "rng-slayers-on");
        close(context);
        // Low tiers fill nothing, but are quests all the same.
        command(context, "mock slayer vampire 1");
        context.waitTicks(120);
        command(context, "rng slayer");
        expectScreen(context, "Slayer RNG Meters");
        context.waitTicks(10);
        expectSlayers(context, "Vampire: 9%", "McGrubber's Burger", "", "820 XP stored, about 8.18K to go", "", "Wolf: Ready", "Enderman: 23%", "Zombie: 21%", "Spider: 15%", "Blaze: 9%");
        command(context, "mock slayer vampire new");
        context.waitTicks(15);
        expectSlayers(context, "Vampire", "Brand New Drop", "820 XP stored", "", "Wolf: Ready", "Enderman: 23%", "Zombie: 21%", "Spider: 15%", "Blaze: 9%");
        shot(context, "rng-slayers-unknown");
        command(context, "mock slayer spider new");
        close(context);
        command(context, "mock slayer wolf 4");
        context.waitTicks(120);
        command(context, "mock slayer wolf stored 339638");
        context.waitTicks(10);
        close(context);
        command(context, "rng slayer");
        expectScreen(context, "Slayer RNG Meters");
        context.waitTicks(10);
        expectSlayers(context, "Wolf: Ready", "Packmaster Shard", "", "340K XP stored", "", "Enderman: 23%", "Zombie: 21%", "Blaze: 9%", "Spider: 38.5K XP", "Vampire: 820 XP");
        shot(context, "rng-slayers-full");
        // Where there is little room, the panel has to shrink and still stay beside the menu.
        context.runOnClient(mc -> mc.options.guiScale().set(3));
        context.waitTicks(10);
        expectPanel(context, "Packmaster Shard");
        expectBesideChest(context);
        expectOnScreen(context);
        shot(context, "rng-slayers-big");
        context.runOnClient(mc -> mc.options.guiScale().set(2));
        // Nor does it grow over the menu or out of the screen for who made it as big as it gets.
        command(context, "tyche set overlayScale 3");
        command(context, "rng slayer");
        expectScreen(context, "Slayer RNG Meters");
        context.waitTicks(10);
        expectPanel(context, "Packmaster Shard");
        expectBesideChest(context);
        expectOnScreen(context);
        shot(context, "rng-slayers-largest");
        command(context, "tyche set overlayScale 1");
        context.waitTicks(10);
        close(context);
        command(context, "mock sidebar off");
    }

    /** All rows of the panel beside the list of slayers, as "Wolf: Ready". */
    private static void expectSlayers(ClientGameTestContext context, String... rows) {
        List<String> panel = context.computeOnClient(mc -> {
            List<String> out = new ArrayList<>();
            for (Object line : (List<?>) hidden(Overlay.class, null, "cached")) {
                String text = ((Component) hidden(line.getClass(), line, "text")).getString();
                String right = hidden(line.getClass(), line, "right") instanceof Component c ? c.getString() : null;
                out.add(right == null ? text : text + ": " + right);
                // Each of the others has a bar as full as its percentage says, and none without one.
                Object meter = hidden(line.getClass(), line, "meter");
                if (meter == null || !hidden(meter.getClass(), meter, "look").toString().equals("REST")) continue;
                float share = (float) hidden(meter.getClass(), meter, "share");
                int pct = right.equals("Ready") ? 100 : right.endsWith("%") ? Integer.parseInt(right.replace("%", "")) : -1;
                if (pct < 0 ? share >= 0 : Math.floor(share * 100 + 1e-4) != pct) throw new AssertionError("The bar of " + text + " at " + right + ": " + share);
            }
            return out;
        });
        LOG.info("SLAYERS {}", panel);
        if (!panel.equals(List.of(rows))) throw new AssertionError("The slayers' meters: " + panel + ", not " + List.of(rows));
        expectBesideChest(context);
    }

    private static void expectSlayer(ClientGameTestContext context, double stored, int tier, int magicFind) {
        context.runOnClient(mc -> {
            RngMeterState st = TycheClient.meter("ZOMBIE");
            if (Math.abs(st.stored - Math.round(stored)) > 1 || st.tier != tier || st.magicFind != magicFind || st.level != 9) {
                throw new AssertionError("The zombie meter: " + st.stored + ", tier " + st.tier + ", Magic Find " + st.magicFind + ", level " + st.level);
            }
        });
    }

    /** Claims the M7 chest with the drop from the meter. */
    private static void claimHandle(ClientGameTestContext context) {
        command(context, "mock reward M7 NECRON_HANDLE");
        expectPanel(context, "Your RNG meter drop is locked in.");
        CHAT.clear();
        click(context, "Open Reward Chest");
        context.waitTicks(10);
        if (CHAT.stream().noneMatch(l -> l.startsWith("RNG METER! Reselected"))) throw new AssertionError("The kit didn't reselect: " + CHAT);
    }

    private static void expectMeter(ClientGameTestContext context, String when, double score) {
        double stored = context.computeOnClient(mc -> TycheClient.meter("M7").stored);
        if (stored != score) throw new AssertionError("The M7 meter is at " + stored + " " + when + ", not " + score);
    }

    /** What the mod notes of a run with the selected drop, and of one without it. */
    private static void runEndSounds(ClientGameTestContext context) {
        close(context);
        CHAT.clear();
        command(context, "tyche set recordRunSounds true");
        context.waitTicks(180); // the last run's sounds are too long ago to count for the next one
        command(context, "mock sidebar F6");
        command(context, "mock run F6");
        context.waitTicks(120);
        String without = noted(context);
        expectNoLine(".* dropped, check your chests");
        // Bosses outside a dungeon talk in the same way, and don't count.
        command(context, "mock meter M7 231600");
        expectPanel(context, "231,600");
        close(context);
        command(context, "mock sidebar off");
        command(context, "mock run M7 drop");
        context.waitTicks(20);
        expectNoLine(".* dropped, check your chests");
        // The menu shows what the unheard drop left, so claiming its chest takes nothing off. The kit's Pity makes 320 of the 305.
        command(context, "rng");
        context.waitTicks(20);
        close(context);
        expectMeter(context, "in the menu after a drop that wasn't heard", 370);
        claimHandle(context);
        expectMeter(context, "after that chest was claimed", 370);
        // Over the 231,550 it needs, and the run's own 305 stay on it too.
        command(context, "mock meter M7 231600");
        expectPanel(context, "231,600");
        close(context);
        CHAT.clear();
        command(context, "mock sidebar M7");
        command(context, "mock run M7 drop");
        context.waitTicks(20);
        expectLine("Necron's Handle dropped, check your chests");
        expectTitle(context, "Necron's Handle");
        shot(context, "drop-alert");
        expectMeter(context, "once the drop was heard", 355);
        context.waitTicks(100);
        expectNoLine(".*Meter is full.*");
        claimHandle(context);
        shot(context, "drop-claimed");
        expectMeter(context, "after the chest was claimed too", 355);
        String with = noted(context);
        LOG.info("SOUNDS {}", with.substring(0, Math.min(1500, with.length())));
        String pling = " minecraft:block.note_block.pling pitch 1.000 volume 1.00 server";
        if (!without.startsWith("F6, ") || without.contains(pling)) throw new AssertionError("Noted for the F6 run: " + without);
        for (String part : List.of(", score 305 (S+)", "Meter: Necron's Handle selected, ", "Reselected line: +", "(RNG Meter locked)", pling)) {
            if (!with.startsWith("M7, ") || !with.contains(part)) throw new AssertionError("No \"" + part + "\" for the M7 run: " + with);
        }
        command(context, "tyche sounds");
        shot(context, "sounds-command");

        // Listening for the drop doesn't need the record.
        command(context, "tyche set recordRunSounds false");
        int runs = noted(context).length();
        CHAT.clear();
        command(context, "mock run M7 drop");
        context.waitTicks(120);
        expectLine("Necron's Handle dropped, check your chests");
        if (noted(context).length() != runs) throw new AssertionError("A run was noted with the record off");
        CHAT.clear();
        command(context, "tyche set rngDropAlert false");
        command(context, "mock run M7 drop");
        context.waitTicks(20);
        expectNoLine(".* dropped, check your chests");
        expectMeter(context, "after a drop without the alert", 0);
        command(context, "tyche set rngDropAlert true");

        // A meter the mod hasn't read.
        String selected = context.computeOnClient(mc -> TycheClient.meter("M7").selected);
        context.runOnClient(mc -> TycheClient.meter("M7").selected = null);
        command(context, "mock run M7 drop");
        context.waitTicks(20);
        expectLine("Your RNG meter drop fell, check your chests");
        context.runOnClient(mc -> TycheClient.meter("M7").selected = selected);
        command(context, "mock sidebar off");
    }

    /** What /tyche sounds copies of the latest run. */
    private static String noted(ClientGameTestContext context) {
        return context.computeOnClient(mc -> SoundWatcher.text()).split("\n\n")[0];
    }

    private static void boosts(ClientGameTestContext context) {
        leavingBoosts(context);
        boostArrivals(context);
        boostButtons(context);
        for (String level : List.of("none", "some", "max")) {
            command(context, "mock boosts " + level);
            int before = LINES.size();
            command(context, "tyche setup");
            context.waitTicks(3);
            expectScreen(context, "Boost Check");
            shot(context, "boosts-start");
            // Only the buttons open a menu, on this screen and on a menu that is read.
            clickAnywhere(context);
            expectScreen(context, "Boost Check");
            boostButton(context, "[Open]", 0);
            expectScreen(context, "(1/2) Accessory Bag");
            waitBoosts(context, "Next Page");
            shot(context, "boosts-accessories-" + level);
            // On Hypixel the accessories can come later than the rest of the bag.
            command(context, "mock arrive late");
            click(context, "Next Page");
            shot(context, "boosts-slow-" + level);
            waitBoosts(context, null);
            if (!level.equals("none") && CHAT.stream().anyMatch(l -> l.contains("no Treasure "))) throw new AssertionError("Read before it was loaded: " + CHAT);
            expectChat("\u2714 Accessory Bag " + (level.equals("max") ? "+3%" : level.equals("some") ? "+2%" : "no Treasure or dye accessory"));
            command(context, "mock arrive at_once");
            shot(context, "boosts-next-" + level);
            clickAnywhere(context);
            expectScreen(context, "(2/2) Accessory Bag");
            boostButton(context, "[Open]", 0);
            expectScreen(context, "(1/2) Attribute Menu");
            if (level.equals("none")) {
                waitBoosts(context, "Advanced Mode");
                click(context, "Advanced Mode");
            }
            nextPage(context);
            waitBoosts(context, null);
            boostButton(context, "[Open]", 0);
            expectScreen(context, "(1/2) Pets");
            nextPage(context);
            waitBoosts(context, null);
            command(context, "tyche set bzTaxPct 1.2");
            expectChat("\u2714 Pets");
            CHAT.clear();
            shot(context, "boosts-call-" + level);
            // No Abiphone, nobody answers, or an answer after three rings. The menu stays open until then.
            command(context, "mock abiphone " + (level.equals("none") ? "off" : level.equals("some") ? "busy" : "on"));
            boostButton(context, "[Call]", 0);
            shot(context, "boosts-calling-" + level);
            clickAnywhere(context);
            expectNoWarp(context);
            if (level.equals("max")) {
                // More than 5 seconds after the call, she is still ringing.
                context.waitTicks(106);
                expectNoWarp(context);
                context.waitTicks(80);
            } else {
                if (level.equals("none")) {
                    expectChat("You can't call elizabeth.");
                    context.waitTicks(70);
                } else {
                    context.waitTicks(160);
                    expectChat("No answer.");
                }
                shot(context, "boosts-no-answer-" + level);
                boostButton(context, "[Warp]", 0);
                expectScreen(context, "nothing");
                expectChat("Hypixel would now warp you to Elizabeth.");
                command(context, "mock abiphone on");
                command(context, "mock community");
            }
            expectScreen(context, "Community Shop");
            context.waitTicks(10);
            shot(context, "boosts-community-" + level);
            click(context, "Account & Profile Upgrades");
            context.waitTicks(10);
            expectBazaarTax(context, level.equals("max") ? 1 : level.equals("some") ? 1.125 : 1.25);
            expectChat("You had typed 1.2%.");
            shot(context, "boosts-last-" + level);
            CHAT.clear();
            throughLevels(context, 0, level.equals("max"));
            context.waitTicks(10);
            expectChat("Boost check done");
            // Asked after the first check that was finished, and never again.
            boolean asked = CHAT.stream().anyMatch(l -> l.contains("Refractive Paint Palette used up?"));
            if (asked != level.equals("none")) throw new AssertionError((asked ? "Asked" : "Didn't ask") + " for the palette after the check of " + level);
            shot(context, "boosts-done-" + level);
            close(context);
            if (level.equals("max")) expectNoGuide(context);
            if (asked) {
                if (context.computeOnClient(mc -> TycheClient.settings().boosts.paintPalette)) throw new AssertionError("No answer counts as yes");
                clickChat(context, "[TY] Refractive Paint Palette used up?", "[Yes]");
                if (!context.computeOnClient(mc -> TycheClient.settings().boosts.paintPalette)) throw new AssertionError("The button in chat did nothing");
            }
            expectOneLineEach(context, List.copyOf(LINES.subList(before, LINES.size())), level.equals("max") ? 0 : 1);
            for (DropBoosts.Source source : DropBoosts.Source.values()) {
                String read = context.computeOnClient(mc -> TycheClient.settings().boosts.describe(source));
                LOG.info("BOOSTS {} {}: {}", level, source, read);
                String expected = switch (source) {
                    case ACCESSORIES -> level.equals("max") ? "+3% chest quality, +5% dye odds" : level.equals("some") ? "+2% chest quality, +4% dye odds"
                            : "no Treasure or dye accessory";
                    case ATTRIBUTES -> level.equals("max") ? "Catacombs Box 10" : level.equals("some") ? "Catacombs Box 5" : "Catacombs Box 0";
                    case PETS -> level.equals("max") ? "+20.0% Crimson Essence" : level.equals("some") ? "+12.0% Crimson Essence" : "no Crimson Essence bonus";
                    case BAZAAR_FLIPPER -> level.equals("max") ? "level 2 (1.0% Bazaar tax)" : level.equals("some") ? "level 1 (1.125% Bazaar tax)" : "level 0 (1.25% Bazaar tax)";
                    case BOSS_LUCK -> level.equals("max") ? "Boss Luck 4 (+10 chest quality), Cooled Forges 5" : level.equals("some") ? "Boss Luck 2 (+3 chest quality), Cooled Forges 3" : "Boss Luck 0 (+0 chest quality), Cooled Forges 0";
                };
                if (!read.startsWith(expected)) throw new AssertionError(source + " read as " + read + ", not " + expected);
            }
        }
        if (!context.computeOnClient(mc -> TycheClient.settings().kuudraMandible)) throw new AssertionError("The Follower Relic in the bag proved nothing");
        levelsWithoutPerk(context);
        // Outside the check the perks are read too, also in Malik's shop.
        command(context, "mock boosts max");
        command(context, "mock shop");
        context.waitTicks(10);
        if (context.computeOnClient(mc -> TycheClient.settings().boosts.bossLuckTier) != 4) throw new AssertionError("Malik's shop wasn't read");
        close(context);
        command(context, "mock boosts some");
        command(context, "sblevels");
        click(context, "Ways to Level Up");
        click(context, "Essence Shop Tasks");
        context.waitTicks(20);
        String perks = context.computeOnClient(mc -> TycheClient.settings().boosts.describe(DropBoosts.Source.BOSS_LUCK));
        if (!perks.equals("Boss Luck 2 (+3 chest quality), Cooled Forges 3")) throw new AssertionError("The unfinished perks were read as " + perks);
        close(context);
        // The shop is read too, but a tax typed by hand stays.
        command(context, "mock boosts some");
        command(context, "mock community");
        click(context, "Account & Profile Upgrades");
        context.waitTicks(10);
        expectBazaarTax(context, 1.125);
        command(context, "tyche set bzTaxPct 1.2");
        command(context, "mock boosts max");
        command(context, "mock community");
        click(context, "Account & Profile Upgrades");
        context.waitTicks(10);
        expectBazaarTax(context, 1.2);
        // The Bazaar itself names the tax, and what is typed stays there too.
        command(context, "mock bazaar 1.125");
        context.waitTicks(10);
        expectBazaarTax(context, 1.2);
        command(context, "tyche set bzTaxPct 1.125");
        for (String tax : List.of("1.25", "1.1", "4")) {
            command(context, "mock bazaar " + tax);
            context.waitTicks(10);
            expectBazaarTax(context, tax.equals("4") ? 1 : tax.equals("1.1") ? 1.125 : 1.25);
        }
        close(context);
        // With everything read, Miracle Chance X included, dyes drop 6% more often, and 7% once the palette is used up.
        for (boolean used : new boolean[]{false, true}) {
            command(context, "tyche setup palette " + (used ? "yes" : "no"));
            double odds = context.computeOnClient(mc -> TycheClient.settings().boosts.dyeOdds());
            if (Math.abs(odds - (used ? 1.07 : 1.06)) > 1e-9) throw new AssertionError("Dyes drop " + odds + " times as often with the palette " + used);
        }
        command(context, "tyche setup status");
        shot(context, "boosts-status");
        command(context, "mock chest M7");
        expectPanel(context, "Profit: ");
        if (panel(context).stream().anyMatch(l -> l.contains("/tyche setup"))) throw new AssertionError("Still asks for the boost check");
        shot(context, "boosts-chest");
        // Another profile has its own.
        for (int profile = 2; profile > 0; profile--) {
            close(context);
            command(context, "mock profile " + profile);
            command(context, "mock chest M7");
            expectPanel(context, "Profit: ");
            boolean asks = panel(context).stream().anyMatch(l -> l.contains("/tyche setup"));
            if (asks != (profile == 2)) throw new AssertionError("Boosts on profile " + profile + ": " + panel(context));
        }
        close(context);
        pity(context);
    }

    /** The chests of a run say when a boost was read wrong, once for each reading. An accessory in the inventory counts like one in the bag. */
    private static void wrongBoost(ClientGameTestContext context) {
        String wrong = "Boost read wrong: ";
        int luck = context.computeOnClient(mc -> TycheClient.settings().boosts.bossLuckTier);
        command(context, "mock boosts none");
        expectTreasure(context, 0);
        context.runOnClient(mc -> TycheClient.settings().boosts.bossLuckTier = 4);
        CHAT.clear();
        exactRun(context, "M5 3", "V");
        if (CHAT.stream().anyMatch(l -> l.contains(wrong))) throw new AssertionError("The bag was read after this run, or just before its end: " + CHAT);
        context.runOnClient(mc -> TycheClient.settings().boosts.qualitySince = 0);
        exactRun(context, "M5 3", "V");
        expectChat(wrong + "this run's chests fit a Treasure Artifact, but I have none saved. Open every page of your Accessory Bag. [Open it]");
        shot(context, "boost-read-wrong-croesus");
        close(context);
        shot(context, "boost-read-wrong");
        CHAT.clear();
        exactRun(context, "M7 3", "VII");
        if (CHAT.stream().anyMatch(l -> l.contains(wrong))) throw new AssertionError("Said again for the same reading: " + CHAT);
        // The bag still has none, but the inventory does.
        command(context, "mock carry");
        expectTreasure(context, 3);
        context.runOnClient(mc -> TycheClient.settings().boosts.qualitySince = 0);
        exactRun(context, "M7 3", "VII");
        if (CHAT.stream().anyMatch(l -> l.contains(wrong))) throw new AssertionError("A right boost is doubted: " + CHAT);
        exactRun(context, "M7 1", "VII");
        expectChat(wrong + "this run's chests fit a Treasure Talisman, but I have a Treasure Artifact saved.");
        // As it was, and with nothing in the inventory.
        command(context, "mock kismets 0");
        command(context, "mock boosts max");
        expectTreasure(context, 3);
        context.runOnClient(mc -> TycheClient.settings().boosts.bossLuckTier = luck);
    }

    /** Finishes a run with {@code /mock exact} and opens its menu at Croesus. */
    private static void exactRun(ClientGameTestContext context, String exact, String floor) {
        close(context);
        command(context, "mock exact " + exact);
        command(context, "mock croesus");
        context.waitTicks(8);
        click(context, "Master Mode The Catacombs - Floor " + floor);
        context.waitTicks(10);
    }

    /** Opens both pages of the Accessory Bag and expects this Treasure accessory. */
    private static void expectTreasure(ClientGameTestContext context, int percent) {
        close(context);
        command(context, "accessories");
        context.waitTicks(20);
        click(context, "Next Page");
        context.waitTicks(20);
        int read = context.computeOnClient(mc -> TycheClient.settings().boosts.treasurePct);
        if (read != percent) throw new AssertionError("The Treasure accessory was read as " + read + "%, not " + percent + "%");
        close(context);
    }

    /** Vincent's dyes are worked out, his menu wins over that, and they show where a chest's odds are explained. */
    private static void dyes(ClientGameTestContext context) {
        String workedOut = vincent(context);
        if (workedOut == null) throw new AssertionError("This year's dyes aren't worked out");
        CHAT.clear();
        command(context, "dyes");
        context.waitTicks(10);
        expectScreen(context, "Dyes");
        shot(context, "dyes");
        if (!workedOut.equals(vincent(context))) throw new AssertionError("The kit's menu shows " + vincent(context) + ", the mod worked out " + workedOut);
        command(context, "mock dyes");
        context.waitTicks(10);
        if (!"Tentacle 3x, Livid 2x, Necron 2x".equals(vincent(context))) throw new AssertionError("Read as " + vincent(context));
        close(context);
        command(context, "tyche set panelDetails true");
        command(context, "mock chest M7");
        expectPanel(context, "Necron Dye odds: 2x from Vincent, +7% from your boosts");
        shot(context, "dyes-m7");
        command(context, "mock kuudra Infernal");
        expectPanel(context, "Profit: ");
        expectPanelWithout(context, "Tentacle Dye");
        command(context, "tyche set countTentacleDye true");
        expectPanel(context, "Tentacle Dye odds: 3x from Vincent, +7% from your boosts");
        shot(context, "dyes-kuudra");
        // Its few sales have to be in, because they can cap the price.
        for (int i = 0; i < 120 && context.computeOnClient(mc -> TycheClient.prices().medianLoading(TycheClient.settings(), "TENTACLE_DYE")); i++) context.waitTicks(10);
        expectPanel(context, "Tentacle Dye odds: ");
        // Three in 10,000 chests, less taxes, on top of what a fresh chest is worth. Without a price it adds nothing.
        context.runOnClient(mc -> {
            PriceBook book = TycheClient.book();
            LOG.info("DYE PRICES {}", List.of("TENTACLE_DYE", "DYE_NECRON", "DYE_LIVID").stream().map(tag -> tag + " counts at " + book.unit(tag, TycheClient.settings())
                    + ", " + book.basis(tag, TycheClient.settings()).text + ", now " + book.get(tag) + ", sold " + book.average(tag) + " of "
                    + ((Map<?, ?>) hidden(PriceBook.class, book, "sales")).get(tag) + " sales").toList());
        });
        Double price = context.computeOnClient(mc -> TycheClient.book().unit("TENTACLE_DYE", TycheClient.settings()));
        double added = fresh(context, true) - fresh(context, false);
        LOG.info("DYE ADDS {} to a fresh Infernal chest, at {}", added, price);
        if (price != null && (added < price * 3.21e-4 * 0.9 || added > price * 3.21e-4)) throw new AssertionError("The dye adds " + added + " at a price of " + price);
        command(context, "tyche set countTentacleDye false");
        command(context, "tyche set panelDetails false");
        command(context, "dyes");
        context.waitTicks(10);
        if (!workedOut.equals(vincent(context))) throw new AssertionError("Back to " + vincent(context));
        close(context);
        if (CHAT.stream().anyMatch(l -> l.contains("[TY]") && l.contains("Dye"))) throw new AssertionError("Vincent's menu isn't read in silence: " + CHAT);
    }

    private static String vincent(ClientGameTestContext context) {
        return context.computeOnClient(mc -> TycheClient.settings().vincent.describe(System.currentTimeMillis()));
    }

    /** What the average fresh Infernal chest is worth, with the Tentacle Dye or without it. */
    private static double fresh(ClientGameTestContext context, boolean dye) {
        return context.computeOnClient(mc -> {
            Settings s = TycheClient.settings();
            boolean now = s.countTentacleDye;
            s.countTentacleDye = dye;
            double worth = KuudraCalculator.evaluate(KuudraTables.tier("INFERNAL"), s, TycheClient.book(),
                    new ChestReading("Paid Chest", List.of(), null, false, true, false, false, List.of())).rerollEv();
            s.countTentacleDye = now;
            return worth;
        });
    }

    /** Every way out of the boost check has to end it for good. */
    private static void leavingBoosts(ClientGameTestContext context) {
        // On its first screen.
        startBoosts(context);
        context.getInput().pressKey(InputConstants.KEY_ESCAPE);
        context.waitTicks(5);
        expectStopped(context);

        // With Esc and with the inventory key, on a menu that isn't read yet and on one that is.
        for (int key : new int[] {InputConstants.KEY_ESCAPE, InputConstants.KEY_E}) {
            for (boolean read : new boolean[] {false, true}) {
                startBoosts(context);
                boostButton(context, "[Open]", 0);
                expectScreen(context, "(1/2) Accessory Bag");
                if (read) {
                    nextPage(context);
                    waitBoosts(context, null);
                    expectChat("\u2714 Accessory Bag");
                }
                context.getInput().pressKey(key);
                context.waitTicks(5);
                expectScreen(context, "nothing");
                expectStopped(context);
            }
        }

        expectNoGuide(context);

        // With the menu's own Close button.
        for (boolean read : new boolean[] {false, true}) {
            startBoosts(context);
            boostButton(context, "[Open]", 0);
            expectScreen(context, "(1/2) Accessory Bag");
            if (read) {
                nextPage(context);
                waitBoosts(context, null);
                expectChat("\u2714 Accessory Bag");
            }
            mouseClick(context, "Close");
            context.waitTicks(10);
            expectScreen(context, "nothing");
            expectStopped(context);
        }
        // At any other step, and without a check, the menus of /sblevels are like any other.
        command(context, "sblevels");
        context.waitTicks(10);
        expectNoMark(context);
        close(context);
        startBoosts(context);
        boostButton(context, "[Warp]", 0);
        command(context, "sblevels");
        context.waitTicks(10);
        expectNoMark(context);
        close(context);
        context.waitTicks(10);
        if (CHAT.stream().anyMatch(l -> l.startsWith("[TY] Boost check stopped"))) throw new AssertionError("The level menu ended Elizabeth's step");
        // On the way to the perks, closing a menu ends it like closing any of the check's menus.
        startBoosts(context);
        boostButton(context, "[Open]", 3);
        expectOnTheWay(context, "SkyBlock Leveling", "Ways to Level Up");
        context.getInput().pressKey(InputConstants.KEY_ESCAPE);
        context.waitTicks(5);
        expectScreen(context, "nothing");
        expectStopped(context);

        // While Elizabeth is called.
        command(context, "mock boosts some");
        command(context, "mock abiphone busy");
        startBoosts(context);
        for (String menu : List.of("Accessory Bag", "Attribute Menu", "Pets")) {
            boostButton(context, "[Open]", 0);
            expectScreen(context, "(1/2) " + menu);
            nextPage(context);
            waitBoosts(context, null);
        }
        boostButton(context, "[Call]", 0);
        expectScreen(context, "(2/2) Pets");
        mouseClick(context, "Close");
        context.waitTicks(10);
        expectScreen(context, "nothing");
        expectStopped(context);

        // By opening another boost menu than the next one.
        startBoosts(context);
        boostButton(context, "[Open]", 0);
        expectScreen(context, "(1/2) Accessory Bag");
        context.waitTicks(10);
        command(context, "pets");
        context.waitTicks(10);
        expectStopped(context);
    }

    /** Within how many ticks after its last item a page is read: a full one at the mod's next look, the last one once it stayed the same for a moment. */
    private static final int FULL_PAGE_TICKS = 3, LAST_PAGE_TICKS = 9;

    /** Whichever way a page's items reach the player, it is read as soon as they are there and never before. */
    private static void boostArrivals(ClientGameTestContext context) {
        command(context, "mock boosts some");
        record Case(String arrival, int first) {}
        // How many ticks after it opened the first page is full.
        for (Case c : List.of(new Case("at_once", 0), new Case("late", 2), new Case("pieces", 12), new Case("old", 0), new Case("lag", 12))) {
            command(context, "mock arrive " + c.arrival);
            for (String menu : List.of("Accessory Bag", "Attribute Menu", "Pets")) {
                startBoosts(context);
                context.runOnClient(mc -> forget(TycheClient.settings().boosts));
                boostButtonNow(context, "[Open]", menu.equals("Accessory Bag") ? 0 : menu.equals("Pets") ? 2 : 1);
                PageWait first = waitForPage(context, "(1/2) " + menu);
                String next = menu.equals("Attribute Menu") ? "Advanced Mode" : "Next Page";
                if (!Objects.equals(boostPage(context).clickNext(), next)) throw new AssertionError(c + ": " + menu + " was read as " + boostPage(context));
                clickNow(context, "Next Page");
                PageWait last = waitForPage(context, "(2/2) " + menu);
                LOG.info("BOOST WAIT {}, {}: {} for the first page, {} for the last one", c.arrival, menu, first, last);
                expectAllFound(context, menu, c.arrival);
                if (first.open < c.first - 1) throw new AssertionError(c + ": the first page of the " + menu + " was read too early, " + first);
                if (first.same > FULL_PAGE_TICKS) throw new AssertionError(c + ": the first page of the " + menu + " was read late, " + first);
                if (last.same > LAST_PAGE_TICKS) throw new AssertionError(c + ": the last page of the " + menu + " was read late, " + last);
                context.getInput().pressKey(InputConstants.KEY_ESCAPE);
                context.waitTicks(5);
            }
        }
        // Clicking on before a page is there: it isn't taken for read, and the panel leads back to it.
        for (String arrival : List.of("pieces", "lag")) {
            command(context, "mock arrive " + arrival);
            startBoosts(context);
            context.runOnClient(mc -> forget(TycheClient.settings().boosts));
            boostButtonNow(context, "[Open]", 0);
            for (int i = 0; i < 20 && !(title(context).equals("(1/2) Accessory Bag") && lookedAt(context)); i++) context.waitTicks(1);
            if (boostPage(context) != null) throw new AssertionError("Read before its items came: " + boostPage(context));
            clickNow(context, "Next Page");
            waitForPage(context, "(2/2) Accessory Bag");
            if (!Objects.equals(boostPage(context).clickNext(), "Previous Page")) throw new AssertionError("The page left early isn't asked for: " + boostPage(context));
            if (context.computeOnClient(mc -> TycheClient.settings().boosts.fourLeafClover) != null) throw new AssertionError("The clover counts as missing");
            if (arrival.equals("pieces")) shot(context, "boosts-left-early");
            clickNow(context, "Previous Page");
            waitForPage(context, "(1/2) Accessory Bag");
            expectAllFound(context, "Accessory Bag", arrival);
            context.getInput().pressKey(InputConstants.KEY_ESCAPE);
            context.waitTicks(5);
        }
        command(context, "mock arrive at_once");
    }

    private static void forget(DropBoosts boosts) {
        boosts.treasurePct = null;
        boosts.fourLeafClover = null;
        boosts.catacombsBox = null;
        boosts.pity = null;
        boosts.kuudraPetPct = null;
    }

    private static void expectAllFound(ClientGameTestContext context, String menu, String arrival) {
        context.runOnClient(mc -> {
            DropBoosts b = TycheClient.settings().boosts;
            boolean right = switch (menu) {
                case "Accessory Bag" -> Objects.equals(b.treasurePct, 2) && Objects.equals(b.fourLeafClover, true);
                case "Pets" -> Objects.equals(b.kuudraPetPct, 12.0);
                default -> Objects.equals(b.catacombsBox, 5) && Objects.equals(b.pity, 5);
            };
            if (!right) throw new AssertionError("With items arriving " + arrival + " the " + menu + " was read as " + b.describe(DropBoosts.Source.ACCESSORIES)
                    + "; " + b.describe(DropBoosts.Source.ATTRIBUTES) + "; " + b.describe(DropBoosts.Source.PETS));
        });
    }

    static String title(ClientGameTestContext context) {
        return context.computeOnClient(mc -> mc.gui.screen() == null ? "nothing" : mc.gui.screen().getTitle().getString());
    }

    /** Whether the boost check has seen the open menu yet, which it does when it is first drawn. */
    private static boolean lookedAt(ClientGameTestContext context) {
        return context.computeOnClient(mc -> {
            try {
                return hidden(Class.forName("dev.lokaa.tyche.client.BoostGuide"), null, "lastScreen") == mc.gui.screen();
            } catch (ClassNotFoundException e) {
                throw new AssertionError("BoostGuide is gone, update RunThrough", e);
            }
        });
    }

    /** For how many ticks a menu was open when it was read, and for how many of them nothing in it had changed. */
    private record PageWait(int open, int same) {
        @Override
        public String toString() {
            return open + " ticks after it opened and " + same + " after its last item came";
        }
    }

    /** Waits until this menu is open and read. */
    private static PageWait waitForPage(ClientGameTestContext context, String title) {
        int open = 0, same = 0;
        String shown = null;
        for (int i = 0; i < 80; i++) {
            if (title(context).equals(title)) {
                String now = itemsShown(context);
                if (!now.equals(shown)) same = 0;
                shown = now;
                if (lookedAt(context) && boostPage(context) != null) return new PageWait(open, same);
                open++;
                same++;
            }
            context.waitTicks(1);
        }
        throw new AssertionError(title + " never counts as loaded, " + title(context) + " is open");
    }

    /** The names of all items in the open menu, by slot. */
    private static String itemsShown(ClientGameTestContext context) {
        return context.computeOnClient(mc -> mc.gui.screen() instanceof AbstractContainerScreen<?> screen
                ? screen.getMenu().slots.stream().limit(54).map(slot -> slot.getItem().getHoverName().getString()).toList().toString() : "");
    }

    /** The panel's buttons go to any step from any menu, and a check that was left goes on where it was. */
    private static void boostButtons(ClientGameTestContext context) {
        command(context, "mock abiphone on"); // hangs up, so no ring moves the chat lines to click
        command(context, "mock boosts some");
        startBoosts(context);
        boostButton(context, "[Open]", 2);
        expectScreen(context, "(1/2) Pets");
        waitBoosts(context, "Next Page");
        shot(context, "boosts-jumped");
        nextPage(context);
        waitBoosts(context, null);
        expectChat("\u2714 Pets");
        CHAT.clear();
        throughLevels(context, 2, false);
        expectNoMark(context);
        expectChat("\u2714 Essence Shop Tasks Boss Luck 2, Cooled Forges 3");
        // What was skipped comes last.
        boostButton(context, "[Open]", 0);
        expectScreen(context, "(1/2) Accessory Bag");
        context.waitTicks(10);
        shot(context, "boosts-skipped");
        // Stop leaves the menu open.
        CHAT.clear();
        boostButton(context, "[Stop]", 0);
        expectScreen(context, "(1/2) Accessory Bag");
        mouseClick(context, "Next Page");
        context.waitTicks(10);
        expectScreen(context, "(2/2) Accessory Bag");
        expectStopped(context);
        close(context);
        clickChat(context, "[TY] Boost check stopped at 2/5.", "[Continue]");
        context.waitTicks(5);
        expectScreen(context, "Boost Check");
        shot(context, "boosts-continued");
        boostButton(context, "[Open]", 0);
        expectScreen(context, "(1/2) Accessory Bag");
        context.waitTicks(10);
        CHAT.clear();
        // On to another step before this one is read.
        boostButton(context, "[Open]", 0);
        expectScreen(context, "(1/2) Attribute Menu");
        context.waitTicks(10);
        CHAT.clear();
        boostButton(context, "[Stop]", 0);
        expectStopped(context);

        // While Elizabeth is called: warping at once, or going on until she answers.
        command(context, "mock abiphone busy");
        startBoosts(context);
        boostButton(context, "[Call]", 0);
        expectScreen(context, "Boost Check");
        context.waitTicks(20);
        CHAT.clear();
        boostButton(context, "[Warp]", 0);
        expectScreen(context, "nothing");
        expectChat("Hypixel would now warp you to Elizabeth.");
        lookAt(context, "Elizabeth");
        shot(context, "boosts-elizabeth");
        expectOutlined(context, "Elizabeth");
        // [Warp again] in chat asks again, and stopping the check ends the outline too.
        CHAT.clear();
        clickChat(context, "[TY] Talk to Elizabeth", "[Warp again]");
        expectChat("Hypixel would now warp you to Elizabeth.");
        expectScreen(context, "nothing"); // the warp closes the chat
        command(context, "tyche setup stop");
        expectOutlined(context, null);
        // The real mouse talks to her, and not to who stands beside her.
        startBoosts(context);
        boostButton(context, "[Warp]", 0);
        lookAt(context, "Elizabeth");
        context.waitTicks(10);
        expectOutlined(context, "Elizabeth");
        context.getInput().pressMouse(InputConstants.MOUSE_BUTTON_RIGHT);
        context.waitTicks(10);
        expectScreen(context, "Community Shop");
        expectOutlined(context, null);
        command(context, "tyche setup stop");
        close(context);
        command(context, "mock abiphone on");
        startBoosts(context);
        boostButton(context, "[Call]", 0);
        context.waitTicks(20);
        boostButton(context, "[Open]", 2);
        expectScreen(context, "(1/2) Pets");
        context.waitTicks(180);
        expectScreen(context, "Community Shop");
        if (CHAT.stream().anyMatch(l -> l.startsWith("[TY] Boost check stopped"))) throw new AssertionError("Her answer ended the check");
        CHAT.clear();
        context.getInput().pressKey(InputConstants.KEY_ESCAPE);
        context.waitTicks(5);
        expectStopped(context);
        continueAnywhere(context);
    }

    /**
     * After the check was stopped, a click anywhere in the chat goes on with it, but only once per step and for 5 seconds. Else every stray click
     * would open it again, since stopping it puts a new button in the chat.
     */
    private static void continueAnywhere(ClientGameTestContext context) {
        for (int round = 0; round < 2; round++) {
            startBoosts(context);
            stopWithEscape(context);
            clickBesideChat(context);
            expectScreen(context, "Boost Check");
            stopWithEscape(context);
            expectNothingBesideChat(context);
            // The button itself always works, and doesn't bring the click anywhere back.
            clickChat(context, "[Continue]");
            expectScreen(context, "Boost Check");
            stopWithEscape(context);
            expectNothingBesideChat(context);
        }
        // Once another menu is read, one click anywhere works again.
        clickChat(context, "[Continue]");
        expectScreen(context, "Boost Check");
        boostButton(context, "[Open]", 0);
        expectScreen(context, "(1/2) Accessory Bag");
        nextPage(context);
        waitBoosts(context, null);
        stopWithEscape(context);
        expectChat("Boost check stopped at 1/5.");
        clickBesideChat(context);
        expectScreen(context, "Boost Check");
        stopWithEscape(context);
        expectNothingBesideChat(context);
        // Nor does it work once the time is up.
        startBoosts(context);
        stopWithEscape(context);
        context.waitTicks(5 * 20 + 5);
        expectNothingBesideChat(context);
        clickChat(context, "[Continue]");
        expectScreen(context, "Boost Check");
        stopWithEscape(context);
    }

    private static void stopWithEscape(ClientGameTestContext context) {
        CHAT.clear();
        context.getInput().pressKey(InputConstants.KEY_ESCAPE);
        context.waitTicks(5);
        expectScreen(context, "nothing");
        expectStopped(context);
    }

    /** A click on an empty spot presses no button, so the chat stays open until it is closed here. */
    private static void expectNothingBesideChat(ClientGameTestContext context) {
        clickBesideChat(context);
        if (!context.computeOnClient(mc -> mc.gui.screen() instanceof ChatScreen)) throw new AssertionError("A click beside the chat opened " + title(context));
        context.getInput().pressKey(InputConstants.KEY_ESCAPE);
        context.waitTicks(3);
    }

    /** One of the menus before the perks, with the item that leads there marked and named in the panel. */
    private static void expectOnTheWay(ClientGameTestContext context, String menu, String item) {
        expectScreen(context, menu);
        String marked = marked(context);
        if (!item.equals(marked)) throw new AssertionError("Marked in " + menu + ": " + marked + ", not " + item);
        if (!Objects.equals(boostPage(context), new BoostReader.Page(DropBoosts.Source.BOSS_LUCK, item))) throw new AssertionError("The panel says " + boostPage(context));
    }

    /** The menus of /sblevels name Malik's shop only when what they should have doesn't come. */
    private static void levelsWithoutPerk(ClientGameTestContext context) {
        String hint = "Nothing to read here";
        command(context, "mock abiphone on");
        // The way on comes late: nothing is said until then.
        command(context, "mock arrive late");
        startBoosts(context);
        boostButtonNow(context, "[Open]", 3);
        int early = 0;
        for (int i = 0; i < 40 && !"Ways to Level Up".equals(marked(context)); i++) {
            if (title(context).equals("SkyBlock Leveling") && lookedAt(context)) {
                early++;
                String said = boostPanel(context);
                if (said.contains(hint) || said.contains("Malik")) throw new AssertionError("The panel gave up before the menu was there: " + said);
            }
            context.waitTicks(1);
        }
        if (early < 5) throw new AssertionError("The item wasn't late: only " + early + " ticks without it");
        expectOnTheWay(context, "SkyBlock Leveling", "Ways to Level Up");
        command(context, "mock arrive at_once");
        // The perk has another name: the panel says that there is nothing to read.
        command(context, "mock bossluck hidden");
        startBoosts(context);
        boostButton(context, "[Open]", 3);
        mouseClick(context, "Ways to Level Up");
        context.waitTicks(10);
        mouseClick(context, "Essence Shop Tasks");
        context.waitTicks(30);
        if (!boostPanel(context).contains(hint)) throw new AssertionError("Without the perk the panel says " + boostPanel(context));
        shot(context, "boosts-no-perk");
        command(context, "mock bossluck shown");
        command(context, "tyche setup stop");
        close(context);
    }

    /** All that the boost check's panel says. */
    private static String boostPanel(ClientGameTestContext context) {
        return context.computeOnClient(mc -> {
            try {
                Object panel = hidden(Class.forName("dev.lokaa.tyche.client.BoostGuide"), null, "panel");
                if (panel == null) return "";
                List<String> said = new ArrayList<>();
                for (Object text : (List<?>) hidden(panel.getClass(), panel, "texts")) said.add((String) hidden(text.getClass(), text, "text"));
                return String.join(" ", said);
            } catch (ClassNotFoundException e) {
                throw new AssertionError("BoostGuide is gone, update RunThrough", e);
            }
        });
    }

    /** /sblevels lists the perks of every Essence Shop two marked items on. */
    private static void throughLevels(ClientGameTestContext context, int open, boolean goBack) {
        boostButton(context, "[Open]", open);
        expectOnTheWay(context, "SkyBlock Leveling", "Ways to Level Up");
        shot(context, "boosts-leveling");
        mouseClick(context, "Ways to Level Up");
        context.waitTicks(10);
        expectOnTheWay(context, "Ways to Level Up", "Essence Shop Tasks");
        shot(context, "boosts-ways");
        if (goBack) {
            // Going back is no reason to end the check.
            mouseClick(context, "Go Back");
            context.waitTicks(10);
            expectOnTheWay(context, "SkyBlock Leveling", "Ways to Level Up");
            mouseClick(context, "Ways to Level Up");
            context.waitTicks(10);
        }
        mouseClick(context, "Essence Shop Tasks");
        context.waitTicks(10);
        expectScreen(context, "Tasks \u279c Essence Shop");
    }

    private static void expectNoMark(ClientGameTestContext context) {
        String marked = marked(context);
        if (marked != null) throw new AssertionError(marked + " is marked");
    }

    /** The item with the boost check's outline in the open menu, or null. */
    private static String marked(ClientGameTestContext context) {
        return context.computeOnClient(mc -> {
            try {
                Class<?> guide = Class.forName("dev.lokaa.tyche.client.BoostGuide");
                Slot slot = (Slot) hidden(guide, null, "outlined");
                boolean drawn = (boolean) hidden(guide, null, "guiding") && hidden(guide, null, "lastScreen") == mc.gui.screen();
                return drawn && slot != null ? slot.getItem().getHoverName().getString() : null;
            } catch (ClassNotFoundException e) {
                throw new AssertionError("BoostGuide is gone, update RunThrough", e);
            }
        });
    }

    /** Turns to the NPC with this name, because the steps before may have left the player looking anywhere. */
    private static void lookAt(ClientGameTestContext context, String name) {
        context.waitTicks(10);
        context.runOnClient(mc -> {
            Entity nearest = null;
            // One from an earlier warp can still stand further off.
            for (Entity e : mc.level.entitiesForRendering()) {
                if (e.getCustomName() == null || !e.getCustomName().getString().equals(name)) continue;
                if (nearest == null || e.distanceToSqr(mc.player) < nearest.distanceToSqr(mc.player)) nearest = e;
            }
            if (nearest == null) throw new AssertionError("There is no " + name);
            mc.player.lookAt(EntityAnchorArgument.Anchor.EYES, nearest.position().add(0, 1, 0));
        });
        context.waitTicks(3);
    }

    private static void stand(ClientGameTestContext context, Vec3 at, float yaw) {
        context.runOnClient(mc -> onServer(mc, player -> player.teleportTo(at.x, at.y, at.z)));
        context.waitTicks(4);
        context.runOnClient(mc -> {
            mc.player.setYRot(yaw);
            mc.player.setXRot(10);
        });
        context.waitTicks(3);
    }

    private static void hide(Class<?> type, String field, Object value) {
        try {
            Field f = type.getDeclaredField(field);
            f.setAccessible(true);
            f.set(null, value);
        } catch (ReflectiveOperationException e) {
            throw new AssertionError(type.getSimpleName() + " changed, update RunThrough", e);
        }
    }

    private static void onServer(Minecraft mc, Consumer<ServerPlayer> does) {
        UUID id = mc.player.getUUID();
        var server = mc.getSingleplayerServer();
        server.execute(() -> does.accept(server.getPlayerList().getPlayer(id)));
    }

    /** Whether the character right under this name, and nothing else, is drawn with an outline. Null for nobody. */
    private static void expectOutlined(ClientGameTestContext context, String name) {
        context.runOnClient(mc -> {
            Entity tag = null, outlined = null;
            for (Entity e : mc.level.entitiesForRendering()) {
                if (e.getCustomName() != null && e.getCustomName().getString().equals(name)) tag = e;
                if (mc.getEntityRenderDispatcher().extractEntity(e, 1).outlineColor == 0) continue;
                if (outlined != null) throw new AssertionError("Both " + outlined + " and " + e + " are outlined");
                outlined = e;
            }
            if (name == null ? outlined != null : outlined == null || tag == null || !(outlined instanceof Avatar)
                    || Math.hypot(outlined.getX() - tag.getX(), outlined.getZ() - tag.getZ()) > 0.1) {
                throw new AssertionError("Outlined is " + outlined + ", not " + name);
            }
        });
    }

    /**
     * Clicks the n-th button with this text in the boost check's panel, counted from the top. Finds and clicks it in one step,
     * because the panel changes by the clock while Elizabeth is called, and then its buttons move.
     */
    private static void boostButton(ClientGameTestContext context, String text, int n) {
        boostButtonNow(context, text, n);
        context.waitTicks(10);
    }

    private static void boostButtonNow(ClientGameTestContext context, String text, int n) {
        context.runOnClient(mc -> {
            try {
                Field f = Class.forName("dev.lokaa.tyche.client.BoostGuide").getDeclaredField("panel");
                f.setAccessible(true);
                Method middle = f.getType().getDeclaredMethod("middleOf", String.class, int.class);
                middle.setAccessible(true);
                double[] at = (double[]) middle.invoke(f.get(null), text, n);
                if (at == null) throw new AssertionError("The boost check has no " + text + " number " + n);
                // What the test input's setCursorPos and pressMouse do, which can't be called from here.
                Method move = Arrays.stream(MouseHandler.class.getDeclaredMethods()).filter(m -> m.getName().equals("onMove")).findFirst().orElseThrow();
                Method button = MouseHandler.class.getDeclaredMethod("onButton", long.class, MouseButtonInfo.class, int.class);
                move.setAccessible(true);
                button.setAccessible(true);
                long window = mc.getWindow().handle();
                // Minecraft 26.3 also wants how far the mouse went.
                if (move.getParameterCount() == 5) move.invoke(mc.mouseHandler, window, at[0] * 2, at[1] * 2, 0, 0);
                else move.invoke(mc.mouseHandler, window, at[0] * 2, at[1] * 2);
                MouseButtonInfo left = new MouseButtonInfo(InputConstants.MOUSE_BUTTON_LEFT, 0);
                button.invoke(mc.mouseHandler, window, left, InputConstants.PRESS);
                button.invoke(mc.mouseHandler, window, left, InputConstants.RELEASE);
            } catch (ReflectiveOperationException e) {
                throw new AssertionError("BoostGuide or Minecraft changed, update RunThrough", e);
            }
        });
    }

    private static void startBoosts(ClientGameTestContext context) {
        CHAT.clear();
        command(context, "tyche setup");
        context.waitTicks(3);
        expectScreen(context, "Boost Check");
    }

    private static void expectStopped(ClientGameTestContext context) {
        expectChat("Boost check stopped");
        if (CHAT.stream().filter(l -> l.startsWith("[TY] Boost check stopped")).count() != 1) throw new AssertionError("Said more than once that it stopped");
        context.runOnClient(mc -> {
            try {
                Field guiding = Class.forName("dev.lokaa.tyche.client.BoostGuide").getDeclaredField("guiding");
                guiding.setAccessible(true);
                if (guiding.getBoolean(null)) throw new AssertionError("It says that it stopped, but goes on");
            } catch (ReflectiveOperationException e) {
                throw new AssertionError("BoostGuide changed, update RunThrough", e);
            }
        });
    }

    /** A boost menu read to its last page gets every click, and nothing is said of a next step. */
    private static void expectNoGuide(ClientGameTestContext context) {
        CHAT.clear();
        command(context, "pets");
        context.waitTicks(10);
        nextPage(context);
        waitBoosts(context, null);
        shot(context, "boosts-ended");
        mouseClick(context, "Previous Page");
        expectScreen(context, "(1/2) Pets");
        if (CHAT.stream().anyMatch(l -> l.contains("\u2714") || l.contains("calling"))) throw new AssertionError("The boost check goes on: " + CHAT);
        close(context);
    }

    /** With Pity X a run fills the meter by 10% more than its score. The estimate has to match what the menu then shows. */
    private static void pity(ClientGameTestContext context) {
        command(context, "mock meter M7 10000");
        context.waitTicks(15);
        expectPanelWithout(context, "/tyche setup");
        close(context);
        command(context, "mock run M7 300");
        context.waitTicks(10);
        double estimate = context.computeOnClient(mc -> TycheClient.meter("M7").stored);
        if (Math.abs(estimate - 10_330) > 0.01) throw new AssertionError("The meter is at " + estimate + " after a run, not 10,330");
        command(context, "rng");
        expectPanel(context, "10,330");
        close(context);
    }

    /** The boost check's own messages: a result for each menu, the Bazaar tax and who to talk to after a warp. */
    private static void expectOneLineEach(ClientGameTestContext context, List<Component> said, int warps) {
        List<Component> own = said.stream().filter(l -> l.getString().matches("\\[TY] (Boost check|\u2714 |Talk to |Bazaar tax ).*")).toList();
        // 5 results, the tax, the warp to Elizabeth and the end.
        if (own.size() != 7 + warps) throw new AssertionError("The boost check said " + own.stream().map(Component::getString).toList());
        context.runOnClient(mc -> own.forEach(l -> expectOneLine(mc, l)));
    }

    private static void expectOneLine(Minecraft mc, Component line) {
        if (mc.font.width(line) > 320) throw new AssertionError("Too long for one chat line: " + line.getString());
    }

    private static void expectNoWarp(ClientGameTestContext context) {
        expectScreen(context, "(2/2) Pets");
        if (CHAT.stream().anyMatch(l -> l.contains("warp you"))) throw new AssertionError("Warped while it was ringing");
    }

    private static void expectBazaarTax(ClientGameTestContext context, double expected) {
        double tax = context.computeOnClient(mc -> TycheClient.settings().bzTaxPct);
        if (tax != expected) throw new AssertionError("The Bazaar tax is " + tax + ", not " + expected);
    }

    /** What the open boost menu was read as, or null while it may still be loading. */
    private static BoostReader.Page boostPage(ClientGameTestContext context) {
        return context.computeOnClient(mc -> {
            try {
                return (BoostReader.Page) hidden(Class.forName("dev.lokaa.tyche.client.BoostGuide"), null, "page");
            } catch (ClassNotFoundException e) {
                throw new AssertionError("BoostGuide is gone, update RunThrough", e);
            }
        });
    }

    /** Waits until the open boost menu has loaded, and expects this item to click next, or null when it is read to its end. */
    private static void waitBoosts(ClientGameTestContext context, String next) {
        waitLoaded(context);
        BoostReader.Page page = boostPage(context);
        if (!Objects.equals(page.clickNext(), next)) throw new AssertionError("The boost menu was read as " + page + ", next should be " + next);
    }

    private static void waitLoaded(ClientGameTestContext context) {
        context.waitTicks(3);
        for (int i = 0; i < 60; i++) {
            if (boostPage(context) != null) return;
            context.waitTicks(1);
        }
        throw new AssertionError("The boost menu never counts as loaded");
    }

    /** Turns to the next page of a boost menu once this one has loaded, also when Advanced Mode is suggested instead. */
    private static void nextPage(ClientGameTestContext context) {
        waitLoaded(context);
        click(context, "Next Page");
    }

    /** A real left click in an empty corner of the screen, long enough after the last menu that the guide could open one. */
    private static void clickAnywhere(ClientGameTestContext context) {
        context.waitTicks(22);
        context.getInput().setCursorPos(20, 20);
        context.waitTicks(2);
        context.getInput().pressMouse(InputConstants.MOUSE_BUTTON_LEFT);
        context.waitTicks(10);
    }

    /** Buys and rerolls chests by clicking, and compares what the profit tracker counted. */
    private static void tracker(ClientGameTestContext context) {
        command(context, "gamemode survival"); // for the inventory you have on Hypixel
        sidebar(context, "hub");
        openInventory(context);
        // The chests before this can have been Kuudra's, and the hub keeps to the last.
        if (trackerText(context).startsWith("Kuudra")) trackerButton(context, "Switch");
        trackerButton(context, "[Session]");
        trackerButton(context, "All");
        trackerButton(context, "Reset Session");
        close(context);
        expectTracker(context, "after the reset", 0, 0, 0);
        context.waitTicks(10);
        expectTrackerSays(context, "without a reroll it", "Kismets", false);
        kismetPrice(context, 1_000_000.0);

        // Looking counts nothing, buying does, and opening it again doesn't.
        command(context, "mock enter F6");
        context.waitTicks(25);
        expectShown(context, "before the run ended", false);
        command(context, "mock run F6");
        expectShown(context, "after the run ended", true);
        shot(context, "tracker-after-run");
        command(context, "mock reward F6 RECOMBOBULATOR_3000");
        waitForPrices(context);
        context.waitTicks(40);
        expectTracker(context, "a chest was only looked at", 0, 0, 0);
        expectShown(context, "beside a chest at the end of a run", true);
        shot(context, "tracker-chest");
        close(context);
        expectShown(context, "after the chest was closed", true);
        openInventory(context);
        expectShown(context, "in the inventory after a run", true);
        close(context);
        command(context, "mock reward F6 RECOMBOBULATOR_3000");
        waitForPrices(context);
        click(context, "Open Reward Chest");
        expectTracker(context, "the first chest was bought", 1, 1, 0);
        TrackerStats.Bucket first = tracked(context);
        for (int i = 0; i < 40 && tracked(context).missing > 0; i++) context.waitTicks(10);
        if (tracked(context).missing > 0) throw new AssertionError("No price for " + tracked(context).missing + " things in an F6 Bedrock chest");
        if (tracked(context).loot <= 0 || first.costs <= 0) throw new AssertionError("Loot " + first.loot + ", costs " + first.costs);
        command(context, "mock reopen");
        expectScreen(context, "Bedrock");
        context.waitTicks(10);
        close(context);
        expectTracker(context, "it was opened again", 1, 1, 0);

        // The run's second chest, rerolled first. The feather and the chat both tell of it.
        command(context, "mock reward F6 OBSIDIAN");
        waitForPrices(context);
        rerollAnyway(context);
        expectTracker(context, "the second chest was rerolled", 1, 1, 1);
        if (tracked(context).kismets != 1_000_000) throw new AssertionError("The Kismet counted at " + tracked(context).kismets);
        context.waitTicks(10);
        expectTrackerSays(context, "after a reroll it", "Kismets", true);
        shot(context, "tracker-reroll");
        // Its price was fixed when it was used.
        kismetPrice(context, 5_000_000.0);
        // It is the run's second chest, so it takes a key.
        double before = tracked(context).costs;
        command(context, "tyche price DUNGEON_CHEST_KEY 100m");
        click(context, "Open Reward Chest");
        context.waitTicks(25);
        command(context, "tyche price DUNGEON_CHEST_KEY clear");
        if (tracked(context).costs - before < 100_000_000) throw new AssertionError("No key among the costs, " + before + " to " + tracked(context).costs);
        expectTracker(context, "the second chest was bought", 1, 2, 1);
        TrackerStats.Bucket two = tracked(context);
        if (two.kismets != 1_000_000) throw new AssertionError("The Kismet became " + two.kismets);
        if (Math.abs(two.profit() - (two.loot - two.costs - two.kismets)) > 1) throw new AssertionError("Profit is " + two.profit());

        // What was counted follows how loot is sold, there and back.
        command(context, "tyche set sellMode INSTA_SELL");
        TrackerStats.Bucket insta = tracked(context);
        // Usually less, but more when today's buy orders are above the week's median, which limits a sell offer.
        if (insta.loot <= 0 || insta.loot == two.loot || insta.costs != two.costs || insta.kismets != two.kismets) throw new AssertionError("Insta-sold loot is " + insta.loot + " of " + two.loot);
        context.waitTicks(10);
        expectTrackerSays(context, "insta-selling, it", KismetCalculator.fmtCoins(insta.profit(), true), true);
        shot(context, "tracker-insta-sell");
        command(context, "tyche set sellMode SELL_OFFER");
        if (tracked(context).loot != two.loot) throw new AssertionError("Back on sell offers, the loot is " + tracked(context).loot + " and not " + two.loot);

        // A run without a chest doesn't count, the next one does.
        command(context, "mock enter F6");
        command(context, "mock run F6");
        command(context, "mock reward F6");
        close(context);
        expectTracker(context, "a run ended without a chest", 1, 2, 1);
        command(context, "mock enter F6");
        command(context, "mock run F6");
        command(context, "mock reward F6 WOOD");
        click(context, "Open Reward Chest");
        expectTracker(context, "the next run's Wood chest", 2, 3, 1);
        close(context);
        expectShown(context, "after the chests of a run", true);
        command(context, "mock lobby");
        context.waitFor(mc -> mc.gui.screen() == null); // the new world is loaded
        context.waitTicks(20);
        expectShown(context, "after leaving the lobby", false);
        command(context, "mock sidebar off");
        context.waitTicks(25);

        // Croesus: chests of every kind, all of one run. A reroll counts without buying the chest.
        int chests = 3;
        for (String chest : List.of("Wood", "Gold", "Diamond", "Emerald", "Obsidian", "Bedrock")) {
            command(context, "mock croesus");
            click(context, "Master Mode The Catacombs - Floor VII");
            click(context, chest);
            expectScreen(context, chest);
            context.waitTicks(4);
            click(context, "Open Reward Chest");
            expectTracker(context, chest + " at Croesus", 3, ++chests, 1);
        }
        command(context, "mock croesus");
        click(context, "Master Mode The Catacombs - Floor VII");
        click(context, "Bedrock");
        context.waitTicks(4);
        rerollAnyway(context);
        close(context);
        expectTracker(context, "a reroll at Croesus", 3, 9, 2);

        // Kuudra's chests use the same Kismet line and count for nothing here.
        command(context, "mock kuudra INFERNAL");
        context.waitTicks(4);
        rerollAnyway(context);
        click(context, "Open Reward Chest");
        expectTracker(context, "a Kuudra chest", 3, 9, 2);

        // It counted all that without being shown, except beside the chests.
        expectShown(context, "in the village", false);
        openInventory(context);
        expectShown(context, "in the inventory in the village", false);
        close(context);
        command(context, "mock kuudra INFERNAL");
        context.waitTicks(4);
        hud = Settings.TrackerGame.KUUDRA;
        expectShown(context, "beside a Kuudra chest", true);
        hud = Settings.TrackerGame.DUNGEONS;
        command(context, "mock storage");
        context.waitTicks(4);
        expectShown(context, "beside a player's own chest", false);
        close(context);
        sidebar(context, "F6");
        expectShown(context, "during a run", false);
        openInventory(context);
        expectShown(context, "in the inventory during a run", false);
        close(context);
        sidebar(context, "hub");
        expectShown(context, "in the Dungeon Hub", true);
        command(context, "ty toggle");
        expectShown(context, "after it was turned off", false);
        command(context, "ty toggle");
        expectShown(context, "after it was turned on again", true);
        shot(context, "tracker-hud");
        moveTrackerAtCroesus(context);
        onlyAtChests(context);
        // It moves aside for the chest panel.
        context.runOnClient(mc -> TycheClient.settings().overlayPosition = Settings.OverlayPosition.LEFT);
        command(context, "mock reward F6 RECOMBOBULATOR_3000");
        expectPanel(context, "Profit: ");
        expectShown(context, "beside a chest with the panel on the left", true);
        shot(context, "tracker-panel-left");
        context.runOnClient(mc -> {
            TycheClient.settings().overlayPosition = Settings.OverlayPosition.CUSTOM;
            TycheClient.settings().overlayX = 10;
            TycheClient.settings().overlayY = 60;
        });
        expectShown(context, "beside a chest with the panel in its place", true);
        shot(context, "tracker-panel-over");
        // 1080p at the automatic GUI scale.
        context.getInput().resizeWindow(960, 540);
        context.waitTicks(5);
        expectShown(context, "beside a chest in a small window", true);
        shot(context, "tracker-chest-small");
        context.getInput().resizeWindow(1280, 720);
        context.waitTicks(5);
        rightClickTracker(context);
        context.runOnClient(mc -> TycheClient.settings().overlayPosition = Settings.OverlayPosition.RIGHT);
        // Nowhere but on SkyBlock.
        close(context);
        sidebar(context, "none");
        openInventory(context);
        expectShown(context, "without SkyBlock's sidebar", false);
        close(context);
        sidebar(context, "hub");
        openInventory(context);
        shot(context, "tracker-inventory");
        rightClickTracker(context);
        openInventory(context);
        trackerButton(context, "6");
        expectTracker(context, "F6 alone", 2, 3, 1);
        String places = buttonPlaces(context);
        expectTrackerSays(context, "F6 alone", "Kismets", true);
        trackerButton(context, "M");
        expectTracker(context, "M6 alone", 0, 0, 0);
        // No Kismet was used there, but the buttons stay under the mouse.
        expectTrackerSays(context, "M6 alone", "Kismets", false);
        expectStill(context, "from F6 to M6", places);
        shot(context, "tracker-m6-no-kismet");
        trackerButton(context, "7");
        trackerButton(context, "6");
        expectTracker(context, "M7 alone", 1, 6, 1);
        shot(context, "tracker-m7");
        trackerButton(context, "F");
        expectTracker(context, "F7 alone", 0, 0, 0);
        // Two floors together, and one of them taken away again.
        trackerButton(context, "6");
        expectTracker(context, "F6 and F7", 2, 3, 1);
        trackerButton(context, "6");
        expectTracker(context, "F7 without F6", 0, 0, 0);
        expectStill(context, "without F6", places);
        trackerButton(context, "M");
        trackerButton(context, "1");
        trackerButton(context, "3");
        expectTracker(context, "M1, M3 and M7", 1, 6, 1);
        shot(context, "tracker-m137");
        close(context);
        shot(context, "tracker-m137-hud");
        expectTrackerSays(context, "the tracker while playing", "Dungeons", true);
        // The thin line leaves out what the coins went to and what it covers until a menu is open.
        command(context, "tyche set trackerSlim true");
        context.waitTicks(10);
        expectTrackerSays(context, "the slim bar", "Kismets", false);
        shot(context, "tracker-slim-m137");
        context.runOnClient(mc -> TycheClient.settings().trackerFloor = Settings.ALL_FLOORS);
        context.waitTicks(10);
        expectTrackerSays(context, "the slim bar of all floors", "Dungeons", false);
        shot(context, "tracker-slim");
        openInventory(context);
        context.waitTicks(10);
        expectTrackerSays(context, "the slim bar with the inventory open", "Kismets", true);
        shot(context, "tracker-slim-inventory");
        close(context);
        command(context, "tyche set trackerSlim false");
        context.waitTicks(10);
        expectTrackerSays(context, "the whole tracker", "Kismets", true);
        shot(context, "tracker-hud");
        context.runOnClient(mc -> TycheClient.settings().trackerBackground = 0);
        shot(context, "tracker-no-background");
        context.runOnClient(mc -> TycheClient.settings().trackerBackground = 70);
        openInventory(context);
        trackerButton(context, "All");
        expectTracker(context, "all floors again", 3, 9, 2);
        // One click resets the session, on the arrow or on the words beside it, and Lifetime keeps what it loses.
        resetByItsWords(context);
        expectTracker(context, "the reset", 0, 0, 0);
        trackerButton(context, "[Lifetime]");
        TrackerStats.Bucket life = tracked(context);
        if (life.runs < 3 || life.chests < 9 || life.rerolls < 2) throw new AssertionError("Lifetime lost something: " + counts(life));
        close(context);
        // A chest bought without its contents ever being seen: the profit says that it isn't complete.
        if (trackerText(context).contains("*")) throw new AssertionError("A star without a reason: " + trackerText(context));
        context.runOnClient(mc -> {
            // Another run, because the last one's Bedrock Chest was bought already.
            TrackerWatcher.tracker().croesus();
            TrackerWatcher.tracker().croesusRun("M4");
            TrackerWatcher.tracker().chat("  BEDROCK CHEST REWARDS");
        });
        for (int i = 0; i < 20 && !trackerText(context).contains("*"); i++) context.waitTicks(5);
        String text = trackerText(context);
        if (!text.contains("\n" + tracked(context).profitText()) || !tracked(context).profitText().endsWith("*") || !text.endsWith("* Leaves out 1 thing")) {
            throw new AssertionError("The tracker doesn't say what it leaves out: " + text);
        }
        shot(context, "tracker-leaves-out");
        // The command only asks, and does it with "confirm".
        command(context, "ty tracker reset lifetime");
        if (tracked(context).chests < 9) throw new AssertionError("The command didn't ask before erasing the lifetime statistics");
        command(context, "ty tracker reset lifetime confirm");
        expectTracker(context, "the lifetime reset", 0, 0, 0);
        context.runOnClient(mc -> TrackerWatcher.tracker().resetSession());
        context.runOnClient(mc -> TycheClient.settings().trackerPeriod = Settings.TrackerPeriod.SESSION);
        kismetPrice(context, null);
    }

    /**
     * An evening as it is really played: the RNG meter, the verdict, blocked rerolls, the run's one reroll and the profit
     * tracker all follow the same clicks and chat lines, first at the end of a run and then at Croesus. The boosts were
     * read before this.
     */
    private static void playedTogether(ClientGameTestContext context) {
        String held = "Reroll blocked. Hold Left Control to reroll anyway.";
        sidebar(context, "hub");
        openInventory(context);
        trackerButton(context, "Reset Session");
        close(context);
        command(context, "mock meter F6 1000");
        click(context, "Precursor Eye");
        context.waitTicks(15);
        close(context);
        expectMeterF6(context, 1000);

        // The end of a run. A reroll that is held back uses nothing up and counts nowhere.
        command(context, "mock enter F6");
        context.waitTicks(25);
        command(context, "mock run F6");
        expectMeterF6(context, 1000 + 305 * 1.1); // the boost check left Pity X
        kismetPrice(context, 1e12);
        command(context, "mock reward F6 RECOMBOBULATOR_3000");
        waitForPrices(context);
        expectNoReroll(context);
        expectPanelWithout(context, "For exact odds");
        clickFeather(context);
        expectPanel(context, held);
        expectPanelWithout(context, "ALREADY REROLLED");
        expectTracker(context, "a reroll was blocked", 0, 0, 0);
        kismetPrice(context, 1_000_000.0);
        rerollAnyway(context);
        expectNoSecondReroll(context);
        expectTracker(context, "the block was overridden", 0, 0, 1);
        click(context, "Open Reward Chest");
        expectTracker(context, "the rerolled chest was bought", 1, 1, 1);
        command(context, "mock reward F6 OBSIDIAN");
        waitForPrices(context);
        expectHeadline(context, "REROLL USED");
        clickFeather(context);
        expectPanel(context, held);
        expectTracker(context, "the run's second reroll was blocked", 1, 1, 1);
        // The two panels at 1080p with the automatic GUI scale, where there is the least room.
        context.getInput().resizeWindow(960, 540);
        command(context, "tyche set panelDetails true");
        expectPanel(context, "Opening cost: -");
        shot(context, "together-small");
        command(context, "tyche set panelDetails false");
        context.getInput().resizeWindow(1280, 720);
        context.waitTicks(5);
        click(context, "Open Reward Chest");
        expectTracker(context, "the run's second chest was bought", 1, 2, 1);
        double kismets = tracked(context).kismets;
        if (kismets != 1_000_000) throw new AssertionError("One Kismet of 1M was used, but the tracker counted " + kismets);

        // The next run has its own reroll, and nobody has to use it.
        command(context, "mock enter F6");
        command(context, "mock run F6");
        expectMeterF6(context, 1000 + 2 * 305 * 1.1);
        kismetPrice(context, -1e12);
        command(context, "mock reward F6");
        waitForPrices(context);
        expectHeadline(context, "KISMET");
        expectPanelWithout(context, "REROLL USED");
        close(context);
        command(context, "mock sidebar off");
        context.waitTicks(25);

        // Its first chest is bought at Croesus instead, so that run counts there. Rerolled without Left Control.
        command(context, "mock croesus");
        click(context, "The Catacombs - Floor VI");
        String first = rerollFirst(context);
        click(context, first);
        waitForPrices(context);
        expectHeadline(context, "KISMET");
        clickFeather(context);
        expectNoSecondReroll(context);
        expectTracker(context, "a reroll at Croesus after the run", 1, 2, 2);
        click(context, "Go Back");
        click(context, first.equals("Obsidian") ? "Bedrock" : "Obsidian");
        waitForPrices(context);
        expectHeadline(context, "REROLL USED");
        click(context, "Open Reward Chest");
        expectTracker(context, "a chest bought at Croesus after the run", 2, 3, 2);
        // Chests and rerolls leave the meter alone.
        expectMeterF6(context, 1000 + 2 * 305 * 1.1);
        kismetPrice(context, null);
        context.getInput().setCursorPos(2, 2);
    }

    /** The same chests with armour sold and with it salvaged. The panel beside the chest follows the choice, and the tracker counts what it said. */
    private static void kuudraArmour(ClientGameTestContext context) {
        hud = Settings.TrackerGame.KUUDRA;
        command(context, "mock reset");
        command(context, "tyche kuudra key INFERNAL 2m");
        sidebar(context, "skull");
        command(context, "ty kuudra tracker reset session");
        // A price of the player's own stays the price of a piece, so this one has a live one.
        context.runOnClient(mc -> {
            TycheClient.settings().manualPrices.remove("TERROR_CHESTPLATE");
            TycheClient.settings().boosts.cooledForges = null;
        });
        KuudraTables.SlotItem piece = KuudraTables.tier("INFERNAL").slot1().stream().filter(it -> it.tag().equals("TERROR_CHESTPLATE")).findFirst().orElseThrow();
        // The first ones show no stars, so they count with the 6 that Infernal's usually have.
        int[] salvaged = {0, 227, 272, 308};
        for (int i = 0; i < 4; i++) {
            if (i == 1) command(context, "tyche set kuudraArmour SALVAGE");
            if (i == 2) {
                // Until its level is known the panel says so, and a click leads to the setup that reads it.
                command(context, "mock kuudra INFERNAL TERROR_CHESTPLATE WHEEL_OF_FATE");
                waitForPrices(context);
                expectPanel(context, "Cooled Forges");
                clickWarning(context, "setup", "setup");
                for (int level : new int[]{3, 5}) {
                    command(context, "mock iceshop " + level);
                    context.waitTicks(10);
                    close(context);
                    Integer read = context.computeOnClient(mc -> TycheClient.settings().boosts.cooledForges);
                    if (read == null || read != level) throw new AssertionError("Cooled Forges " + level + " was read as " + read);
                }
            }
            if (i == 3) command(context, "mock stars 7");
            command(context, "mock kuudradown");
            command(context, "mock kuudra INFERNAL TERROR_CHESTPLATE KUUDRA_TENTACLE");
            waitForPrices(context);
            if (i != 1) expectPanelWithout(context, "Cooled Forges");
            shot(context, "kuudra-armour-chest-" + List.of("sold", "salvaged", "forges", "starred").get(i));
            double before = tracked(context).profit();
            // Together, because a price that comes in between the two would change one of them.
            double[] seen = context.computeOnClient(mc -> new double[]{kuudraProfit(mc), inKuudraChest(mc).slot1().value()});
            double panel = seen[0], worth = seen[1],
                    essence = context.computeOnClient(mc -> KismetCalculator.afterTax(TycheClient.book().unit("ESSENCE_CRIMSON", TycheClient.settings()),
                            LootItem.Market.BZ, TycheClient.settings(), TycheClient.book()));
            click(context, "Open Reward Chest");
            context.waitTicks(6);
            // A sold piece waits for what it usually goes for, which can be less than the listing that the panel started with.
            for (int wait = 0; wait < 100 && tracked(context).missing > 0; wait++) context.waitTicks(20);
            double usual = context.computeOnClient(mc -> KuudraCalculator.value(piece, TycheClient.settings(), TycheClient.book()));
            if (i > 0 && Math.abs(worth - salvaged[i] * essence) > 50) throw new AssertionError("The panel counts a piece as " + worth + ", not " + salvaged[i] + " essence");
            double counted = tracked(context).profit() - before, expected = i == 0 ? panel - worth + usual : panel;
            LOG.info("ARMOUR {}: the panel counts the piece at {}, an essence at {} and the chest at {}, the tracker counts {}", i, worth, essence, panel, counted);
            if (worth <= 0 || Math.abs(counted - expected) > 50) throw new AssertionError("Chest " + i + " of " + panel + " counted as " + counted + ", not " + expected);
            if (tracked(context).missing > 0) throw new AssertionError("A claimed piece had no price");
            if (i < 3) shot(context, "kuudra-armour-" + List.of("sold", "salvaged", "forges").get(i));
        }
        shot(context, "kuudra-armour-starred");
        // The setting on the page of the trackers.
        command(context, "tyche kuudra tracker");
        context.waitTicks(20);
        shot(context, "kuudra-armour-setting");
        close(context);
        command(context, "tyche set kuudraArmour SELL");
        command(context, "mock reset");
        hud = Settings.TrackerGame.DUNGEONS;
    }

    /**
     * Kuudra's chests, claimed at the end of a fight, at Vesuvius and at Croesus. The tracker for them counts each once, with its key and
     * Kismet, and the dungeons' one stays as it is.
     */
    /** Deleted loot is taken off again and doubled loot counts twice, a moment after the chest was bought. The essence stays. */
    private static void archfiendHelmet(ClientGameTestContext context) {
        command(context, "tyche price RECOMBOBULATOR_3000 7m");
        for (String what : List.of("delete", "double")) {
            TrackerStats.Bucket before = tracked(context);
            command(context, "mock helmet " + what);
            command(context, "mock enter F6");
            command(context, "mock run F6");
            command(context, "mock reward F6 RECOMBOBULATOR_3000");
            waitForPrices(context);
            click(context, "Open Reward Chest");
            context.waitTicks(50);
            for (int i = 0; i < 40 && tracked(context).missing > before.missing; i++) context.waitTicks(10);
            double loot = tracked(context).loot - before.loot;
            if (what.equals("delete") ? loot > 1_000_000 : loot < 13_000_000) throw new AssertionError("A helmet that would " + what + " left " + loot + " of the loot");
        }
        command(context, "mock helmet off");
        command(context, "tyche price RECOMBOBULATOR_3000 clear");
    }

    /** The button that takes a Wheel of Fate is no loot, and the tracker counts the wheel once it has changed the shard. */
    private static void wheelOfFate(ClientGameTestContext context) {
        command(context, "tyche price WHEEL_OF_FATE 400k");
        // The chest from Lokaa's screenshot, without a wheel in the inventory. The mod once counted the button as a second drop there.
        command(context, "mock nowheel on");
        command(context, "mock kuudradown");
        command(context, "mock kuudra HOT SHARD_MAGMA_SLUG ENCHANTMENT_MANA_VAMPIRE_2");
        waitForPrices(context);
        String hot = context.computeOnClient(mc -> {
            KuudraCalculator.Result r = inKuudraChest(mc);
            return r.slot1().item().tag() + " " + r.slot2().item().tag() + " " + r.extras() + " " + r.unknown();
        });
        if (!hot.equals("SHARD_MAGMA_SLUG ENCHANTMENT_MANA_VAMPIRE_2 [] []")) throw new AssertionError("The Hot chest was read as " + hot);
        shot(context, "kuudra-hot-reroll-shard");
        double none = tracked(context).wheels, loot = tracked(context).loot, profit = kuudraProfit(context);
        click(context, "Reroll Shard");
        context.waitTicks(10);
        if (tracked(context).wheels != none) throw new AssertionError("A wheel that the player doesn't have was counted");
        click(context, "Open Reward Chest");
        context.waitTicks(10);
        double key = context.computeOnClient(mc -> KuudraKey.cost(KuudraTables.tier("HOT"), TycheClient.settings(), TycheClient.book()));
        double added = tracked(context).loot - loot;
        if (Math.abs(added - key - profit) > 1) throw new AssertionError("The tracker counted " + added + " of loot, and the panel said " + (profit + key));
        close(context);
        command(context, "mock nowheel off");
        command(context, "mock kuudradown");
        command(context, "mock kuudra INFERNAL AURORA_BOOTS KUUDRA_TENTACLE");
        waitForPrices(context);
        String extras = context.computeOnClient(mc -> inKuudraChest(mc).extras().toString());
        if (extras.contains("WHEEL_OF_FATE")) throw new AssertionError("The button counts as loot: " + extras);
        double before = tracked(context).wheels;
        shot(context, "kuudra-reroll-shard-before");
        click(context, "Reroll Shard");
        context.waitTicks(10);
        double wheels = tracked(context).wheels - before;
        if (wheels != 400_000) throw new AssertionError("The wheel counted as " + wheels);
        waitForPrices(context);
        shot(context, "kuudra-reroll-shard-after");
        close(context);
        command(context, "tyche price WHEEL_OF_FATE clear");
    }

    private static void kuudraTracker(ClientGameTestContext context) {
        archfiendHelmet(context);
        TrackerStats.Bucket dungeons = tracked(context);
        String before = counts(dungeons) + " " + dungeons.profit();
        hud = Settings.TrackerGame.KUUDRA;
        command(context, "mock reset");
        kismetPrice(context, 1_000_000.0);
        for (String tier : List.of("BASIC", "HOT", "BURNING", "FIERY", "INFERNAL")) command(context, "tyche kuudra key " + tier + " 2m");
        // Dungeon and Kuudra runs share Croesus's 60 places: 14 and 5.
        command(context, "mock croesus");
        context.waitTicks(20);
        expectWidget(context, "19/60");
        close(context);
        command(context, "mock lobby");
        context.waitFor(mc -> mc.gui.screen() == null);
        sidebar(context, "skull");
        openInventory(context);
        expectShown(context, "in the inventory in the Forgotten Skull", true);
        expectSwitch(context);
        expectResetOnlyOnSession(context);
        trackerButton(context, "Reset Session");
        expectTracker(context, "Kuudra's reset", 0, 0, 0);
        shot(context, "kuudra-tracker-inventory");
        close(context);
        expectShown(context, "in the Forgotten Skull", true);

        // A fight. Nothing counts until a chest is claimed, and the feather and the chat tell of one reroll.
        sidebar(context, "kuudra 5");
        expectShown(context, "during a fight", false);
        command(context, "mock kuudradown");
        context.waitTicks(4);
        expectShown(context, "after a fight", true);
        context.waitTicks(10);
        expectWidget(context, "20/60");
        shot(context, "kuudra-tracker-after-fight");
        command(context, "mock kuudra INFERNAL AURORA_BOOTS WHEEL_OF_FATE");
        waitForPrices(context);
        close(context);
        command(context, "mock kuudra INFERNAL AURORA_BOOTS WHEEL_OF_FATE");
        waitForPrices(context);
        expectTracker(context, "a Paid Chest was only looked at", 0, 0, 0);
        expectTrackerFree(context, "beside a Paid Chest");
        shot(context, "kuudra-tracker-chest");
        rerollAnyway(context);
        waitForPrices(context);
        expectTracker(context, "it was rerolled", 0, 0, 1);
        double paid = kuudraProfit(context);
        click(context, "Open Reward Chest");
        expectKuudra(context, "it was claimed", 1, 1, 1, paid - 1_000_000);
        if (tracked(context).costs != 2_000_000 || tracked(context).kismets != 1_000_000) throw new AssertionError("Key " + tracked(context).costs + ", Kismet " + tracked(context).kismets);
        command(context, "mock reopen");
        context.waitTicks(10);
        close(context);
        expectKuudra(context, "it was opened again", 1, 1, 1, paid - 1_000_000);
        context.waitTicks(10);
        expectWidget(context, "19/60");
        // A second fight, whose run Vesuvius then doesn't have.
        command(context, "mock kuudradown");
        context.waitTicks(10);
        expectWidget(context, "20/60");
        command(context, "mock lobby");
        context.waitFor(mc -> mc.gui.screen() == null);
        sidebar(context, "off");
        expectShown(context, "far from Kuudra", false);

        // Vesuvius: two runs of another day. The Free Chest takes no key, and with it the Paid one is gone.
        sidebar(context, "skull");
        command(context, "mock vesuvius");
        context.waitTicks(20);
        // The kit has one Infernal run, which the chest above came from, so his is claimed as well.
        expectWidget(context, "18/60");
        expectTrackerFree(context, "at Vesuvius");
        shot(context, "kuudra-tracker-vesuvius");
        context.runOnClient(mc -> pickSlot(mc, 13));
        context.waitTicks(6);
        expectScreen(context, "Kuudra - Fiery");
        expectTrackerFree(context, "in a Kuudra run's menu");
        click(context, "Free Chest");
        expectScreen(context, "Free Chest");
        context.waitTicks(6);
        double free = context.computeOnClient(mc -> TycheClient.book().unit("ESSENCE_CRIMSON", TycheClient.settings())) * Math.round(KuudraTables.tier("FIERY").freeEssence());
        TrackerStats.Bucket one = tracked(context);
        click(context, "Open Reward Chest");
        expectTracker(context, "a Free Chest was claimed", 2, 2, 1);
        TrackerStats.Bucket two = tracked(context);
        context.waitTicks(10);
        expectWidget(context, "17/60");
        if (two.paid != 1 || two.costs != one.costs || Math.abs(two.loot - one.loot - free) > free * 0.02) throw new AssertionError("A Free Chest of " + free + " counted as " + (two.loot - one.loot) + ", keys " + two.costs);
        // The Paid Chest still looks as before, but it can't be opened anymore.
        command(context, "mock vesuvius");
        context.waitTicks(10);
        context.runOnClient(mc -> pickSlot(mc, 13));
        context.waitTicks(6);
        expectScreen(context, "Kuudra - Fiery");
        List<String> gone = profits(context);
        if (!gone.equals(List.of("Free Chest Opened", "Paid Chest Can't open")) || !marks(context).isEmpty()) {
            throw new AssertionError("After the Free Chest: " + gone + ", green " + marks(context));
        }
        shot(context, "kuudra-paid-gone");
        click(context, "Paid Chest");
        expectScreen(context, "Paid Chest");
        expectPanel(context, "Can't be opened: you took the Free Chest");
        // Even where any loot would be worth a Kismet, it would be lost on this chest.
        Double kismet = context.computeOnClient(mc -> TycheClient.settings().kismetManualPrice);
        kismetPrice(context, -1e12);
        clickFeather(context);
        expectPanel(context, "Reroll blocked. Hold Left Control to reroll anyway.");
        shot(context, "kuudra-paid-gone-blocked");
        expectTracker(context, "a reroll that was held back", 2, 2, 1);
        kismetPrice(context, kismet);
        click(context, "Open Reward Chest");
        context.waitTicks(10);
        expectTracker(context, "a Paid Chest that can't be opened", 2, 2, 1);
        command(context, "mock vesuvius");
        context.waitTicks(4);
        close(context);
        // Without the run's menu, as right after the fight, only Hypixel's answer to a click tells.
        command(context, "mock kuudragone");
        expectPanel(context, "Profit: ");
        click(context, "Open Reward Chest");
        expectPanel(context, "Can't be opened: you took the Free Chest");
        expectTracker(context, "a Paid Chest that can't be opened, right after the fight", 2, 2, 1);
        close(context);
        // Croesus has them as well, even far from the Skull, and so does the tracker.
        sidebar(context, "hub");
        expectShown(context, "in the Dungeon Hub after Kuudra", true);
        command(context, "mock kuudra HOT");
        waitForPrices(context);
        expectTrackerFree(context, "beside a Kuudra chest in the Dungeon Hub");
        double hot = kuudraProfit(context), sum = tracked(context).profit();
        click(context, "Open Reward Chest");
        expectKuudra(context, "a Hot chest at Croesus", 3, 2, 1, sum + hot);
        expectShown(context, "in the Dungeon Hub after that", true);
        // Croesus's list has both, so only one of his runs switches it.
        command(context, "mock croesus");
        context.waitTicks(6);
        expectShown(context, "in Croesus's list after a Kuudra chest", true);
        click(context, "The Catacombs - Floor VI");
        context.waitTicks(6);
        hud = Settings.TrackerGame.DUNGEONS;
        expectShown(context, "in a dungeon run's menu", true);
        close(context);
        expectShown(context, "in the Dungeon Hub after a dungeon run's menu", true);
        shot(context, "tracker-switched");
        hud = Settings.TrackerGame.KUUDRA;

        // Its buttons and commands.
        sidebar(context, "skull");
        openInventory(context);
        trackerButton(context, "T5");
        expectTracker(context, "Infernal alone", 1, 1, 1);
        String places = buttonPlaces(context);
        trackerButton(context, "T5");
        trackerButton(context, "T1");
        context.waitTicks(6);
        expectTrackerSays(context, "Basic alone", "Keys", false);
        expectStill(context, "from Infernal to Basic", places);
        trackerButton(context, "T1");
        trackerButton(context, "T5");
        trackerButton(context, "T2");
        expectTracker(context, "Hot and Infernal", 2, 2, 1);
        shot(context, "kuudra-tracker-tiers");
        rightClickTracker(context);
        String page = context.computeOnClient(mc -> String.valueOf(((MenuScreen) mc.gui.screen()).place("kuudraTrackerPeriod:SESSION") != null));
        if (!page.equals("true")) throw new AssertionError("A right click on the Kuudra tracker didn't open its page");
        shot(context, "kuudra-tracker-menu");
        close(context);
        command(context, "ty kuudra tracker tier all");
        expectTracker(context, "all tiers", 3, 3, 1);
        eitherOff(context);
        command(context, "tyche set trackerOnlyAtChests true");
        context.waitTicks(4);
        expectShown(context, "in the Skull, kept to chests", false);
        command(context, "mock vesuvius");
        context.waitTicks(4);
        expectTrackerFree(context, "at Vesuvius, kept to chests");
        trackerButton(context, "T1");
        expectTracker(context, "Basic alone", 0, 0, 0);
        trackerButton(context, "All");
        command(context, "tyche set trackerOnlyAtChests false");
        close(context);

        // Another SkyBlock profile has its own, and the first one's are there again afterwards.
        command(context, "mock profile 2");
        expectTracker(context, "another profile", 0, 0, 0);
        command(context, "mock profile 1");
        expectTracker(context, "the first profile again", 3, 3, 1);
        command(context, "ty kuudra tracker lifetime");
        command(context, "ty kuudra tracker reset lifetime");
        if (tracked(context).chests < 3) throw new AssertionError("The command didn't ask before erasing Kuudra's lifetime statistics");
        command(context, "ty kuudra tracker reset lifetime confirm");
        expectTracker(context, "Kuudra's lifetime reset", 0, 0, 0);
        command(context, "ty kuudra tracker session");
        expectTracker(context, "the session after that", 3, 3, 1);
        wheelOfFate(context);

        hud = Settings.TrackerGame.DUNGEONS;
        dungeons = tracked(context);
        if (!before.equals(counts(dungeons) + " " + dungeons.profit())) throw new AssertionError("Kuudra's chests changed the dungeons' tracker: " + before + " became " + counts(dungeons) + " " + dungeons.profit());
        for (String tier : List.of("BASIC", "HOT", "BURNING", "FIERY", "INFERNAL")) command(context, "tyche kuudra key " + tier + " default");
        kismetPrice(context, null);
        sidebar(context, "off");
        command(context, "mock reset");
    }

    /** What the mod works out for the open Paid Chest, which its panel shows. */
    private static double kuudraProfit(ClientGameTestContext context) {
        return context.computeOnClient(mc -> kuudraProfit(mc));
    }

    private static double kuudraProfit(Minecraft mc) {
        return inKuudraChest(mc).current();
    }

    private static KuudraCalculator.Result inKuudraChest(Minecraft mc) {
        var chest = ChestScanner.read((AbstractContainerScreen<?>) mc.gui.screen(), "Paid Chest");
        return KuudraCalculator.evaluate(TycheClient.pickKuudraTier(chest).tier(), TycheClient.settings(), TycheClient.book(), chest);
    }

    private static void expectKuudra(ClientGameTestContext context, String after, int runs, int paid, int rerolls, double profit) {
        expectTracker(context, after, runs, runs, rerolls);
        TrackerStats.Bucket b = tracked(context);
        if (b.paid != paid || b.missing > 0 || Math.abs(b.profit() - profit) > 2) {
            throw new AssertionError("Kuudra tracker, " + after + ": " + b.paid + " paid and " + b.profit() + " with " + b.missing + " missing, not " + paid + " and " + profit);
        }
    }

    private static void pickSlot(Minecraft mc, int slot) {
        mc.gameMode.handleContainerInput(((AbstractContainerScreen<?>) mc.gui.screen()).getMenu().containerId, slot, 0, ContainerInput.PICKUP, mc.player);
    }

    private static void expectMeterF6(ClientGameTestContext context, double stored) {
        String meter = context.computeOnClient(mc -> {
            RngMeterState st = TycheClient.meter("F6");
            return st.selected + " " + Math.round(st.stored);
        });
        String expected = "PRECURSOR_EYE " + Math.round(stored);
        if (!meter.equals(expected)) throw new AssertionError("The F6 meter is " + meter + ", not " + expected);
    }

    private static void openInventory(ClientGameTestContext context) {
        close(context);
        context.getInput().pressKey(options -> options.keyInventory);
        context.waitTicks(4);
    }

    /** A click on a warning in the panel opens the menu at the setting it is about. */
    private static void clickWarning(ClientGameTestContext context, String setting, String control) {
        double[] at = context.computeOnClient(mc -> {
            Object layout = hidden(Overlay.class, null, "layout");
            double scale = (float) hidden(layout.getClass(), layout, "scale");
            for (Object r : (List<?>) hidden(layout.getClass(), layout, "rows")) {
                if (!setting.equals(hidden(r.getClass(), r, "setting"))) continue;
                return new double[]{(int) hidden(Overlay.class, null, "lastX") + 12 * scale, (int) hidden(Overlay.class, null, "lastY") + ((float) hidden(r.getClass(), r, "y") + 5) * scale};
            }
            throw new AssertionError("No warning about " + setting);
        });
        context.getInput().setCursorPos(at[0] * 2, at[1] * 2);
        context.waitTicks(2);
        shot(context, "panel-warning");
        context.getInput().pressMouse(InputConstants.MOUSE_BUTTON_LEFT);
        context.waitTicks(6);
        expectScreen(context, "Tyche");
        if (!context.computeOnClient(mc -> mc.gui.screen() instanceof MenuScreen menu && menu.place(control) != null)) throw new AssertionError("A click on the panel's warning didn't lead to " + setting);
        context.getInput().setCursorPos(2, 2);
        close(context);
    }

    /** A right click on the tracker opens the menu and leaves no chest open on the server. */
    private static void rightClickTracker(ClientGameTestContext context) {
        double[] at = context.computeOnClient(mc -> new double[]{trackerInt("x") + 10, trackerInt("y") + 8});
        context.getInput().setCursorPos(at[0] * 2, at[1] * 2);
        context.waitTicks(2);
        context.getInput().pressMouse(InputConstants.MOUSE_BUTTON_RIGHT);
        context.waitTicks(6);
        expectScreen(context, "Tyche");
        if (context.computeOnClient(mc -> mc.player.containerMenu != mc.player.inventoryMenu)) throw new AssertionError("The chest is still open behind the menu");
        context.getInput().setCursorPos(2, 2);
    }

    /** It can be dragged and resized in Croesus's menus and beside a chest, and never ends up on the menu or the panel. */
    private static void moveTrackerAtCroesus(ClientGameTestContext context) {
        int[] before = context.computeOnClient(mc -> new int[]{TycheClient.settings().trackerX, TycheClient.settings().trackerY});
        command(context, "mock croesus");
        expectShown(context, "in Croesus's list", true);
        dragTracker(context, 20, 300);
        expectTrackerAt(context, 20, trackerAfter(context, 300));
        shot(context, "tracker-croesus-list");
        double scale = context.computeOnClient(mc -> TycheClient.settings().trackerScale);
        context.getInput().scroll(-1);
        context.waitTicks(3);
        double smaller = context.computeOnClient(mc -> TycheClient.settings().trackerScale);
        if (Math.abs(scale - 0.1 - smaller) > 0.001) throw new AssertionError("Scrolling at Croesus changed the tracker's size from " + scale + " to " + smaller);
        context.getInput().scroll(1);
        context.waitTicks(3);
        // Let go on the menu itself, it slides off.
        dragTracker(context, 250, 120);
        expectTrackerFree(context, "after it was dropped on Croesus's list");
        // The menu below still works.
        click(context, "The Catacombs - Floor VI");
        expectPanel(context, "Bedrock");
        expectTrackerFree(context, "in a run's menu");
        dragTracker(context, 30, 60);
        expectTrackerAt(context, 30, 60);
        // Let go on the list of chest profits.
        dragTracker(context, context.computeOnClient(mc -> overlayInt("lastX")) + 5, context.computeOnClient(mc -> overlayInt("lastY")) + 5);
        expectTrackerFree(context, "after it was dropped on the chest profits");
        shot(context, "tracker-croesus-run");
        click(context, "Bedrock");
        expectPanel(context, "Profit: ");
        expectTrackerFree(context, "beside a chest");
        dragTracker(context, 12, 90);
        expectTrackerAt(context, 12, 90);
        shot(context, "tracker-croesus-chest");
        // With the setting on the middle button, that one drags both and the left one neither.
        Settings.OverlayPosition panelWas = context.computeOnClient(mc -> TycheClient.settings().overlayPosition);
        context.runOnClient(mc -> TycheClient.settings().dragButton = "key.mouse.middle");
        dragPanel(context, InputConstants.MOUSE_BUTTON_LEFT, 0);
        dragPanel(context, InputConstants.MOUSE_BUTTON_MIDDLE, 30);
        dragTracker(context, 12, 70, InputConstants.MOUSE_BUTTON_MIDDLE);
        expectTrackerAt(context, 12, 70);
        // A key drags as well, and doesn't do what else it is for: E would close the chest.
        context.runOnClient(mc -> TycheClient.settings().dragButton = "key.keyboard.e");
        dragPanel(context, InputConstants.MOUSE_BUTTON_LEFT, 0);
        keyDrag(context, trackerPlace(context), 0, 20);
        expectTrackerAt(context, 12, 90);
        keyDrag(context, context.computeOnClient(mc -> new int[]{overlayInt("lastX"), overlayInt("lastY")}), 0, 10);
        keyDrag(context, context.computeOnClient(mc -> new int[]{TycheClient.settings().unclaimedX, TycheClient.settings().unclaimedY}), 5, 3);
        expectWidgetAt(context, 9, 23, 1);
        keyDrag(context, new int[]{9, 23}, -5, -3);
        expectWidgetAt(context, 4, 20, 1);
        expectPanel(context, "Profit: ");
        // The right button drags too, and still opens the menu without a drag, which rightClickTracker checks with others.
        context.runOnClient(mc -> TycheClient.settings().dragButton = "key.mouse.right");
        dragTracker(context, 12, 70, InputConstants.MOUSE_BUTTON_RIGHT);
        expectTrackerAt(context, 12, 70);
        expectPanel(context, "Profit: ");
        context.runOnClient(mc -> {
            TycheClient.settings().dragButton = "key.mouse.left";
            TycheClient.settings().overlayPosition = panelWas;
        });
        dragTracker(context, 12, 90);
        // It is in the same place beside a Kuudra chest and in a Kuudra run's menu.
        command(context, "mock kuudra Infernal");
        context.waitTicks(4);
        hud = Settings.TrackerGame.KUUDRA;
        expectTrackerFree(context, "beside a Kuudra chest");
        expectTrackerAt(context, 12, 90);
        dragTracker(context, 14, 80);
        expectTrackerAt(context, 14, 80);
        click(context, "Go Back");
        expectScreen(context, "Kuudra - Infernal");
        context.waitTicks(8);
        dragTracker(context, 250, 120);
        expectTrackerFree(context, "after it was dropped on a Kuudra run's menu");
        dragTracker(context, 12, 90);
        expectTrackerAt(context, 12, 90);
        shot(context, "tracker-kuudra-run");
        // The place is kept in the inventory too, and so are the last statistics until the player picks the others.
        openInventory(context);
        expectShown(context, "in the inventory after a Kuudra chest", true);
        expectTrackerAt(context, 12, 90);
        trackerButton(context, "Switch");
        hud = Settings.TrackerGame.DUNGEONS;
        expectShown(context, "after a click on the switch", true);
        close(context);
        context.runOnClient(mc -> {
            TycheClient.settings().trackerX = before[0];
            TycheClient.settings().trackerY = before[1];
            TycheClient.saveSettings();
        });
    }

    /** With the setting for it, the tracker is only in Croesus's menus and beside dungeon chests, where it has its buttons then. */
    private static void onlyAtChests(ClientGameTestContext context) {
        sidebar(context, "hub");
        expectShown(context, "in the hub", true);
        command(context, "tyche set trackerOnlyAtChests true");
        context.waitTicks(3);
        expectShown(context, "in the hub, kept to chests", false);
        openInventory(context);
        expectShown(context, "in the inventory, kept to chests", false);
        command(context, "mock croesus");
        context.waitTicks(8);
        expectShown(context, "in Croesus's list", true);
        expectTrackerFree(context, "in Croesus's list, with its buttons");
        shot(context, "tracker-only-croesus");
        click(context, "The Catacombs - Floor VI");
        expectPanel(context, "Bedrock");
        expectTrackerFree(context, "in a run's menu, with its buttons");
        trackerButton(context, "6");
        String floors = context.computeOnClient(mc -> TycheClient.settings().trackerFloor);
        if (!floors.equals("6")) throw new AssertionError("The tracker's F6 button in a run's menu picked " + floors);
        expectScreen(context, "Catacombs - Floor VI");
        shot(context, "tracker-only-run");
        trackerButton(context, "All");
        click(context, "Bedrock");
        expectPanel(context, "Profit: ");
        expectTrackerFree(context, "beside a chest, with its buttons");
        shot(context, "tracker-only-chest");
        close(context);
        expectShown(context, "after the chest, kept to chests", false);
        command(context, "mock kuudra HOT");
        context.waitTicks(8);
        hud = Settings.TrackerGame.KUUDRA;
        expectTrackerFree(context, "beside a Kuudra chest, kept to chests");
        click(context, "Go Back");
        context.waitTicks(20);
        expectTrackerFree(context, "in a Kuudra run's menu, kept to chests");
        hud = Settings.TrackerGame.DUNGEONS;
        command(context, "mock storage");
        context.waitTicks(4);
        expectShown(context, "beside a player's own chest, kept to chests", false);
        // At the end of a run too, but not in its lobby.
        command(context, "mock run F6");
        expectShown(context, "after a run, kept to chests", false);
        command(context, "mock reward F6 RECOMBOBULATOR_3000");
        context.waitTicks(8);
        expectShown(context, "beside a chest at the end of a run, kept to chests", true);
        // Off is off there too, and on again it is where it was.
        command(context, "tyche set trackerShown false");
        context.waitTicks(3);
        expectShown(context, "beside a chest, turned off", false);
        command(context, "tyche set trackerShown true");
        command(context, "tyche set trackerOnlyAtChests false");
        context.waitTicks(3);
        expectShown(context, "beside a chest", true);
        close(context);
        expectShown(context, "after a run", true);
        openInventory(context);
        expectShown(context, "in the inventory after a run", true);
        close(context);
        sidebar(context, "hub");
    }

    /** Drags the chest panel down with this button and expects it to have moved that far. */
    private static void dragPanel(ClientGameTestContext context, int button, int expected) {
        int x = context.computeOnClient(mc -> overlayInt("lastX")), y = context.computeOnClient(mc -> overlayInt("lastY"));
        context.getInput().setCursorPos((x + 10) * 2, (y + 5) * 2);
        context.waitTicks(2);
        context.getInput().holdMouse(button);
        context.waitTicks(2);
        context.getInput().setCursorPos((x + 10) * 2, (y + 35) * 2);
        context.waitTicks(2);
        context.getInput().releaseMouse(button);
        context.waitTicks(2);
        expectAt(context, x, y + expected);
    }

    /** Where a drag to this height ends, because the tracker stays on the screen. */
    private static int trackerAfter(ClientGameTestContext context, int y) {
        return context.computeOnClient(mc -> Math.min(y, mc.getWindow().getGuiScaledHeight() - trackerInt("h")));
    }

    private static void dragTracker(ClientGameTestContext context, int x, int y) {
        dragTracker(context, x, y, InputConstants.MOUSE_BUTTON_LEFT);
    }

    private static void dragTracker(ClientGameTestContext context, int x, int y, int button) {
        int[] at = context.computeOnClient(mc -> new int[]{trackerInt("x"), trackerInt("y")});
        context.getInput().setCursorPos((at[0] + 10) * 2, (at[1] + 8) * 2);
        context.waitTicks(2);
        context.getInput().holdMouse(button);
        context.waitTicks(2);
        context.getInput().setCursorPos((x + 10) * 2, (y + 8) * 2);
        context.waitTicks(3);
        expectTrackerAt(context, x, trackerAfter(context, y));
        context.getInput().releaseMouse(button);
        context.waitTicks(3);
    }

    private static int[] trackerPlace(ClientGameTestContext context) {
        return context.computeOnClient(mc -> new int[]{trackerInt("x"), trackerInt("y")});
    }

    /** Holds E on something this far from the top left corner, and moves the mouse. */
    private static void keyDrag(ClientGameTestContext context, int[] at, int dx, int dy) {
        context.getInput().setCursorPos((at[0] + 10) * 2, (at[1] + 6) * 2);
        context.waitTicks(2);
        context.getInput().holdKey(InputConstants.KEY_E);
        context.waitTicks(2);
        context.getInput().setCursorPos((at[0] + 10 + dx) * 2, (at[1] + 6 + dy) * 2);
        context.waitTicks(3);
        context.getInput().releaseKey(InputConstants.KEY_E);
        context.waitTicks(3);
    }

    private static void expectTrackerAt(ClientGameTestContext context, int x, int y) {
        int[] at = context.computeOnClient(mc -> new int[]{trackerInt("x"), trackerInt("y")});
        if (at[0] != x || at[1] != y) throw new AssertionError("The tracker is at " + at[0] + "," + at[1] + ", not " + x + "," + y);
    }

    /** It is shown, off the menu and off the panel. */
    private static void expectTrackerFree(ClientGameTestContext context, String where) {
        expectShown(context, where, true);
        context.runOnClient(mc -> {
            AbstractContainerScreen<?> screen = (AbstractContainerScreen<?>) mc.gui.screen();
            int x = trackerInt("x"), y = trackerInt("y"), w = trackerInt("w"), h = trackerInt("h");
            int menuH = 114 + (screen.getMenu().slots.size() - 36) / 9 * 18;
            boolean onMenu = meet(x, y, w, h, (screen.width - 176) / 2, (screen.height - menuH) / 2, 176, menuH);
            // Where the panel isn't shown, it still has its last place.
            boolean onPanel = (boolean) hidden(Overlay.class, null, "lastVisible") && meet(x, y, w, h, overlayInt("lastX"), overlayInt("lastY"), overlayInt("lastW"), overlayInt("lastH"));
            if (onMenu || onPanel) throw new AssertionError("The tracker covers the " + (onMenu ? "menu " : "panel ") + where);
        });
    }

    private static boolean meet(int x, int y, int w, int h, int x2, int y2, int w2, int h2) {
        return x < x2 + w2 && x2 < x + w && y < y2 + h2 && y2 < y + h;
    }

    /** Whose statistics the tracker should show in the steps below, where it shows. */
    private static Settings.TrackerGame hud = Settings.TrackerGame.DUNGEONS;

    private static Object tracker(String field) {
        Object box = hidden(TrackerHud.class, null, "BOX");
        return hidden(box.getClass(), box, field);
    }

    private static int trackerInt(String field) {
        try {
            Object at = tracker("at");
            Field f = at.getClass().getDeclaredField(field);
            f.setAccessible(true);
            return f.getInt(at);
        } catch (ReflectiveOperationException e) {
            throw new AssertionError("TrackerHud changed, update RunThrough", e);
        }
    }

    /** Changes the kit's sidebar and gives the mod the second it takes to notice. */
    private static void sidebar(ClientGameTestContext context, String where) {
        command(context, "mock sidebar " + where);
        context.waitTicks(25);
    }

    private static void expectShown(ClientGameTestContext context, String where, boolean expected) {
        boolean shown = context.computeOnClient(mc -> (boolean) tracker("shown"));
        if (shown != expected) throw new AssertionError("The tracker is " + (shown ? "" : "not ") + "shown " + where);
        Settings.TrackerGame game = context.computeOnClient(mc -> TycheClient.settings().trackerGame);
        if (shown && game != hud) throw new AssertionError("The tracker shows " + game + " " + where + ", not " + hud);
    }

    /** Clicks a button of the profit tracker with the mouse. */
    private static void trackerButton(ClientGameTestContext context, String text) {
        if (trackerPlace(context, text) == null) {
            // The reset is unfolded over it while the mouse is there.
            context.getInput().setCursorPos(1, 1);
            for (int i = 0; i < 20 && trackerPlace(context, text) == null; i++) context.waitTicks(2);
        }
        double[] at = trackerPlace(context, text);
        if (at == null) throw new AssertionError("The tracker has no " + text + " button");
        context.getInput().setCursorPos((at[0] + at[2] / 2) * 2, (at[1] + 5) * 2);
        context.waitTicks(2);
        context.getInput().pressMouse(InputConstants.MOUSE_BUTTON_LEFT);
        context.waitTicks(3);
    }

    /** Where a button of the profit tracker is, as x, y and width, or null when it has none of that name now. */
    private static double[] trackerPlace(ClientGameTestContext context, String text) {
        return context.computeOnClient(mc -> {
            try {
                for (Object b : (List<?>) tracker("buttons")) {
                    Map<String, Object> v = new LinkedHashMap<>();
                    for (var part : b.getClass().getRecordComponents()) {
                        Method get = part.getAccessor();
                        get.setAccessible(true);
                        v.put(part.getName(), get.invoke(b));
                    }
                    if (v.get("text").equals(text)) return new double[]{(int) v.get("x"), (int) v.get("y"), (int) v.get("w")};
                }
            } catch (ReflectiveOperationException e) {
                throw new AssertionError("TrackerHud changed, update RunThrough", e);
            }
            return null;
        });
    }

    /** Rests the mouse on the arrow, goes over to the words that unfold and clicks those. */
    private static void resetByItsWords(ClientGameTestContext context) {
        expectResetOnlyOnSession(context);
        double[] arrow = trackerPlace(context, "Reset Session"), life = trackerPlace(context, "[Lifetime]");
        double y = (arrow[1] + 5) * 2;
        context.getInput().setCursorPos((arrow[0] + arrow[2] / 2) * 2, y);
        context.waitTicks(8);
        for (double x = arrow[0] + 1; x > life[0] + life[2] / 2; x -= 3) {
            context.getInput().setCursorPos(x * 2, y);
            context.waitTicks(1);
        }
        context.waitTicks(10);
        double[] open = trackerPlace(context, "Reset Session");
        if (open[2] <= arrow[2] || trackerPlace(context, "[Lifetime]") != null) throw new AssertionError("Reset Session folded away under the mouse");
        shot(context, "tracker-reset-open");
        for (int i = 0; i < 2; i++) context.getInput().pressMouse(InputConstants.MOUSE_BUTTON_LEFT); // a double click
        context.waitTicks(3);
        if (context.computeOnClient(mc -> TycheClient.settings().trackerPeriod) != Settings.TrackerPeriod.SESSION) throw new AssertionError("The second click went through to Lifetime");
        shot(context, "tracker-reset-done");
    }

    /** Lifetime has no button that resets the session, and nothing else moves as it comes and goes. Ends on Session. */
    private static void expectResetOnlyOnSession(ClientGameTestContext context) {
        trackerButton(context, "[Lifetime]");
        if (trackerPlace(context, "Reset Session") != null) throw new AssertionError("Lifetime has the button that resets the session");
        shot(context, (hud == Settings.TrackerGame.KUUDRA ? "kuudra-" : "") + "tracker-lifetime-no-reset");
        String places = buttonPlaces(context);
        trackerButton(context, "[Session]");
        if (trackerPlace(context, "Reset Session") == null) throw new AssertionError("Session has no button that resets it");
        String now = buttonPlaces(context).replaceAll("(, )?Button\\[text=Reset Session[^\\]]*\\]", "");
        if (!now.equals(places)) throw new AssertionError("The tracker's buttons moved with the period: " + places + " is now " + now);
    }

    /** The tracker's lines as last drawn. */
    private static String trackerText(ClientGameTestContext context) {
        return context.computeOnClient(mc -> {
            Object layout = tracker("layout");
            if (layout == null) return "";
            List<String> out = new ArrayList<>();
            for (Object line : (List<?>) hidden(layout.getClass(), layout, "lines")) {
                StringBuilder parts = new StringBuilder();
                for (Object placed : (List<?>) line) {
                    Object part = hidden(placed.getClass(), placed, "part");
                    parts.append((String) hidden(part.getClass(), part, "text"));
                }
                out.add(parts.toString());
            }
            return String.join("\n", out);
        });
    }

    /** Where each button of the tracker is and how high it is. */
    private static String buttonPlaces(ClientGameTestContext context) {
        return context.computeOnClient(mc -> trackerInt("y") + " " + trackerInt("h") + " " + tracker("buttons").toString().replaceAll(", click=[^\\]]*", ""));
    }

    /** The button at the top goes from Kuudra to the dungeons and back, stays under the mouse, and the choice lasts. */
    private static void expectSwitch(ClientGameTestContext context) {
        double[] place = trackerPlace(context, "Switch");
        expectTrackerSays(context, "Kuudra's tracker", "Kuudra", true);
        trackerButton(context, "Switch");
        hud = Settings.TrackerGame.DUNGEONS;
        context.waitTicks(25);
        expectShown(context, "after a click on the switch", true);
        expectTrackerSays(context, "the dungeons' tracker", "Dungeons", true);
        if (trackerPlace(context, "7") == null || trackerPlace(context, "T5") != null) throw new AssertionError("The dungeons' buttons aren't there: " + trackerText(context));
        shot(context, "tracker-switch-dungeons");
        if (!Arrays.equals(place, trackerPlace(context, "Switch"))) throw new AssertionError("The switch moved from " + Arrays.toString(place) + " to " + Arrays.toString(trackerPlace(context, "Switch")));
        trackerButton(context, "Switch");
        hud = Settings.TrackerGame.KUUDRA;
        expectShown(context, "after another click", true);
        if (trackerPlace(context, "T5") == null) throw new AssertionError("Kuudra's buttons aren't there: " + trackerText(context));
        shot(context, "tracker-switch-kuudra");
    }

    /** The two switches. With Kuudra turned off the tracker is gone where it would show it, comes back with the dungeons, and has no button to go there. */
    private static void eitherOff(ClientGameTestContext context) {
        command(context, "ty kuudra tracker toggle");
        context.waitTicks(4);
        expectShown(context, "in the Skull without Kuudra", false);
        openInventory(context);
        expectShown(context, "in the inventory in the Skull without Kuudra", false);
        command(context, "mock vesuvius");
        context.waitTicks(6);
        expectShown(context, "at Vesuvius without Kuudra", false);
        command(context, "mock kuudra HOT");
        context.waitTicks(6);
        expectShown(context, "beside a Kuudra chest without Kuudra", false);
        close(context);
        sidebar(context, "hub");
        expectShown(context, "in the Dungeon Hub after Kuudra, without it", false);
        command(context, "mock croesus");
        context.waitTicks(6);
        click(context, "The Catacombs - Floor VI");
        context.waitTicks(6);
        hud = Settings.TrackerGame.DUNGEONS;
        expectShown(context, "in a dungeon run's menu without Kuudra", true);
        close(context);
        openInventory(context);
        expectShown(context, "in the inventory after a dungeon run's menu", true);
        if (trackerPlace(context, "Switch") != null) throw new AssertionError("The tracker switches to Kuudra, which is turned off");
        shot(context, "tracker-without-kuudra");
        close(context);
        command(context, "ty kuudra tracker toggle");
        hud = Settings.TrackerGame.KUUDRA;
        sidebar(context, "off");
        sidebar(context, "skull");
        expectShown(context, "in the Skull with Kuudra again", true);

        // The other way round, and with neither.
        command(context, "ty toggle");
        openInventory(context);
        expectShown(context, "in the Skull without the dungeons", true);
        if (trackerPlace(context, "Switch") != null) throw new AssertionError("The tracker switches to the dungeons, which are turned off");
        command(context, "mock croesus");
        context.waitTicks(6);
        click(context, "The Catacombs - Floor VI");
        context.waitTicks(6);
        expectShown(context, "in a dungeon run's menu without the dungeons", false);
        command(context, "mock kuudra HOT");
        context.waitTicks(6);
        expectShown(context, "beside a Kuudra chest without the dungeons", true);
        command(context, "ty kuudra tracker toggle");
        context.waitTicks(6);
        expectShown(context, "beside a Kuudra chest with both off", false);
        close(context);
        expectShown(context, "in the Skull with both off", false);
        command(context, "ty toggle");
        command(context, "ty kuudra tracker toggle");
        context.waitTicks(4);
        expectShown(context, "in the Skull with both on", true);
    }

    private static void expectStill(ClientGameTestContext context, String when, String places) {
        String now = buttonPlaces(context);
        if (!now.equals(places)) throw new AssertionError("The tracker's buttons moved " + when + ": " + places + " is now " + now);
    }

    private static void expectTrackerSays(ClientGameTestContext context, String what, String text, boolean expected) {
        String now = trackerText(context);
        if (now.contains(text) != expected) throw new AssertionError(what + " should " + (expected ? "" : "not ") + "say " + text + ": " + now);
    }

    private static TrackerStats.Bucket tracked(ClientGameTestContext context) {
        return context.computeOnClient(mc -> hud == Settings.TrackerGame.KUUDRA ? TrackerWatcher.kuudra().view() : TrackerWatcher.tracker().view());
    }

    private static String counts(TrackerStats.Bucket b) {
        return b.runs + " runs, " + b.chests + " chests, " + b.rerolls + " rerolls";
    }

    private static void expectTracker(ClientGameTestContext context, String after, int runs, int chests, int rerolls) {
        TrackerStats.Bucket b = tracked(context);
        LOG.info("TRACKER {}: {}, loot {}, costs {}, kismets {}, missing {}", after, counts(b), b.loot, b.costs, b.kismets, b.missing);
        if (b.runs != runs || b.chests != chests || b.rerolls != rerolls) {
            throw new AssertionError("Tracker, " + after + ": expected " + runs + " runs, " + chests + " chests, " + rerolls + " rerolls, but it has " + counts(b));
        }
    }

    /** Croesus's two menus: the colours and feather in the list of runs, then the profits and green slot in a run's menu. */
    private static void croesus(ClientGameTestContext context) {
        command(context, "mock reset");
        // Whether a run is worth a key depends on its random loot. croesusList has that.
        command(context, "tyche set croesusKeys false");
        // Nor is any chest worth a reroll, whose colour would hide the ones looked for here. oneRerollPerRun has that.
        kismetPrice(context, 1e12);
        String run = "The Catacombs - Floor VI";
        command(context, "mock croesus");
        context.waitTicks(8);
        expectRun(context, run, "UNOPENED", false);
        // A Recombobulator makes the Bedrock chest worth opening whatever the others hold.
        command(context, "mock chest F6 RECOMBOBULATOR_3000");
        click(context, "Go Back");
        expectScreen(context, "Catacombs - Floor VI");
        List<String> rows = profits(context);
        if (rows.size() != 6) throw new AssertionError("Not six chests: " + rows);
        expectBesideChest(context);
        expectGreen(context, rows);
        shot(context, "croesus-run");
        staysWhileClicked(context, rows.get(0).substring(0, rows.get(0).indexOf(' ')));
        withKeyWorth(context, () -> {
            expectToOpen(context, "BEST", "WORTH_KEY");
            shot(context, "croesus-run-key");
        });
        nothingWorthOpening(context);
        // Every chest makes what the list said once it is open.
        expectSameWhenOpen(context, rows);
        // 1080p at the automatic GUI scale.
        context.getInput().resizeWindow(960, 540);
        context.waitTicks(10);
        profits(context);
        expectBesideChest(context);
        shot(context, "croesus-run-small");
        context.getInput().resizeWindow(1280, 720);
        context.waitTicks(5);

        String best = rows.get(0).substring(0, rows.get(0).indexOf(' '));
        click(context, best);
        waitForPrices(context);
        rerollAnyway(context);
        command(context, "mock croesus");
        context.waitTicks(8);
        expectRun(context, run, "UNOPENED", true);
        click(context, run);
        click(context, best);
        click(context, "Open Reward Chest");
        command(context, "mock croesus");
        context.waitTicks(8);
        expectRun(context, run, "DONE", true); // keys are left out
        click(context, run);
        rows = profits(context);
        if (!rows.get(5).equals(best + " Chest Opened")) throw new AssertionError("The opened chest isn't last: " + rows);
        shot(context, "croesus-run-opened");
        withKeyWorth(context, () -> {
            expectToOpen(context, "WORTH_KEY");
            shot(context, "croesus-run-opened-key");
        });
        // Each of the others takes a key now, so at a billion for one they all lose about that.
        command(context, "tyche price DUNGEON_CHEST_KEY 1000m");
        context.waitTicks(8);
        List<String> withKey = profits(context).subList(0, 5);
        if (!withKey.stream().allMatch(r -> r.contains("-1.00B") || r.contains("-99"))) throw new AssertionError("The key isn't in " + withKey);
        if (!marks(context).isEmpty()) throw new AssertionError("Green although a key costs more: " + marks(context));
        expectSameWhenOpen(context, withKey);
        command(context, "tyche price DUNGEON_CHEST_KEY clear");
        String next = rows.get(0).substring(0, rows.get(0).indexOf(' '));
        click(context, next);
        click(context, "Open Reward Chest");
        command(context, "mock croesus");
        click(context, "Master Mode The Catacombs - Floor VII");
        click(context, "Wood");
        click(context, "Open Reward Chest");
        command(context, "mock croesus");
        context.waitTicks(8);
        expectRun(context, run, "DONE", true);
        expectRun(context, "Master Mode The Catacombs - Floor VII", "DONE", false);
        if (marks(context).stream().filter(m -> m.equals("Kuudra's Hollow UNOPENED false")).count() != 5) throw new AssertionError("Kuudra: " + marks(context));
        command(context, "mock kuudra HOT");
        click(context, "Open Reward Chest");
        command(context, "mock croesus");
        context.waitTicks(8);
        if (!marks(context).contains("Kuudra's Hollow DONE false")) throw new AssertionError("Kuudra: " + marks(context));
        shot(context, "croesus-list");

        // Both can be turned off.
        command(context, "tyche set croesusRuns false");
        context.waitTicks(8);
        if (!marks(context).isEmpty()) throw new AssertionError("The runs are still marked: " + marks(context));
        command(context, "tyche set croesusProfits false");
        click(context, "Master Mode The Catacombs - Floor VII");
        context.waitTicks(10);
        if (!panel(context).isEmpty() || !marks(context).isEmpty()) throw new AssertionError("Profits are off, but it shows " + panel(context));
        command(context, "tyche set croesusRuns true");
        command(context, "tyche set croesusProfits true");
        command(context, "tyche set croesusKeys true");
        kismetPrice(context, null);
        close(context);
        command(context, "mock reset");
    }

    /**
     * A click takes the chest out of the menu until the server answers, which the kit's does at once. So this one isn't sent: the panel and the
     * green slot stay as they were, but not for good.
     */
    private static void staysWhileClicked(ClientGameTestContext context, String chest) {
        List<String> rows = rows(context), marked = markedSlots(context);
        if (marked.isEmpty()) throw new AssertionError("Nothing is marked, so this shows nothing: " + rows);
        for (boolean answered : new boolean[]{true, false}) {
            ItemStack[] item = {null};
            int index = context.computeOnClient(mc -> {
                AbstractContainerScreen<?> screen = (AbstractContainerScreen<?>) mc.gui.screen();
                Slot slot = screen.getMenu().slots.stream().filter(s -> s.getItem().getHoverName().getString().equals(chest)).findFirst().orElseThrow();
                item[0] = slot.getItem().copy();
                TrackerWatcher.onSlotClick(screen.getMenu().containerId, slot.index);
                screen.getMenu().clicked(slot.index, 0, ContainerInput.PICKUP, mc.player);
                if (!slot.getItem().isEmpty()) throw new AssertionError("The click didn't take the " + chest);
                return slot.index;
            });
            context.waitTicks(20);
            if (!rows(context).equals(rows) || !markedSlots(context).equals(marked)) {
                throw new AssertionError("After a click on " + chest + " it shows " + rows(context) + " and marks " + markedSlots(context) + ", not " + rows + " and " + marked);
            }
            if (answered) shot(context, "croesus-clicked");
            else {
                context.waitTicks(110);
                if (rows(context).equals(rows)) throw new AssertionError("The panel still shows the " + chest + " that is long gone");
            }
            context.runOnClient(mc -> {
                AbstractContainerScreen<?> screen = (AbstractContainerScreen<?>) mc.gui.screen();
                screen.getMenu().setCarried(ItemStack.EMPTY);
                screen.getMenu().slots.get(index).set(item[0]);
            });
            context.waitTicks(10);
            if (!rows(context).equals(rows) || !markedSlots(context).equals(marked)) throw new AssertionError("With the " + chest + " back it shows " + rows(context));
        }
    }

    /**
     * A click on a run takes its item out of the list until the server answers, like one on a chest. On Hypixel that took 0.3 seconds, and it can take
     * longer. No run may lose its colour meanwhile, nor the clicked one be forgotten, whose chests come next.
     */
    private static void listStaysWhileClicked(ClientGameTestContext context, String run) {
        List<String> marked = markedSlots(context);
        for (String clicked : List.of(run, "The Catacombs - Floor V")) {
            ItemStack[] item = {null};
            int index = context.computeOnClient(mc -> {
                AbstractContainerScreen<?> screen = (AbstractContainerScreen<?>) mc.gui.screen();
                Slot slot = screen.getMenu().slots.stream().filter(s -> s.getItem().getHoverName().getString().equals(clicked)).findFirst().orElseThrow();
                item[0] = slot.getItem().copy();
                TrackerWatcher.onSlotClick(screen.getMenu().containerId, slot.index);
                screen.getMenu().clicked(slot.index, 0, ContainerInput.PICKUP, mc.player);
                if (!slot.getItem().isEmpty()) throw new AssertionError("The click didn't take " + clicked);
                return slot.index;
            });
            for (int i = 0; i < 20; i++) {
                context.waitTicks(1);
                if (!markedSlots(context).equals(marked)) throw new AssertionError(i + " ticks after a click on " + clicked + " the list marks " + markedSlots(context) + ", not " + marked);
            }
            if (!openRunKnown(context)) throw new AssertionError("The clicked run " + clicked + " was forgotten before its menu opened");
            context.runOnClient(mc -> {
                AbstractContainerScreen<?> screen = (AbstractContainerScreen<?>) mc.gui.screen();
                screen.getMenu().setCarried(ItemStack.EMPTY);
                screen.getMenu().slots.get(index).set(item[0]);
            });
            context.waitTicks(12);
            if (!markedSlots(context).equals(marked)) throw new AssertionError("With " + clicked + " back the list marks " + markedSlots(context) + ", not " + marked);
        }
    }

    /** Whether the mod knows which run of Croesus's list was clicked last. */
    private static boolean openRunKnown(ClientGameTestContext context) {
        return context.computeOnClient(mc -> {
            try {
                Class<?> watcher = Class.forName("dev.lokaa.tyche.client.CroesusWatcher");
                Object store = hidden(watcher, null, "store");
                return ((Map<?, ?>) hidden(store.getClass(), store, "profiles")).values().stream().anyMatch(r -> ((CroesusRuns) r).open() != null);
            } catch (ClassNotFoundException e) {
                throw new AssertionError(e);
            }
        });
    }

    /** The marked slots by number, as "16 -1071528610". */
    private static List<String> markedSlots(ClientGameTestContext context) {
        return context.computeOnClient(mc -> markedNow());
    }

    private static List<String> markedNow() {
        return ((List<?>) hidden(croesusScreen(), null, "marks")).stream()
                .map(m -> ((Slot) hidden(m.getClass(), m, "slot")).index + " " + hidden(m.getClass(), m, "color")).toList();
    }

    /**
     * A frame of a list of runs.
     *
     * @param at    when it was drawn
     * @param items how many slots of the menu had an item, without the panes around them
     * @param marks as of {@link #markedSlots}
     */
    private record Frame(long at, int items, List<String> marks) {}

    /** Every frame of the list that was opened last. Only the game's own thread touches it. */
    private static final List<Frame> FRAMES = new ArrayList<>();

    /** Notes the colours of each frame of Croesus's and Vesuvius's lists. */
    private static void watchColours() {
        ScreenEvents.AFTER_INIT.register((mc, opened, width, height) -> {
            if (!(opened instanceof AbstractContainerScreen<?> screen) || !TrackerText.isCroesus(screen.getTitle().getString())) return;
            FRAMES.clear();
            ScreenEvents.afterForeground(screen).register((s, g, mouseX, mouseY, delta) -> FRAMES.add(new Frame(System.currentTimeMillis(),
                    (int) screen.getMenu().slots.subList(0, 54).stream().filter(slot -> !slot.getItem().getHoverName().getString().isBlank()
                            && !slot.getItem().isEmpty()).count(), markedNow())));
        });
    }

    /**
     * Opens a list and expects all colours of its runs in one and the same frame, soon after its items, and that none of them goes out or changes
     * after that. Returns them as of {@link #markedSlots}.
     */
    private static List<String> expectTogether(ClientGameTestContext context, String what, Runnable open) {
        open.run();
        context.waitTicks(40);
        List<Frame> frames = context.computeOnClient(mc -> List.copyOf(FRAMES));
        List<String> last = frames.getLast().marks();
        if (last.isEmpty()) throw new AssertionError(what + ": no colours");
        long there = -1, shown = -1;
        for (Frame f : frames) {
            if (there < 0 && f.items() == frames.getLast().items()) there = f.at();
            if (f.marks().isEmpty() && shown < 0) continue;
            if (shown < 0) shown = f.at();
            if (!f.marks().equals(last)) {
                throw new AssertionError(what + ": " + (f.at() - there) + " ms after its items the list marks " + f.marks() + ", not " + last);
            }
        }
        LOG.info("COLOURS {}: {} ms after the items, {} marks in {} frames", what, shown - there, last.size(), frames.size());
        // A frame here is up to a tick long.
        if (shown - there > 100) throw new AssertionError(what + ": the colours came " + (shown - there) + " ms after the items");
        return last;
    }

    /** The colours don't wait for a price that is known and only looked up again, neither in the open list nor when it opens anew. */
    private static void coloursStayWhilePricesLoad(ClientGameTestContext context) {
        List<String> before = markedSlots(context);
        String tag = "NECRON_HANDLE"; // M7's chests can all have one after a reroll
        setLookingUp(context, tag, true);
        try {
            for (int i = 0; i < 30; i++) {
                context.waitTicks(1);
                if (!markedSlots(context).equals(before)) throw new AssertionError("While a price is looked up again the list marks " + markedSlots(context) + ", not " + before);
            }
            List<String> again = expectTogether(context, "opened again while a price loads", () -> command(context, "mock croesus"));
            if (!again.equals(before)) throw new AssertionError("Opened again while a price is looked up, the list marks " + again + ", not " + before);
        } finally {
            setLookingUp(context, tag, false);
        }
    }

    /** As if this item's price on the Auction House was being looked up, for as long as it takes. */
    @SuppressWarnings("unchecked")
    private static void setLookingUp(ClientGameTestContext context, String tag, boolean on) {
        context.runOnClient(mc -> {
            Object auctions = hidden(PriceFetcher.class, TycheClient.prices(), "auctions"), queue = hidden(auctions.getClass(), auctions, "queue");
            Set<String> queued = (Set<String>) hidden(queue.getClass(), queue, "queued");
            if (on) queued.add(tag);
            else queued.remove(tag);
            if (TycheClient.prices().loading(tag) != on) throw new AssertionError(tag + (on ? " isn't" : " is still") + " being looked up");
        });
    }

    /** In the open menu of a run without an opened chest: when none makes anything, the free Wood Chest is the one to open. */
    private static void nothingWorthOpening(ClientGameTestContext context) {
        boolean essence = context.computeOnClient(mc -> TycheClient.settings().countEssence);
        Map<String, Double> were = context.computeOnClient(mc -> new LinkedHashMap<>(TycheClient.settings().manualPrices));
        context.runOnClient(mc -> {
            TycheClient.settings().countEssence = false;
            TycheClient.settings().manualPrices.replaceAll((tag, coins) -> 0.0);
        });
        context.waitTicks(10);
        List<String> rows = profits(context);
        if (!rows.get(0).equals("Wood Chest 0")) throw new AssertionError("With loot worth nothing the chests make " + rows);
        if (!marks(context).equals(List.of("Wood BEST false"))) throw new AssertionError("Nothing is worth opening, but marked are " + marks(context));
        shot(context, "croesus-run-nothing");
        context.runOnClient(mc -> {
            TycheClient.settings().countEssence = essence;
            TycheClient.settings().manualPrices.putAll(were);
        });
        context.waitTicks(10);
        expectGreen(context, profits(context));
    }

    /** Beside Croesus's list: the unclaimed runs, over several pages too, and the colour of the claimed ones worth a key. */
    private static void croesusList(ClientGameTestContext context) {
        command(context, "mock croesus");
        context.waitTicks(20);
        expectWidget(context, "19/60");
        // The count is only there, not in a panel as well.
        if (rows(context).stream().anyMatch(r -> r.contains("nclaimed"))) throw new AssertionError("Counted beside the list too: " + rows(context));
        shot(context, "croesus-list");
        String run = "Master Mode The Catacombs - Floor VII";
        // A Handle pays for any key. Its chest is only seen in the run's menu, before another one is claimed.
        command(context, "mock chest M7 NECRON_HANDLE");
        command(context, "mock croesus");
        context.waitTicks(12);
        expectRun(context, run, "UNOPENED", false);
        click(context, run);
        profits(context);
        // Whatever its chests make, it stays green until one is opened.
        expectTogether(context, "with a run that was looked into", () -> command(context, "mock croesus"));
        expectRun(context, run, "UNOPENED", false);
        click(context, run);
        profits(context);
        click(context, "Wood");
        click(context, "Open Reward Chest");
        command(context, "mock croesus");
        expectRunSoon(context, run, "WORTH_KEY");
        expectWidget(context, "18/60");
        // The colour says it alone.
        if (!panel(context).isEmpty()) throw new AssertionError("A panel beside the list: " + panel(context));
        shot(context, "croesus-worth-key");
        List<String> atOnce = expectTogether(context, "with a run worth a key", () -> command(context, "mock croesus"));
        // One item a tick, which Hypixel does faster. A page with some runs still to come has no colours yet.
        command(context, "mock gap 1");
        List<String> oneByOne = expectTogether(context, "item by item", () -> command(context, "mock croesus"));
        command(context, "mock gap 0");
        if (!oneByOne.equals(atOnce)) throw new AssertionError("With its items one by one the list marks " + oneByOne + ", not " + atOnce);
        listStaysWhileClicked(context, run);
        // The profit it needs on top of the key.
        command(context, "tyche set keyMinProfit 100b");
        expectRunSoon(context, run, "DONE");
        expectTogether(context, "with a run that isn't worth a key", () -> command(context, "mock croesus"));
        coloursStayWhilePricesLoad(context);
        command(context, "tyche set keyMinProfit 500k");
        expectRunSoon(context, run, "WORTH_KEY");
        command(context, "tyche set croesusKeys false");
        expectRunSoon(context, run, "DONE");
        command(context, "tyche set croesusKeys true");
        command(context, "tyche set keyMinProfit 0");
        expectRunSoon(context, run, "WORTH_KEY");

        // The light blue one is only on the first of these pages, and no run on the next one has its colour for a moment.
        List<String> firstPage = expectTogether(context, "page 1 of 3", () -> command(context, "mock croesus 40"));
        expectTogether(context, "page 2 of 3", () -> click(context, "Next Page"));
        expectScreen(context, "(2/3) Croesus");
        List<String> back = expectTogether(context, "back on page 1", () -> click(context, "Previous Page"));
        if (!back.equals(firstPage)) throw new AssertionError("Back on the first page it marks " + back + ", not " + firstPage);
        if (!marks(context).contains(run + " WORTH_KEY false")) throw new AssertionError("No run worth a key on the first page: " + marks(context));
        expectTogether(context, "Vesuvius", () -> command(context, "mock vesuvius"));

        // Nearly full, on three pages.
        command(context, "mock croesus 40");
        expectScreen(context, "(1/3) Croesus");
        context.waitTicks(12);
        click(context, "Next Page");
        context.waitTicks(12);
        click(context, "Next Page");
        expectRow(context, "Oldest unclaimed is number 59 of 60");
        expectWidget(context, "58/60");
        shot(context, "croesus-nearly-full");
        close(context);
        sidebar(context, "hub");
        shot(context, "croesus-hub");
        CHAT.clear();
        command(context, "mock run F7");
        context.waitTicks(90);
        expectChat("[TY] Your next run pushes out your oldest unclaimed run.");
        CHAT.clear();
        command(context, "tyche set croesusCounter false");
        command(context, "mock run F7");
        context.waitTicks(90);
        if (CHAT.stream().anyMatch(l -> l.contains("oldest unclaimed"))) throw new AssertionError("Warned although that is off: " + CHAT);
        command(context, "mock croesus");
        context.waitTicks(20);
        if (rows(context).stream().anyMatch(r -> r.startsWith("Oldest unclaimed"))) throw new AssertionError("Warned although that is off: " + rows(context));
        command(context, "tyche set croesusCounter true");
        unclaimedWidget(context);
        sidebar(context, "off");
        // The mod didn't see what else these opened runs hold, so it doesn't call them done.
        command(context, "mock croesus 40 opened");
        context.waitTicks(30);
        if (!marks(context).contains("The Catacombs - Floor VII NONE false")) throw new AssertionError("An opened run whose chests weren't seen: " + marks(context));
        shot(context, "croesus-not-known");
        close(context);
        command(context, "mock reset");
    }

    /** The unclaimed chests on screen: the count of Croesus's list and of the tab list, and moving and resizing it. */
    private static final String TOO_LOW = "Can't open: class milestone too low";

    /** Neither in a run's menu nor beside its chests is one suggested that the class milestone is too low for, and the list shows that nothing is left in that run. */
    private static void tooLowMilestone(ClientGameTestContext context) {
        command(context, "mock reset");
        // Every chest would be worth a reroll, and the Handle worth opening.
        kismetPrice(context, -1e12);
        String run = "Master Mode The Catacombs - Floor VII";
        command(context, "mock chest M7 NECRON_HANDLE");
        command(context, "mock milestone M7");
        command(context, "mock croesus");
        context.waitTicks(12);
        expectRun(context, run, "UNOPENED", false); // its item says nothing
        click(context, run);
        expectNoneOpens(context);
        shot(context, "milestone-run");
        click(context, "Bedrock");
        expectPanel(context, TOO_LOW);
        expectPanelWithout(context, "KISMET");
        expectPanelWithout(context, "Profit");
        expectRerollBox(context, "milestone-no-mark", false);
        shot(context, "milestone-chest");
        CHAT.clear();
        clickFeather(context);
        expectPanel(context, "Reroll blocked. Hold Left Control to reroll anyway.");
        shot(context, "milestone-blocked");
        click(context, "Open Reward Chest");
        expectChat("too low to be qualified for rewards!");
        if (CHAT.stream().anyMatch(l -> l.contains("Kismet Feather") || l.contains(" CHEST REWARDS"))) throw new AssertionError("Rerolled or opened: " + CHAT);
        // By the same setting as any other blocked reroll.
        context.runOnClient(mc -> TycheClient.settings().blockRerolls = false);
        clickFeather(context);
        expectChat("You used a Kismet Feather!");
        context.runOnClient(mc -> TycheClient.settings().blockRerolls = true);
        expectPanel(context, TOO_LOW);

        // Where only the chat says it, that is enough for the whole run.
        String second = "Master Mode The Catacombs - Floor VI";
        command(context, "mock chest M6 RECOMBOBULATOR_3000");
        command(context, "mock milestone M6 chat");
        command(context, "mock croesus");
        context.waitTicks(12);
        expectOnlyDone(context, List.of(run + " DONE true"));
        click(context, second);
        profits(context);
        if (marks(context).isEmpty()) throw new AssertionError("Nothing marked before the chat said anything");
        click(context, "Bedrock");
        waitForPrices(context);
        expectPanelWithout(context, TOO_LOW);
        click(context, "Open Reward Chest");
        expectPanel(context, TOO_LOW);
        click(context, "Go Back");
        expectNoneOpens(context);
        command(context, "mock croesus");
        context.waitTicks(12);
        expectOnlyDone(context, List.of(run + " DONE true", second + " DONE false"));
        // They still take up their places.
        expectWidget(context, "19/60");
        shot(context, "milestone-list");

        // At the end of a run.
        close(context);
        command(context, "mock run M5");
        command(context, "mock milestone here");
        command(context, "mock reward M5");
        waitForPrices(context);
        expectPanelWithout(context, TOO_LOW);
        click(context, "Open Reward Chest");
        expectPanel(context, TOO_LOW);
        clickFeather(context);
        expectPanel(context, "Reroll blocked. Hold Left Control to reroll anyway.");
        command(context, "mock reward M5 OBSIDIAN");
        expectPanel(context, TOO_LOW);
        kismetPrice(context, null);
        forgetRuns(context);
    }

    /** Starts Croesus over and has the mod forget his runs. His new ones look like those before, and it would take them for the same. */
    static void forgetRuns(ClientGameTestContext context) {
        close(context);
        command(context, "mock reset");
        context.runOnClient(mc -> {
            try {
                Object store = hidden(Class.forName("dev.lokaa.tyche.client.CroesusWatcher"), null, "store");
                ((Map<?, ?>) hidden(store.getClass(), store, "profiles")).clear();
            } catch (ClassNotFoundException e) {
                throw new AssertionError(e);
            }
        });
    }

    private static void expectNoneOpens(ClientGameTestContext context) {
        expectPanel(context, TOO_LOW);
        List<String> rows = rows(context);
        if (rows.size() != 6 || !rows.stream().allMatch(r -> r.endsWith(" Chest Can't open"))) throw new AssertionError("Some can be opened: " + rows);
        if (!marks(context).isEmpty()) throw new AssertionError("Marked although nothing opens: " + marks(context));
        expectPanelWithout(context, "Reroll");
    }

    /** All other runs in the list have something left, those of the same floor too. */
    private static void expectOnlyDone(ClientGameTestContext context, List<String> done) {
        List<String> found = marks(context).stream().filter(m -> m.contains(" DONE ")).toList();
        if (!found.containsAll(done) || found.size() != done.size()) throw new AssertionError("Done are " + found + ", not " + done);
    }

    private static void unclaimedWidget(ClientGameTestContext context) {
        command(context, "mock reset");
        command(context, "mock croesus 0");
        context.waitTicks(20);
        expectWidget(context, "19/60");
        shot(context, "unclaimed-croesus");
        // It is dragged there as in the inventory, and the drag never clicks a run.
        // Let go on the chest, it stops at the nearest free place, which is above it.
        dragWidget(context, 250, 100);
        expectScreen(context, "Croesus");
        expectWidgetAt(context, 254, 50, 1);
        dragWidget(context, -220, 90);
        expectScreen(context, "Croesus");
        expectWidgetAt(context, 34, 140, 1);
        close(context);
        sidebar(context, "hub");
        command(context, "mock tab 12");
        context.waitTicks(25);
        expectWidget(context, "12/60");
        shot(context, "unclaimed-hud");
        command(context, "mock run F7");
        context.waitTicks(25);
        expectWidget(context, "13/60");
        command(context, "mock tab 2");
        context.waitTicks(25);
        expectWidget(context, "2/60");
        // His list is read last, so it counts, whatever the tab list still says.
        command(context, "mock croesus");
        context.waitTicks(20);
        String list = widget(context);
        if (list == null || list.equals("2/60")) throw new AssertionError("The widget ignores Croesus's list: " + list);
        openInventory(context);
        dragWidget(context, -30, -120);
        expectWidgetAt(context, 4, 20, 1);
        double[] at = widgetAt(context);
        context.getInput().setCursorPos(at[0] * 2, at[1] * 2);
        context.waitTicks(2);
        context.getInput().scroll(1);
        context.waitTicks(3);
        expectWidgetAt(context, 4, 20, 1.1);
        shot(context, "unclaimed-inventory");
        context.getInput().setCursorPos(2, 2);
        command(context, "tyche set unclaimedScale 1");
        behindOtherMods(context);
        // Elsewhere on SkyBlock too, but not on other servers.
        sidebar(context, "F7");
        if (widget(context) == null) throw new AssertionError("The unclaimed chests aren't shown in a dungeon");
        unclaimedPlaces(context);
        command(context, "tyche set unclaimedShown false");
        context.waitTicks(3);
        expectWidget(context, null);
        command(context, "tyche set unclaimedShown true");
        sidebar(context, "none");
        expectWidget(context, null);
        command(context, "mock tab off");
    }

    /** What another mod adds to the inventory lies on top of the unclaimed chests and the tracker, and gets its clicks. */
    private static void behindOtherMods(ClientGameTestContext context) {
        openInventory(context);
        double[] at = widgetAt(context);
        // It covers the count, but not the chest beside it.
        int x = (int) at[0] + 6, y = (int) at[1] - 8, w = 90, h = 20;
        context.runOnClient(mc -> {
            EditBox field = new EditBox(mc.font, x, y, w, h, Component.literal("Search"));
            field.setHint(Component.literal("Search or calculate..."));
            try {
                Method add = Screen.class.getDeclaredMethod("addRenderableWidget", GuiEventListener.class);
                add.setAccessible(true);
                add.invoke(mc.gui.screen(), field);
            } catch (ReflectiveOperationException e) {
                throw new AssertionError("Minecraft changed, update RunThrough", e);
            }
        });
        context.getInput().setCursorPos(2, 2);
        shot(context, "unclaimed-behind-field");
        if (widget(context) == null) throw new AssertionError("The unclaimed chests are hidden with a field over them");
        int[] with = pixels(context, "field-with", x, y, w, h);
        command(context, "tyche set unclaimedShown false");
        int[] without = pixels(context, "field-without", x, y, w, h);
        command(context, "tyche set unclaimedShown true");
        if (!Arrays.equals(with, without)) throw new AssertionError("The unclaimed chests are drawn over another mod's field");
        // Held on the field, it stays where it is, and the field gets the click.
        int wasX = context.computeOnClient(mc -> TycheClient.settings().unclaimedX), wasY = context.computeOnClient(mc -> TycheClient.settings().unclaimedY);
        context.getInput().setCursorPos((x + 8) * 2, (y + 8) * 2);
        context.waitTicks(2);
        context.getInput().holdMouse(InputConstants.MOUSE_BUTTON_LEFT);
        context.waitTicks(2);
        context.getInput().setCursorPos((x + 38) * 2, (y + 38) * 2);
        context.waitTicks(2);
        context.getInput().releaseMouse(InputConstants.MOUSE_BUTTON_LEFT);
        context.waitTicks(2);
        expectWidgetAt(context, wasX, wasY, 1);
        if (!context.computeOnClient(mc -> mc.gui.screen().getFocused() instanceof EditBox)) throw new AssertionError("The field over the unclaimed chests got no click");
        // By the chest it is still dragged, and let go on the inventory it goes to the nearest free place, where it can be seen.
        dragWidget(context, 270, 80);
        int[] now = context.computeOnClient(mc -> new int[]{TycheClient.settings().unclaimedX, TycheClient.settings().unclaimedY, mc.gui.screen().width, mc.gui.screen().height});
        if (now[0] == wasX && now[1] == wasY) throw new AssertionError("The unclaimed chests can't be dragged beside a field");
        if (meet(now[0], now[1], 40, 15, (now[2] - 176) / 2, (now[3] - 166) / 2, 176, 166)) throw new AssertionError("The unclaimed chests went behind the inventory, to " + now[0] + "," + now[1]);
        shot(context, "unclaimed-beside-inventory");
        context.runOnClient(mc -> {
            TycheClient.settings().unclaimedX = wasX;
            TycheClient.settings().unclaimedY = wasY;
            TycheClient.saveSettings();
        });
        close(context);
        openInventory(context);
    }

    /** What is on screen in this area, given in GUI pixels. */
    private static int[] pixels(ClientGameTestContext context, String name, int x, int y, int w, int h) {
        context.waitTicks(3);
        try {
            return ImageIO.read(context.takeScreenshot("kit-" + name).toFile()).getRGB(x * 2, y * 2, w * 2, h * 2, null, 0, w * 2);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** Each place has its own switch, and a change of server shows nothing until the new one is known. Ends in a dungeon. */
    private static void unclaimedPlaces(ClientGameTestContext context) {
        Map<String, String> places = new LinkedHashMap<>();
        places.put("hub", "unclaimedInHub");
        places.put("F7", "unclaimedInDungeons");
        places.put("kuudra", "unclaimedInKuudra");
        places.put("off", "unclaimedElsewhere");
        command(context, "mock tab off");
        for (String at : places.keySet()) {
            for (String field : places.values()) command(context, "tyche set " + field + " " + field.equals(places.get(at)));
            for (String now : places.keySet()) {
                // Without a tab list it takes a while to be sure that it is none of the others, so that is tried twice.
                if (now.equals("off") && places.get(at).matches("unclaimedIn(Hub|Dungeons)")) continue;
                sidebar(context, now);
                if (now.equals("off")) context.waitTicks(110);
                if (widget(context) != null != now.equals(at)) throw new AssertionError("Set to " + at + ", in " + now + " the widget says " + widget(context));
            }
        }
        for (String field : places.values()) command(context, "tyche set " + field + " true");
        context.waitTicks(3);
        if (widget(context) == null) throw new AssertionError("The unclaimed chests aren't back everywhere");
        sidebar(context, "F7");
    }

    /** What the widget says, or null when it isn't on screen. */
    private static String widget(ClientGameTestContext context) {
        return context.computeOnClient(mc -> (String) widgetField("shown"));
    }

    private static Object widgetField(String field) {
        try {
            Field f = UnclaimedWidget.class.getDeclaredField(field);
            f.setAccessible(true);
            return f.get(null);
        } catch (ReflectiveOperationException e) {
            throw new AssertionError("UnclaimedWidget changed, update RunThrough", e);
        }
    }

    private static void expectWidget(ClientGameTestContext context, String expected) {
        String now = widget(context);
        if (!java.util.Objects.equals(now, expected)) throw new AssertionError("The widget says " + now + ", not " + expected);
    }

    private static void expectWidgetAt(ClientGameTestContext context, int x, int y, double scale) {
        String at = context.computeOnClient(mc -> TycheClient.settings().unclaimedX + " " + TycheClient.settings().unclaimedY + " " + TycheClient.settings().unclaimedScale);
        String expected = x + " " + y + " " + scale;
        if (!at.equals(expected)) throw new AssertionError("The widget is at " + at + ", not " + expected);
    }

    /** A place on the widget to hold it by. */
    private static double[] widgetAt(ClientGameTestContext context) {
        return context.computeOnClient(mc -> new double[]{TycheClient.settings().unclaimedX + 10, TycheClient.settings().unclaimedY + 6});
    }

    private static void dragWidget(ClientGameTestContext context, int dx, int dy) {
        double[] at = widgetAt(context);
        context.getInput().setCursorPos(at[0] * 2, at[1] * 2);
        context.waitTicks(2);
        context.getInput().holdMouse(InputConstants.MOUSE_BUTTON_LEFT);
        context.waitTicks(2);
        context.getInput().setCursorPos((at[0] + dx) * 2, (at[1] + dy) * 2);
        context.waitTicks(2);
        context.getInput().releaseMouse(InputConstants.MOUSE_BUTTON_LEFT);
        context.waitTicks(2);
        context.getInput().setCursorPos(2, 2);
    }

    /** A Kuudra run's menu: both chests' profits, and the one that makes more has the green slot. */
    private static void kuudraRun(ClientGameTestContext context) {
        command(context, "mock reset");
        // Whatever rolls, the key decides which chest is better, and no chest is worth a reroll.
        kismetPrice(context, 1e12);
        command(context, "tyche kuudra key INFERNAL 0");
        for (String tier : List.of("Basic", "Hot", "Burning", "Fiery", "Infernal")) {
            command(context, "mock croesus");
            command(context, "mock kuudra " + tier);
            waitForPrices(context);
            expectPanel(context, "Profit: ");
            click(context, "Go Back");
            expectScreen(context, "Kuudra - " + tier);
            List<String> rows = profits(context);
            if (rows.size() != 2 || rows.stream().noneMatch(r -> r.startsWith("Free Chest +"))) throw new AssertionError("Not both chests: " + rows);
            String paid = rows.stream().filter(r -> r.startsWith("Paid Chest ")).findFirst().orElseThrow().substring("Paid Chest ".length()).replace("*", "");
            // The essence that pays for the key counts without its bonus until the boosts are read, and that can mark the wrong chest.
            expectPanel(context, "For exact profits, run /tyche setup");
            expectBesideChest(context);
            click(context, "Paid Chest");
            expectScreen(context, "Paid Chest");
            expectPanel(context, "Profit: " + paid);
            expectPanel(context, " before the key)");
            click(context, "Go Back");
        }
        profits(context);
        if (!marks(context).equals(List.of("Paid Chest BEST false"))) throw new AssertionError("Green is " + marks(context));
        shot(context, "kuudra-run");
        staysWhileClicked(context, "Paid Chest");
        command(context, "tyche kuudra key INFERNAL 1000m");
        context.waitTicks(8);
        if (!marks(context).equals(List.of("Free Chest BEST false"))) throw new AssertionError("With a key at a billion green is " + marks(context));
        click(context, "Paid Chest");
        expectPanel(context, "The Free Chest makes more: +");
        shot(context, "kuudra-free-chest");
        click(context, "Go Back");
        context.waitTicks(8);
        command(context, "tyche set croesusProfits false");
        context.waitTicks(8);
        if (!panel(context).isEmpty() || !marks(context).isEmpty()) throw new AssertionError("Profits are off, but it shows " + panel(context));
        // The unclaimed chests can be moved here even without the panel, from which the mod would know the menu.
        dragWidget(context, 30, 120);
        expectWidgetAt(context, 34, 140, 1);
        dragWidget(context, -30, -120);
        expectWidgetAt(context, 4, 20, 1);
        expectScreen(context, "Kuudra - Infernal");
        command(context, "tyche set croesusProfits true");
        command(context, "tyche kuudra key INFERNAL 0");
        click(context, "Paid Chest");
        waitForPrices(context);
        rerollAnyway(context);
        waitForPrices(context);
        command(context, "tyche kuudra key INFERNAL default");
        click(context, "Open Reward Chest");
        command(context, "mock croesus");
        context.runOnClient(mc -> {
            AbstractContainerScreen<?> screen = (AbstractContainerScreen<?>) mc.gui.screen();
            // The last of the five Kuudra runs.
            mc.gameMode.handleContainerInput(screen.getMenu().containerId, 32, 0, ContainerInput.PICKUP, mc.player);
        });
        context.waitTicks(6);
        expectScreen(context, "Kuudra - Infernal");
        if (!profits(context).equals(List.of("Paid Chest Opened", "Free Chest Can't open")) || !marks(context).isEmpty()) {
            throw new AssertionError("After opening it: " + profits(context) + ", green " + marks(context));
        }
        expectPanelWithout(context, "/tyche setup");
        kismetPrice(context, null);
        close(context);
        command(context, "mock reset");
    }

    /** Waits for a row of the panel, such as "Oldest unclaimed is number 59 of 60", that starts like this. */
    private static void expectRow(ClientGameTestContext context, String start) {
        List<String> rows = List.of();
        for (int i = 0; i < 40; i++) {
            context.waitTicks(10);
            rows = rows(context);
            if (rows.stream().anyMatch(r -> r.startsWith(start))) return;
        }
        throw new AssertionError("No \"" + start + "\" in " + rows + " " + panel(context));
    }

    /** The panel's lines with something at the right edge. */
    private static List<String> rows(ClientGameTestContext context) {
        return context.computeOnClient(mc -> {
            List<String> out = new ArrayList<>();
            for (Object line : (List<?>) hidden(Overlay.class, null, "cached")) {
                if (hidden(line.getClass(), line, "right") instanceof Component right) {
                    out.add(((Component) hidden(line.getClass(), line, "text")).getString() + " " + right.getString());
                }
            }
            return out;
        });
    }

    /** The number on the reroll feather, from the inventory, the sack's menu and the chat about sacks. */
    private static void kismetCount(ClientGameTestContext context) {
        command(context, "mock kismets 3");
        command(context, "mock chest M7 NECRON_HANDLE");
        expectCount(context, "3+"); // the sack may hold more
        command(context, "mock sack 12");
        close(context);
        command(context, "mock chest M7 NECRON_HANDLE");
        expectCount(context, "15");
        waitForPrices(context);
        shot(context, "kismet-count");
        context.runOnClient(mc -> mc.gui.setScreen(TycheMenu.at(null, MenuCategory.PRICES)));
        context.waitTicks(10);
        shot(context, "menu-kismets");
        context.runOnClient(mc -> mc.gui.setScreen(null));
        command(context, "mock chest M7 NECRON_HANDLE");
        // Another profile has another sack.
        command(context, "mock profile 2");
        expectCount(context, "3+");
        command(context, "mock profile 1");
        expectCount(context, "15");
        command(context, "mock kuudra INFERNAL");
        expectCount(context, "15");
        // The chat says it later: two were taken out of the sack since the look into it, then four put in.
        command(context, "mock kismets 5");
        command(context, "mock sackchat -2");
        expectCount(context, "15");
        command(context, "mock kismets 1");
        command(context, "mock sackchat 4");
        expectCount(context, "15");
        command(context, "tyche set kismetCount false");
        expectCount(context, null);
        command(context, "tyche set kismetCount true");
        rerollAnyway(context);
        expectCount(context, null); // no second reroll to count for
        // The kit takes no Kismet from the inventory, so this one was the sack's.
        command(context, "mock sackchat -1");
        command(context, "mock storage");
        command(context, "mock kuudra INFERNAL");
        expectCount(context, "14");
        // The next reroll takes one off at once, and the chat that says so later takes off no other.
        rerollAnyway(context);
        context.waitTicks(40);
        command(context, "mock storage");
        command(context, "mock kuudra INFERNAL");
        expectCount(context, "13");
        command(context, "mock sackchat -1");
        command(context, "mock storage");
        command(context, "mock kuudra INFERNAL");
        expectCount(context, "13");
        // Three more are taken out before the next look, and the chat says it after that.
        command(context, "mock kismets 4");
        command(context, "mock sack 10");
        close(context);
        command(context, "mock sackchat -3");
        command(context, "mock kuudra INFERNAL");
        expectCount(context, "14");
        command(context, "mock kismets 0");
        command(context, "mock sack 0");
        close(context);
        command(context, "mock kuudra INFERNAL");
        expectCount(context, "0");
        waitForPrices(context);
        shot(context, "kismet-count-none");
        for (String other : List.of("mock croesus", "mock storage", "mock sack 5")) {
            command(context, other);
            expectCount(context, null);
        }
        close(context);
        command(context, "mock reset");
    }

    /** The green box on the reroll button: only beside KISMET, for as long as that stands, in dungeons and at Vesuvius. */
    private static void rerollMark(ClientGameTestContext context) {
        command(context, "mock sack 12");
        close(context);
        kismetPrice(context, -1e12);
        command(context, "mock run M7");
        command(context, "mock reward M7 NECRON_HANDLE");
        waitForPrices(context);
        expectHeadline(context, "KISMET");
        expectRerollBox(context, "reroll-marked", true);
        // A price that is known and only looked up again doesn't take it away.
        setLookingUp(context, "NECRON_HANDLE", true);
        try {
            for (int i = 0; i < 30; i++) {
                context.waitTicks(1);
                if (!marksReroll(context)) throw new AssertionError("The mark went out while a price is looked up again: " + panel(context));
            }
        } finally {
            setLookingUp(context, "NECRON_HANDLE", false);
        }
        // It goes with the verdict, and with the panel.
        kismetPrice(context, 1e12);
        expectPanel(context, "Profit: +");
        if (panel(context).contains("KISMET")) throw new AssertionError("KISMET at a price that nothing is worth: " + panel(context));
        expectRerollBox(context, "reroll-not-marked", false);
        kismetPrice(context, -1e12);
        expectHeadline(context, "KISMET");
        context.runOnClient(mc -> TycheClient.settings().enabled = false);
        expectRerollBox(context, "reroll-mark-off", false);
        context.runOnClient(mc -> TycheClient.settings().enabled = true);
        expectHeadline(context, "KISMET");
        // Without a Kismet the advice is the same, and a click on the button is what brings the one to buy it.
        command(context, "mock kismets 0");
        command(context, "mock sack 0");
        close(context);
        command(context, "mock reward M7 NECRON_HANDLE");
        expectCount(context, "0");
        waitForPrices(context);
        expectHeadline(context, "KISMET");
        expectRerollBox(context, "reroll-marked-no-kismet", true);
        clickFeather(context);
        expectNoSecondReroll(context);
        expectRerollBox(context, "reroll-mark-used", false);

        withSetPrices(context, () -> {
            command(context, "mock vesuvius");
            context.waitTicks(10);
            context.runOnClient(mc -> pickSlot(mc, 13));
            context.waitTicks(6);
            click(context, "Paid Chest");
            expectScreen(context, "Paid Chest");
            waitForPrices(context);
            expectHeadline(context, "KISMET");
            expectRerollBox(context, "reroll-marked-kuudra", true);
            clickFeather(context);
                expectNoSecondReroll(context);
            expectRerollBox(context, "reroll-mark-used-kuudra", false);
        });
        kismetPrice(context, null);
        close(context);
        command(context, "mock reset");
    }

    /** Whether the open chest's reroll button is the one marked. */
    private static boolean marksReroll(ClientGameTestContext context) {
        return context.computeOnClient(mc -> {
            Slot slot = (Slot) hidden(Overlay.class, null, "toReroll");
            if (slot == null) return false;
            String name = slot.getItem().getHoverName().getString();
            if (!name.equals("Reroll Chest")) throw new AssertionError(name + " is marked in place of the reroll button");
            return true;
        });
    }

    /** The reroll button is marked beside KISMET, and beside nothing else. */
    private static void expectRerollMark(ClientGameTestContext context) {
        boolean kismet = panel(context).contains("KISMET");
        if (marksReroll(context) != kismet) throw new AssertionError("The reroll button is " + (kismet ? "not " : "") + "marked beside " + panel(context));
    }

    /** The same on the screen itself: the edge of the button's slot has the boost check's green on all four sides, or on none. Looks away from the number on it. */
    private static void expectRerollBox(ClientGameTestContext context, String name, boolean expected) {
        // Opening a menu puts the mouse in its middle, where the tooltip of what it is on covers the button.
        context.getInput().setCursorPos(2, 2);
        context.waitTicks(8);
        double[] at = slot(context, "Reroll Chest");
        try {
            BufferedImage picture = ImageIO.read(context.takeScreenshot("kit-" + name).toFile());
            int green = overlayInt("GREEN");
            for (double[] side : new double[][]{{-8.5, -5}, {8.5, -5}, {-5, -8.5}, {-5, 8.5}}) {
                int pixel = picture.getRGB((int) ((at[0] + side[0]) * 2), (int) ((at[1] + side[1]) * 2));
                boolean is = true;
                for (int shift = 0; shift <= 16; shift += 8) is &= Math.abs((pixel >> shift & 0xFF) - (green >> shift & 0xFF)) < 16;
                if (is != expected) throw new AssertionError(name + ": the button's edge is " + Integer.toHexString(pixel));
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** What is written on the feather, null for nothing. */
    private static void expectCount(ClientGameTestContext context, String text) {
        context.waitTicks(8);
        String shown = context.computeOnClient(mc -> {
            try {
                Class<?> count = Class.forName("dev.lokaa.tyche.client.KismetCount");
                return hidden(count, null, "feather") == null ? null : (String) hidden(count, null, "text");
            } catch (ClassNotFoundException e) {
                throw new AssertionError(e);
            }
        });
        if (!Objects.equals(shown, text)) throw new AssertionError("The feather says " + shown + ", not " + text);
        if (text == null) return;
        KismetStock.Count menu = context.computeOnClient(mc -> MenuData.kismets());
        String said = menu.sack() == null ? menu.inventory() + "+" : String.valueOf(menu.inventory() + menu.sack());
        if (!said.equals(text)) throw new AssertionError("The menu says " + said + ", not " + text);
    }

    /** The list in a run's menu as "Bedrock Chest +2.10M", once every price is there. */
    static List<String> profits(ClientGameTestContext context) {
        List<String> rows = List.of();
        for (int i = 0; i < 60; i++) {
            context.waitTicks(10);
            rows = rows(context);
            if (!rows.isEmpty() && rows.stream().noneMatch(r -> r.endsWith("..."))) break;
        }
        LOG.info("PROFITS {} {}", rows, panel(context));
        if (rows.isEmpty() || rows.stream().anyMatch(r -> r.endsWith("..."))) throw new AssertionError("No profits: " + panel(context));
        return rows;
    }

    /** The marked slots as "name color feather". */
    static List<String> marks(ClientGameTestContext context) {
        return context.computeOnClient(mc -> {
            Class<?> screen = croesusScreen();
            List<String> out = new ArrayList<>();
            for (Object mark : (List<?>) hidden(screen, null, "marks")) {
                Slot slot = (Slot) hidden(mark.getClass(), mark, "slot");
                Object color = hidden(mark.getClass(), mark, "color");
                String name = "another color";
                for (String c : List.of("BEST", "REROLL", "UNOPENED", "DONE", "WORTH_KEY", "NONE")) if (color.equals(markColor(c))) name = c;
                out.add(slot.getItem().getHoverName().getString() + " " + name + " " + hidden(mark.getClass(), mark, "feather"));
            }
            return out;
        });
    }

    /** The colours the marks start with, as in Settings. */
    private static int markColor(String mark) {
        return switch (mark) {
            case "BEST" -> 0xC022C55E;
            case "REROLL" -> 0xC0FFAA00;
            case "REROLL_ROW" -> 0x50FFAA00;
            case "BEST_ROW" -> 0x5022C55E;
            case "UNOPENED" -> 0x9022C55E;
            case "DONE" -> 0x90DC2626;
            case "NONE" -> 0;
            case "WORTH_KEY" -> 0xC038BDF8;
            case "KEY_ROW" -> 0x5038BDF8;
            default -> throw new AssertionError(mark);
        };
    }

    private static Class<?> croesusScreen() {
        try {
            return Class.forName("dev.lokaa.tyche.client.CroesusScreen");
        } catch (ClassNotFoundException e) {
            throw new AssertionError(e);
        }
    }

    static Object hidden(Class<?> type, Object of, String field) {
        try {
            Field f = type.getDeclaredField(field);
            f.setAccessible(true);
            return f.get(of);
        } catch (ReflectiveOperationException e) {
            throw new AssertionError(type.getSimpleName() + " changed, update RunThrough", e);
        }
    }

    static void expectRun(ClientGameTestContext context, String run, String color, boolean feather) {
        List<String> marks = marks(context);
        if (!marks.contains(run + " " + color + " " + feather)) throw new AssertionError(run + " isn't " + color + ", feather " + feather + ": " + marks);
        if (marks.size() != LootTables.all().size() + KuudraTables.all().size()) throw new AssertionError("Marked something that isn't a run: " + marks);
    }

    /** The same once its prices are there, for a run without a used reroll. */
    private static void expectRunSoon(ClientGameTestContext context, String run, String color) {
        for (int i = 0; i < 40 && !marks(context).contains(run + " " + color + " false"); i++) context.waitTicks(10);
        expectRun(context, run, color, false);
    }

    /** Opens each chest in a run's list and compares its Profit with the list's. */
    private static void expectSameWhenOpen(ClientGameTestContext context, List<String> rows) {
        for (String row : rows) {
            String chest = row.substring(0, row.indexOf(' ')), profit = row.substring(row.lastIndexOf(' ') + 1).replace("*", "");
            click(context, chest);
            expectScreen(context, chest);
            expectPanel(context, "Profit: ");
            String open = panel(context).stream().filter(l -> l.startsWith("Profit: ")).findFirst().orElseThrow();
            if (!open.equals("Profit: " + profit)) throw new AssertionError("Croesus said " + row + ", the open chest says " + open);
            click(context, "Go Back");
        }
    }

    /** The first chest of the list is the one with the green slot, if it makes a profit. */
    private static void expectGreen(ClientGameTestContext context, List<String> rows) {
        String first = rows.get(0).substring(0, rows.get(0).indexOf(' '));
        if (!rows.get(0).contains("+") || !marks(context).contains(first + " BEST false")) throw new AssertionError(rows + ", but green is " + marks(context));
    }

    /** With essence so dear and keys so cheap that every chest is worth a key, whatever its loot. */
    private static void withKeyWorth(ClientGameTestContext context, Runnable check) {
        command(context, "tyche price ESSENCE_UNDEAD 1m");
        command(context, "tyche price DUNGEON_CHEST_KEY 1");
        context.waitTicks(8);
        check.run();
        command(context, "tyche price ESSENCE_UNDEAD clear");
        command(context, "tyche price DUNGEON_CHEST_KEY clear");
        context.waitTicks(8);
    }

    /** The first chests of the list have these colours, on their slots and behind their rows, and the others none. */
    private static void expectToOpen(ClientGameTestContext context, String... colors) {
        List<String> rows = profits(context), expected = new ArrayList<>();
        for (int i = 0; i < colors.length; i++) expected.add(rows.get(i).substring(0, rows.get(i).indexOf(' ')) + " " + colors[i] + " false");
        if (!marks(context).equals(expected)) throw new AssertionError(rows + " has the slots " + marks(context) + ", not " + expected);
        List<String> behind = context.computeOnClient(mc -> {
            List<String> out = new ArrayList<>();
            for (Object line : (List<?>) hidden(Overlay.class, null, "cached")) {
                Object color = hidden(line.getClass(), line, "background");
                if (color.equals(0)) continue;
                out.add(color.equals(markColor("BEST_ROW")) ? "BEST" : color.equals(markColor("KEY_ROW")) ? "WORTH_KEY" : "another color");
            }
            return out;
        });
        if (!behind.equals(List.of(colors))) throw new AssertionError("Behind the rows of " + rows + " is " + behind);
    }

    /** Each time the game refuses a chest or a reroll for want of a key or a feather, one button for the Bazaar comes below its line. */
    private static void buyButtons(ClientGameTestContext context) {
        command(context, "mock nokismet on");
        command(context, "mock chest M7 NECRON_HANDLE");
        expectBuyButton(context, "You need a Kismet Feather to reroll this chest.", "Kismet Feather", () -> rerollAnyway(context));

        // The first chest of a run takes no key. Croesus closes the menu when he refuses the second.
        command(context, "mock nokey on");
        command(context, "mock chest M7 NECRON_HANDLE");
        click(context, "Go Back");
        CHAT.clear();
        click(context, "Wood");
        click(context, "Open Reward Chest");
        if (CHAT.stream().anyMatch(l -> l.startsWith("[TY] Need a "))) throw new AssertionError("A button without a refusal: " + CHAT);
        for (int attempt = 0; attempt < 2; attempt++) {
            command(context, "mock croesus");
            context.waitTicks(12);
            click(context, "Master Mode The Catacombs - Floor VII");
            click(context, "Bedrock");
            expectBuyButton(context, "You need a Dungeon Chest Key to open another chest!", "Dungeon Chest Key", () -> click(context, "Open Reward Chest"));
        }
        command(context, "mock reset");
    }

    /** A refused click gets one button, right below Hypixel's line. Only a click on it sends the command, which this server doesn't have and repeats. */
    private static void expectBuyButton(ClientGameTestContext context, String refusal, String item, Runnable refused) {
        CHAT.clear();
        refused.run();
        context.waitTicks(20);
        List<String> expected = List.of(refusal, "[TY] Need a " + item + "? [Buy one at the Bazaar]");
        if (!CHAT.equals(expected)) throw new AssertionError("The chat says " + CHAT + ", not " + expected);
        Component line = LINES.getLast();
        context.runOnClient(mc -> expectOneLine(mc, line));
        close(context);
        context.getInput().pressKey(options -> options.keyChat);
        context.waitTicks(3);
        shot(context, "buy-" + item.toLowerCase(Locale.ROOT).replace(' ', '-'));
        context.getInput().pressKey(InputConstants.KEY_ESCAPE);
        context.waitTicks(3);
        clickBesideChat(context);
        if (CHAT.stream().filter(l -> l.startsWith("bz " + item + "<--")).count() != 1) throw new AssertionError("The button didn't send /bz " + item + " once: " + CHAT);
    }

    /** Pictures of what the commands say, for a look at how it reads. */
    private static void chatLook(ClientGameTestContext context) {
        close(context);
        for (List<String> commands : List.of(List.of("tyche status"), List.of("tyche help"), List.of("tyche setup status", "tyche rng", "tyche toggle", "tyche toggle",
                "tyche price RECOMBOBULATOR_3000 7m", "tyche price RECOMBOBULATOR_3000 clear", "tyche floor X9", "tyche tracker reset lifetime"))) {
            commands.forEach(c -> command(context, c));
            context.getInput().pressKey(options -> options.keyChat);
            context.waitTicks(3);
            shot(context, "chat-" + commands.getFirst().replace(' ', '-'));
            context.getInput().pressKey(InputConstants.KEY_ESCAPE);
            context.waitTicks(3);
        }
    }

    /** The button below /tyche help runs this. */
    private static void commandsPage(ClientGameTestContext context) {
        close(context);
        command(context, "tyche commands");
        shot(context, "chat-commands-page");
        String open = context.computeOnClient(mc -> mc.gui.screen() == null ? "nothing" : mc.gui.screen().getClass().getSimpleName());
        if (!open.equals("TycheMenu")) throw new AssertionError("/tyche commands opened " + open);
        close(context);
    }

    private static void queue(ClientGameTestContext context) {
        close(context);
        for (int i = 1; i <= 7; i++) {
            for (String mode : List.of("f", "m")) shortcut(context, mode + i);
            if (i <= 5) shortcut(context, "t" + i);
        }
    }

    private static void shortcut(ClientGameTestContext context, String name) {
        CHAT.clear();
        command(context, name);
        LOG.info("QUEUE /{} -> {}", name, CHAT);
        expectChat("Hypixel would now send you to");
    }

    // ---- helpers ----

    static void command(ClientGameTestContext context, String command) {
        context.runOnClient(mc -> mc.player.connection.sendCommand(command));
        context.waitTicks(6);
    }

    static void close(ClientGameTestContext context) {
        context.runOnClient(mc -> {
            if (mc.gui.screen() != null) mc.player.closeContainer();
        });
        context.waitTicks(3);
    }

    /** How far behind the kit's server may be before a menu that should be there counts as missing. */
    private static final int SLOW_TICKS = 60;

    /** Clicks the menu item with this name. */
    static void click(ClientGameTestContext context, String name) {
        clickNow(context, name);
        context.waitTicks(6);
    }

    /** The same without a wait after it. While the machine is busy, a menu can be open some ticks before its items are there. */
    static void clickNow(ClientGameTestContext context, String name) {
        for (int i = 0; !clickIfThere(context, name); i++) {
            if (i == SLOW_TICKS) throw new AssertionError("No " + name + " in " + title(context));
            context.waitTicks(1);
        }
    }

    private static boolean clickIfThere(ClientGameTestContext context, String name) {
        return context.computeOnClient(mc -> {
            if (!(mc.gui.screen() instanceof AbstractContainerScreen<?> screen)) return false;
            for (int i = 0; i < 54; i++) {
                if (!screen.getMenu().slots.get(i).getItem().getHoverName().getString().equals(name)) continue;
                mc.gameMode.handleContainerInput(screen.getMenu().containerId, i, 0, ContainerInput.PICKUP, mc.player);
                return true;
            }
            return false;
        });
    }

    /** Opens the chat and clicks a button at the end of its newest line with the mouse, the way a player does. */
    private static void clickChat(ClientGameTestContext context, String button) {
        String newest = LINES.get(LINES.size() - 1).getString();
        if (!newest.endsWith(button)) throw new AssertionError("The newest line has no " + button + ": " + newest);
        clickChat(context, newest, button);
    }

    /** Clicks a button in the newest chat line that starts like this. The lines below it must fit the chat's width too. */
    private static void clickChat(ClientGameTestContext context, String start, String button) {
        int index = LINES.size() - 1;
        while (!LINES.get(index).getString().startsWith(start)) index--;
        Component line = LINES.get(index);
        int up = LINES.size() - 1 - index;
        String before = line.getString().substring(0, line.getString().indexOf(button));
        String shot = "chat-" + (start + button).replaceAll("\\W+", "-").toLowerCase();
        context.getInput().pressKey(options -> options.keyChat);
        context.waitTicks(3);
        double[] at = context.computeOnClient(mc -> {
            for (Component l : LINES.subList(LINES.size() - 1 - up, LINES.size())) expectOneLine(mc, l);
            double gui = mc.getWindow().getGuiScale();
            // Chat text starts 4 to the right, and its newest line ends 40 above the bottom. A line is 9 high.
            return new double[]{(4 + mc.font.width(before) + mc.font.width(button) / 2.0) * gui, (mc.getWindow().getGuiScaledHeight() - 40 - 4 - 9 * up) * gui};
        });
        context.getInput().setCursorPos(at[0], at[1]);
        context.waitTicks(2);
        shot(context, shot);
        context.getInput().pressMouse(InputConstants.MOUSE_BUTTON_LEFT);
        context.waitTicks(8);
    }

    static void expectLine(String pattern) {
        if (CHAT.stream().noneMatch(l -> l.matches("\\[TY] " + pattern))) throw new AssertionError("No line like " + pattern + ": " + CHAT);
    }

    private static void expectNoLine(String pattern) {
        for (String l : List.copyOf(CHAT)) if (l.matches(pattern)) throw new AssertionError("Unexpected line: " + l);
    }

    /** The title on screen. The game has no getter for it. */
    private static void expectTitle(ClientGameTestContext context, String text) {
        String title = context.computeOnClient(mc -> {
            try {
                Field f = mc.gui.hud.getClass().getDeclaredField("title");
                f.setAccessible(true);
                return f.get(mc.gui.hud) instanceof Component c ? c.getString() : "nothing";
            } catch (ReflectiveOperationException e) {
                throw new AssertionError("Can't read the title", e);
            }
        });
        if (!title.equals(text)) throw new AssertionError("Expected the title " + text + ", not " + title);
    }

    static void shot(ClientGameTestContext context, String name) {
        context.waitTicks(8);
        context.takeScreenshot("kit-" + name);
    }

    static void expectScreen(ClientGameTestContext context, String title) {
        for (int i = 0; i < SLOW_TICKS && !title(context).equals(title); i++) context.waitTicks(1);
        if (!title(context).equals(title)) throw new AssertionError("Expected " + title + ", but " + title(context) + " is open");
    }

    /** The panel's text. It has no other way out, so this looks inside Overlay. */
    private static List<String> panel(ClientGameTestContext context) {
        return context.computeOnClient(mc -> {
            try {
                Field cached = Overlay.class.getDeclaredField("cached");
                cached.setAccessible(true);
                List<String> out = new ArrayList<>();
                for (Object line : (List<?>) cached.get(null)) {
                    Method text = line.getClass().getDeclaredMethod("text");
                    text.setAccessible(true);
                    out.add(((Component) text.invoke(line)).getString());
                }
                return out;
            } catch (ReflectiveOperationException e) {
                throw new AssertionError("Overlay changed, update RunThrough.panel", e);
            }
        });
    }

    private static void expectPanel(ClientGameTestContext context, String text) {
        context.waitTicks(10);
        // Drops picked at random may still need their price.
        for (int i = 0; i < 60 && panel(context).stream().anyMatch(l -> l.startsWith("Waiting for the price")); i++) context.waitTicks(10);
        List<String> lines = panel(context);
        LOG.info("PANEL {}", lines);
        if (lines.stream().noneMatch(l -> l.contains(text))) throw new AssertionError("No \"" + text + "\" in the panel: " + lines);
        expectBesideChest(context);
        expectColors(context);
        expectRerollMark(context);
    }

    /** KISMET is gold. A chest that makes coins has nothing red, whatever the verdict. One that loses some has a red Profit. */
    private static void expectColors(ClientGameTestContext context) {
        context.runOnClient(mc -> {
            int green = overlayInt("GREEN"), red = overlayInt("RED"), border = overlayInt("cachedBorder");
            Map<String, Integer> colors = new LinkedHashMap<>();
            for (Object line : (List<?>) hidden(Overlay.class, null, "cached")) {
                colors.put(((Component) hidden(line.getClass(), line, "text")).getString(), (Integer) hidden(line.getClass(), line, "color"));
            }
            String profit = colors.keySet().stream().filter(l -> l.startsWith("Profit: ")).findFirst().orElse(null);
            if (profit == null) return;
            boolean gain = !profit.startsWith("Profit: -");
            LOG.info("COLORS {} border {} {}", profit, Integer.toHexString(border), colors);
            if (colors.get(profit) != (gain ? green : red)) throw new AssertionError("Wrong colour for " + profit);
            if (gain && (border == red || colors.containsValue(red))) throw new AssertionError("Red on a chest that makes coins: " + colors);
            Integer no = colors.get("DON'T KISMET"), yes = colors.get("KISMET");
            Integer open = colors.get("OPEN");
            if (open != null && (open != green || border != green || !gain)) throw new AssertionError("OPEN isn't green, or on a chest that makes nothing: " + colors);
            if (no != null && (no != border || no != (gain ? green : red))) throw new AssertionError("Wrong colour for DON'T KISMET at " + profit);
            Integer gone = colors.getOrDefault("ALREADY REROLLED", colors.get("REROLL USED"));
            if (gone != null && gone != overlayInt("WHITE")) throw new AssertionError("The used reroll is coloured as if it were good or bad news");
            if (yes != null && (yes != border || yes != overlayInt("GOLD"))) throw new AssertionError("KISMET isn't gold");
        });
    }

    private static void expectBesideChest(ClientGameTestContext context) {
        context.runOnClient(mc -> {
            int left = (mc.gui.screen().width - 176) / 2;
            int x = overlayInt("lastX"), right = x + overlayInt("lastW");
            LOG.info("PLACE panel {} to {}, chest {} to {}", x, right, left, left + 176);
            if (x < left + 176 && right > left) throw new AssertionError("The panel covers the chest");
        });
    }

    private static void expectOnScreen(ClientGameTestContext context) {
        context.runOnClient(mc -> {
            int x = overlayInt("lastX"), y = overlayInt("lastY"), right = x + overlayInt("lastW"), bottom = y + overlayInt("lastH");
            LOG.info("PLACE panel {} to {}, {} to {} of {}x{}", x, right, y, bottom, mc.gui.screen().width, mc.gui.screen().height);
            if (x < 0 || y < 0 || right > mc.gui.screen().width || bottom > mc.gui.screen().height) throw new AssertionError("The panel leaves the screen");
        });
    }

    private static int overlayInt(String field) {
        try {
            Field f = Overlay.class.getDeclaredField(field);
            f.setAccessible(true);
            return f.getInt(null);
        } catch (ReflectiveOperationException e) {
            throw new AssertionError("Overlay changed, update RunThrough", e);
        }
    }

    private static void expectChat(String text) {
        if (CHAT.stream().noneMatch(l -> l.contains(text))) throw new AssertionError("No \"" + text + "\" in chat: " + CHAT);
    }
}
