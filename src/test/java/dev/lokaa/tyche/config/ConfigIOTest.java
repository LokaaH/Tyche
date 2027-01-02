package dev.lokaa.tyche.config;

import dev.lokaa.tyche.core.SettingInfo;
import dev.lokaa.tyche.core.MenuCategory;
import dev.lokaa.tyche.core.ExtraSetting;
import com.google.gson.JsonPrimitive;
import com.google.gson.Gson;
import dev.lokaa.tyche.core.KismetCalculator;
import dev.lokaa.tyche.core.LootItem;
import dev.lokaa.tyche.core.PriceBook;
import dev.lokaa.tyche.core.Settings;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ConfigIOTest {

    private static final Gson GSON = new Gson();

    @TempDir
    Path dir;

    @Test
    void savedSettingsComeBackAndNoTempFileStays() throws Exception {
        Path file = dir.resolve("config/tyche.json");
        Settings s = ConfigIO.load(file);
        s.countEssence = false;
        s.manualPrices.put("NECRON_HANDLE", 5e8);
        ConfigIO.save(file, s);
        Settings back = ConfigIO.load(file);
        assertFalse(back.countEssence);
        assertEquals(5e8, back.manualPrices.get("NECRON_HANDLE"));
        try (var files = Files.list(file.getParent())) {
            assertEquals(List.of("tyche-profiles.json", "tyche.json"), files.map(p -> p.getFileName().toString()).sorted().toList());
        }
    }

    /** A typo made while editing the file by hand must not cost the player their settings. */
    @Test
    void aFileWithATypoIsntReloaded() throws Exception {
        Path file = dir.resolve("tyche.json");
        Settings s = ConfigIO.load(file);
        s.keyMinProfit = 25e6;
        ConfigIO.save(file, s);
        assertEquals(25e6, ConfigIO.reload(file).keyMinProfit);
        String wrong = Files.readString(file).replace("\"overlayScale\": 1.0", "\"overlayScale\": 1.5x");
        Files.writeString(file, wrong);
        assertNull(ConfigIO.reload(file));
        assertEquals(wrong, Files.readString(file), "The player's file was replaced");
        Files.writeString(file, wrong.replace("1.5x", "1.5"));
        assertEquals(1.5, ConfigIO.reload(file).overlayScale);
        // Without one it starts over, as when the game starts.
        Files.delete(file);
        assertEquals(new Settings().keyMinProfit, ConfigIO.reload(file).keyMinProfit);
        ConfigIO.load(file); // waits for the save, or it would still go on as the folder is removed
    }

    /** Such as the switch for loot outside the table, which always counts now. */
    @Test
    void aSettingThatIsGoneIsLeftOut() throws Exception {
        Path file = dir.resolve("tyche.json");
        for (String old : List.of("false", "true", "null")) {
            Files.writeString(file, "{\"countEssence\": false, \"countExtraLoot\": " + old + ", \"croesusKeys\": false}");
            Settings s = ConfigIO.load(file);
            assertFalse(s.countEssence);
            assertFalse(s.croesusKeys);
            ConfigIO.save(file, s);
            assertFalse(ConfigIO.load(file).countEssence); // waits for the save
            assertFalse(Files.readString(file).contains("countExtraLoot"));
        }
        assertTrue(ConfigIO.set(new Settings(), "countExtraLoot", "true").startsWith("Unknown setting"));
    }

    /** It was one setting for the tracker and the unclaimed chests, so nothing on screen changes with the update. */
    @Test
    void eachBackgroundStartsWithTheOneTheyShared() throws Exception {
        Path file = dir.resolve("tyche.json");
        Files.writeString(file, "{\"trackerBackground\": 35}");
        Settings s = ConfigIO.load(file);
        assertEquals(List.of(35, 35), List.of(s.trackerBackground, s.unclaimedBackground));
        s.unclaimedBackground = 90;
        s.trackerBackground = 0;
        ConfigIO.save(file, s);
        s = ConfigIO.load(file);
        assertEquals(List.of(0, 90), List.of(s.trackerBackground, s.unclaimedBackground));
        // A copy of the settings from before.
        s = new Settings();
        SettingsCopy.read(s, "{\"kismetSettings\": 1, \"trackerBackground\": \"20\"}");
        assertEquals(List.of(20, 20), List.of(s.trackerBackground, s.unclaimedBackground));
    }

    /** Kuudra had a tracker of its own on screen. The one for both is where the dungeons' was, unless only Kuudra's was on. */
    @Test
    void theTwoTrackersBecomeOne() throws Exception {
        Path file = dir.resolve("tyche.json");
        String kuudra = "\"kuudraTrackerShown\": true, \"kuudraTrackerSlim\": true, \"kuudraTrackerX\": 200, \"kuudraTrackerY\": 90, \"kuudraTrackerScale\": 1.5, \"kuudraTrackerBackground\": 20, "
                + "\"kuudraTrackerPeriod\": \"LIFETIME\"";
        Files.writeString(file, "{\"trackerShown\": true, \"trackerX\": 10, \"trackerBackground\": 60, " + kuudra + "}");
        Settings s = ConfigIO.load(file);
        assertEquals(List.of(true, false, 10, 60, Settings.TrackerGame.DUNGEONS), List.of(s.trackerShown, s.trackerSlim, s.trackerX, s.trackerBackground, s.trackerGame));
        assertEquals(Settings.TrackerPeriod.LIFETIME, s.kuudraTrackerPeriod);
        Files.writeString(file, "{\"trackerShown\": false, \"trackerX\": 10, \"trackerBackground\": 60, " + kuudra + "}");
        s = ConfigIO.load(file);
        assertEquals(List.of(false, true, true, 200, 90, 1.5, 20, 60, Settings.TrackerGame.KUUDRA),
                List.of(s.trackerShown, s.kuudraTrackerShown, s.trackerSlim, s.trackerX, s.trackerY, s.trackerScale, s.trackerBackground, s.unclaimedBackground, s.trackerGame));
        // What the player changes after that stays, with the same switches as before.
        s.trackerX = 33;
        s.trackerGame = Settings.TrackerGame.DUNGEONS;
        ConfigIO.save(file, s);
        s = ConfigIO.load(file);
        assertEquals(List.of(false, true, 33, Settings.TrackerGame.DUNGEONS), List.of(s.trackerShown, s.kuudraTrackerShown, s.trackerX, s.trackerGame));
        // Whoever had only Kuudra's off doesn't get it back.
        Files.writeString(file, "{\"trackerShown\": true, \"kuudraTrackerShown\": false, \"kuudraTrackerX\": 200}");
        s = ConfigIO.load(file);
        assertEquals(List.of(true, false, 4), List.of(s.trackerShown, s.kuudraTrackerShown, s.trackerX));
        // Both were off.
        Files.writeString(file, "{\"trackerShown\": false, \"kuudraTrackerShown\": false, \"kuudraTrackerX\": 200}");
        assertFalse(ConfigIO.load(file).tracksAny());
        // A copy of the settings from before, whose values are texts.
        s = new Settings();
        assertEquals(0, SettingsCopy.read(s, "{\"kismetSettings\": 1, \"trackerShown\": \"false\", \"kuudraTrackerShown\": \"true\", \"kuudraTrackerX\": \"77\"}").skipped());
        assertEquals(List.of(false, true, 77), List.of(s.trackerShown, s.kuudraTrackerShown, s.trackerX));
    }

    /** Every file from before the menu's colour changed has the first one in it. */
    @Test
    void theFirstMenuColourBecomesTheNewOneUnlessItIsChosenAgain() throws Exception {
        Path file = dir.resolve("tyche.json");
        Files.writeString(file, "{\"menuAccent\": \"#7C83F7\"}");
        Settings s = ConfigIO.load(file);
        assertEquals(Settings.MENU_ACCENT, s.menuAccent);
        s.menuAccent = Settings.OLD_MENU_ACCENT;
        ConfigIO.save(file, s);
        assertEquals(Settings.OLD_MENU_ACCENT, ConfigIO.load(file).menuAccent, "chosen since");
        Files.writeString(file, "{\"menuAccent\": \"#009E73\"}");
        assertEquals("#009E73", ConfigIO.load(file).menuAccent, "chosen before");

        s = new Settings();
        s.menuAccent = Settings.OLD_MENU_ACCENT;
        String copy = SettingsCopy.write(s);
        Settings other = new Settings();
        SettingsCopy.read(other, copy);
        assertEquals(Settings.OLD_MENU_ACCENT, other.menuAccent);
        other = new Settings();
        other.menuAccent = "#009E73";
        SettingsCopy.read(other, "{\"kismetSettings\": 1, \"menuAccent\": \"#7C83F7\"}");
        assertEquals(Settings.MENU_ACCENT, other.menuAccent);
    }

    /** What the mod read in the game used to be in the settings file. */
    @Test
    void whatWasReadInTheGameMovesToItsOwnFile() throws Exception {
        Path file = dir.resolve("tyche.json"), profiles = dir.resolve("tyche-profiles.json");
        Files.writeString(file, """
                {"countEssence": false, "kuudraMandible": true, "boosts": {"treasurePct": 3, "bazaarFlipper": 2, "mandible": true}, "boostsProfile": "me/apple",
                 "otherProfiles": {"me/pear": {"treasurePct": 1}}, "kuudraShopCoins": {"INFERNAL": 2328000.0}, "sackKismets": {"me/apple": 7},
                 "vincent": {"year": 534, "times": {"Tentacle": 3, "Livid": 2, "Bone": 2}, "wrongOrder": 1},
                 "floors": {"M7": {"rngTarget": "NECRON_HANDLE", "rngPct": 40}}}""");
        Settings s = ConfigIO.load(file);
        for (int round = 0; round < 3; round++) {
            assertFalse(s.countEssence);
            assertTrue(s.kuudraMandible);
            assertEquals(3, s.boosts.treasurePct);
            assertEquals(2_328_000, s.kuudraShopCoins.get("INFERNAL"));
            assertEquals(Map.of("me/apple", 7), s.sackKismets);
            assertEquals(40, s.floor("M7").rngPct);
            assertEquals("Tentacle 3x, Bone 2x, Livid 2x", s.vincent.describe(1_798_452_000_000L));
            assertFalse(s.useProfile("me/apple", "me/unknown"), "still known whose they are");
            ConfigIO.save(file, s);
            s = ConfigIO.load(file);
        }
        String chosen = Files.readString(file), read = Files.readString(profiles);
        for (String field : List.of("\"boosts\"", "boostsProfile", "otherProfiles", "kuudraShopCoins", "sackKismets", "\"vincent\"", "\"floors\"")) {
            assertFalse(chosen.contains(field), field);
            assertTrue(read.contains(field), field);
        }
        assertTrue(chosen.contains("countEssence"));
        assertFalse(read.contains("countEssence"));
        s.useProfile("me/pear", "me/unknown");
        assertEquals(1, s.boosts.treasurePct);
        // Somebody else's settings, or an old copy with boosts in it, don't replace them.
        Files.writeString(file, "{\"countEssence\": true, \"boosts\": {\"treasurePct\": 9}}");
        s = ConfigIO.load(file);
        assertTrue(s.countEssence);
        assertEquals(3, s.boosts.treasurePct);
        // A damaged file only costs what was in it.
        Files.writeString(file, "{\"countEssence\": fal");
        s = ConfigIO.load(file);
        assertTrue(s.countEssence);
        assertEquals(3, s.boosts.treasurePct);
        assertTrue(Files.exists(dir.resolve("tyche.json.broken")));
        s.countEssence = false;
        ConfigIO.save(file, s);
        ConfigIO.load(file);
        Files.writeString(profiles, "[]");
        s = ConfigIO.load(file);
        assertFalse(s.countEssence);
        assertNull(s.boosts.treasurePct);
        assertTrue(Files.exists(dir.resolve("tyche-profiles.json.broken")));
    }

    /** The mandible and the Bazaar tax are settings too, but come from what is in the other file. */
    @Test
    void aLostSettingsFileKeepsTheMandibleAndTheBazaarFlipper() throws Exception {
        Path file = dir.resolve("tyche.json");
        Settings s = new Settings();
        s.answerMandible(true);
        s.boosts.bazaarFlipper = 2;
        s.bzTaxPct = 1;
        for (String left : new String[]{null, "{\"countEss", "{\"countEssence\": false}"}) {
            ConfigIO.save(file, s);
            ConfigIO.load(file); // waits for the save
            if (left == null) Files.delete(file);
            else Files.writeString(file, left);
            Settings now = ConfigIO.load(file);
            assertTrue(now.kuudraMandible);
            assertEquals(true, now.boosts.mandible);
            assertEquals(1, now.bzTaxPct);
        }
        // What the player's file says goes first.
        ConfigIO.load(file);
        Files.writeString(file, "{\"kuudraMandible\": false, \"bzTaxPct\": 0.5}");
        Settings now = ConfigIO.load(file);
        assertFalse(now.kuudraMandible);
        assertEquals(0.5, now.bzTaxPct);
    }

    @Test
    void aFileWithASettingThatIsGoneStillLoads() throws Exception {
        Path file = dir.resolve("tyche.json");
        Files.writeString(file, "{\"conditionalBand\": 150000.0, \"bzTaxPct\": 1.1}");
        Settings s = ConfigIO.load(file);
        assertEquals(1.1, s.bzTaxPct);
        assertTrue(s.blockRerolls);
    }

    /** The button for dragging was a choice of two before it could be any key. */
    @Test
    void theDragButtonOfAnOlderFileIsKept() throws Exception {
        Path file = dir.resolve("tyche.json");
        Files.writeString(file, "{\"dragButton\": \"MIDDLE_CLICK\"}");
        Settings s = ConfigIO.load(file);
        assertEquals("key.mouse.middle", s.dragButton);
        Files.writeString(file, "{\"dragButton\": \"LEFT_CLICK\"}");
        assertEquals("key.mouse.left", ConfigIO.load(file).dragButton);
        assertNull(ConfigIO.set(s, "dragButton", "key.keyboard.left.control"));
        assertEquals("key.keyboard.left.control", s.dragButton);
        assertNotNull(ConfigIO.set(s, "dragButton", "g"));
        assertEquals("key.keyboard.left.control", s.dragButton);
    }

    private static ExtraSetting extra(String field, Object start) {
        return new ExtraSetting(new SettingInfo(field, MenuCategory.ADVANCED, "Extra", "Extra " + field, "", "", List.of(), null), start);
    }

    /** Settings from outside act like any other, and without what brought them they show nowhere but stay in the file. */
    @Test
    void extraSettingsAreKeptWithoutTheirSource() throws Exception {
        Path file = dir.resolve("tyche.json");
        ExtraSetting amount = extra("extraAmount", 5), on = extra("extraOn", true), name = extra("extraName", "");
        amount.limits = new double[]{1, 10};
        amount.unit = " ms";
        name.problem = text -> text.length() > 3 ? "Too long." : null;
        List<ExtraSetting> all = List.of(amount, on, name);
        Settings s = ConfigIO.load(file);
        all.forEach(ExtraSetting::add);
        try {
            assertTrue(ConfigIO.settableFields().containsAll(List.of("extraAmount", "extraOn", "extraName")));
            assertEquals(5, ConfigIO.get(s, "extraAmount"));
            assertNull(ConfigIO.set(s, "extraAmount", "7 ms"));
            assertNotNull(ConfigIO.set(s, "extraAmount", "11"));
            assertNotNull(ConfigIO.set(s, "extraAmount", "many"));
            assertNull(ConfigIO.set(s, "extraOn", "off"));
            assertNotNull(ConfigIO.set(s, "extraOn", "maybe"));
            assertNull(ConfigIO.set(s, "extraName", "abc"));
            assertEquals("Too long.", ConfigIO.set(s, "extraName", "abcd"));
            ConfigIO.save(file, s);
        } finally {
            all.forEach(ExtraSetting::remove);
        }
        s = ConfigIO.load(file);
        assertTrue(ConfigIO.settableFields().stream().noneMatch(f -> f.startsWith("extra")));
        assertTrue(ConfigIO.set(s, "extraAmount", "2").startsWith("Unknown setting"));
        ConfigIO.save(file, s);
        s = ConfigIO.load(file);
        assertEquals(7, amount.value(s));
        assertEquals(false, on.value(s));
        assertEquals("abc", name.value(s));
        // Edited by hand.
        s.others.put("extraAmount", new JsonPrimitive(99));
        s.others.put("extraOn", new JsonPrimitive("yes"));
        assertEquals(10, amount.value(s));
        assertEquals(true, on.value(s));
    }

    @Test
    void aSaveThatFailsLeavesTheOldFileAlone() throws Exception {
        Path file = dir.resolve("meters.json");
        assertTrue(JsonFile.writeNow(file, GSON, Map.of("a", 1)));
        assertFalse(JsonFile.writeNow(file, GSON, Map.of("a", Double.NaN))); // JSON has no NaN
        Files.createDirectories(dir.resolve("meters.json.tmp")); // the new file can't be written
        assertFalse(JsonFile.writeNow(file, GSON, Map.of("a", 2)));
        assertEquals("{\"a\":1}", Files.readString(file));
    }

    @Test
    void anUnreadableFileIsKeptAsABackup() throws Exception {
        for (String broken : List.of("{\"a\": 1, \"b", "")) {
            Path file = dir.resolve("meters.json");
            Files.writeString(file, broken);
            assertNull(JsonFile.read(file, GSON, Map.class, m -> m));
            assertEquals(broken, Files.readString(dir.resolve("meters.json.broken")));
        }
        assertNull(JsonFile.read(dir.resolve("none.json"), GSON, Map.class, m -> m));
        assertFalse(Files.exists(dir.resolve("none.json.broken")));
    }

    @Test
    void impossibleNumbersAreRefusedAndChangeNothing() {
        Settings s = new Settings().normalise();
        for (String[] bad : new String[][]{{"bzTaxPct", "-1"}, {"bzTaxPct", "101"}, {"kismetManualPrice", "-5m"},
                {"priceCacheMinutes", "0"}, {"kismetManualPrice", "1e999"}, {"bzTaxPct", "x"}}) {
            assertNotNull(ConfigIO.set(s, bad[0], bad[1]), bad[0] + " " + bad[1]);
        }
        assertEquals("Use a number from 0 to 100.", ConfigIO.set(s, "bzTaxPct", "101"));
        assertEquals("Use 0 or more.", ConfigIO.set(s, "kismetManualPrice", "-5m"));
        assertNull(ConfigIO.set(s, "overlayX", "3b"));
        assertEquals(Integer.MAX_VALUE, s.overlayX, "Far to the right, and not to the left");
        assertEquals(1.25, s.bzTaxPct);
        assertNull(s.kismetManualPrice);
        assertNull(ConfigIO.set(s, "bzTaxPct", "100"));
        assertNull(ConfigIO.set(s, "kismetManualPrice", "1.6m"));
        assertEquals(1_600_000, s.kismetManualPrice);
        assertNull(ConfigIO.set(s, "kismetManualPrice", "clear"));
        assertNull(s.kismetManualPrice);
    }

    @Test
    void pricesAndKeyCostsCantBeNegative() {
        assertEquals(3_200_000, ConfigIO.parseCoins("3.2m"));
        assertEquals(0, ConfigIO.parseCoins("0"));
        assertEquals("Coins can't be below 0.", assertThrows(IllegalArgumentException.class, () -> ConfigIO.parseCoins("-1m")).getMessage());
        assertEquals("Couldn't read 'abc' as coins (try 3.2m).",
                assertThrows(IllegalArgumentException.class, () -> ConfigIO.parseCoins("abc")).getMessage());
    }

    @Test
    void aHandEditedFileIsPutInOrder() throws Exception {
        Path file = dir.resolve("tyche.json");
        Files.writeString(file, """
                {"bzTaxPct": 250, "kismetManualPrice": -1,
                 "manualPrices": {"A": -5, "B": 7, "C": null}, "kuudraKeyCost": {"HOT": -1, "FIERY": 2}}""");
        Settings s = ConfigIO.load(file);
        assertEquals(100, s.bzTaxPct);
        assertNull(s.kismetManualPrice);
        assertEquals(Map.of("B", 7.0), s.manualPrices);
        assertEquals(Map.of("FIERY", 2.0), s.kuudraKeyCost);
    }

    /** An endless number can't be written as JSON, so with one in it no setting would ever be saved again. */
    @Test
    void anEndlessNumberInTheFileDoesntStopSaving() throws Exception {
        Path file = dir.resolve("tyche.json");
        Files.writeString(file, """
                {"kismetManualPrice": 1e999, "keyMinProfit": 1e999, "bzTaxPct": 1e999, "overlayScale": 1e999, "menuScale": NaN,
                 "manualPrices": {"A": 1e999, "B": 7}, "kuudraKeyCost": {"HOT": 1e999}, "gone": [1]}""");
        Settings s = ConfigIO.load(file);
        assertNull(s.kismetManualPrice);
        assertEquals(0, s.keyMinProfit);
        assertEquals(Map.of("B", 7.0), s.manualPrices);
        assertTrue(s.kuudraKeyCost.isEmpty());
        s.trackerX = 77;
        ConfigIO.save(file, s);
        assertEquals(77, ConfigIO.load(file).trackerX);
    }

    /** Colours are kept as #RRGGBB. One that can't be read goes back to how it starts. */
    @Test
    void menuSettingsStayWithinTheirLimits() throws Exception {
        Path file = dir.resolve("tyche.json");
        Files.writeString(file, "{\"menuScale\": 9, \"menuOpacity\": 3, \"menuMotion\": \"SPIN\", \"markOpen\": \"green\", \"markDone\": \"#f80\"}");
        Settings s = ConfigIO.load(file);
        assertEquals(1.6, s.menuScale);
        assertEquals(50, s.menuOpacity);
        assertEquals(Settings.MenuMotion.FULL, s.menuMotion);
        assertEquals("#22C55E", s.markOpen);
        assertEquals("#FF8800", s.markDone);
        assertNotNull(ConfigIO.set(s, "markOpen", "green"));
        assertEquals("#22C55E", s.markOpen);
        assertNull(ConfigIO.set(s, "markOpen", "0072b2"));
        assertEquals("#0072B2", s.markOpen);
        assertNotNull(ConfigIO.set(s, "menuScale", "2"));
        assertNotNull(ConfigIO.set(s, "menuOpacity", "20"));
    }

    /** Opened runs and those with a big profit had a colour of their own once, which no run has now. */
    @Test
    void theColoursThatNoRunHasNowAreLeftOut() throws Exception {
        Path file = dir.resolve("tyche.json");
        Files.writeString(file, "{\"croesusRuns\": false, \"bigProfitMin\": 25000000.0, \"keyMinProfit\": 500000.0, \"markOpen\": \"#123456\", \"markOpened\": \"#234567\", "
                + "\"markProfit\": \"#345678\", \"markDone\": \"#0072B2\", \"markKey\": \"#456789\"}");
        Settings s = ConfigIO.load(file);
        ConfigIO.save(file, s);
        for (Settings kept : List.of(s, ConfigIO.load(file))) { // waits for the save
            assertFalse(kept.croesusRuns);
            assertEquals(500_000, kept.keyMinProfit);
            assertEquals(List.of("#123456", "#0072B2", "#456789"), List.of(kept.markOpen, kept.markDone, kept.markKey));
        }
        String saved = Files.readString(file);
        for (String old : List.of("bigProfitMin", "markOpened", "markProfit")) assertFalse(saved.contains(old), old);
    }

    /** What the Auction House takes is the same for everyone, so a number for it in an older file counts for nothing. */
    @Test
    void anAuctionTaxFromBeforeIsLeftOut() throws Exception {
        Path file = dir.resolve("tyche.json");
        Files.writeString(file, "{\"bzTaxPct\": 1.0, \"ahTaxPct\": 50.0, \"keyMinProfit\": 500000.0}");
        Settings s = ConfigIO.load(file);
        assertEquals(2_000_000 * 0.98, KismetCalculator.afterTax(2_000_000, LootItem.Market.AH, s, new PriceBook()), 1e-3);
        assertNotNull(ConfigIO.set(s, "ahTaxPct", "1"));
        ConfigIO.save(file, s);
        Settings again = ConfigIO.load(file); // waits for the save
        for (Settings kept : List.of(s, again)) {
            assertEquals(1, kept.bzTaxPct);
            assertEquals(500_000, kept.keyMinProfit);
        }
        assertFalse(Files.readString(file).contains("ahTaxPct"));
    }

    /** "Refresh prices after" is in minutes, and ten million of them would keep every price for good. */
    @Test
    void anMAfterTheRefreshTimeIsMinutes() {
        Settings s = new Settings().normalise();
        for (String ten : new String[]{"10", "10m", "10 min", "10 Minutes"}) {
            s.priceCacheMinutes = 5;
            assertNull(ConfigIO.set(s, "priceCacheMinutes", ten), ten);
            assertEquals(10, s.priceCacheMinutes, ten);
        }
        assertNotNull(ConfigIO.set(s, "priceCacheMinutes", "10k"));
        assertEquals(10, s.priceCacheMinutes);
        // Saved by an earlier version, which took "10m" for ten million.
        s.priceCacheMinutes = 10_000_000;
        assertEquals(10, s.normalise().priceCacheMinutes);
        for (int odd : new int[]{1441, 10_000, Integer.MAX_VALUE}) {
            s.priceCacheMinutes = odd;
            assertEquals(5, s.normalise().priceCacheMinutes, "nobody meant " + odd);
        }
    }

    @Test
    void aFloorThatCantBeReadLeavesTheTrackerAsItWas() {
        Settings s = new Settings().normalise();
        assertNull(ConfigIO.set(s, "trackerFloor", "1/3"));
        assertNull(ConfigIO.set(s, "kuudraTrackerTier", "4, 5"));
        assertNotNull(ConfigIO.set(s, "trackerFloor", "M7"));
        assertNotNull(ConfigIO.set(s, "kuudraTrackerTier", "Infernal"));
        assertEquals("1/3", s.trackerFloor);
        assertEquals("4/5", s.kuudraTrackerTier);
        assertNull(ConfigIO.set(s, "trackerFloor", "all"));
        assertNull(ConfigIO.set(s, "kuudraTrackerTier", "ALL"));
        assertEquals("ALL", s.trackerFloor);
        assertEquals("ALL", s.kuudraTrackerTier);
    }
}
