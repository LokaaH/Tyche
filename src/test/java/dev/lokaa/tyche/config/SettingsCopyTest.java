package dev.lokaa.tyche.config;

import static org.junit.jupiter.api.Assertions.assertNotEquals;
import com.google.gson.Gson;
import dev.lokaa.tyche.core.Settings;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SettingsCopyTest {

    private static final Gson GSON = new Gson();

    private static Settings changed() {
        Settings s = new Settings().normalise();
        s.countEssence = false;
        s.kismetManualPrice = 1.6e6;
        s.overlayPosition = Settings.OverlayPosition.LEFT;
        s.markOpen = "#0072B2";
        s.trackerFloor = "1/7";
        s.manualPrices.put("NECRON_HANDLE", 5e8);
        s.kuudraKeyCost.put("INFERNAL", 3e6);
        return s;
    }

    @Test
    void copiedSettingsComeBack() {
        Settings from = changed(), to = new Settings().normalise();
        to.manualPrices.put("HYPERION", 1e9);
        SettingsCopy.Result r = SettingsCopy.read(to, SettingsCopy.write(from));
        assertNull(r.error());
        assertEquals(0, r.skipped());
        assertEquals(GSON.toJson(from), GSON.toJson(to));
    }

    /** Settings from somebody else can't send the mod to another address, or change what it read from the game. */
    @Test
    void addressesAndWhatWasReadStay() {
        Settings from = changed(), to = new Settings().normalise();
        from.bazaarUrl = "https://example.com";
        from.boosts.pity = 10;
        String text = SettingsCopy.write(from);
        assertFalse(text.contains("example.com"));
        assertFalse(text.contains("pity"));
        String url = to.bazaarUrl;
        SettingsCopy.Result r = SettingsCopy.read(to, "{\"kismetSettings\":1,\"bazaarUrl\":\"https://example.com\"}");
        assertEquals(1, r.skipped());
        assertEquals(url, to.bazaarUrl);
    }

    /** Shared settings came with the sender's tax, and every profit was a little off. */
    @Test
    void anotherPlayersBazaarTaxStaysOutOnceYoursWasRead() {
        Settings friend = new Settings(), s = new Settings();
        friend.bzTaxPct = 1;
        s.boosts.bazaarFlipper = 0;
        SettingsCopy.read(s, SettingsCopy.write(friend));
        assertEquals(1.25, s.bzTaxPct);
        // Not read yet, the text is the better guess.
        s.boosts.bazaarFlipper = null;
        SettingsCopy.read(s, SettingsCopy.write(friend));
        assertEquals(1, s.bzTaxPct);
    }

    @Test
    void otherTextChangesNothing() {
        Settings s = changed();
        String before = GSON.toJson(s);
        for (String text : new String[]{"", "hello", "{}", "[1]", "{\"countEssence\":true}", "null"}) {
            assertNotNull(SettingsCopy.read(s, text).error(), text);
            assertEquals(before, GSON.toJson(s));
        }
    }

    /** From another version, or edited by hand: what fits is taken over and the rest is counted. */
    @Test
    void whatDoesntFitIsLeftOut() {
        Settings s = new Settings().normalise();
        SettingsCopy.Result r = SettingsCopy.read(s, "{\"kismetSettings\":1,\"countEssence\":false,\"bzTaxPct\":900,\"gone\":1,"
                + "\"blockRerolls\":{\"a\":1},\"itemPrices\":{\"A\":-5},\"kuudraKeyCosts\":{\"INFERNAL\":3000000}}");
        assertNull(r.error());
        assertEquals(2, r.set());
        assertEquals(4, r.skipped());
        assertFalse(s.countEssence);
        assertTrue(s.blockRerolls);
        assertEquals(1.25, s.bzTaxPct);
        assertTrue(s.manualPrices.isEmpty());
        assertEquals(3e6, s.kuudraKeyCost.get("INFERNAL"));
    }

    /** A tier or floor that doesn't exist isn't taken over as the one the mod starts with. */
    @Test
    void anUnknownTierOrFloorKeepsThePlayers() {
        Settings s = new Settings().normalise();
        s.kuudraTier = "HOT";
        s.bedrockDefaultFloor = "M4";
        SettingsCopy.Result r = SettingsCopy.read(s, "{\"kismetSettings\":1,\"kuudraTier\":\"MOLTEN\",\"bedrockDefaultFloor\":\"M9\",\"keyMinProfit\":\"NaN\",\"itemPrices\":{\"A\":1e999}}");
        assertEquals(0, r.set());
        assertEquals(4, r.skipped());
        assertEquals("HOT", s.kuudraTier);
        assertEquals("M4", s.bedrockDefaultFloor);
        assertEquals(1, SettingsCopy.read(s, "{\"kismetSettings\":1,\"kuudraTier\":\"fiery\"}").set());
        assertEquals("FIERY", s.kuudraTier);
    }

    @Test
    void aResetCanBeUndone() {
        Settings s = changed();
        s.boosts.pity = 10;
        String before = GSON.toJson(s);
        Runnable undo = SettingsCopy.keep(s);
        SettingsCopy.reset(s);
        assertTrue(s.countEssence);
        assertTrue(s.manualPrices.isEmpty());
        assertEquals(10, s.boosts.pity);
        undo.run();
        assertEquals(before, GSON.toJson(s));
    }

    /** Whether the Mandible is unlocked is true of a profile, so neither a reset nor somebody else's settings change it. */
    @Test
    void whatIsTrueOfAProfileStays() {
        Settings s = new Settings().normalise(), other = new Settings().normalise();
        s.answerMandible(true);
        assertFalse(SettingsCopy.write(s).contains("Mandible"));
        assertNull(SettingsCopy.read(s, SettingsCopy.write(other)).error());
        assertEquals(1, SettingsCopy.read(s, "{\"kismetSettings\":1,\"kuudraMandible\":false}").skipped());
        SettingsCopy.reset(s);
        assertTrue(s.kuudraMandible);
        assertFalse(s.mandibleUnknown());
    }

    @Test
    void afterAResetTheBazaarTaxStillFollowsTheLevelThatWasRead() {
        Settings s = new Settings();
        s.boosts.bazaarFlipper = 2;
        s.bzTaxPct = 0.3;
        SettingsCopy.reset(s);
        assertEquals(1, s.bzTaxPct);
    }

    /** Edit HUD opens the menu on a right click, so other settings can have changed since the move that is undone. */
    @Test
    void undoingAMoveLeavesOtherSettingsAlone() {
        Settings s = new Settings().normalise();
        Runnable undo = SettingsCopy.keepLayout(s);
        s.overlayPosition = Settings.OverlayPosition.CUSTOM;
        s.overlayX = s.overlayY = s.trackerX = s.trackerY = s.unclaimedX = s.unclaimedY = 200;
        s.overlayScale = s.trackerScale = s.unclaimedScale = 2;
        String moved = GSON.toJson(s);
        s.manualPrices.put("HYPERION", 1e9);
        s.trackerBackground = 10;
        undo.run();
        assertEquals(10, s.trackerBackground);
        assertEquals(1, s.manualPrices.size());
        s.manualPrices.clear();
        s.trackerBackground = new Settings().trackerBackground;
        assertEquals(GSON.toJson(new Settings().normalise()), GSON.toJson(s));
        assertNotEquals(moved, GSON.toJson(s));
    }
}
