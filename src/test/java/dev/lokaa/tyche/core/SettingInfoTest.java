package dev.lokaa.tyche.core;

import dev.lokaa.tyche.config.ConfigIO;
import dev.lokaa.tyche.core.SettingInfo.Choice;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SettingInfoTest {

    /** A new setting that nobody gave a place still shows under Other settings, but shouldn't be left there. */
    @Test
    void everySettingHasAPlaceInTheMenu() {
        for (String field : ConfigIO.settableFields()) {
            assertTrue(SettingInfo.hidden(field) != (SettingInfo.of(field) != null), field + " needs an entry in SettingInfo, or to be hidden there");
        }
        for (SettingInfo i : SettingInfo.list(ConfigIO.settableFields())) assertFalse(i.section().equals(SettingInfo.OTHER), i.field());
    }

    /** A setting that is gone or renamed leaves its entry behind. */
    @Test
    void everyEntryIsASetting() {
        List<String> listed = SettingInfo.list(ConfigIO.settableFields()).stream().map(SettingInfo::field).toList();
        assertEquals(ConfigIO.settableFields().stream().filter(f -> !SettingInfo.hidden(f)).count(), listed.size());
        for (MenuCategory c : MenuCategory.all()) {
            assertTrue(SettingInfo.list(ConfigIO.settableFields()).stream().anyMatch(i -> i.category() == c), c + " is empty");
        }
    }

    /** The page for settings from elsewhere is only there once it has a name. */
    @Test
    void theExtraCategoryNeedsAName() {
        assertFalse(MenuCategory.all().contains(MenuCategory.EXTRA));
        MenuCategory.call("Extra", "Something else");
        assertEquals(List.of(MenuCategory.values()), MenuCategory.all());
        MenuCategory.call(null, null);
        assertFalse(MenuCategory.EXTRA.shown());
    }

    @Test
    void anUnknownFieldIsStillListed() {
        SettingInfo i = SettingInfo.list(List.of("someNewSwitch")).getFirst();
        assertEquals("Some new switch", i.label());
        assertEquals(MenuCategory.ADVANCED, i.category());
        assertEquals(SettingInfo.OTHER, i.section());
    }

    @Test
    void namesAreShortAndOnlyUsedOnce() {
        Set<String> seen = new HashSet<>();
        for (SettingInfo i : SettingInfo.list(ConfigIO.settableFields())) {
            // The page of the profit trackers shows one of the two periods at a time.
            assertTrue(seen.add(i.label()) || i.field().equals("kuudraTrackerPeriod"), i.label() + " is used twice");
            assertTrue(i.label().length() <= 34, i.label() + " is too long for its row");
        }
    }

    /** What is below a name is one short line. Anything longer belongs in the detail, which is made of sentences. */
    @Test
    void helpIsShort() {
        for (SettingInfo i : SettingInfo.list(ConfigIO.settableFields())) {
            assertTrue(i.help().split(" ").length <= 9 && i.help().length() <= 52, i.field() + ": " + i.help());
            assertFalse(i.help().endsWith("."), i.field() + "'s help is no sentence");
            assertTrue(i.detail().isEmpty() || i.detail().endsWith("."), i.field() + "'s detail is made of sentences");
        }
        for (CommandInfo c : CommandInfo.ALL) assertTrue(c.what().split(" ").length <= 9, c.usage() + ": " + c.what());
        assertTrue(CommandInfo.ALL.stream().filter(CommandInfo::important).count() <= 8, "/tyche help fills the chat");
        for (MenuCategory c : MenuCategory.all()) assertTrue(c.about.split(" ").length <= 7, c + ": " + c.about);
    }

    /** What the menu starts with and every choice it offers is something the setting accepts and shows again. */
    @Test
    void everyChoiceCanBeSet() {
        for (SettingInfo i : SettingInfo.list(ConfigIO.settableFields())) {
            Settings s = new Settings().normalise();
            if (!i.choices().isEmpty() && !i.many()) assertNotNull(i.chosen(ConfigIO.get(s, i.field())), i.field() + " starts with none of its choices");
            for (Choice c : i.choices()) {
                assertNull(ConfigIO.set(s, i.field(), c.value()), i.field() + " " + c.value());
                assertEquals(c, i.chosen(ConfigIO.get(s, i.field())), i.field());
                assertEquals(c.label(), SettingInfo.shown(i.field(), ConfigIO.get(s, i.field())));
            }
        }
    }

    /** Both ends of a slider can be set, and it starts on one of its steps. */
    @Test
    void slidersStayWithinTheLimits() {
        int sliders = 0;
        for (SettingInfo i : SettingInfo.list(ConfigIO.settableFields())) {
            if (i.slider() == null) continue;
            sliders++;
            Settings s = new Settings().normalise();
            double start = ((Number) ConfigIO.get(s, i.field())).doubleValue();
            assertEquals(start, Math.round(start / i.slider().step()) * i.slider().step(), 1e-9, i.field());
            for (double end : new double[]{i.slider().min(), i.slider().max()}) {
                assertNull(ConfigIO.set(s, i.field(), String.valueOf(end)), i.field());
                assertEquals(end, ((Number) ConfigIO.get(s, i.field())).doubleValue(), i.field());
            }
        }
        assertEquals(8, sliders);
    }

    /** A setting that does nothing says why, and names a setting that brings it back. */
    @Test
    void whatIsSwitchedOffElsewhereSaysSo() {
        Settings s = new Settings().normalise();
        for (SettingInfo i : SettingInfo.list(ConfigIO.settableFields())) {
            assertNull(i.idle(s), i.field() + " does nothing from the start");
        }
        s.enabled = false;
        for (String f : List.of("blockRerolls", "kismetCount", "croesusProfits", "croesusRuns", "croesusKeys", "keyMinProfit", "markOpen", "markDone")) {
            SettingInfo.Idle idle = SettingInfo.of(f).idle(s);
            assertEquals("enabled", idle.by(), f);
            assertTrue(idle.why().contains(SettingInfo.of("enabled").label()), idle.why());
        }
        // These work without the panels.
        for (String f : List.of("croesusCounter", "unclaimedShown", "rngMessages", "trackerShown")) assertNull(SettingInfo.of(f).idle(s), f);
        s.enabled = true;
        s.croesusRuns = false;
        assertEquals("croesusRuns", SettingInfo.of("markDone").idle(s).by());
        assertNull(SettingInfo.of("markKey").idle(s));
        s.croesusKeys = false;
        for (String f : List.of("markKey", "keyMinProfit")) assertEquals("croesusKeys", SettingInfo.of(f).idle(s).by(), f);
        s.croesusKeys = true;
        s.kismetManualPrice = 1.6e6;
        assertEquals("kismetManualPrice", SettingInfo.of("kismetMode").idle(s).by());
        s.unclaimedShown = false;
        for (String f : List.of("unclaimedInHub", "unclaimedInDungeons", "unclaimedInKuudra", "unclaimedElsewhere", "unclaimedScale", "unclaimedBackground")) {
            assertEquals("unclaimedShown", SettingInfo.of(f).parent(), f);
            assertEquals("unclaimedShown", SettingInfo.of(f).idle(s).by(), f);
        }
        s.trackerShown = false;
        for (String f : List.of("trackerOnlyAtChests", "trackerSlim", "trackerScale", "trackerBackground")) {
            assertNull(SettingInfo.of(f).idle(s), f + " is for Kuudra too");
            s.kuudraTrackerShown = false;
            assertEquals("trackerShown", SettingInfo.of(f).idle(s).by(), f);
            assertTrue(SettingInfo.of(f).idle(s).why().contains(SettingInfo.of("kuudraTrackerShown").label()), "Either tracker brings it back");
            s.kuudraTrackerShown = true;
        }
        s.slayerMeters = false;
        for (String f : List.of("preferSlayerDyes", "preferBurger")) assertEquals("slayerMeters", SettingInfo.of(f).idle(s).by(), f);
        assertNull(SettingInfo.of("keepDyeSelected").idle(s), "It is for the dungeons too");
        s.rngMessages = s.rngDropAlert = false;
        assertEquals("rngMessages", SettingInfo.of("rngAlerts").idle(s).by());
    }

    /** What decides about prices and verdicts doesn't go away with the tracker on screen. */
    @Test
    void theTrackerSwitchHidesNoPricing() {
        assertNull(SettingInfo.of("kuudraArmour").parent());
        assertEquals(MenuCategory.PRICES, SettingInfo.of("kuudraArmour").category());
        assertEquals("Loot", SettingInfo.of("kuudraArmour").section());
        assertTrue(SettingInfo.of("kuudraArmour").words().contains("loot value"));
    }

    /** Switches come before how large a thing is and where, and a setting after those that it is about. */
    @Test
    void theOrderOnThePages() {
        assertEquals(List.of("blockRerolls", "kismetCount", "panelDetails", "croesusProfits", "overlayPosition", "overlayScale"), under(MenuCategory.CROESUS, "Reward chests"));
        assertEquals(List.of("kismetMode", "kismetManualPrice"), under(MenuCategory.PRICES, "Kismet Feather"));
        assertEquals(List.of("rngMessages", "rngDropAlert", "rngAlerts"), under(MenuCategory.RNG_METER, "Messages"));
        assertEquals(List.of("priceCacheMinutes", "bazaarUrl", "electionUrl", "coflBaseUrl"), under(MenuCategory.ADVANCED, "Price sources"));
    }

    private static List<String> under(MenuCategory category, String section) {
        return SettingInfo.list(ConfigIO.settableFields()).stream().filter(i -> i.category() == category && i.section().equals(section)).map(SettingInfo::field).toList();
    }

    @Test
    void numbersAreShort() {
        assertEquals("150k", SettingInfo.number(150_000));
        assertEquals("1.71m", SettingInfo.number(1_710_000));
        assertEquals("1.25", SettingInfo.number(1.25));
        assertEquals("0", SettingInfo.number(0));
        // No short form gives this one back.
        assertEquals("1234567.89", SettingInfo.number(1234567.89));
    }
}
