package dev.lokaa.tyche.test;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.platform.TextInputManager;
import dev.lokaa.tyche.client.HudPreview;
import dev.lokaa.tyche.client.MenuData;
import dev.lokaa.tyche.client.TrackerWatcher;
import dev.lokaa.tyche.client.TycheClient;
import dev.lokaa.tyche.client.menu.EditHudScreen;
import dev.lokaa.tyche.client.menu.MenuScreen;
import dev.lokaa.tyche.client.menu.TycheMenu;
import dev.lokaa.tyche.config.ConfigIO;
import dev.lokaa.tyche.config.SettingsCopy;
import dev.lokaa.tyche.core.ChestReading;
import dev.lokaa.tyche.core.CommandInfo;
import dev.lokaa.tyche.core.DropBoosts;
import dev.lokaa.tyche.core.KuudraTracker;
import dev.lokaa.tyche.core.LootNames;
import dev.lokaa.tyche.core.LootTables;
import dev.lokaa.tyche.core.MenuCategory;
import dev.lokaa.tyche.core.ProfitTracker;
import dev.lokaa.tyche.core.RngMeterState;
import dev.lokaa.tyche.core.SettingInfo;
import dev.lokaa.tyche.core.Settings;
import dev.lokaa.tyche.core.TrackerSpot;
import dev.lokaa.tyche.core.TrackerStats;
import dev.lokaa.tyche.gametest.GameClock;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.input.KeyEvent;

import java.lang.reflect.Field;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Opens the menu with /tyche, changes every setting the way a player would and takes a screenshot of each page. It asks the menu
 * where its controls are, by name, so it doesn't depend on the layout.
 */
@SuppressWarnings("UnstableApiUsage")
public final class MenuTest implements FabricClientGameTest {

    /** 960x540 at GUI scale 2 is 480x270, the same as 1080p at the automatic scale. */
    private static final int WIDTH = 960, HEIGHT = 540, GUI = 2;

    @Override
    public void runTest(ClientGameTestContext context) {
        context.getInput().resizeWindow(WIDTH, HEIGHT);
        context.runOnClient(mc -> mc.options.guiScale().set(GUI));
        try (TestSingleplayerContext world = context.worldBuilder().create(); GameClock clock = GameClock.skipIdleTime(context, () -> false)) {
            context.waitTicks(40);
            // Something to show, and nothing that moves while the test looks for it.
            context.runOnClient(mc -> {
                TycheClient.settings().menuMotion = Settings.MenuMotion.OFF;
                meter("F5", 2000).selected = "NONE";
                meter("F7", 4200);
                meter("M7", 1_000_000);
                statistics();
            });
            context.runOnClient(mc -> mc.player.connection.sendCommand("tyche"));
            context.waitTicks(5);
            expect(context, "Tyche");
            shortName(context);
            pages(context);
            search(context);
            everySetting(context);
            otherRows(context);
            shortcuts(context);
            tracker(context);
            kuudraTracker(context);
            clipboard(context);
            motion(context);
            look(context);
            editHud(context);
            sizes(context);
            meters(context);

            // Running the setup swaps the menu for its first step.
            open(context, "setup");
            click(context, "setup");
            expect(context, "Boost Check");
            shot(context, "menu-boost-check");
        }
    }

    // ---- The pages

    /** The sidebar goes to every category, and the menu opens where it was left. */
    private static void pages(ClientGameTestContext context) {
        for (MenuCategory category : MenuCategory.all()) {
            click(context, "side:" + category);
            away(context);
            shot(context, "menu-" + category.name().toLowerCase(java.util.Locale.ROOT).replace('_', '-'));
        }
        context.getInput().scroll(-60);
        context.waitTicks(2);
        shot(context, "menu-advanced-end");
        need(context, "resetAll");
        kuudraRows(context);
        folding(context);
        commands(context);
        click(context, "side:PRICES");
        close(context);
        chat(context, "/ty");
        need(context, "kismetMode:BUY_ORDER");
        // The folded parts open with a click on their row and come into view.
        closeFolders(context);
        open(context, "items");
        click(context, "items:row");
        context.waitTicks(2);
        shot(context, "menu-items");
        need(context, "itemPrice:add");
        open(context, "boosts");
        click(context, "boosts:row");
        shot(context, "menu-boosts");
        need(context, "boosts:row");
        // The last of its rows: this year's dyes, and a switch for what no menu shows.
        scrollTo(context, "palette");
        context.getInput().scroll(-3);
        context.waitTicks(10);
        shot(context, "menu-dyes");
        for (boolean used : new boolean[]{true, false}) {
            click(context, "palette");
            if (context.computeOnClient(mc -> TycheClient.settings().boosts.paintPalette) != used) throw new AssertionError("The palette isn't " + used);
        }
        open(context, "countTentacleDye");
        shot(context, "menu-tentacle-dye");
        open(context, "boosts");
        click(context, "side:VERDICT");
        need(context, "setup");
    }

    /** What is about Kuudra is on the page of what it does, and the warnings about it lead there. */
    private static void kuudraRows(ClientGameTestContext context) {
        for (String[] row : new String[][]{{"kuudraMandible", "VERDICT"}, {"kuudraTier", "VERDICT"}, {"forcedTier", "VERDICT"}, {"boost:PETS", "VERDICT"}, {"ahTaxPct", "VERDICT"},
                {"key:BASIC", "PRICES"}, {"key:INFERNAL", "PRICES"}, {"resetKuudraSession", "TRACKER"}, {"resetKuudraLifetime", "TRACKER"}, {"kuudraArmour", "PRICES"}}) {
            // Going to one of Kuudra's turns the page of the trackers to Kuudra.
            context.runOnClient(mc -> mc.gui.setScreen(TycheMenu.tracker(null, false)));
            open(context, row[0]);
            if (!row[0].equals("boost:PETS")) need(context, row[0].equals("kuudraArmour") ? "kuudraArmour:SELL" : row[0]);
            String page = context.computeOnClient(mc -> memory("category"));
            if (!page.equals(row[1])) throw new AssertionError(row[0] + " is on the page " + page);
            shot(context, "menu-kuudra-" + row[0].replace(':', '-'));
        }
        // The two trackers share a page, which has no say in what the one on screen shows.
        Settings.TrackerGame game = context.computeOnClient(mc -> TycheClient.settings().trackerGame);
        openKuudra(context);
        need(context, "tier:5");
        expectGone(context, "floor:7");
        click(context, "trackerMode:DUNGEONS");
        need(context, "floor:7");
        expectGone(context, "tier:5");
        click(context, "trackerMode:KUUDRA");
        need(context, "kuudraTrackerPeriod:SESSION");
        if (context.computeOnClient(mc -> TycheClient.settings().trackerGame) != game) throw new AssertionError("The menu changed the tracker on screen");
        // The search finds both, and its heading turns the page to the right one.
        click(context, "trackerMode:DUNGEONS");
        find(context, "which tiers");
        shot(context, "menu-search-tiers");
        click(context, "heading:Profit Trackers  \u203a  Kuudra  \u203a  Statistics");
        need(context, "tier:5");
        context.runOnClient(mc -> mc.gui.setScreen(TycheMenu.tracker(null, false)));
    }

    /** The arrow beside a setting folds its rows away and back without changing them, and going to one of them unfolds it. */
    private static void folding(ClientGameTestContext context) {
        open(context, "unclaimedShown");
        context.runOnClient(mc -> TycheClient.settings().unclaimedElsewhere = false);
        click(context, "unclaimedShown:collapse");
        context.waitTicks(10);
        shot(context, "menu-folded");
        if (context.computeOnClient(mc -> TycheClient.settings().unclaimedElsewhere || !TycheClient.settings().unclaimedShown))
            throw new AssertionError("Folding changed a setting");
        if (context.computeOnClient(mc -> !memory("closed").contains("unclaimedShown"))) throw new AssertionError("The rows weren't folded away");
        open(context, "unclaimedInKuudra");
        need(context, "unclaimedInKuudra");
        if (context.computeOnClient(mc -> memory("closed").contains("unclaimedShown"))) throw new AssertionError("Going to a row didn't unfold it");
        context.runOnClient(mc -> TycheClient.settings().unclaimedElsewhere = true);
    }

    /** /tyche commands opens them all, in a folder. */
    private static void commands(ClientGameTestContext context) {
        close(context);
        chat(context, "/ty commands");
        shot(context, "menu-commands");
        for (CommandInfo c : CommandInfo.ALL) {
            context.runOnClient(mc -> mc.gui.setScreen(TycheMenu.commands(null)));
            context.waitTicks(3);
            scrollTo(context, "command:" + c.usage());
        }
        // Each is found by its words too.
        find(context, "kuudra tracker toggle");
        need(context, "command:/tyche kuudra tracker toggle");
        click(context, "searchClear");
        open(context, "commands");
        click(context, "commands:row");
        expectGone(context, "command:/tyche or /ty");
    }

    /** A folder whose name matches doesn't spill all that is in it, and a click on it there opens it on its page. */
    private static void searchFolders(ClientGameTestContext context) {
        find(context, "fixed item");
        need(context, "items:row");
        expectGone(context, "itemPrice:add");
        click(context, "items:row");
        context.waitTicks(10);
        shot(context, "menu-folder-from-search");
        need(context, "itemPrice:add");
        find(context, "edit hud");
        need(context, "editHud");
        click(context, "searchClear");
    }

    private static void closeFolders(ClientGameTestContext context) {
        for (String folder : List.of("items", "boosts", "commands")) {
            if (!context.computeOnClient(mc -> memory("open").contains(folder))) continue;
            open(context, folder);
            click(context, folder + ":row");
        }
    }

    /** What the menu remembers of where it was left. */
    private static String memory(String field) {
        try {
            Class<?> type = Class.forName("dev.lokaa.tyche.client.menu.MenuMemory");
            java.lang.reflect.Method get = type.getDeclaredMethod("get");
            get.setAccessible(true);
            Field f = type.getDeclaredField(field);
            f.setAccessible(true);
            return String.valueOf(f.get(get.invoke(null)));
        } catch (ReflectiveOperationException e) {
            throw new AssertionError(e);
        }
    }

    /** /ty, typed in chat, does what /tyche does: alone it opens the menu, and its subcommands work. */
    private static void shortName(ClientGameTestContext context) {
        close(context);
        for (boolean on : new boolean[]{false, true}) {
            chat(context, "/ty toggle");
            boolean now = context.computeOnClient(mc -> TycheClient.settings().trackerShown);
            if (now != on) throw new AssertionError("After /ty toggle dungeons in the tracker are " + (now ? "on" : "off"));
            if (!context.computeOnClient(mc -> TycheClient.settings().enabled)) throw new AssertionError("/ty toggle turned the chest panel off");
        }
        chat(context, "/ty tracker");
        expect(context, "Tyche");
        need(context, "floor:7");
        close(context);
        for (boolean on : new boolean[]{false, true}) {
            chat(context, "/ty kuudra tracker toggle");
            if (context.computeOnClient(mc -> TycheClient.settings().kuudraTrackerShown) != on) throw new AssertionError("/ty kuudra tracker toggle didn't turn Kuudra " + (on ? "on" : "off"));
        }
        chat(context, "/ty kuudra tracker");
        expect(context, "Tyche");
        need(context, "tier:5");
        close(context);
        chat(context, "/ty");
        expect(context, "Tyche");
    }

    private static void search(ClientGameTestContext context) {
        // Letters go to the search without a click on it first.
        click(context, "side:GENERAL");
        context.getInput().pressKey(InputConstants.KEY_ESCAPE);
        context.waitTicks(3);
        chat(context, "/ty");
        // A key typed while no box is open starts a search.
        context.getInput().pressKey(InputConstants.KEY_T);
        context.waitTicks(2);
        String typed = context.computeOnClient(mc -> memory("search"));
        if (!typed.equals("t")) throw new AssertionError("Typing didn't start a search, it holds \"" + typed + "\"");
        context.getInput().pressKey(InputConstants.KEY_ESCAPE);
        context.waitTicks(2);
        find(context, "tax");
        away(context);
        shot(context, "menu-search");
        need(context, "bzTaxPct");
        need(context, "ahTaxPct");
        expectGone(context, "kismetMode");
        // A result's heading goes to where it is on its page.
        click(context, "heading:Reroll Verdict  \u203a  Your boosts");
        context.waitTicks(10);
        shot(context, "menu-from-search");
        if (!context.computeOnClient(mc -> memory("category")).equals("VERDICT")) throw new AssertionError("The heading didn't open the page of the verdict");
        need(context, "boosts:row");
        need(context, "jump:Your boosts");
        searchFolders(context);
        // And the buttons under a page's title go to its headings.
        click(context, "side:CROESUS");
        click(context, "jump:Unclaimed runs");
        context.waitTicks(10);
        shot(context, "menu-jump");
        need(context, "unclaimedShown");
        // The last heading is too short to reach the top, and is still marked at the bottom or when its button is clicked.
        click(context, "side:ADVANCED");
        context.getInput().scroll(-100);
        context.waitTicks(10);
        shot(context, "menu-bottom");
        expectHeading(context, "Your settings");
        click(context, "jump:Price sources");
        context.waitTicks(10);
        expectHeading(context, "Price sources");
        click(context, "jump:Your settings");
        context.waitTicks(10);
        expectHeading(context, "Your settings");
        click(context, "side:GENERAL");
        find(context, "tax");
        // Escape empties the search and leaves it, and then closes the menu.
        context.getInput().pressKey(InputConstants.KEY_ESCAPE);
        context.waitTicks(2);
        expect(context, "Tyche");
        expectTextInput(context, false);
        need(context, "enabled");
        find(context, "no such thing");
        shot(context, "menu-search-nothing");
        expectGone(context, "enabled");
        click(context, "searchClear");
        need(context, "enabled");
        // What is folded away is found too, and so are the commands.
        find(context, "sounds command");
        need(context, "command:/tyche sounds");
        find(context, "kuudra key");
        scrollTo(context, "key:INFERNAL");
        // A category closes the search.
        click(context, "side:CROESUS");
        need(context, "croesusProfits");
        expectTextInput(context, false);
    }

    // ---- Every setting

    /** Every setting shows, can be changed by the mouse and the keys, is saved, goes back to its default and is found by its name. */
    static void everySetting(ClientGameTestContext context) {
        // Those that belong to a switch only show while it is on.
        context.runOnClient(mc -> {
            Settings s = TycheClient.settings();
            s.unclaimedShown = s.trackerShown = s.kuudraTrackerShown = s.croesusKeys = true;
        });
        for (SettingInfo i : SettingInfo.list(ConfigIO.settableFields())) {
            if (i.field().equals("menuMotion")) continue; // this test needs it off, see look()
            String field = i.field();
            context.runOnClient(mc -> ConfigIO.set(TycheClient.settings(), field, text(start(field))));
            if (field.equals("unclaimedShown")) context.runOnClient(mc -> TycheClient.settings().unclaimedShown = false);
            open(context, field);
            Object before = value(context, field);
            change(context, i);
            Object now = value(context, field);
            if (Objects.equals(before, now)) throw new AssertionError(field + " can't be changed, it is still " + now);
            expectSaved(context, field, now);
            if (SettingInfo.fact(field)) {
                // Nothing resets it, and both ways are an answer to what the chat would ask.
                expectGone(context, field + ":reset");
                expectMandible(context, true);
                click(context, field);
                expectMandible(context, false);
                expectSaved(context, field, false);
            } else if (start(field) instanceof Boolean || twoChoices(i, start(field))) {
                // Two values need no arrow back: a click on the other one does it.
                expectGone(context, field + ":reset");
                context.runOnClient(mc -> ConfigIO.set(TycheClient.settings(), field, text(start(field))));
            } else if (!Objects.equals(now, start(field))) {
                click(context, field + ":reset");
                now = value(context, field);
                if (!Objects.equals(now, start(field))) throw new AssertionError(field + " was reset to " + now + ", not " + start(field));
                expectSaved(context, field, now);
                expectGone(context, field + ":reset");
            }
            context.runOnClient(mc -> mc.gui.setScreen(new TycheMenu(null)));
            context.waitTicks(1);
            String parent = i.parent();
            if (parent != null) context.runOnClient(mc -> ConfigIO.set(TycheClient.settings(), parent, "false"));
            find(context, i.label());
            scrollTo(context, control(i));
            if (parent != null) context.runOnClient(mc -> ConfigIO.set(TycheClient.settings(), parent, "true"));
            context.runOnClient(mc -> mc.gui.setScreen(null));
            if (field.equals("unclaimedShown")) context.runOnClient(mc -> TycheClient.settings().unclaimedShown = true);
        }
        refused(context);
        idle(context);
        resetCategory(context);
        resetTax(context);
    }

    private static void expectMandible(ClientGameTestContext context, boolean unlocked) {
        context.runOnClient(mc -> {
            Settings s = TycheClient.settings();
            if (s.kuudraMandible != unlocked || s.mandibleUnknown()) throw new AssertionError("The Kuudra Mandible is " + s.kuudraMandible + ", and the chat would "
                    + (s.mandibleUnknown() ? "still ask" : "no longer ask"));
        });
    }

    /** Uses the setting's control. */
    private static void change(ClientGameTestContext context, SettingInfo i) {
        String field = i.field();
        Object now = value(context, field);
        if (now instanceof Boolean) {
            click(context, field);
        } else if (!i.choices().isEmpty()) {
            SettingInfo.Choice other = i.choices().stream().filter(c -> !c.equals(i.chosen(now))).findFirst().orElseThrow();
            if (i.choices().size() > 3) {
                click(context, field);
                shot(context, "menu-list-" + field);
                click(context, field + ":" + other.label());
                if (i.many()) { // it is still open for the next tick
                    context.getInput().pressKey(InputConstants.KEY_ESCAPE);
                    context.waitTicks(2);
                }
            } else {
                click(context, field + ":" + other.value());
            }
        } else if (i.color()) {
            click(context, field);
            if (field.equals("markDone")) shot(context, "menu-colour");
            click(context, field + ":ready3");
            context.getInput().pressKey(InputConstants.KEY_ESCAPE);
            context.waitTicks(2);
            if (!value(context, field).equals("#0072B2")) throw new AssertionError(field + " is " + value(context, field) + " after picking #0072B2");
        } else if (i.key()) {
            click(context, field);
            context.getInput().pressMouse(InputConstants.MOUSE_BUTTON_MIDDLE);
            context.waitTicks(2);
            if (!value(context, field).equals("key.mouse.middle")) throw new AssertionError(field + " is " + value(context, field));
        } else if (i.upTo() != null) {
            range(context, i);
        } else {
            if (i.slider() != null) {
                // Dragged from where it is to its end.
                drag(context, field + ":slider", 1);
                double at = ((Number) value(context, field)).doubleValue();
                if (at != i.slider().max()) throw new AssertionError(field + " was dragged to " + at + ", not to its end at " + i.slider().max());
                expectSaved(context, field, value(context, field));
            }
            String typed = now instanceof String ? "http://127.0.0.1:9" : field.equals("menuOpacity") ? "80" : field.equals("menuScale") ? "1.2" : now instanceof Integer && ConfigIO.limits(field) != null && ConfigIO.limits(field)[0] > 7 ? "300"
                    : now instanceof Integer ? "7" : "2.5";
            enter(context, field, typed);
            Object is = value(context, field);
            boolean same = is instanceof Number n ? n.doubleValue() == Double.parseDouble(typed) : typed.equals(is);
            if (!same) throw new AssertionError(field + " is " + is + " after typing " + typed);
        }
    }

    /** Both ends of a range: each handle, two numbers typed, one for both, and what can't be. */
    private static void range(ClientGameTestContext context, SettingInfo i) {
        String low = i.field(), high = i.upTo();
        int min = (int) i.slider().min(), max = (int) i.slider().max(), step = (int) i.slider().step();
        shot(context, "menu-range-" + low);
        // The one that is nearer goes to its end.
        enter(context, low, min + " - " + (min + step));
        drag(context, low + ":slider", 0.5f, 1);
        expectRange(context, i, min, max);
        enter(context, low, (min + step) + " - " + max);
        drag(context, low + ":slider", 0, 0);
        expectRange(context, i, min, max);
        // Neither passes the other.
        enter(context, low, (min + step) + " - " + (min + 2 * step));
        expectRange(context, i, min + step, min + 2 * step);
        drag(context, low + ":slider", 0, 1);
        expectRange(context, i, min + 2 * step, min + 2 * step);
        // Typed the wrong way round, it is the same range.
        enter(context, low, max + " - " + (min + step));
        expectRange(context, i, min + step, max);
        enter(context, low, String.valueOf(min + 2 * step));
        // From the same place, the way it is dragged tells which one it is.
        drag(context, low + ":slider", 0.98f, 0.5f);
        int[] now = context.computeOnClient(mc -> new int[]{((Number) ConfigIO.get(TycheClient.settings(), low)).intValue(), ((Number) ConfigIO.get(TycheClient.settings(), high)).intValue()});
        if (now[0] != min + 2 * step || now[1] <= now[0]) throw new AssertionError("Dragged apart to " + now[0] + " and " + now[1]);
        enter(context, low, String.valueOf(min + step));
        expectRange(context, i, min + step, min + step);
        drag(context, low + ":slider", 0, 0);
        expectRange(context, i, min, min + step);
        enter(context, low, String.valueOf(min + step));
        for (String bad : new String[]{(min - 1) + " - " + max, min + " - " + (max + 1), "abc"}) {
            enter(context, low, bad);
            expectRange(context, i, min + step, min + step);
        }
        enter(context, low, min + i.unit() + " to " + (min + step) + i.unit());
        expectRange(context, i, min, min + step);
        expectSaved(context, high, value(context, high));
    }

    private static void expectRange(ClientGameTestContext context, SettingInfo i, int low, int high) {
        String now = value(context, i.field()) + " - " + value(context, i.upTo());
        if (!now.equals(low + " - " + high)) throw new AssertionError(i.field() + " is " + now + ", not " + low + " - " + high);
    }

    /** The control that has to be there for the setting to be usable. */
    private static String control(SettingInfo i) {
        return i.choices().isEmpty() || i.choices().size() > 3 ? i.field() : i.field() + ":" + i.choices().getFirst().value();
    }

    /** A number that can't be is refused, with the reason in its row, and the old one stays. */
    private static void refused(ClientGameTestContext context) {
        open(context, "bzTaxPct");
        for (String bad : new String[]{"101", "abc"}) {
            enter(context, "bzTaxPct", bad);
            double tax = context.computeOnClient(mc -> TycheClient.settings().bzTaxPct);
            if (tax != 1.25) throw new AssertionError("Bazaar tax became " + tax + " after typing " + bad);
        }
        away(context);
        shot(context, "menu-tax-refused");
        // Escape leaves the box and what was typed.
        click(context, "bzTaxPct");
        type(context, "1");
        context.getInput().pressKey(InputConstants.KEY_ESCAPE);
        context.waitTicks(2);
        expect(context, "Tyche");
        double tax = context.computeOnClient(mc -> TycheClient.settings().bzTaxPct);
        if (tax != 1.25) throw new AssertionError("Escape saved a tax of " + tax);
        // A click elsewhere saves it, and coins can be short.
        open(context, "kismetManualPrice");
        click(context, "kismetManualPrice");
        type(context, "1.6m");
        click(context, "search");
        Double price = context.computeOnClient(mc -> TycheClient.settings().kismetManualPrice);
        if (price == null || price != 1.6e6) throw new AssertionError("The fixed Kismet price is " + price + ", not 1.6m");
        // Emptied, it is off again.
        enter(context, "kismetManualPrice", "");
        price = context.computeOnClient(mc -> TycheClient.settings().kismetManualPrice);
        if (price != null) throw new AssertionError("The fixed Kismet price is still " + price);
    }

    /** What another setting switches off is grey, does nothing and leads to that setting. */
    private static void idle(ClientGameTestContext context) {
        context.runOnClient(mc -> TycheClient.settings().enabled = false);
        open(context, "croesusRuns");
        away(context);
        shot(context, "menu-greyed-out");
        click(context, "croesusRuns:idle");
        if (!context.computeOnClient(mc -> TycheClient.settings().croesusRuns)) throw new AssertionError("A greyed out switch was switched");
        click(context, "enabled");
        if (!context.computeOnClient(mc -> TycheClient.settings().enabled)) throw new AssertionError("The greyed out row didn't lead to the switch that brings it back");
    }

    /** Resetting a category takes two clicks with a countdown between them, leaves the others alone and can be undone. */
    private static void resetCategory(ClientGameTestContext context) {
        context.runOnClient(mc -> {
            TycheClient.settings().panelDetails = true;
            TycheClient.settings().countEssence = false;
        });
        open(context, MenuCategory.CROESUS);
        click(context, "resetCategory");
        if (!context.computeOnClient(mc -> TycheClient.settings().panelDetails)) throw new AssertionError("One click reset the category");
        // Armed for this page, it isn't for the next one, although its button is in the same place.
        pass(context, 3100);
        click(context, "side:VERDICT");
        click(context, "resetCategory");
        if (context.computeOnClient(mc -> TycheClient.settings().countEssence)) throw new AssertionError("The reset was armed for another category");
        open(context, MenuCategory.CROESUS);
        click(context, "resetCategory");
        pass(context, 3100);
        click(context, "resetCategory");
        away(context);
        shot(context, "menu-reset-category");
        if (context.computeOnClient(mc -> TycheClient.settings().panelDetails)) throw new AssertionError("The category wasn't reset");
        if (context.computeOnClient(mc -> TycheClient.settings().countEssence)) throw new AssertionError("Another category was reset too");
        click(context, "toast");
        if (!context.computeOnClient(mc -> TycheClient.settings().panelDetails)) throw new AssertionError("The reset wasn't undone");
        context.runOnClient(mc -> TycheClient.settings().countEssence = true);
        // The other way back to a default, with the right button.
        open(context, "panelDetails");
        point(context, "panelDetails:row", 0.2f);
        context.getInput().pressMouse(InputConstants.MOUSE_BUTTON_RIGHT);
        context.waitTicks(2);
        click(context, "menu:Restore default");
        if (context.computeOnClient(mc -> TycheClient.settings().panelDetails)) throw new AssertionError("Restore default did nothing");
    }

    /** The Bazaar tax goes back to that of the Bazaar Flipper level that was read, whichever way it is reset. */
    private static void resetTax(ClientGameTestContext context) {
        context.runOnClient(mc -> {
            TycheClient.settings().boosts.bazaarFlipper = 2;
            TycheClient.settings().bzTaxPct = 1;
        });
        open(context, "bzTaxPct");
        context.waitTicks(20);
        expectGone(context, "bzTaxPct:reset");
        for (String way : List.of("arrow", "right click", "category")) {
            context.runOnClient(mc -> TycheClient.settings().bzTaxPct = 3);
            open(context, "bzTaxPct");
            context.waitTicks(20);
            switch (way) {
                case "arrow" -> click(context, "bzTaxPct:reset");
                case "right click" -> {
                    point(context, "bzTaxPct", 0.2f);
                    context.getInput().pressMouse(InputConstants.MOUSE_BUTTON_RIGHT);
                    context.waitTicks(2);
                    click(context, "menu:Restore default");
                }
                default -> {
                    click(context, "resetCategory");
                    pass(context, 3100);
                    click(context, "resetCategory");
                }
            }
            double tax = context.computeOnClient(mc -> TycheClient.settings().bzTaxPct);
            if (tax != 1) throw new AssertionError("Reset by " + way + ", the Bazaar tax is " + tax);
        }
        context.runOnClient(mc -> {
            TycheClient.settings().boosts.bazaarFlipper = null;
            TycheClient.settings().bzTaxPct = 1.25;
        });
    }

    /** What the menu can do that is no setting: force a floor, price an item and a key. */
    private static void otherRows(ClientGameTestContext context) {
        open(context, "forcedFloor");
        click(context, "forcedFloor");
        click(context, "forcedFloor:F5");
        String forced = context.computeOnClient(mc -> MenuData.forcedFloor());
        if (!"F5".equals(forced)) throw new AssertionError("The forced floor is " + forced);
        click(context, "forcedFloor:reset");
        forced = context.computeOnClient(mc -> MenuData.forcedFloor());
        if (forced != null) throw new AssertionError("The forced floor is still " + forced);

        open(context, "key:INFERNAL");
        enter(context, "key:INFERNAL", "3m");
        Double key = context.computeOnClient(mc -> TycheClient.settings().kuudraKeyCost.get("INFERNAL"));
        if (key == null || key != 3e6) throw new AssertionError("The Infernal key costs " + key);
        click(context, "key:INFERNAL:reset");

        open(context, "itemPrice:add");
        click(context, "itemPrice:add");
        type(context, "necron's handle");
        context.waitTicks(3);
        shot(context, "menu-add-price");
        click(context, "add:NECRON_HANDLE");
        context.waitTicks(3);
        enter(context, "item:NECRON_HANDLE", "500m");
        away(context);
        shot(context, "menu-fixed-price");
        Double price = context.computeOnClient(mc -> TycheClient.settings().manualPrices.get("NECRON_HANDLE"));
        if (price == null || price != 5e8) throw new AssertionError("Necron's Handle is fixed at " + price);
        click(context, "item:NECRON_HANDLE:reset");
        if (context.computeOnClient(mc -> !TycheClient.settings().manualPrices.isEmpty())) throw new AssertionError("The fixed price is still there");
        click(context, "toast");
        expectFixed(context, 1, "undoing its removal");
        // An item without a live price isn't fixed at 0, which would make it worthless. It waits for a price to be typed.
        open(context, "itemPrice:add");
        click(context, "itemPrice:add");
        type(context, "necron");
        context.waitTicks(3);
        String unpriced = context.computeOnClient(mc -> LootNames.find("necron", 6).stream().filter(t -> TycheClient.book().get(t) == null && !TycheClient.settings().manualPrices.containsKey(t)).findFirst().orElse(null));
        if (unpriced != null) {
            click(context, "add:" + unpriced);
            context.waitTicks(3);
            expectFixed(context, 1, "picking an item without a price");
            shot(context, "menu-price-to-type");
            enter(context, "item:" + unpriced, "2m");
            expectFixed(context, 2, "typing its price");
        }
        int fixed = unpriced == null ? 1 : 2;
        context.runOnClient(mc -> TycheClient.settings().useAhSoldAverage = !new Settings().useAhSoldAverage);
        open(context, MenuCategory.PRICES);
        click(context, "resetCategory");
        pass(context, 3100);
        click(context, "resetCategory");
        expectFixed(context, fixed, "resetting the category");
        if (context.computeOnClient(mc -> TycheClient.settings().useAhSoldAverage != new Settings().useAhSoldAverage)) throw new AssertionError("The prices weren't reset");
        open(context, "clearItems");
        click(context, "clearItems");
        expectFixed(context, fixed, "one click on Clear all");
        pass(context, 3100);
        click(context, "clearItems");
        expectFixed(context, 0, "Clear all");
        click(context, "toast");
        expectFixed(context, fixed, "undoing Clear all");
        context.runOnClient(mc -> TycheClient.settings().manualPrices.clear());
    }

    private static void expectFixed(ClientGameTestContext context, int expected, String after) {
        int now = context.computeOnClient(mc -> TycheClient.settings().manualPrices.size());
        if (now != expected) throw new AssertionError("After " + after + " there are " + now + " fixed prices, not " + expected);
    }

    /** One switch turns /dh, /m5 and the rest off and on. The server here knows none of them, and its error repeats what it got. */
    private static void shortcuts(ClientGameTestContext context) {
        List<String> replies = new CopyOnWriteArrayList<>();
        ClientReceiveMessageEvents.GAME.register((message, overlay) -> replies.add(message.getString()));
        // The button beside the Kismet count closes the menu and sends Hypixel's Bazaar command, which this server doesn't have.
        open(context, "kismets");
        shot(context, "menu-kismets-bazaar");
        click(context, "kismets:bazaar");
        context.waitTicks(10);
        expect(context, "nothing");
        if (replies.stream().noneMatch(r -> r.startsWith("bz Kismet Feather<--"))) throw new AssertionError("Bazaar didn't send /bz, the server said " + replies);
        for (boolean on : new boolean[]{false, true}) {
            open(context, "shortcuts");
            click(context, "shortcuts");
            context.runOnClient(mc -> mc.gui.setScreen(null));
            context.waitTicks(3);
            expectSent(context, replies, "/dh", on ? "warp dungeon_hub" : "dh");
            expectSent(context, replies, "/m5", on ? "joininstance MASTER_CATACOMBS_FLOOR_FIVE" : "m5");
            expectSent(context, replies, "/t2", on ? "joininstance KUUDRA_HOT" : "t2");
        }
    }

    private static void expectSent(ClientGameTestContext context, List<String> replies, String typed, String sent) {
        replies.clear();
        chat(context, typed);
        context.waitTicks(10);
        if (replies.stream().noneMatch(r -> r.startsWith(sent + "<--"))) throw new AssertionError(typed + " didn't send /" + sent + ", the server said " + replies);
    }

    /** The profit tracker's filters, and its resets, of which the lifetime one needs two clicks. */
    private static void tracker(ClientGameTestContext context) {
        context.runOnClient(mc -> {
            TycheClient.settings().trackerFloor = Settings.ALL_FLOORS;
            TycheClient.settings().trackerMaster = false;
            TycheClient.settings().trackerPeriod = Settings.TrackerPeriod.SESSION;
        });
        context.runOnClient(mc -> mc.gui.setScreen(TycheMenu.tracker(null, false)));
        context.waitTicks(3);
        // A mode can be picked while all floors show.
        click(context, "floors:MASTER");
        expectFilter(context, "M1-7 SESSION");
        click(context, "floors:NORMAL");
        expectFilter(context, "F1-7 SESSION");
        click(context, "floor:7");
        expectFilter(context, "F7 SESSION");
        click(context, "floors:MASTER");
        click(context, "trackerPeriod:LIFETIME");
        expectFilter(context, "M7 LIFETIME");
        click(context, "floor:3");
        click(context, "floor:1");
        expectFilter(context, "M1/3/7 LIFETIME");
        away(context);
        shot(context, "menu-tracker-m137");
        click(context, "floor:3");
        expectFilter(context, "M1/7 LIFETIME");
        click(context, "floors:ALL");
        expectFilter(context, "null LIFETIME");

        // The session goes with one click. Lifetime takes a second one after a countdown.
        int floors = floors(context);
        if (floors == 0) throw new AssertionError("There are no statistics to reset");
        open(context, "resetLifetime");
        click(context, "resetSession");
        if (context.computeOnClient(mc -> session().floors.size()) != 0) throw new AssertionError("The session wasn't reset");
        if (floors(context) != floors) throw new AssertionError("Resetting the session changed the lifetime statistics");
        click(context, "resetLifetime");
        shot(context, "menu-tracker-wait");
        // A fast double click, and more of them, change nothing. Nor do they count later.
        for (int i = 0; i < 4; i++) click(context, "resetLifetime");
        if (floors(context) != floors) throw new AssertionError("Clicks during the countdown reset the lifetime statistics");
        pass(context, 3100);
        if (floors(context) != floors) throw new AssertionError("The clicks during the countdown were kept");
        shot(context, "menu-tracker-ask");
        // Left alone, it is what it was, so the next click only arms it.
        pass(context, 5100);
        click(context, "resetLifetime");
        if (floors(context) != floors) throw new AssertionError("The reset didn't give up");
        // On another page it is forgotten, and so it is once the menu was closed.
        pass(context, 3100);
        click(context, "side:GENERAL");
        click(context, "side:TRACKER");
        scrollTo(context, "resetLifetime");
        click(context, "resetLifetime");
        if (floors(context) != floors) throw new AssertionError("The reset was still armed after another page");
        pass(context, 3100);
        close(context);
        open(context, "resetLifetime");
        click(context, "resetLifetime");
        if (floors(context) != floors) throw new AssertionError("The reset was still armed after the menu was closed");
        pass(context, 3100);
        click(context, "resetLifetime");
        if (floors(context) != 0) throw new AssertionError("The lifetime statistics weren't reset");
    }

    private static void openKuudra(ClientGameTestContext context) {
        context.runOnClient(mc -> mc.gui.setScreen(TycheMenu.tracker(null, true)));
        context.waitTicks(3);
    }

    /** The Kuudra tracker's own filters and resets, which leave the other tracker alone. */
    private static void kuudraTracker(ClientGameTestContext context) {
        String dungeons = context.computeOnClient(mc -> TycheClient.settings().trackerPeriod + " " + TycheClient.settings().trackerFloor);
        openKuudra(context);
        click(context, "tier:5");
        click(context, "tier:4");
        expectKuudra(context, "T4/5 SESSION");
        away(context);
        shot(context, "menu-kuudra-t45");
        click(context, "tier:4");
        expectKuudra(context, "Infernal SESSION");
        click(context, "kuudraTrackerPeriod:LIFETIME");
        click(context, "tiers:ALL");
        expectKuudra(context, "null LIFETIME");
        int runs = context.computeOnClient(mc -> TrackerWatcher.kuudra().view().runs);
        if (runs == 0) throw new AssertionError("There are no Kuudra statistics to reset");
        open(context, "resetKuudraLifetime");
        click(context, "resetKuudraLifetime");
        pass(context, 3100);
        if (context.computeOnClient(mc -> TrackerWatcher.kuudra().view().runs) != runs) throw new AssertionError("One click reset Kuudra's lifetime statistics");
        shot(context, "menu-kuudra-ask");
        click(context, "resetKuudraLifetime");
        if (context.computeOnClient(mc -> TrackerWatcher.kuudra().view().runs) != 0) throw new AssertionError("Kuudra's lifetime statistics weren't reset");
        click(context, "resetKuudraSession");
        openKuudra(context);
        click(context, "kuudraTrackerPeriod:SESSION");
        if (context.computeOnClient(mc -> TrackerWatcher.kuudra().view().runs) != 0) throw new AssertionError("Kuudra's session statistics weren't reset");
        String now = context.computeOnClient(mc -> TycheClient.settings().trackerPeriod + " " + TycheClient.settings().trackerFloor);
        if (!now.equals(dungeons)) throw new AssertionError("Kuudra's filters changed the dungeons' from " + dungeons + " to " + now);
    }

    private static void expectKuudra(ClientGameTestContext context, String expected) {
        String now = context.computeOnClient(mc -> TycheClient.settings().trackedTier() + " " + TycheClient.settings().kuudraTrackerPeriod);
        if (!now.equals(expected)) throw new AssertionError("The Kuudra tracker shows " + now + ", not " + expected);
    }

    /** Has this much time go by with the menu open. */
    private static void pass(ClientGameTestContext context, long ms) {
        for (long end = System.currentTimeMillis() + ms; System.currentTimeMillis() < end; ) context.waitTicks(1);
    }

    private static int floors(ClientGameTestContext context) {
        return context.computeOnClient(mc -> TrackerWatcher.tracker().stats().lifetime.floors.size());
    }

    private static void expectFilter(ClientGameTestContext context, String expected) {
        String now = context.computeOnClient(mc -> TycheClient.settings().trackedFloor() + " " + TycheClient.settings().trackerPeriod);
        if (!now.equals(expected)) throw new AssertionError("The tracker shows " + now + ", not " + expected);
    }

    /** Settings go to the clipboard and back, and a reset of all of them can be undone. */
    private static void clipboard(ClientGameTestContext context) {
        context.runOnClient(mc -> TycheClient.settings().countEssence = false);
        open(context, "copySettings");
        click(context, "copySettings");
        String copied = context.computeOnClient(mc -> SettingsCopy.write(TycheClient.settings()));
        open(context, "resetAll");
        click(context, "resetAll");
        pass(context, 3100);
        click(context, "resetAll");
        if (!context.computeOnClient(mc -> TycheClient.settings().countEssence)) throw new AssertionError("Count Essence wasn't reset");
        // The motion goes back to its default as well.
        context.runOnClient(mc -> TycheClient.settings().menuMotion = Settings.MenuMotion.OFF);
        open(context, "pasteSettings");
        click(context, "pasteSettings");
        String now = context.computeOnClient(mc -> SettingsCopy.write(TycheClient.settings()));
        if (!now.equals(copied)) throw new AssertionError("The pasted settings are " + now + ", not " + copied);
        shot(context, "menu-pasted");
        context.runOnClient(mc -> TycheClient.settings().countEssence = true);
    }

    /** With animations on, a page and a switch come to rest and still do what was clicked. */
    private static void motion(ClientGameTestContext context) {
        for (Settings.MenuMotion motion : new Settings.MenuMotion[]{Settings.MenuMotion.FULL, Settings.MenuMotion.REDUCED}) {
            context.runOnClient(mc -> TycheClient.settings().menuMotion = motion);
            open(context, MenuCategory.PRICES);
            settle(context);
            click(context, "side:CROESUS");
            settle(context);
            click(context, "jump:List of runs");
            settle(context);
            click(context, "croesusKeys");
            settle(context);
            expectGone(context, "keyMinProfit");
            click(context, "croesusKeys");
            settle(context);
            need(context, "keyMinProfit");
        }
        context.runOnClient(mc -> TycheClient.settings().menuMotion = Settings.MenuMotion.OFF);
    }

    /** Waits until nothing moves. */
    private static void settle(ClientGameTestContext context) {
        // Animations go by the clock, not by ticks.
        for (long end = System.currentTimeMillis() + 5000; System.currentTimeMillis() < end; ) {
            context.waitTicks(1);
            if (!context.computeOnClient(mc -> ((MenuScreen) mc.gui.screen()).moving())) return;
        }
        throw new AssertionError("The menu never stops moving");
    }

    /** The page for how the menu looks: a colour changes it at once, and a search leads there like to any other page. */
    private static void look(ClientGameTestContext context) {
        open(context, "markProfit");
        away(context);
        shot(context, "menu-marks");
        open(context, "bigProfitMin");
        away(context);
        shot(context, "menu-big-profit");
        open(context, MenuCategory.GENERAL);
        find(context, "animations");
        click(context, "heading:Menu and Colours  \u203a  Menu");
        for (int i = 0; i < 2; i++) {
            if (!context.computeOnClient(mc -> memory("category")).equals("LOOK")) throw new AssertionError("The search didn't lead to the menu's looks");
            need(context, "menuMotion:FULL");
            close(context);
            chat(context, "/ty");
            expect(context, "Tyche");
        }
        away(context);
        shot(context, "menu-look");
        click(context, "menuMotion:REDUCED");
        if (context.computeOnClient(mc -> TycheClient.settings().menuMotion) != Settings.MenuMotion.REDUCED) throw new AssertionError("Reduced animations weren't chosen");
        settle(context);
        click(context, "menuMotion:OFF");
        click(context, "menuAccent");
        click(context, "menuAccent:ready8");
        enter(context, "menuAccent:hex", "#009e73");
        shot(context, "menu-accent");
        String accent = context.computeOnClient(mc -> TycheClient.settings().menuAccent);
        if (!accent.equals("#009E73")) throw new AssertionError("The accent colour is " + accent);
        click(context, "menuAccent:start");
        context.getInput().pressKey(InputConstants.KEY_ESCAPE);
        context.waitTicks(2);
        expect(context, "Tyche");
    }

    // ---- Edit HUD

    private static void editHud(ClientGameTestContext context) {
        context.runOnClient(mc -> {
            Settings s = TycheClient.settings(), start = new Settings();
            s.unclaimedShown = s.trackerShown = s.kuudraTrackerShown = true;
            s.overlayPosition = start.overlayPosition;
            s.overlayScale = 1;
            s.trackerX = start.trackerX;
            s.trackerY = start.trackerY;
            s.trackerScale = 1;
        });
        open(context, MenuCategory.GENERAL);
        click(context, "editHudSide");
        expect(context, "Edit HUD");
        shot(context, "menu-edit-hud");
        // A tracker that is a thin line while playing is whole here.
        List<Integer> whole = trackerSize(context);
        context.runOnClient(mc -> TycheClient.settings().trackerSlim = true);
        context.waitTicks(10);
        shot(context, "menu-edit-hud-slim");
        if (!trackerSize(context).equals(whole)) throw new AssertionError("The slim tracker is " + trackerSize(context) + " in Edit HUD, not " + whole);
        context.runOnClient(mc -> TycheClient.settings().trackerSlim = false);

        // The panel starts beside the chest. A click alone only selects it.
        int x = 332, y = 24;
        cursor(context, x + 10, y + 8);
        context.getInput().pressMouse(InputConstants.MOUSE_BUTTON_LEFT);
        context.waitTicks(2);
        String position = context.computeOnClient(mc -> TycheClient.settings().overlayPosition.name());
        if (!position.equals("RIGHT")) throw new AssertionError("A click without moving set the position to " + position);
        shot(context, "menu-edit-hud-panel");
        // Dragged with snapping off it goes exactly where the mouse is, and another button's release doesn't drop it.
        context.getInput().pressKey(InputConstants.KEY_S);
        context.getInput().holdMouse(InputConstants.MOUSE_BUTTON_LEFT);
        context.waitTicks(2);
        cursor(context, x - 40, y + 60);
        context.getInput().pressMouse(InputConstants.MOUSE_BUTTON_RIGHT);
        cursor(context, x - 90, y + 108);
        context.getInput().releaseMouse(InputConstants.MOUSE_BUTTON_LEFT);
        context.waitTicks(2);
        expectPanel(context, "CUSTOM 232 124");
        context.getInput().pressKey(InputConstants.KEY_RIGHT);
        context.waitTicks(2);
        expectPanel(context, "CUSTOM 233 124");
        // Undo, one step at a time.
        for (String at : new String[]{"CUSTOM 232 124", "RIGHT"}) {
            withControl(context, InputConstants.KEY_Z, 'z');
            expectPanel(context, at);
        }

        // The tracker snaps to the left edge of what is above it, and is resized by scrolling.
        context.getInput().pressKey(InputConstants.KEY_S);
        context.getInput().pressKey(InputConstants.KEY_G);
        cursor(context, 14, 48);
        context.getInput().scroll(1);
        context.waitTicks(2);
        double scale = context.computeOnClient(mc -> TycheClient.settings().trackerScale);
        if (scale != 1.1) throw new AssertionError("Scrolling made the tracker " + scale);
        shot(context, "menu-edit-hud-grid");
        context.getInput().pressKey(InputConstants.KEY_G);
        context.getInput().pressKey(InputConstants.KEY_R);
        context.waitTicks(2);
        String tracker = context.computeOnClient(mc -> TycheClient.settings().trackerX + " " + TycheClient.settings().trackerY + " " + TycheClient.settings().trackerScale);
        if (!tracker.equals("4 40 1.0")) throw new AssertionError("The tracker was put back at " + tracker);

        // At the largest size there is no room for all of the panel, so it is drawn smaller. Scrolling goes on from what shows.
        context.runOnClient(mc -> TycheClient.settings().overlayScale = 3);
        context.waitTicks(2);
        TrackerSpot.Area large = area(context, HudPreview.Element.PANEL);
        cursor(context, large.x() + large.w() / 2, large.y() + large.h() / 2);
        context.getInput().scroll(-1);
        context.waitTicks(2);
        TrackerSpot.Area smaller = area(context, HudPreview.Element.PANEL);
        if (smaller.h() >= large.h() && smaller.w() >= large.w()) throw new AssertionError("Scrolling down left the panel at " + smaller + ", and the size at " + context.computeOnClient(mc -> TycheClient.settings().overlayScale));
        context.runOnClient(mc -> TycheClient.settings().overlayScale = 1);
        context.waitTicks(2);
        cursor(context, 14, 48);
        context.waitTicks(2);

        // A right click opens its settings, and the menu leads back.
        context.getInput().pressMouse(InputConstants.MOUSE_BUTTON_RIGHT);
        context.waitTicks(3);
        expect(context, "Tyche");
        need(context, "trackerShown");
        context.getInput().pressKey(InputConstants.KEY_ESCAPE);
        context.waitTicks(3);
        expect(context, "Edit HUD");
        context.getInput().pressKey(InputConstants.KEY_ESCAPE);
        context.waitTicks(3);
        expect(context, "Tyche");
    }

    /** How large Edit HUD has the profit tracker, as width and height. */
    private static List<Integer> trackerSize(ClientGameTestContext context) {
        TrackerSpot.Area at = area(context, HudPreview.Element.TRACKER);
        return List.of(at.w(), at.h());
    }

    /** Where Edit HUD has this. */
    private static TrackerSpot.Area area(ClientGameTestContext context, HudPreview.Element element) {
        return context.computeOnClient(mc -> {
            try {
                Field places = EditHudScreen.class.getDeclaredField("places");
                places.setAccessible(true);
                return (TrackerSpot.Area) ((Map<?, ?>) places.get(mc.gui.screen())).get(element);
            } catch (ReflectiveOperationException e) {
                throw new AssertionError("EditHudScreen changed, update MenuTest", e);
            }
        });
    }

    private static void expectPanel(ClientGameTestContext context, String expected) {
        String now = context.computeOnClient(mc -> {
            Settings s = TycheClient.settings();
            return s.overlayPosition + (s.overlayPosition == Settings.OverlayPosition.CUSTOM ? " " + s.overlayX + " " + s.overlayY : "");
        });
        if (!now.equals(expected)) throw new AssertionError("The panel is at " + now + ", not " + expected);
    }

    // ---- Sizes

    /** On every GUI scale and on small screens the window fits, and its first and last controls can be used. */
    static void sizes(ClientGameTestContext context) {
        int[][] sizes = {{640, 480, 1}, {640, 480, 2}, {854, 480, 2}, {1280, 720, 1}, {1280, 720, 3}, {1280, 960, 4}, {1280, 960, 2}};
        for (int[] size : sizes) {
            for (double menuScale : new double[]{1, size[0] == 1280 ? 1.6 : 0.8}) {
                resize(context, size[0], size[1], size[2]);
                context.runOnClient(mc -> TycheClient.settings().menuScale = menuScale);
                open(context, MenuCategory.PRICES);
                String at = size[0] + "x" + size[1] + " at GUI scale " + size[2] + " and menu size " + menuScale;
                for (String id : new String[]{"close", "search", "editHudSide", "side:GENERAL", "side:TRACKER", "side:LOOK", "side:ADVANCED", "kismetMode:BUY_ORDER"}) inside(context, id, at);
                roomInSidebar(context, at);
                away(context);
                shot(context, "menu-size-" + size[0] + "-" + size[2] + (menuScale == 1 ? "" : menuScale > 1 ? "-big" : "-small"));
                click(context, "kismetMode:BUY_ORDER");
                if (context.computeOnClient(mc -> TycheClient.settings().kismetMode) != Settings.KismetMode.BUY_ORDER) throw new AssertionError("Buy order couldn't be clicked on " + at);
                click(context, "kismetMode:INSTA_BUY");
                // A list and the colour picker open inside the window.
                open(context, "kuudraTier");
                click(context, "kuudraTier");
                inside(context, "kuudraTier:Basic", at);
                inside(context, "kuudraTier:Infernal", at);
                open(context, "markKey");
                click(context, "markKey");
                inside(context, "markKey:shade", at);
                inside(context, "markKey:ready9", at);
                context.runOnClient(mc -> mc.gui.setScreen(null));
            }
        }
        context.runOnClient(mc -> TycheClient.settings().menuScale = 1);
        resize(context, WIDTH, HEIGHT, GUI);
    }

    /** The sidebar's lines have room for their text, and none lies on the next one or on the button below them. */
    private static void roomInSidebar(ClientGameTestContext context, String at) {
        float[] before = null;
        float text = 0;
        for (MenuCategory category : MenuCategory.all()) {
            float[] p = need(context, "side:" + category);
            // The text is 8.5 high where the search field is 18.
            text = need(context, "search")[3] / 18 * 8.5f;
            if (p[3] < text * 1.6f) throw new AssertionError("The sidebar is crowded, " + p[3] + " for text of " + text + ", on " + at);
            if (before != null && p[1] < before[1] + before[3] - 0.1f) throw new AssertionError(category + " lies on the one before it on " + at);
            before = p;
        }
        if (need(context, "editHudSide")[1] < before[1] + before[3]) throw new AssertionError("Edit HUD lies on the last category on " + at);
    }

    private static void resize(ClientGameTestContext context, int width, int height, int scale) {
        // The option takes no scale that the window is too small for, so the window comes first.
        context.getInput().resizeWindow(width, height);
        context.waitTicks(2);
        context.runOnClient(mc -> mc.options.guiScale().set(scale));
        context.waitTicks(2);
        String now = context.computeOnClient(mc -> mc.getWindow().getGuiScale() + " " + mc.getWindow().getGuiScaledWidth());
        String expected = scale + " " + (int) Math.ceil((double) width / scale);
        if (!now.equals(expected)) throw new AssertionError("The window has GUI scale and width " + now + ", not " + expected);
    }

    private static void inside(ClientGameTestContext context, String id, String at) {
        float[] p = need(context, id);
        boolean fits = context.computeOnClient(mc -> p[0] >= 0 && p[1] >= 0 && p[0] + p[2] <= mc.getWindow().getGuiScaledWidth() && p[1] + p[3] <= mc.getWindow().getGuiScaledHeight());
        if (!fits) throw new AssertionError(id + " is off the screen on " + at + ": " + java.util.Arrays.toString(p));
    }

    /** Every floor that was read shows its score, also without a selection, and a wrong drop shows what to go for once prices are in. */
    private static void meters(ClientGameTestContext context) {
        context.runOnClient(mc -> meter("M1", 3000).selected = LootTables.floor("M1").items().stream().filter(i -> i.name().equals("Bonzo's Mask")).findFirst().orElseThrow().key());
        open(context, "meter:M1");
        // Average prices are looked up one by one, and may not all come.
        context.waitTicks(200);
        shot(context, "menu-meters-m1");
        open(context, "meter:F7");
        context.waitTicks(100);
        shot(context, "menu-meters");
        context.runOnClient(mc -> {
            RngMeterState st = TycheClient.meter("ZOMBIE");
            st.stored = 412_500;
            st.selected = "SCYTHE_BLADE";
        });
        open(context, "meter:ENDERMAN");
        context.waitTicks(100);
        shot(context, "menu-meters-slayers");
        // The dyes are between the messages and the meters.
        open(context, "preferNecronDye");
        context.waitTicks(10);
        shot(context, "menu-meters-dyes");
        boolean below = need(context, "preferNecronDye")[1] > need(context, "rngDropAlert")[1];
        open(context, "meter:F1");
        context.waitTicks(10);
        shot(context, "menu-meters-dyes-last");
        if (!below || need(context, "keepDyeSelected")[1] >= need(context, "meter:F1:open")[1]) throw new AssertionError("The dyes aren't between the messages and the meters");
        context.runOnClient(mc -> TycheClient.settings().slayerMeters = false);
        open(context, "slayerMeters");
        context.waitTicks(20);
        shot(context, "menu-meters-no-slayers");
        expectGone(context, "meter:ZOMBIE");
        expectGone(context, "preferSlayerDyes");
        expectGone(context, "preferBurger");
        context.runOnClient(mc -> TycheClient.settings().slayerMeters = true);
        context.waitTicks(20);
        need(context, "meter:ZOMBIE:open");
        open(context, "preferSlayerDyes");
        click(context, "preferSlayerDyes");
        context.waitTicks(10);
        // It stays open, so that several can be ticked.
        for (String slayer : List.of("Zombie", "Blaze", "Wolf", "Wolf")) {
            click(context, "preferSlayerDyes:" + slayer);
            context.waitTicks(3);
        }
        shot(context, "menu-slayer-dyes");
        String ticked = context.computeOnClient(mc -> TycheClient.settings().preferSlayerDyes);
        if (!ticked.equals("ZOMBIE,BLAZE")) throw new AssertionError("Ticked: " + ticked);
        context.getInput().pressKey(InputConstants.KEY_ESCAPE);
        context.waitTicks(3);
        open(context, "preferBurger");
        click(context, "preferBurger");
        context.waitTicks(10);
        shot(context, "menu-slayer-burger");
        if (!context.computeOnClient(mc -> TycheClient.settings().preferBurger)) throw new AssertionError("The burger isn't preferred");
        // The floor's name closes the menu and sends Hypixel's /rng command, which this server doesn't have.
        List<String> replies = new CopyOnWriteArrayList<>();
        ClientReceiveMessageEvents.GAME.register((message, overlay) -> replies.add(message.getString()));
        for (String[] f : new String[][]{{"F7", "rng cata 7"}, {"M1", "rng cata M1"}, {"ENDERMAN", "rng slayer enderman"}}) {
            open(context, "meter:" + f[0]);
            context.waitTicks(3);
            point(context, "meter:" + f[0] + ":open", 0.5f);
            context.waitTicks(10);
            shot(context, "menu-meters-hover-" + f[0]);
            click(context, "meter:" + f[0] + ":open");
            context.waitTicks(10);
            expect(context, "nothing");
            if (replies.stream().noneMatch(r -> r.startsWith(f[1] + "<--"))) throw new AssertionError(f[0] + " didn't send /" + f[1] + ", the server said " + replies);
        }
    }

    // ---- What is in it

    /** Fills in a meter as if its menu had been read. */
    private static RngMeterState meter(String floor, double score) {
        RngMeterState st = TycheClient.meter(floor);
        st.selected = LootTables.floor(floor).defaultRngTarget();
        st.stored = score;
        return st;
    }

    /** As after a few runs. */
    private static void statistics() {
        for (TrackerStats.Totals period : List.of(session(), TrackerWatcher.tracker().stats().lifetime)) {
            TrackerStats.Bucket b = new TrackerStats.Bucket();
            b.runs = 14;
            b.chests = 17;
            b.rerolls = 2;
            b.loot = 21_400_000;
            b.costs = 5_600_000;
            b.kismets = 3_400_000;
            b.judged = 2;
            b.gained = 4_700_000;
            period.floors.put("M7", b);
        }
        // Kuudra's are counted, because nothing outside the tracker can fill them in.
        KuudraTracker kuudra = TrackerWatcher.kuudra();
        List<ChestReading.ChestItem> items = List.of(new ChestReading.ChestItem(null, "Crimson Essence x2000", List.of(), 1), new ChestReading.ChestItem("KUUDRA_TEETH", "Kuudra Teeth", List.of(), 3));
        for (int i = 0; i < 9; i++) {
            kuudra.list();
            kuudra.runMenu(i % 3 == 0 ? "FIERY" : "INFERNAL");
            kuudra.opened(true);
            kuudra.look("Paid", new ChestReading("Paid Chest", items, null, false, true, false, false, List.of("Cost", (i % 3 == 0 ? "Fiery" : "Infernal") + " Kuudra Key", "", "Click to open!")), new Object());
            if (i % 4 == 1) kuudra.chat("You used a Kismet Feather!");
            kuudra.chat(i == 5 ? "  FREE CHEST REWARDS" : "  PAID CHEST REWARDS");
        }
        DropBoosts b = TycheClient.settings().boosts;
        b.treasurePct = 3;
        b.catacombsBox = b.echoOfBoxes = b.echoOfEchoes = b.essenceOfCrimson = b.echoOfEssence = b.kuudrasBox = b.pity = 10;
    }

    /** What was counted since the game started, which the tracker keeps to itself. */
    private static TrackerStats.Totals session() {
        try {
            Field f = ProfitTracker.class.getDeclaredField("counts");
            f.setAccessible(true);
            Object counts = f.get(TrackerWatcher.tracker());
            f = counts.getClass().getDeclaredField("session");
            f.setAccessible(true);
            return (TrackerStats.Totals) f.get(counts);
        } catch (ReflectiveOperationException e) {
            throw new AssertionError(e);
        }
    }

    private static boolean twoChoices(SettingInfo i, Object start) {
        if (!i.choices().isEmpty()) return i.choices().size() == 2;
        return start instanceof Enum<?> e && e.getDeclaringClass().getEnumConstants().length == 2;
    }

    private static Object start(String field) {
        return ConfigIO.get(new Settings().normalise(), field);
    }

    private static String text(Object value) {
        return value == null ? "clear" : value.toString();
    }

    private static Object value(ClientGameTestContext context, String field) {
        return context.computeOnClient(mc -> ConfigIO.get(TycheClient.settings(), field));
    }

    /** The file has it too, which may take a moment. */
    private static void expectSaved(ClientGameTestContext context, String field, Object value) {
        Object saved = null;
        for (int i = 0; i < 40; i++) {
            saved = ConfigIO.get(ConfigIO.load(FabricLoader.getInstance().getConfigDir().resolve(TycheClient.MOD_ID + ".json")), field);
            if (Objects.equals(saved, value)) return;
            context.waitTicks(1);
        }
        throw new AssertionError(field + " is saved as " + saved + ", not " + value);
    }

    // ---- Mouse and keys

    /** Opens the menu afresh at the row of a setting. */
    static void open(ClientGameTestContext context, String field) {
        context.runOnClient(mc -> mc.gui.setScreen(TycheMenu.at(null, field)));
        // One frame to lay it out, one more to scroll there.
        context.waitTicks(3);
    }

    private static void open(ClientGameTestContext context, MenuCategory category) {
        context.runOnClient(mc -> mc.gui.setScreen(TycheMenu.at(null, category)));
        context.waitTicks(3);
    }

    private static void close(ClientGameTestContext context) {
        context.getInput().pressKey(InputConstants.KEY_ESCAPE);
        context.waitTicks(3);
        expect(context, "nothing");
    }

    private static void chat(ClientGameTestContext context, String text) {
        context.getInput().pressKey(options -> options.keyChat);
        context.waitTicks(3);
        type(context, text);
        context.waitTicks(3);
        context.getInput().pressKey(InputConstants.KEY_RETURN);
        context.waitTicks(5);
    }

    /** The test's own keys never come with Ctrl, even while it holds that. */
    private static void withControl(ClientGameTestContext context, int key, char letter) {
        context.runOnClient(mc -> mc.gui.screen().keyPressed(new KeyEvent(key, letter, InputConstants.MOD_CONTROL)));
        context.waitTicks(1);
    }

    /** Clicks the search and types this in place of what is there. */
    private static void find(ClientGameTestContext context, String text) {
        click(context, "search");
        withControl(context, InputConstants.KEY_A, 'a');
        type(context, text);
        context.waitTicks(3);
    }

    /** Types this into a box in place of what is there, and presses Enter. */
    private static void enter(ClientGameTestContext context, String id, String text) {
        click(context, id);
        context.getInput().pressKey(InputConstants.KEY_BACKSPACE);
        type(context, text);
        context.getInput().pressKey(InputConstants.KEY_RETURN);
        context.waitTicks(2);
        // Enter saves and leaves the box.
        expectTextInput(context, false);
    }

    /**
     * Types as a player can: the game sends no characters while text input is off. The test's own typeChars skips
     * that, so it alone would pass on a text box nobody can type in.
     */
    private static void type(ClientGameTestContext context, String text) {
        expectTextInput(context, true);
        context.getInput().typeChars(text);
    }

    private static void expectTextInput(ClientGameTestContext context, boolean expected) {
        boolean on = context.computeOnClient(mc -> {
            try {
                Field f = TextInputManager.class.getDeclaredField("textInputEnabled");
                f.setAccessible(true);
                return f.getBoolean(mc.textInputManager());
            } catch (ReflectiveOperationException e) {
                throw new AssertionError(e);
            }
        });
        if (on != expected) throw new AssertionError("Text input is " + (on ? "on" : "off") + ", so keys "
                + (on ? "still type" : "type nothing"));
    }

    /** Where a control of the menu is, in GUI pixels, or null. */
    private static float[] place(ClientGameTestContext context, String id) {
        return context.computeOnClient(mc -> mc.gui.screen() instanceof MenuScreen menu ? menu.place(id) : null);
    }

    private static float[] need(ClientGameTestContext context, String id) {
        float[] p = place(context, id);
        if (p != null) return p;
        shot(context, "menu-missing");
        throw new AssertionError("The menu doesn't show " + id);
    }

    /** Turns the wheel down until this shows. */
    private static void scrollTo(ClientGameTestContext context, String id) {
        for (int i = 0; i < 40 && place(context, id) == null; i++) {
            context.getInput().scroll(-2);
            context.waitTicks(1);
        }
        need(context, id);
    }

    private static void expectHeading(ClientGameTestContext context, String heading) {
        String now = context.computeOnClient(mc -> ((TycheMenu) mc.gui.screen()).heading());
        if (!heading.equals(now)) throw new AssertionError("The menu marks " + now + ", not " + heading);
    }

    private static void expectGone(ClientGameTestContext context, String id) {
        if (place(context, id) != null) throw new AssertionError("The menu still shows " + id);
    }

    /** Moves the mouse there, in GUI pixels. */
    private static void cursor(ClientGameTestContext context, double x, double y) {
        double scale = context.computeOnClient(mc -> (double) mc.getWindow().getGuiScale());
        context.getInput().setCursorPos(x * scale, y * scale);
        context.waitTicks(1);
    }

    /** Off the window, so that nothing is lit up. */
    private static void away(ClientGameTestContext context) {
        cursor(context, 1, 1);
    }

    private static void point(ClientGameTestContext context, String id, float share) {
        float[] p = need(context, id);
        cursor(context, p[0] + p[2] * share, p[1] + p[3] / 2);
    }

    private static void click(ClientGameTestContext context, String id) {
        point(context, id, 0.5f);
        context.getInput().pressMouse(InputConstants.MOUSE_BUTTON_LEFT);
        context.waitTicks(2);
    }

    /** Drags within a control, from its middle to this share of its width. It lets go outside of the control's height, which is fine. */
    private static void drag(ClientGameTestContext context, String id, float to) {
        drag(context, id, 0.5f, to);
    }

    private static void drag(ClientGameTestContext context, String id, float from, float to) {
        float[] p = need(context, id);
        cursor(context, p[0] + p[2] * from, p[1] + p[3] / 2);
        context.getInput().holdMouse(InputConstants.MOUSE_BUTTON_LEFT);
        context.waitTicks(2);
        cursor(context, p[0] + p[2] * to, p[1] + p[3] / 2);
        if (id.startsWith("trackerScale") || id.startsWith("overlayScale")) shot(context, "menu-preview-" + id.replace(":slider", ""));
        cursor(context, p[0] + p[2] * to, p[1] + p[3] + 40);
        context.getInput().releaseMouse(InputConstants.MOUSE_BUTTON_LEFT);
        context.waitTicks(2);
    }

    static void shot(ClientGameTestContext context, String name) {
        context.takeScreenshot(name);
    }

    private static void expect(ClientGameTestContext context, String title) {
        String open = context.computeOnClient(mc -> mc.gui.screen() == null ? "nothing" : mc.gui.screen().getTitle().getString());
        if (!open.equals(title)) throw new AssertionError("Expected the " + title + " screen, but " + open + " is open");
    }
}
