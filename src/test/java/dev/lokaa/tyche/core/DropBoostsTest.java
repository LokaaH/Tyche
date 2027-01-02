package dev.lokaa.tyche.core;

import dev.lokaa.tyche.core.BoostReader.MenuItem;
import dev.lokaa.tyche.core.DropBoosts.Source;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DropBoostsTest {

    private final BoostReader reader = new BoostReader();
    private final DropBoosts boosts = new DropBoosts();

    private long now = 0;

    /** What the page means once it has loaded: every page is looked at twice, far enough apart. */
    private BoostReader.Page read(String title, List<MenuItem> items, DropBoosts into) {
        look(title, items, into, now);
        now += BoostReader.LOADED_MS;
        return look(title, items, into, now);
    }

    /** One look at a page on a server that never says when its ticks end. */
    private BoostReader.Page look(String title, List<MenuItem> items, DropBoosts into, long at) {
        List<MenuItem> inSlots = new ArrayList<>();
        for (MenuItem it : items) inSlots.add(new MenuItem(inSlots.size(), it.id(), it.name(), it.lore()));
        return reader.read(new BoostReader.Menu(title.hashCode(), title, 54, inSlots), into, 0, at);
    }

    private static MenuItem item(String name, String... lore) {
        return new MenuItem(0, null, name, List.of(lore));
    }

    private static MenuItem withId(String id) {
        return new MenuItem(0, id, "Some Accessory", List.of());
    }

    private static DropBoosts boosts(int treasure, int luck, int box, int boxes, int echoes) {
        DropBoosts b = new DropBoosts();
        b.treasurePct = treasure;
        b.bossLuckTier = luck;
        b.catacombsBox = box;
        b.echoOfBoxes = boxes;
        b.echoOfEchoes = echoes;
        return b;
    }

    /** The wiki's "S+ max bonuses" qualities. */
    @Test
    void maxQualityMatchesTheWiki() {
        int[] f = {380, 403, 413, 413, 459, 459, 459}, m = {403, 426, 436, 441, 498, 503, 514};
        for (int i = 0; i < 7; i++) {
            assertEquals(f[i], ChestQuality.maxQuality("F" + (i + 1)));
            assertEquals(m[i], ChestQuality.maxQuality("M" + (i + 1)));
        }
        int[] fo = {413, 413, 413}, mo = {441, 453, 459};
        for (int i = 0; i < 3; i++) {
            assertEquals(fo[i], ChestQuality.maxQuality("F" + (i + 5) + "_OBSIDIAN"));
            assertEquals(mo[i], ChestQuality.maxQuality("M" + (i + 5) + "_OBSIDIAN"));
        }
        assertEquals(388, ChestQuality.quality("F7", boosts(0, 0, 0, 0, 0)));
    }

    private static final int MAX_OF_135 = ChestQuality.maxQuality("M4_WOOD");

    /** Lokaa's M5 Wood Chests all held 6 more leftover quality than 135 gives: 202 with these boosts, not 196. */
    @Test
    void m5WoodHasTheQualitySeenInTheGame() {
        DropBoosts b = boosts(3, 4, 10, 10, 10);
        assertEquals(202, ChestQuality.quality("M5_WOOD", b));
    }

    /** The loot files hold the wiki's own chances, which the quality and weight of their drops must reproduce. */
    @Test
    void rollsMatchTheWikiChances() {
        for (LootTables.Floor f : LootTables.tables()) {
            Map<String, Double> plain = ChestRolls.chances(f.table(), ChestRolls.floor(f.table()).plainQuality());
            // The wiki worked this chest's out with 135 instead of the 140 that the game has.
            Map<String, Double> max = ChestRolls.chances(f.table(), f.table().equals("M5_WOOD") ? MAX_OF_135 : ChestQuality.maxQuality(f.table()));
            for (LootItem it : f.items()) {
                if (!plain.containsKey(it.key())) continue;
                String at = f.table() + " " + it.key();
                assertEquals(it.baseWeight(), plain.get(it.key()) * 100, 0.0001, at);
                assertEquals(it.baseWeight() * it.maxMult(), max.get(it.key()) * 100, 0.0001, at);
            }
        }
        // Necron's Handle on M7: 0.1296% and 0.2003%.
        assertEquals(0.001296, ChestRolls.chances("M7", 420).get("NECRON_HANDLE"), 1e-6);
        assertEquals(0.002003, ChestRolls.chances("M7", 514).get("NECRON_HANDLE"), 1e-6);
    }

    @Test
    void everyPricedItemHasARoll() {
        for (LootTables.Floor f : LootTables.tables()) {
            Map<String, Double> chances = ChestRolls.chances(f.table(), ChestRolls.floor(f.table()).plainQuality());
            for (LootItem it : f.items()) {
                if (it.market() == LootItem.Market.NONE || it.tag().startsWith("DYE_")) continue;
                assertTrue(chances.containsKey(it.key()), f.table() + " " + it.key());
            }
        }
    }

    /** Each paid chest slot always holds one item, so its chances add up to 100%. */
    @Test
    void kuudraSlotsAddUpToOneItem() {
        for (KuudraTables.Tier t : KuudraTables.all().values()) {
            for (var slot : List.of(t.slot1(), t.slot2())) {
                assertEquals(1, slot.stream().mapToDouble(KuudraTables.SlotItem::chance).sum(), 1e-9, t.id());
            }
        }
        // The wiki shows this one as 0.2%, or 1 in 493.58.
        assertEquals(1 / 493.58, KuudraTables.tier("INFERNAL").slot2().stream().filter(it -> it.name().equals("Fatal Tempo I Book"))
                .findFirst().orElseThrow().chance(), 1e-7);
    }

    @Test
    void unreadBoostsCountAsNone() {
        Settings s = new Settings().normalise();
        assertEquals(ChestQuality.quality("M6", boosts(0, 0, 0, 0, 0)), ChestQuality.quality("M6", s));
        // What was read counts at once, without waiting for the rest.
        s.boosts.treasurePct = 1;
        assertEquals(ChestQuality.quality("M6", boosts(1, 0, 0, 0, 0)), ChestQuality.quality("M6", s));
        assertEquals(ChestQuality.quality("M6", boosts(1, 4, 10, 10, 10)), ChestQuality.quality("M6", s.otherBoosts()));
        assertNull(s.otherBoosts().otherBoosts(), "nothing better to compare with");
        assertNull(s.boosts.bossLuckTier, "still not read");
        assertEquals(ChestQuality.quality("M6", boosts(1, 0, 0, 0, 0)), ChestQuality.quality("M6", s), "only the copy counts them at their most");
        // A file from when the menu could have unread ones count as maxed.
        Settings old = new com.google.gson.Gson().fromJson("{\"unreadBoosts\":\"MAX\",\"unreadMaxed\":true}", Settings.class).normalise();
        assertEquals(ChestQuality.quality("M6", boosts(0, 0, 0, 0, 0)), ChestQuality.quality("M6", old));
    }

    @Test
    void boostsAreKeptForEachProfile() {
        Settings s = new Settings().normalise();
        // A file from before they were: they are taken for the profile that is played.
        s.boosts.treasurePct = 3;
        s.boosts.bazaarFlipper = 2;
        s.bzTaxPct = 1;
        assertTrue(s.useProfile("me/apple", "me/unknown"));
        assertFalse(s.useProfile("me/apple", "me/unknown"));
        assertEquals(3, s.boosts.treasurePct);

        s.useProfile("me/pear", "me/unknown");
        assertNull(s.boosts.treasurePct, "never read there");
        assertFalse(s.boosts.qualityKnown());
        assertEquals(2, s.boosts.bazaarFlipper, "bought for the account");
        s.boosts.treasurePct = 1;
        s.boosts.bazaarFlipper = 1;
        s = reloaded(s);
        s.useProfile("me/apple", "me/unknown");
        assertEquals(3, s.boosts.treasurePct);
        assertEquals(1, s.boosts.bazaarFlipper, "the newest reading");

        // Another account has its own Bazaar Flipper, and with it another tax.
        s.bzTaxPct = s.boosts.bazaarTaxPct();
        s.useProfile("alt/unknown", "alt/unknown");
        assertNull(s.boosts.treasurePct);
        assertNull(s.boosts.bazaarFlipper);
        assertEquals(1.25, s.bzTaxPct);
        s.boosts.pity = 4;
        s.useProfile("alt/kiwi", "alt/unknown");
        assertEquals(4, s.boosts.pity, "read before Hypixel named the profile");
        s.useProfile("me/unknown", "me/unknown");
        assertNull(s.boosts.pity);
        s.useProfile("me/pear", "me/unknown");
        assertEquals(1, s.boosts.treasurePct);
        // One early reading doesn't replace the profile's own.
        s.useProfile("alt/kiwi", "alt/unknown");
        s.useProfile("me/unknown", "me/unknown");
        s.boosts.pity = 2;
        s.useProfile("me/apple", "me/unknown");
        assertEquals(3, s.boosts.treasurePct);
        // A tax typed by hand stays.
        s.bzTaxPct = 0.5;
        s.useProfile("alt/kiwi", "alt/unknown");
        assertEquals(0.5, s.bzTaxPct);
    }

    /** Reputation makes keys cheaper, and every profile has its own. */
    @Test
    void theEmissarysPricesAreKeptForEachProfile() {
        Settings s = new Settings().normalise();
        s.kuudraShopCoins.put("INFERNAL", 2_328_000.0);
        s.useProfile("me/apple", "me/unknown");
        assertEquals(2_328_000, s.kuudraShopCoins.get("INFERNAL"));
        s.useProfile("me/pear", "me/unknown");
        assertTrue(s.kuudraShopCoins.isEmpty(), "not asked there yet");
        s.kuudraShopCoins.put("INFERNAL", 2_910_000.0);
        s = reloaded(s);
        s.useProfile("me/apple", "me/unknown");
        assertEquals(2_328_000, s.kuudraShopCoins.get("INFERNAL"));
        // The shop was opened before Hypixel named the profile.
        s.useProfile("me/unknown", "me/unknown");
        s.kuudraShopCoins.put("HOT", 300_000.0);
        s.useProfile("me/pear", "me/unknown");
        assertEquals(java.util.Map.of("INFERNAL", 2_910_000.0, "HOT", 300_000.0), s.kuudraShopCoins);
        s.useProfile("me/apple", "me/unknown");
        assertEquals(java.util.Map.of("INFERNAL", 2_328_000.0), s.kuudraShopCoins);
    }

    @Test
    void theMandiblesAnswerIsKeptForEachProfile() {
        Settings s = new Settings().normalise();
        assertTrue(s.mandibleUnknown() && !s.kuudraMandible);
        s.useProfile("me/apple", "me/unknown");
        s.answerMandible(true);
        s.useProfile("me/pear", "me/unknown");
        assertTrue(s.mandibleUnknown() && !s.kuudraMandible, "another profile, another plaque");
        s.answerMandible(false);
        s = reloaded(s);
        assertFalse(s.mandibleUnknown() || s.kuudraMandible);
        s.useProfile("me/apple", "me/unknown");
        assertTrue(s.kuudraMandible);
        // The switch in the menu only knows the field.
        s.kuudraMandible = false;
        s = reloaded(s);
        s.useProfile("me/pear", "me/unknown");
        s.useProfile("me/apple", "me/unknown");
        assertFalse(s.mandibleUnknown() || s.kuudraMandible, "switched off is an answer");
        // Said before Hypixel named the profile.
        s.useProfile("alt/unknown", "alt/unknown");
        s.answerMandible(true);
        s.useProfile("alt/kiwi", "alt/unknown");
        assertTrue(s.kuudraMandible);
        assertTrue(s.otherBoosts().kuudraMandible);
    }

    private static Settings reloaded(Settings s) {
        var gson = new com.google.gson.Gson();
        return gson.fromJson(gson.toJson(s), Settings.class).normalise();
    }

    @Test
    void betterBoostsRaiseTheFreshChestValue() {
        for (String id : List.of("M6", "M7")) {
            LootTables.Floor floor = LootTables.floor(id);
            Settings s = new Settings().normalise();
            double[] ev = new double[3];
            DropBoosts[] sets = {boosts(0, 0, 0, 0, 0), boosts(2, 3, 5, 0, 0), boosts(3, 4, 10, 10, 10)};
            for (int i = 0; i < 3; i++) {
                s.boosts = sets[i];
                ev[i] = KismetCalculator.compute(floor, s, UsualPrices.of(id)).evFresh();
            }
            assertTrue(ev[0] < ev[1] && ev[1] < ev[2], id + " " + ev[0] + " " + ev[1] + " " + ev[2]);
        }
    }

    @Test
    void accessoryBagNeedsEveryPageUnlessAllIsFound() {
        BoostReader.Page p = read("(1/2) Accessory Bag", List.of(withId("TREASURE_RING")), boosts);
        assertEquals("Next Page", p.clickNext());
        assertNull(boosts.treasurePct);
        assertNull(read("(2/2) Accessory Bag", List.of(withId("SPEED_TALISMAN")), boosts).clickNext());
        assertEquals(2, boosts.treasurePct);

        assertEquals(false, boosts.fourLeafClover);
        assertEquals(false, boosts.bucketOfDye);
        assertEquals("+2% chest quality, no dye accessory", boosts.describe(Source.ACCESSORIES));
        boosts.treasurePct = 0;
        assertEquals("no Treasure or dye accessory", boosts.describe(Source.ACCESSORIES));
        boosts.fourLeafClover = true;
        assertEquals("no Treasure accessory, +4% dye odds", boosts.describe(Source.ACCESSORIES));
        boosts.fourLeafClover = false;

        reader.restart();
        assertEquals("Next Page", read("(1/2) Accessory Bag", List.of(withId("TREASURE_ARTIFACT")), boosts).clickNext());
        assertEquals(3, boosts.treasurePct, "found, so it counts at once");
        assertEquals("Next Page", read("(1/2) Accessory Bag", List.of(withId("TREASURE_ARTIFACT"), withId("BUCKET_OF_DYE")), boosts).clickNext());
        assertEquals("+3% chest quality, +1% dye odds", boosts.describe(Source.ACCESSORIES));
        assertNull(read("(1/2) Accessory Bag", List.of(withId("TREASURE_ARTIFACT"), withId("BUCKET_OF_DYE"), withId("FOUR_LEAF_CLOVER")), boosts).clickNext());
        assertEquals("+3% chest quality, +5% dye odds", boosts.describe(Source.ACCESSORIES));
        assertEquals(1.05, boosts.dyeOdds(), 1e-12);
    }

    /** An accessory works in the inventory too, such as one that was taken out of the bag. */
    @Test
    void accessoriesInTheInventoryCount() {
        List<MenuItem> bag = List.of(new MenuItem(10, "SPEED_TALISMAN", "Speed Talisman", List.of()));
        BoostReader.Menu open = new BoostReader.Menu(1, "(1/1) Accessory Bag", 54, bag);
        List<String> carried = List.of("KISMET_FEATHER", "TREASURE_RING", "FOUR_LEAF_CLOVER");
        reader.read(open, carried, boosts, 0, 0);
        assertNull(boosts.treasurePct, "a better one may still come");
        assertEquals(true, boosts.fourLeafClover);
        assertNull(reader.read(open, carried, boosts, 0, BoostReader.LOADED_MS).clickNext());
        assertEquals(2, boosts.treasurePct);
        assertEquals(false, boosts.bucketOfDye);
        // In no other menu: the Attribute Menu doesn't say anything about them.
        DropBoosts others = new DropBoosts();
        reader.read(new BoostReader.Menu(2, "Attribute Menu", 54, bag), carried, others, 0, 5000);
        assertNull(others.fourLeafClover);
    }

    /** Older runs at Croesus may have had the boost that was saved before, and a new reading may be doubted again. */
    @Test
    void aChangedBoostIsNotedWithItsTime() {
        read("Undead Essence Shop", List.of(item("Boss Luck III")), boosts);
        long first = boosts.qualitySince;
        assertEquals(now, first + BoostReader.LOADED_MS, "it was there at the first look");
        boosts.qualityDoubted = true;
        now += 10_000;
        read("Undead Essence Shop", List.of(item("Boss Luck III")), boosts);
        assertEquals(first, boosts.qualitySince);
        assertTrue(boosts.qualityDoubted, "the same as before");
        read("Pets", List.of(item("[Lvl 100] Bee")), boosts);
        assertEquals(first, boosts.qualitySince, "the pet changes no dungeon chest");
        now += 10_000;
        read("Undead Essence Shop", List.of(item("Boss Luck IV")), boosts);
        assertEquals(now, boosts.qualitySince + BoostReader.LOADED_MS);
        assertFalse(boosts.qualityDoubted);
    }

    /** Boosts that an older version read stay, and only say that the ones for dyes are missing. */
    @Test
    void dyeBoostsThatWereNeverReadUndoNothing() {
        DropBoosts old = boosts(3, 4, 10, 10, 10);
        old.essenceOfCrimson = old.echoOfEssence = old.kuudrasBox = old.pity = 10;
        assertTrue(old.checked(Source.ACCESSORIES) && old.checked(Source.ATTRIBUTES) && old.qualityKnown());
        assertFalse(old.dyesKnown());
        assertEquals(1, old.dyeOdds(), "none until they are read");
        assertEquals("+3% chest quality, dye boosts not read", old.describe(Source.ACCESSORIES));
        assertTrue(old.describe(Source.ATTRIBUTES).endsWith(", Miracle Chance not read"));
        DropBoosts most = old.unreadMaxed();
        assertEquals(1.06, most.dyeOdds(), 1e-12);
        assertTrue(most.dyesKnown());
        read("Attribute Menu", List.of(item("Advanced Mode", "Toggled: ON"), item("Miracle Chance VII", "Enabled: Yes")), old);
        assertEquals(7, old.miracleChance);
        assertEquals(1.007, old.dyeOdds(), 1e-12);
    }

    /** Seen on Hypixel: "no Treasure accessory" in one check and +3% in the next, with the artifact in the bag. */
    @Test
    void anAccessoryThatArrivesLateIsNotMissing() {
        String bag = "(1/1) Accessory Bag";
        List<MenuItem> some = List.of(withId("SPEED_TALISMAN"), item("Close"));
        List<MenuItem> all = List.of(withId("SPEED_TALISMAN"), withId("TREASURE_RING"), item("Close"));
        assertNull(look(bag, some, boosts, 0));
        assertNull(look(bag, some, boosts, 500));
        assertNull(look(bag, all, boosts, 740), "It just changed");
        assertNull(look(bag, all, boosts, 1000));
        assertNull(boosts.treasurePct);
        assertNull(look(bag, all, boosts, 1490).clickNext());
        assertEquals(2, boosts.treasurePct);
        // The best one needs no waiting, and one that came later still counts.
        look(bag, List.of(withId("TREASURE_RING"), withId("TREASURE_ARTIFACT")), boosts, 1500);
        assertEquals(3, boosts.treasurePct);
    }

    @Test
    void aPageLeftBeforeItLoadedIsAskedForAgain() {
        assertNull(look("(1/2) Accessory Bag", List.of(withId("SPEED_TALISMAN")), boosts, 0));
        now = 100;
        assertEquals("Previous Page", read("(2/2) Accessory Bag", List.of(withId("ZOMBIE_RING")), boosts).clickNext());
        assertNull(boosts.treasurePct);
        assertNull(read("(1/2) Accessory Bag", List.of(withId("SPEED_TALISMAN"), withId("TREASURE_TALISMAN")), boosts).clickNext());
        assertEquals(1, boosts.treasurePct);
    }

    @Test
    void switchingAdvancedModeOnStartsTheWaitAgain() {
        MenuItem off = item("Advanced Mode", "Toggled: OFF"), on = item("Advanced Mode", "Toggled: ON");
        MenuItem box = item("Catacombs Box X");
        assertEquals("Advanced Mode", read("Attribute Menu", List.of(off, box), boosts).clickNext());
        assertNull(look("Attribute Menu", List.of(on, box), boosts, now + 250));
        assertFalse(boosts.checked(Source.ATTRIBUTES));
        assertNull(look("Attribute Menu", List.of(on, box), boosts, now + 250 + BoostReader.LOADED_MS).clickNext());
        assertEquals(0, boosts.pity);
    }

    @Test
    void attributesAndPetsWaitForTheirPageToo() {
        MenuItem on = item("Advanced Mode", "Toggled: ON");
        assertNull(look("Attribute Menu", List.of(on), boosts, 0));
        assertNull(look("Attribute Menu", List.of(on, item("Catacombs Box X")), boosts, 700));
        assertFalse(boosts.checked(Source.ATTRIBUTES));
        read("Attribute Menu", List.of(on, item("Catacombs Box X"), item("Pity II")), boosts);
        assertEquals(10, boosts.catacombsBox);
        assertEquals(2, boosts.pity);
        assertNull(look("Pets", List.of(item("[Lvl 100] Bee")), boosts, 5000));
        assertNull(boosts.kuudraPetPct);
    }

    private static final MenuItem PANE = new MenuItem(0, null, "", List.of());

    /** A page as Hypixel builds it: a list inside a border of filler, with the buttons at the bottom. */
    private static BoostReader.Menu page(int number, int page, int pages, List<String> list) {
        List<MenuItem> out = new ArrayList<>();
        for (int slot = 0; slot < 54; slot++) {
            int column = slot % 9, row = slot / 9;
            MenuItem it = PANE;
            if (row > 0 && row < 5 && column > 0 && column < 8) {
                int at = (row - 1) * 7 + column - 1;
                if (at >= list.size() || list.get(at) == null) continue;
                it = new MenuItem(0, list.get(at), list.get(at), List.of());
            } else if (slot == 4) {
                it = item("Accessory Bag");
            } else if (slot == 49) {
                it = item("Close");
            } else if (slot == 53 && page < pages) {
                it = item("Next Page");
            } else if (slot == 45 && page > 1) {
                it = item("Previous Page");
            }
            out.add(new MenuItem(slot, it.id(), it.name(), it.lore()));
        }
        return new BoostReader.Menu(number, "(" + page + "/" + pages + ") Accessory Bag", 54, out);
    }

    /** This many accessories that are on no other page. */
    private static List<String> list(int page, int count, String... first) {
        List<String> out = new ArrayList<>(List.of(first));
        while (out.size() < count) out.add("PAGE_" + page + "_" + out.size());
        return out;
    }

    @Test
    void aFullPageIsReadAtOnceAndTheLastOneFiveTicksLater() {
        assertEquals("Next Page", reader.read(page(1, 1, 3, list(1, 28)), boosts, 0, 0).clickNext());
        assertEquals("Next Page", reader.read(page(2, 2, 3, list(2, 28)), boosts, 10, 500).clickNext());
        BoostReader.Menu last = page(3, 3, 3, list(3, 6, "TREASURE_RING"));
        assertNull(reader.read(last, boosts, 20, 1000));
        assertNull(reader.read(last, boosts, 24, 1249));
        assertNull(boosts.treasurePct);
        assertNull(reader.read(last, boosts, 25, 1250).clickNext());
        assertEquals(2, boosts.treasurePct);
        assertEquals(false, boosts.fourLeafClover);
    }

    /** Without the server's ticks nothing tells a slow connection from a page that is done, so the last one takes the longer wait. */
    @Test
    void aServerThatDoesNotSayWhenItsTicksEndGetsTheLongerWait() {
        BoostReader.Menu last = page(1, 1, 1, list(1, 6));
        assertNull(reader.read(last, boosts, 7, 0));
        assertNull(reader.read(last, boosts, 7, 749));
        assertNull(reader.read(last, boosts, 7, 750).clickNext());
        // Ticks that all come at once after a silence prove that everything before them is here.
        reader.restart();
        assertNull(reader.read(page(2, 1, 1, list(1, 5)), boosts, 7, 1000));
        BoostReader.Menu rest = page(2, 1, 1, list(1, 6));
        assertNull(reader.read(rest, boosts, 7, 1600));
        assertNull(reader.read(rest, boosts, 19, 1800));
        assertNull(reader.read(rest, boosts, 19, 1850).clickNext());
    }

    @Test
    void aPageThatArrivesInPiecesWaitsForTheLastOne() {
        List<String> all = list(1, 28, "FOUR_LEAF_CLOVER");
        for (int missing : new int[] {0, 13, 27}) {
            reader.restart();
            boosts.fourLeafClover = null;
            List<String> some = new ArrayList<>(all);
            some.set(missing, null);
            BoostReader.Menu part = page(missing, 1, 2, some);
            assertNull(reader.read(part, boosts, 0, 0));
            // A page before another one can't have a free slot, so these ticks prove nothing.
            assertNull(reader.read(part, boosts, 12, 600), "without slot " + missing);
            assertEquals("Next Page", reader.read(page(missing, 1, 2, all), boosts, 13, 650).clickNext());
            assertEquals(true, boosts.fourLeafClover);
        }
        // On the last page a gap, or no item at all, tells the same.
        for (List<String> part : List.of(List.<String>of(), Arrays.asList("A", null, "B"))) {
            reader.restart();
            assertNull(reader.read(page(50, 1, 1, part), boosts, 0, 0));
            assertNull(reader.read(page(50, 1, 1, part), boosts, 14, 700));
            assertNull(reader.read(page(50, 1, 1, part), boosts, 15, 750).clickNext());
        }
        // Not even its border is there yet.
        reader.restart();
        BoostReader.Menu whole = page(60, 1, 2, all);
        assertNull(reader.read(new BoostReader.Menu(60, whole.title(), 54, whole.items().subList(0, whole.items().size() - 9)), boosts, 0, 0));
        assertEquals("Next Page", reader.read(whole, boosts, 0, 10).clickNext());
    }

    /** After Next Page the new page can open with what the one before it showed. */
    @Test
    void theItemsOfThePageBeforeAreNotTheNewPages() {
        List<String> one = list(1, 28), two = list(2, 28, "TREASURE_ARTIFACT");
        assertEquals("Next Page", reader.read(page(1, 1, 3, one), boosts, 0, 0).clickNext());
        assertNull(reader.read(page(2, 2, 3, one), boosts, 5, 250));
        assertNull(reader.read(page(2, 2, 3, one), boosts, 17, 850), "nothing on it is new yet");
        List<String> mixed = new ArrayList<>(two.subList(0, 20));
        mixed.addAll(one.subList(20, 28));
        assertNull(reader.read(page(2, 2, 3, mixed), boosts, 18, 900));
        assertNull(reader.read(page(2, 2, 3, two), boosts, 19, 950), "it changed under way, so it has to settle");
        assertEquals("Next Page", reader.read(page(2, 2, 3, two), boosts, 24, 1200).clickNext());
        // Clicked on while the old items showed: the page is asked for again.
        reader.restart();
        reader.read(page(3, 1, 3, one), boosts, 0, 5000);
        assertNull(reader.read(page(4, 2, 3, one), boosts, 2, 5100));
        assertEquals("Previous Page", settled(page(5, 3, 3, list(3, 4)), 5200).clickNext());
        assertEquals("Next Page", settled(page(6, 1, 3, one), 6000).clickNext());
        assertNull(settled(page(7, 2, 3, two), 7000).clickNext());
    }

    /** The page after five ticks and 250 ms. */
    private BoostReader.Page settled(BoostReader.Menu page, long at) {
        reader.read(page, boosts, at / 50, at);
        return reader.read(page, boosts, at / 50 + 5, at + 250);
    }

    /** Six pages, each clicked away the moment it opened and then again as asked: nothing is taken for missing before all were read. */
    @Test
    void noPageIsSkippedHoweverFastThePlayerClicks() {
        int pages = 6, at = 1, number = 0;
        Set<Integer> read = new HashSet<>();
        Random random = new Random(4);
        for (int round = 0; round < 200; round++) {
            for (int clicks = 0; ; clicks++) {
                assertTrue(clicks < 2000);
                List<String> list = at == 4 ? list(4, 28, "TREASURE_TALISMAN") : list(at, at == pages ? 9 : 28);
                long now = ++number * 1000L;
                BoostReader.Page p;
                if (random.nextInt(3) == 0) {
                    p = settled(page(number, at, pages, list), now);
                    read.add(at);
                } else {
                    p = reader.read(page(number, at, pages, list.subList(0, random.nextInt(at == pages ? 9 : 28))), boosts, now / 50, now);
                    assertNull(p);
                }
                if (p != null && p.clickNext() == null) break;
                if (p == null) at = Math.clamp(at + (random.nextBoolean() ? -1 : 1), 1, pages);
                else at += p.clickNext().equals("Next Page") ? 1 : -1;
            }
            assertEquals(pages, read.size());
            assertEquals(1, boosts.treasurePct);
            boosts.treasurePct = null;
            read.clear();
            reader.restart();
        }
    }

    @Test
    void emptyMenuAndOtherMenusChangeNothing() {
        assertNull(read("Accessory Bag", List.of(), boosts));
        assertNull(read("Accessory Bag Thaumaturgy", List.of(item("x")), boosts));
        assertNull(read("Pets: \"kuu\" (1/1)", List.of(item("x")), boosts));
        assertEquals(Source.values().length, boosts.missing().size());
    }

    @Test
    void attributesAcrossPages() {
        MenuItem off = item("Advanced Mode", "Toggled: OFF");
        MenuItem on = item("Advanced Mode", "Toggled: ON");
        assertEquals("Advanced Mode", read("(1/2) Attribute Menu", List.of(off), boosts).clickNext());
        assertEquals("Next Page", read("(1/2) Attribute Menu",
                List.of(on, item("Catacombs Box VII"), item("Echo of Boxes IX", "Enabled: No")), boosts).clickNext());
        assertFalse(boosts.checked(Source.ATTRIBUTES));
        read("(2/2) Attribute Menu", List.of(on, item("Essence of Crimson X"), item("Echo of Echoes IV"),
                item("Kuudra's Box", "Syphon 1 shard to unlock!"),
                item("Pity X", "Your RNG Meter fills +10% faster.", "Enabled: Yes")), boosts);
        assertEquals(7, boosts.catacombsBox);
        assertEquals(0, boosts.echoOfBoxes);
        assertEquals(10, boosts.essenceOfCrimson);
        assertEquals(4, boosts.echoOfEchoes);
        assertEquals(0, boosts.kuudrasBox);
        assertEquals(0, boosts.echoOfEssence);
        assertEquals(10, boosts.pity);
        assertEquals(1.1, boosts.meterFill(), 1e-9);
    }

    @Test
    void anOlderCheckHasToReadPityToo() {
        boosts.catacombsBox = boosts.echoOfBoxes = boosts.echoOfEchoes = boosts.essenceOfCrimson = boosts.echoOfEssence = boosts.kuudrasBox = 10;
        assertFalse(boosts.checked(Source.ATTRIBUTES));
        assertEquals(1, boosts.meterFill(), "Unread counts as absent");
        assertEquals("Next Page", read("(1/2) Attribute Menu", List.of(item("Catacombs Box X")), boosts).clickNext());
        read("(2/2) Attribute Menu", List.of(item("Pity IV", "Enabled: No")), boosts);
        assertTrue(boosts.checked(Source.ATTRIBUTES));
        assertEquals(0, boosts.pity, "Switched off in the menu");
    }

    @Test
    void kuudraPetBonusComesFromItsLore() {
        assertEquals("Next Page", read("(1/2) Pets", List.of(item("[Lvl 100] Bee")), boosts).clickNext());
        read("(2/2) Pets", List.of(item("[Lvl 80] Kuudra", "Crimson", "Grants 16% extra Crimson Essence.")), boosts);
        assertEquals(16, boosts.kuudraPetPct);
    }

    /** A favourite has a star before its name, as in Lokaa's menu on 2 January 2027, and a skin one after it. */
    @Test
    void aFavouriteKuudraPetCountsToo() {
        for (String name : List.of("\u2605 [Lvl 100] Kuudra", "\u2b50 [Lvl 100] Kuudra", "\u00a7e\u2b50 \u00a77[Lvl 100] \u00a76Kuudra", "\u2b50 [Lvl 100] Kuudra \u2726")) {
            DropBoosts b = new DropBoosts();
            reader.restart();
            read("Pets", List.of(item("\u2b50 [Lvl 100] Bee"), item(BoostReader.plain(name), "Combat Pet", "", "Crimson", "Grants 20% extra Crimson Essence.")), b);
            assertEquals(20, b.kuudraPetPct, name);
        }
        reader.restart();
        read("Pets", List.of(item("\u2b50 [Lvl 100] Kuudra Follower", "Grants 20% extra Crimson Essence.")), boosts);
        assertEquals(0, boosts.kuudraPetPct, "another pet");
    }

    @Test
    void bossLuckShowsTheNextTierUntilMaxed() {
        read("Undead Essence Shop", List.of(item("Boss Luck III", "Cost")), boosts);
        assertEquals(2, boosts.bossLuckTier);
        read("Undead Essence Shop", List.of(item("Boss Luck IV", "UNLOCKED")), boosts);
        assertEquals(4, boosts.bossLuckTier);
    }

    @Test
    void bazaarFlipperIsOnATabOfTheCommunityShop() {
        String shop = "Community Shop";
        MenuItem tab = item("Account & Profile Upgrades", "Click to view!");
        assertNull(read(shop, List.of(item("Booster Cookie")), boosts));
        assertEquals("Account & Profile Upgrades", read(shop, List.of(tab), boosts).clickNext());
        assertFalse(boosts.checked(Source.BAZAAR_FLIPPER));
        assertNull(read(shop, List.of(tab, item("Bazaar Flipper I", "Cost: FREE!", "Click to start upgrade!")), boosts).clickNext());
        assertEquals(0, boosts.bazaarFlipper);
        assertEquals(1.25, boosts.bazaarTaxPct());
        read(shop, List.of(tab, item("Bazaar Flipper II", "Cost: 100 Gems", "Cannot afford to start!")), boosts);
        assertEquals(1.125, boosts.bazaarTaxPct());
        read(shop, List.of(tab, item("Bazaar Flipper II", "Upgrading, 3d left")), boosts);
        assertEquals(1, boosts.bazaarFlipper, "not owned until it is done");
        read(shop, List.of(tab, item("Bazaar Flipper II", "MAXED OUT!")), boosts);
        assertEquals(1, boosts.bazaarTaxPct());
    }

    @Test
    void aTypedBazaarTaxIsOnlyReplacedByACheck() {
        Settings s = new Settings().normalise();
        assertEquals(1.25, s.bzTaxPct, "until the level is read");
        s.boosts.bazaarFlipper = 1;
        assertNull(s.followBazaarFlipper(1.25, false));
        assertEquals(1.125, s.bzTaxPct);
        s.bzTaxPct = 0;
        s.boosts.bazaarFlipper = 2;
        assertNull(s.followBazaarFlipper(1.125, false));
        assertEquals(0, s.bzTaxPct);
        assertEquals(0, s.followBazaarFlipper(1, true));
        assertEquals(1, s.bzTaxPct);
    }

    /** A chest shows its essence without the bonus, whatever the amount. */
    @Test
    void crimsonEssenceBonusComesOnTopOfWhatTheChestShows() {
        Settings s = new Settings().normalise();
        s.manualPrices.put("ESSENCE_CRIMSON", 1000.0);
        s.manualPrices.put("SHARD_KRAKEN", 0.0);
        s.manualPrices.put("KUUDRA_TEETH", 0.0);
        double plain = guaranteed(s, 2000), other = guaranteed(s, 2400);
        s.boosts.kuudraPetPct = 20.0;
        assertEquals(plain * 1.2, guaranteed(s, 2000), 1);
        assertEquals(other * 1.2, guaranteed(s, 2400), 1);
    }

    private static double guaranteed(Settings s, int essence) {
        List<ChestReading.ChestItem> items = new ArrayList<>();
        items.add(new ChestReading.ChestItem(null, "Crimson Essence x" + essence, List.of(), 1));
        ChestReading chest = new ChestReading("Paid Chest", items, null, false, true, false, false, List.of());
        return KuudraCalculator.evaluate(KuudraTables.tier("INFERNAL"), s, new PriceBook(), chest).guaranteed();
    }

    @Test
    void theAttributesAreSummedUpForChat() {
        DropBoosts b = new DropBoosts();
        assertEquals("not checked", b.summary(DropBoosts.Source.ATTRIBUTES));
        b.catacombsBox = b.echoOfBoxes = b.echoOfEchoes = b.essenceOfCrimson = b.echoOfEssence = b.kuudrasBox = b.pity = 3;
        assertEquals("levels read", b.summary(DropBoosts.Source.ATTRIBUTES));
        b.bazaarFlipper = 1;
        assertEquals(b.describe(DropBoosts.Source.BAZAAR_FLIPPER), b.summary(DropBoosts.Source.BAZAAR_FLIPPER));
    }

    @Test
    void theBazaarItselfNamesTheTax() {
        assertEquals(0, BoostReader.flipperByTax(List.of("", "Current tax: 1.25%")));
        assertEquals(1, BoostReader.flipperByTax(List.of("Current tax: 1.125%")));
        assertEquals(1, BoostReader.flipperByTax(List.of("Current tax: 1.13%")), "rounded");
        assertEquals(1, BoostReader.flipperByTax(List.of("Current tax: 1.1%")), "rounded");
        assertEquals(2, BoostReader.flipperByTax(List.of("Current tax: 1%")), "SkyHanni has this line from the game");
        assertEquals(2, BoostReader.flipperByTax(List.of("Current tax: 4%")), "while Derpy is in office");
        assertNull(BoostReader.flipperByTax(List.of("Current tax: 3%")));
        assertNull(BoostReader.flipperByTax(List.of("Price per unit: 1.25 coins")));
    }

    @Test
    void unknownWordingDoesNotUndoWhatTheBazaarSaid() {
        DropBoosts boosts = new DropBoosts();
        MenuItem last = item("Bazaar Flipper II", "Account Upgrade", "", "Nothing left to get here");
        read("Community Shop", List.of(last), boosts);
        assertEquals(1, boosts.bazaarFlipper);
        boosts.bazaarFlipper = 2;
        read("Community Shop", List.of(last), boosts);
        assertEquals(2, boosts.bazaarFlipper);
        read("Community Shop", List.of(item("Bazaar Flipper II", "Cost: 100 Gems")), boosts);
        assertEquals(1, boosts.bazaarFlipper, "it can still be bought");
    }

    @Test
    void theFollowerRelicProvesTheMandible() {
        DropBoosts boosts = new DropBoosts();
        read("(1/1) Accessory Bag", List.of(withId("ZOMBIE_RING")), boosts);
        assertNull(boosts.mandible, "it may lie elsewhere");
        read("(1/1) Accessory Bag", List.of(withId("KUUDRA_FOLLOWER_RELIC")), boosts);
        assertEquals(true, boosts.mandible);
    }

    @Test
    void theLevelTasksListThePerksOfEveryEssenceShop() {
        String tasks = "Tasks \u279c Essence Shop";
        // Lokaa's screenshots of 30 December 2026, and a cross for what isn't finished (wiki).
        MenuItem ice = item("Ice Essence Shop", "5 Tasks", "", "\u2714 Cooled Forges (5/5)", "\u2714 Season of Joy (10/10)", "\u2714 Drake Piper (1/1)", "Total Progress: 100%");
        MenuItem undead = item("Undead Essence Shop", "8 Tasks", "", "\u2716 Boss Luck (3/4)", "\u2714 Looting (5/5)", "\u2716 Help of the Fairies (0/1)");
        DropBoosts boosts = new DropBoosts();
        assertNull(look(tasks, List.of(undead), boosts, now), "the other shop may still come");
        assertEquals(new BoostReader.Page(Source.BOSS_LUCK, null), look(tasks, List.of(ice, undead), boosts, now));
        assertEquals(3, boosts.bossLuckTier);
        assertEquals(5, boosts.cooledForges);
        assertEquals("Boss Luck 3 (+5 chest quality), Cooled Forges 5", boosts.describe(Source.BOSS_LUCK));
        assertEquals("Boss Luck 3, Cooled Forges 5", boosts.summary(Source.BOSS_LUCK));
        DropBoosts none = new DropBoosts();
        read(tasks, List.of(item("Ice Essence Shop", "\u2716 Cooled Forges (0/5)"), item("Undead Essence Shop", "\u2716 Boss Luck (0/4)")), none);
        assertEquals(0, none.bossLuckTier);
        assertEquals(0, none.cooledForges);
        // Boss Luck is what the check needs. Without it nothing counts as read.
        DropBoosts part = new DropBoosts();
        assertNull(read(tasks, List.of(ice), part));
        assertNull(part.bossLuckTier);
        assertEquals(new BoostReader.Page(Source.BOSS_LUCK, null), read(tasks, List.of(undead), new DropBoosts()));
    }

    @Test
    void theLevelMenusLeadToTheTasks() {
        assertEquals(new BoostReader.Page(Source.BOSS_LUCK, "Ways to Level Up"), BoostReader.onTheWay("SkyBlock Leveling", List.of("", "Ways to Level Up", "Close")));
        assertEquals(new BoostReader.Page(Source.BOSS_LUCK, "Essence Shop Tasks"), BoostReader.onTheWay("Ways to Level Up", List.of("Core Tasks", "Essence Shop Tasks")));
        // Without the very item nothing is marked, and while the menu is empty nothing is known.
        assertEquals(new BoostReader.Page(Source.BOSS_LUCK, null), BoostReader.onTheWay("SkyBlock Leveling", List.of("Ways to Level Down", "Close")));
        assertNull(BoostReader.onTheWay("SkyBlock Leveling", List.of()), "still loading");
        for (String other : List.of("Tasks \u279c Essence Shop", "Undead Essence Shop", "Dungeon Blacksmith", "Essence Shop", "Pets")) {
            assertNull(BoostReader.leadsTo(other), other);
            assertNull(BoostReader.onTheWay(other, List.of("Ways to Level Up")), other);
        }
        // They are no boost menus: reading one changes nothing.
        assertNull(BoostReader.sourceOf("Ways to Level Up"));
    }
}
