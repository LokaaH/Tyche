package dev.lokaa.tyche.core;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.util.List;
import java.util.Set;
import java.util.SplittableRandom;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The RNG meters of the slayers. */
class SlayerMeterTest {

    private static final String REVENANT = "Revenant Horror RNG Meter";
    private static final LootTables.Floor ZOMBIE = RngMeterTable.meter("ZOMBIE");

    private static PriceBook book(Object... prices) {
        PriceBook book = new PriceBook();
        for (int i = 0; i < prices.length; i += 2) {
            double p = ((Number) prices[i + 1]).doubleValue();
            book.put((String) prices[i], new PriceBook.Entry(p, p, p, LootItem.Market.AH, "Live", System.currentTimeMillis()));
        }
        return book;
    }

    private static Settings settings() {
        Settings s = new Settings();
        s.auctionFees = false;
        return s;
    }

    private static RngMeterState state(double stored, String selected) {
        RngMeterState st = new RngMeterState();
        st.stored = stored;
        st.selected = selected;
        return st;
    }

    private static ChestReading.ChestItem drop(String id, String name, String xp, boolean selected) {
        return new ChestReading.ChestItem(id, name, List.of("Tier IV amount: 1", "", "Minimum: Tier IV", "Odds: Pray RNGesus (0.2%)", "",
                "\u00a77Slayer XP: \u00a7d" + xp, "", selected ? "\u00a7aSELECTED" : "Click to select!"), 1);
    }

    /** What the wiki's copy of the menus shows, one or two of each kind. */
    @ParameterizedTest
    @CsvSource({"ZOMBIE,FOUL_FLESH,5000", "ZOMBIE,SCYTHE_BLADE,250000", "ZOMBIE,SEVERED_HAND,666666", "ZOMBIE,WARDEN_HEART,2500000", "ZOMBIE,RUNE_SNAKE,333333",
            "ZOMBIE,DYE_MATCHA,25000000", "SPIDER,PRIMORDIAL_EYE,2500000", "SPIDER,TARANTULA_SILK,10000", "WOLF,SOUL_OF_THE_OMEGA,1666666", "WOLF,GRIZZLY_BAIT,500000",
            "ENDERMAN,JUDGEMENT_CORE,666666", "ENDERMAN,NULL_ATOM,10000", "ENDERMAN,ENCHANTMENT_SMARTY_PANTS_1,25000", "ENDERMAN,SHARD_PARAGON,500000",
            "VAMPIRE,ENCHANTMENT_ULTIMATE_THE_ONE_4,12857", "VAMPIRE,BUBBA_BLISTER,3000", "VAMPIRE,DYE_SANGRIA,500000", "VAMPIRE,McGrubber's Burger,9000", "VAMPIRE,UNFANGED_VAMPIRE_PART,22500", "BLAZE,HIGH_CLASS_ARCHFIEND_DICE,200000"})
    void requirements(String slayer, String tag, double xp) {
        assertEquals(xp, new RngMeterState().required(slayer, tag));
    }

    @Test
    void readsTheMenus() {
        assertEquals("ZOMBIE", RngMeterReader.floorOfMenu(REVENANT));
        assertEquals("ENDERMAN", RngMeterReader.floorOfMenu("Voidgloom Seraph RNG Meter"));
        assertEquals("WOLF", RngMeterReader.floorOfMenu("Wolf Slayer RNG Meter"));
        // Lokaa's screenshot of the list has the last s, the wiki hasn't.
        for (String list : List.of("Slayer RNG Meters", "Slayer RNG Meter")) {
            assertTrue(RngMeterReader.isSlayerList(list));
            assertTrue(RngMeterReader.isMeterMenu(list));
            assertNull(RngMeterReader.floorOfMenu(list));
        }
        List<ChestReading.ChestItem> items = List.of(
                new ChestReading.ChestItem(null, "RNG Meter", List.of("Revenant Horror", "Stored Slayer XP: 62,181"), 1),
                drop("SCYTHE_BLADE", "Scythe Blade", "62,181/250k", true), drop("RUNE", "\u25c6 Snake Rune I", "62,181/333.3k", false),
                drop("ENCHANTED_BOOK", "Enchanted Book (Smite VI)", "62,181/200,000", false), drop("PARAGON", "Something new", "62,181/9,000", false));
        RngMeterState st = new RngMeterState();
        assertTrue(RngMeterReader.apply(RngMeterReader.readFloorMenu(REVENANT, items, st), st));
        assertEquals(62_181, st.stored);
        assertEquals("SCYTHE_BLADE", st.selected);
        assertEquals(java.util.Map.of("ENCHANTMENT_SMITE_6", 200_000.0), st.required, "Shortened ones agree with the table");
        assertEquals(Set.of("SCYTHE_BLADE", "RUNE_SNAKE", "ENCHANTMENT_SMITE_6"), RngMeterReader.offered(ZOMBIE, items));
    }

    @Test
    void readsTheListOfSlayers() {
        var none = RngMeterReader.readFloorListItem(new ChestReading.ChestItem(null, "RNG Meter", List.of("\u00a78Tarantula Broodfather", "",
                "Tarantula Broodfather III or higher!", "You don't have an RNG drop", "selected.", "", "Stored Slayer XP: 1,500"), 1), id -> null);
        assertEquals("SPIDER", none.floor());
        assertEquals(1500, none.stored());
        assertEquals("NONE", none.selected());
        var some = RngMeterReader.readFloorListItem(new ChestReading.ChestItem(null, "RNG Meter", List.of("Voidgloom Seraph", "", "Selected Drop",
                "Judgement Core", "", "Slayer XP: 10,000/666.6k"), 1), id -> null);
        assertEquals("JUDGEMENT_CORE", some.selected());
        assertTrue(some.required().isEmpty(), "What a drop in the table needs is known");
    }

    /** What the list says of them is all there is. The Vampire's bundles have one name, so there the list doesn't tell which one it is either. */
    @Test
    void theListSaysWhatADropOutsideTheTableNeeds() {
        RngMeterState st = new RngMeterState();
        for (var wanted : java.util.Map.of("Brand New Drop", 0.0, "Brand New Drop 820/50k", 50_000.0, "Enchanted Book Bundle 820/2.2k", 2_200.0, "McGrubber's Burger 820/9k", 9_000.0).entrySet()) {
            String[] parts = wanted.getKey().split(" (?=\\d)");
            var r = RngMeterReader.readFloorListItem(new ChestReading.ChestItem(null, "RNG Meter", List.of("Riftstalker Bloodfiend", "", "Selected Drop",
                    parts[0], "", parts.length == 1 ? "Stored Slayer XP: 820" : "Slayer XP: " + parts[1]), 1), id -> st);
            st.required.clear();
            RngMeterReader.apply(r, st);
            assertEquals(820, st.stored);
            assertEquals(wanted.getValue(), st.needed(RngMeterTable.meter("VAMPIRE")), wanted.getKey());
        }
        // An exact number from the slayer's own menu stays.
        st.required.put("Enchanted Book Bundle", 2_250.0);
        var r = RngMeterReader.readFloorListItem(new ChestReading.ChestItem(null, "RNG Meter", List.of("Riftstalker Bloodfiend", "Selected Drop",
                "Enchanted Book Bundle", "Slayer XP: 820/2.2k"), 1), id -> st);
        assertTrue(r.required().isEmpty());
    }

    @Test
    void tellsTheTwoBundlesApart() {
        LootTables.Floor vampire = RngMeterTable.meter("VAMPIRE");
        LootItem one = ChestEvaluator.identify(vampire, new ChestReading.ChestItem("ENCHANTED_BOOK_BUNDLE_THE_ONE", "Enchanted Book Bundle", List.of(), 1));
        assertEquals("ENCHANTMENT_ULTIMATE_THE_ONE_4", one.tag());
        LootItem quantum = ChestEvaluator.identify(vampire, new ChestReading.ChestItem("ENCHANTED_BOOK_BUNDLE_QUANTUM", "Enchanted Book Bundle", List.of(), 1));
        assertEquals("ENCHANTMENT_QUANTUM_3", quantum.tag());
        assertNull(ChestEvaluator.identify(vampire, new ChestReading.ChestItem(null, "Enchanted Book Bundle", List.of(), 1)));
    }

    @Test
    void readsTheChat() {
        assertEquals(new RngMeterReader.Chosen("ZOMBIE", "Scythe Blade"), RngMeterReader.chosen("\u00a7aYou set your \u00a75Zombie Slayer RNG Meter \u00a7ato drop \u00a76Scythe Blade\u00a7a!"));
        assertEquals(new RngMeterReader.Chosen("BLAZE", null), RngMeterReader.chosen("You reset your selected drop for your Blaze Slayer RNG Meter!"));
        assertEquals(new RngMeterReader.Reselected("ZOMBIE", "Scythe Blade"), RngMeterReader.reselected("RNG METER! Reselected the Scythe Blade for Zombie Slayer! CLICK HERE to select a new drop!"));
        assertEquals("SPIDER", RngMeterReader.reselected("RNG METER! Reselected the Shriveled Wasp for Tarantula Broodfather! CLICK HERE").floor());
    }

    @Test
    void followsQuests() {
        SlayerWatch w = new SlayerWatch();
        assertNull(w.accept("   Zombie Slayer LVL 9 - LVL MAXED OUT!"), "Not after a quest");
        assertNull(w.accept("\u00a7r  \u00a7a\u00a7lSLAYER QUEST COMPLETE!"));
        assertNull(w.accept("[MVP+] Dana: gg"));
        var level = w.accept("   Zombie Slayer LVL 7 - Next LVL in 312,000 XP!");
        assertEquals("ZOMBIE", level.slayer().id());
        assertEquals(7, level.level());
        assertNull(level.stored());
        assertEquals(62_181, w.accept("   RNG Meter - 62,181 Stored XP").stored());
        assertNull(w.accept("   RNG Meter - 62,181 Stored XP"));
        assertNull(w.accept("Party > Dana: SLAYER QUEST COMPLETE!"));

        var quest = SlayerWatch.quest(List.of("Slayer Quest", " \u00a74Revenant Horror V", "Boss slain!"));
        assertEquals("ZOMBIE", quest.slayer().id());
        assertEquals(5, quest.tier());
        w.sidebar(List.of("Slayer Quest", "Revenant Horror V"));
        w.sidebar(List.of("The Catacombs (F7)"));
        assertEquals(quest, w.last(), "The quest is known a little longer than the sidebar shows it");
        assertNull(SlayerWatch.quest(List.of("Revenant Horror", "The Catacombs (F7)")));

        assertEquals(233, SlayerWatch.magicFind(quest.slayer(), "\u00a7b\u00a7lRARE DROP! \u00a77(\u00a7f\u00a79Undead Catalyst\u00a77) \u00a7b(+233% \u272f Magic Find)"));
        // As Lokaa saw it in the game, 1 January 2027.
        assertEquals(170, SlayerWatch.magicFind(quest.slayer(), "\u00a79\u00a7lVERY RARE DROP! \u00a7r\u00a77(\u00a7r\u00a7f\u00a7r\u00a773x \u00a7r\u00a7f\u00a7r\u00a79Foul Flesh\u00a7r\u00a77) \u00a7r\u00a7b(\u00a7r\u00a7b+170 Magic Find\u00a7r\u00a7b)"));
        assertEquals(233, SlayerWatch.magicFind(quest.slayer(), "CRAZY RARE DROP! (Scythe Blade) (+233% \u272f Magic Find!)"));
        assertEquals(-1, SlayerWatch.magicFind(quest.slayer(), "RARE DROP! (Enchanted Pumpkin) (+145% \u272f Magic Find)"));
        // Ghosts' drops in SkyHanni, whose sign for Magic Find is a picture of Hypixel's resource pack now.
        for (String find : List.of("+210%  Magic Find", "+210% \ue01a Magic Find", "+210\ue01a Magic Find", "+210 \u272f Magic Find", "+210\u2605 Magic Find")) {
            assertEquals(210, SlayerWatch.magicFind(quest.slayer(), "CRAZY RARE DROP! (Scythe Blade) (" + find + ")"), find);
        }
    }

    /** A Revenant Horror V quest from Lokaa's screenshots of 2 January 2027: the sidebar before and with the boss, and the chat at its end. */
    @Test
    void readsAQuestAsTheGameShowsIt() {
        SlayerWatch w = new SlayerWatch();
        List<String> before = List.of("01/01/27 m22DC", "", " Late Summer 20th", " 5:10am", " \u23e3 Crypts", "", "Purse: 11,118,393,794", "Bits: 23,845", "",
                "Slayer Quest", "\u00a75Revenant Horror V", " \u00a77(\u00a7e1,452\u00a77/\u00a7c10k\u00a77) Combat", "", "www.hypixel.net");
        List<String> boss = List.of("Slayer Quest", "\u00a75Revenant Horror V", "\u00a7eSlay the boss!", "", "www.hypixel.net");
        var quest = new SlayerWatch.Quest(Slayers.of("ZOMBIE"), 5);
        assertEquals(quest, SlayerWatch.quest(before));
        assertEquals(quest, SlayerWatch.quest(boss), "The chat calls it Atoned Horror, the sidebar doesn't");
        w.sidebar(boss);

        String drop = "CRAZY RARE DROP! (Shredded Sinew) (+150\u272f Magic Find)";
        assertEquals(150, SlayerWatch.magicFind(w.last().slayer(), drop));
        for (String line : List.of("SLAYER BOSS! The Atoned Horror spawned!", "Your Slayer Kill gave you 200 HP healing for 10 seconds!", drop, "  SLAYER QUEST COMPLETE!")) {
            assertNull(w.accept(line), line);
        }
        assertEquals(new SlayerWatch.Done(quest.slayer(), 9, null), w.accept("   Zombie Slayer LVL 9 - LVL MAXED OUT!"));
        // SkyHanni had hidden the line about the meter. Without it the next quest still counts.
        assertNull(w.accept("  SLAYER QUEST STARTED!"));
        assertNull(w.accept("   \u00bb Slay 10,000 Combat XP worth of Zombies."));
        assertNull(w.accept("  SLAYER QUEST COMPLETE!"));
        assertEquals(9, w.accept("   Zombie Slayer LVL 9 - LVL MAXED OUT!").level());
        assertEquals(728_269, w.accept("   RNG Meter - 728,269 Stored XP").stored());
    }

    /** SkyHanni says that the boss was called Riftstalker Bloodfiend before. */
    @Test
    void knowsTheVampiresBossByBothNames() {
        var quest = new SlayerWatch.Quest(Slayers.of("VAMPIRE"), 4);
        assertEquals(quest, SlayerWatch.quest(List.of("Slayer Quest", "Bloodfiend IV", "Slay the boss!")));
        assertEquals(quest, SlayerWatch.quest(List.of("Slayer Quest", "Riftstalker Bloodfiend IV")));
    }

    /** The tooltip of a selected drop as Lokaa saw it on 1 January 2027. The bar is made of struck through spaces. */
    @Test
    void readsASelectedDropAsTheGameShowsIt() {
        var dye = new ChestReading.ChestItem("DYE_MATCHA", "\u00a72Matcha Dye", List.of("\u00a77Tier I amount: \u00a7a1", "", "\u00a77Minimum: \u00a7aTier I",
                "\u00a77Odds: \u00a7cRNGesus Incarnate \u00a77(\u00a78\u00a7m0.003%\u00a7r \u00a770.0037922%)", "", "\u00a77Progress: \u00a7d13.2\u00a75%",
                "\u00a7d\u00a7l\u00a7m   \u00a7f\u00a7l\u00a7m                 \u00a7r \u00a7d3,301,000\u00a75/\u00a7d25M", "", "Filling the meter increases the drop", "chance of this item. Reaching 100%",
                "will guarantee it to drop!", "", "\u00a7a\u00a7lSELECTED"), 1);
        var r = RngMeterReader.readFloorMenu("Revenant Horror RNG Meter", List.of(dye), null);
        assertEquals(3_301_000, r.stored());
        assertFalse(r.approx());
        assertEquals("DYE_MATCHA", r.selected());
        assertTrue(r.required().isEmpty(), "25M is what the mod has too");
        assertEquals(java.util.Set.of("DYE_MATCHA"), RngMeterReader.offered(ZOMBIE, List.of(dye)));
        // The odds there: 0.001% on tier V, 3 times as many while Vincent paints it, and what the meter adds.
        assertEquals(0.0037922, Slayers.of("ZOMBIE").drop("DYE_MATCHA").chances().get(4) * 3 * (1 + 2 * 3_301_000 / 25e6), 5e-8);
    }

    @Test
    void aTickedSlayerGoesForItsDye() {
        PriceBook book = book("SCYTHE_BLADE", 10e6, "WARDEN_HEART", 200e6);
        Settings s = settings();
        s.preferSlayerDyes = "BLAZE,ZOMBIE";
        RngMeterState st = state(0, "WARDEN_HEART");
        var r = RngMeterAdvisor.rank(ZOMBIE, st, s, book);
        assertEquals("DYE_MATCHA", r.preferred().item().tag());
        assertTrue(r.preferred().everOff());
        var a = RngMeterAdvisor.advise(ZOMBIE, st, r);
        assertEquals("DYE_MATCHA", a.target().item().tag());
        assertEquals("WARDEN_HEART", a.wrong().item().key());
        for (Slayers.Slayer other : Slayers.all()) {
            var dye = RngMeterAdvisor.rank(other.meter(), new RngMeterState(), s, book).preferred();
            assertEquals(s.preferSlayerDyes.contains(other.id()), dye != null, other.id());
            assertEquals(1, other.drops().stream().filter(d -> d.item().tag().startsWith("DYE_")).count(), other.id());
        }
    }

    @Test
    void aKeptDyeIsNeverDeselected() {
        PriceBook book = book("WARDEN_HEART", 200e6);
        Settings s = settings();
        s.preferSlayerDyes = "ZOMBIE";
        s.preferNecronDye = true;
        LootTables.Floor m7 = LootTables.floor("M7");
        for (LootTables.Floor f : List.of(ZOMBIE, m7)) {
            String dye = f == m7 ? "DYE_NECRON" : "DYE_MATCHA";
            double required = RngMeterAdvisor.rank(f, state(0, dye), s, book).preferred().required();
            for (double share : new double[]{0, 0.5, 0.8, 0.99, 1}) {
                RngMeterState on = state(share * required, dye), off = state(share * required, "NONE");
                s.keepDyeSelected = true;
                assertEquals(RngMeterAdvisor.Action.KEEP, RngMeterAdvisor.advise(f, on, RngMeterAdvisor.rank(f, on, s, book)).action(), dye + " at " + share);
                assertEquals(share == 1 ? RngMeterAdvisor.Action.CLAIM : RngMeterAdvisor.Action.SELECT, RngMeterAdvisor.advise(f, off, RngMeterAdvisor.rank(f, off, s, book)).action());
                s.keepDyeSelected = false;
                assertEquals(share == 0.8 || share == 0.99 ? RngMeterAdvisor.Action.TURN_OFF : RngMeterAdvisor.Action.KEEP,
                        RngMeterAdvisor.advise(f, on, RngMeterAdvisor.rank(f, on, s, book)).action(), dye + " at " + share);
            }
            // Other drops still are.
            s.keepDyeSelected = true;
            assertTrue(RngMeterAdvisor.rank(f, state(0, dye), s, book).of(f == m7 ? "NECRON_HANDLE" : "WARDEN_HEART").everOff());
        }
    }

    @Test
    void readsTheSlayersToPreferTheDyeIn() {
        assertEquals("ZOMBIE,BLAZE", Settings.slayers("blaze, Zombie,zombie"));
        assertEquals("", Settings.slayers(""));
        assertNull(Settings.slayers("zombie,creeper"));
        Settings s = settings();
        assertNull(dev.lokaa.tyche.config.ConfigIO.set(s, "preferSlayerDyes", "wolf,spider"));
        assertEquals("SPIDER,WOLF", s.preferSlayerDyes);
        assertTrue(dev.lokaa.tyche.config.ConfigIO.set(s, "preferSlayerDyes", "creeper").startsWith("Use none, or slayers"));
        assertNull(dev.lokaa.tyche.config.ConfigIO.set(s, "preferSlayerDyes", ""));
        assertEquals("", s.preferSlayerDyes);
    }

    @Test
    void thePriceDecidesWithTheChance() {
        // Per boss of tier V the meter gives 1/3 as many of each drop as it takes chances, so chance x price decides.
        PriceBook book = book("SCYTHE_BLADE", 10e6, "WARDEN_HEART", 200e6, "REVENANT_VISCERA", 40_000);
        RngMeterState st = state(0, "NONE");
        st.tier = 5;
        RngMeterAdvisor.Ranking r = RngMeterAdvisor.rank(ZOMBIE, st, settings(), book);
        assertEquals("WARDEN_HEART", r.best().item().key());
        assertEquals(1500, r.perRun());
        var a = RngMeterAdvisor.advise(ZOMBIE, st, r);
        assertEquals(RngMeterAdvisor.Action.SELECT, a.action());
        // Tier IV doesn't drop it.
        st.tier = 4;
        r = RngMeterAdvisor.rank(ZOMBIE, st, settings(), book);
        assertEquals("SCYTHE_BLADE", r.best().item().key());
        assertEquals(500, r.perRun());
        // And neither does tier V before level 7.
        st.tier = 5;
        st.level = 6;
        book.put("FESTERING_MAGGOT", new PriceBook.Entry(5e5, 5e5, 0, LootItem.Market.BZ, "Live", 0));
        assertEquals("FESTERING_MAGGOT", RngMeterAdvisor.rank(ZOMBIE, st, settings(), book).best().item().key());
    }

    @Test
    void theAmountAndTheTierCount() {
        RngMeterState st = state(0, "NONE");
        PriceBook book = book("FOUL_FLESH", 10_000);
        st.tier = 5;
        double five = RngMeterAdvisor.rank(ZOMBIE, st, settings(), book).of("FOUL_FLESH").netValue();
        st.tier = 3;
        assertEquals(3, five / RngMeterAdvisor.rank(ZOMBIE, st, settings(), book).of("FOUL_FLESH").netValue(), 1e-9);
        st.tier = 1; // fills nothing, so it counts as if none was seen
        assertEquals(1500, RngMeterAdvisor.rank(ZOMBIE, st, settings(), book).perRun());
    }

    @Test
    void onlyWhatTheMenuHasIsRecommended() {
        PriceBook book = book("SCYTHE_BLADE", 10e6, "WARDEN_HEART", 200e6);
        RngMeterState st = state(0, "NONE");
        st.offered.add("SCYTHE_BLADE");
        assertEquals("SCYTHE_BLADE", RngMeterAdvisor.rank(ZOMBIE, st, settings(), book).best().item().key());
    }

    @Test
    void namesTheWrongDropAndWhatCantBeSold() {
        PriceBook book = book("SCYTHE_BLADE", 10e6, "WARDEN_HEART", 200e6);
        RngMeterState st = state(1000, "SCYTHE_BLADE");
        var a = RngMeterAdvisor.advise(ZOMBIE, st, RngMeterAdvisor.rank(ZOMBIE, st, settings(), book));
        assertEquals("Warden Heart", a.target().item().name());
        assertEquals("Scythe Blade", a.wrong().item().name());
        LootTables.Floor vampire = RngMeterTable.meter("VAMPIRE");
        assertEquals(List.of("McGrubber's Burger"), RngMeterAdvisor.rank(vampire, new RngMeterState(), settings(), book).notCompared());
    }

    private static final LootTables.Floor VAMPIRE = RngMeterTable.meter("VAMPIRE");
    private static final String BURGER = "McGrubber's Burger", PART = "UNFANGED_VAMPIRE_PART", RELIC = "VAMPIRE_DENTIST_RELIC", ONE = "ENCHANTMENT_ULTIMATE_THE_ONE_4";

    /** The part can't be sold, but it crafts the relic. What else that takes can't be bought or sold either, so it costs no coins. */
    @Test
    void theVampirePartCountsAsTheRelicItCrafts() {
        Settings s = new Settings().normalise();
        RngMeterAdvisor.Option part = RngMeterAdvisor.rank(VAMPIRE, state(0, "NONE"), s, book(RELIC, 50e6)).of(PART);
        assertTrue(part.priced());
        assertEquals(KismetCalculator.afterTax(50e6, LootItem.Market.AH, s, new PriceBook()), part.netValue(), 1e-6);
        assertEquals(48.5e6, part.netValue(), 1e-6, "2% for the listing and 1% for collecting");
        assertEquals(RELIC, Slayers.sold(part.item()).tag());

        // Bloodbadges have no price, and one that somebody made up changes nothing.
        assertEquals(part.netValue(), RngMeterAdvisor.rank(VAMPIRE, state(0, "NONE"), s, book(RELIC, 50e6, "BLOODBADGE", 1e6)).of(PART).netValue());
        // Your own price for the relic counts, and the week's average before the price now.
        PriceBook book = book(RELIC, 50e6);
        book.putAverage(RELIC, new PriceBook.Entry(40e6, 40e6, 40e6, LootItem.Market.AH, "Week", System.currentTimeMillis()));
        assertEquals(40e6 * 0.97, RngMeterAdvisor.rank(VAMPIRE, state(0, "NONE"), s, book).of(PART).netValue(), 1e-6);
        s.manualPrices.put(RELIC, 20e6);
        assertEquals(20e6 * 0.97, RngMeterAdvisor.rank(VAMPIRE, state(0, "NONE"), s, book).of(PART).netValue(), 1e-6);
        // It is the relic whose price you can set.
        assertEquals(List.of(RELIC), LootNames.find("vampire dentist", 5));
        assertEquals(List.of(), LootNames.find("unfanged", 5));
    }

    /** No price for the relic is none for the part, and never a made-up one. However little the relic goes for, the part isn't worth less than nothing. */
    @Test
    void thePartHasNoValueWithoutAPriceForTheRelic() {
        PriceBook none = book(ONE, 1e6);
        RngMeterAdvisor.Ranking r = RngMeterAdvisor.rank(VAMPIRE, state(0, "NONE"), settings(), none);
        assertFalse(r.of(PART).priced());
        assertEquals(0, r.of(PART).netValue());
        assertEquals(ONE, r.best().item().tag());
        // It may still be the best, so the advice waits for the relic's price and not for one of the part.
        List<String> wanted = RngMeterAdvisor.contenders(r, settings(), none).stream().map(LootItem::tag).toList();
        assertTrue(wanted.contains(RELIC) && !wanted.contains(PART), wanted.toString());
        // A selected part without a price is left alone.
        var a = RngMeterAdvisor.advise(VAMPIRE, state(1000, PART), r);
        assertEquals(PART, a.target().item().tag());
        assertNull(a.wrong());
        for (double price : new double[]{0, 1, 100}) assertTrue(RngMeterAdvisor.rank(VAMPIRE, state(0, "NONE"), new Settings().normalise(), book(RELIC, price)).of(PART).netValue() >= 0);
    }

    @Test
    void theVampiresAdviceGoesForTheMostProfitUnlessTheBurgerIsPreferred() {
        // Chance times price: 1% x 50M is more than 1.75% x 20M, and less than 1.75% x 40M.
        PriceBook book = book(RELIC, 50e6, ONE, 20e6), dearBook = book(RELIC, 50e6, ONE, 40e6);
        Settings s = settings();
        RngMeterState st = state(820, "NONE");
        assertEquals(PART, RngMeterAdvisor.advise(VAMPIRE, st, RngMeterAdvisor.rank(VAMPIRE, st, s, book)).target().item().tag());
        st = state(820, "NONE");
        assertEquals(ONE, RngMeterAdvisor.advise(VAMPIRE, st, RngMeterAdvisor.rank(VAMPIRE, st, s, dearBook)).target().item().tag());
        // Tier III doesn't drop the part, and neither does a level below 5.
        st.tier = 3;
        assertEquals(0, RngMeterAdvisor.rank(VAMPIRE, st, s, book).of(PART).coinsPerRun());

        s.preferBurger = true;
        for (PriceBook b : List.of(book, dearBook, new PriceBook())) {
            st = state(820, "NONE");
            var r = RngMeterAdvisor.rank(VAMPIRE, st, s, b);
            assertEquals(BURGER, r.preferred().item().name());
            assertEquals(9000, r.preferred().required());
            assertEquals(List.of(), r.notCompared());
            assertEquals(List.of(), RngMeterAdvisor.contenders(r, s, b), "No price changes it");
            var a = RngMeterAdvisor.advise(VAMPIRE, st, r);
            assertEquals(RngMeterAdvisor.Action.SELECT, a.action());
            assertEquals(BURGER, a.target().item().name());
            assertEquals("select " + BURGER, a.inShort(st, "boss"));
        }
        // Another one is wrong then.
        st = state(820, PART);
        var a = RngMeterAdvisor.advise(VAMPIRE, st, RngMeterAdvisor.rank(VAMPIRE, st, s, book));
        assertEquals(PART, a.wrong().item().tag());
        // The burger itself is saved by its name, as nothing in the table has it.
        st = state(820, "?");
        st.selectedName = BURGER;
        a = RngMeterAdvisor.advise(VAMPIRE, st, RngMeterAdvisor.rank(VAMPIRE, st, s, book));
        assertEquals(RngMeterAdvisor.Action.KEEP, a.action());
        assertNull(a.wrong());
        st.stored = 9000;
        assertEquals("drops in your next boss", RngMeterAdvisor.advise(VAMPIRE, st, RngMeterAdvisor.rank(VAMPIRE, st, s, book)).inShort(st, "boss"));
        // With the option off it earns nothing, so it is the wrong one, and isn't suggested again either.
        s.preferBurger = false;
        a = RngMeterAdvisor.advise(VAMPIRE, st, RngMeterAdvisor.rank(VAMPIRE, st, s, book));
        assertEquals(PART, a.target().item().tag());
        assertEquals(BURGER, a.wrong().item().name());
        st.choose(null, BURGER, 0);
        st.choose(null, null, 0);
        assertEquals(BURGER, st.chosen());
        assertEquals(PART, RngMeterAdvisor.advise(VAMPIRE, st, RngMeterAdvisor.rank(VAMPIRE, st, s, book)).target().item().tag());
        // Without any price nothing is better, and a drop that the mod doesn't know is left alone.
        st = state(820, "?");
        st.selectedName = BURGER;
        assertNull(RngMeterAdvisor.advise(VAMPIRE, st, RngMeterAdvisor.rank(VAMPIRE, st, s, new PriceBook())).wrong());
        st.selectedName = "Brand New Drop";
        st.required.put("Brand New Drop", 50_000.0);
        assertNull(RngMeterAdvisor.advise(VAMPIRE, st, RngMeterAdvisor.rank(VAMPIRE, st, s, book)).wrong());
    }

    @Test
    void theBurgerComesBeforeTheVampiresDyeAndChangesNoOtherSlayer() {
        Settings s = settings();
        s.preferBurger = true;
        s.preferSlayerDyes = "ZOMBIE,VAMPIRE";
        for (Slayers.Slayer other : Slayers.all()) {
            var preferred = RngMeterAdvisor.rank(other.meter(), new RngMeterState(), s, new PriceBook()).preferred();
            String wanted = switch (other.id()) {
                case "VAMPIRE" -> BURGER;
                case "ZOMBIE" -> "Matcha Dye";
                default -> null;
            };
            assertEquals(wanted, preferred == null ? null : preferred.item().name(), other.id());
        }
        s.preferBurger = false;
        assertEquals("DYE_SANGRIA", RngMeterAdvisor.rank(VAMPIRE, new RngMeterState(), s, new PriceBook()).preferred().item().tag());
        assertFalse(new Settings().preferBurger, "Off until it is turned on");
    }

    /** The saved meters of before the part was in the table had it by its name. */
    @Test
    void aPartSelectedBeforeTheUpdateIsKnown() {
        RngMeterState st = state(1000, "?");
        st.selectedName = st.lastSelected = "Unfanged Vampire Part";
        st.offered.add(ONE);
        st.required.put("Unfanged Vampire Part", 22_400.0);
        st.recognise(VAMPIRE);
        assertEquals(PART, st.selected);
        assertEquals(PART, st.chosen());
        assertEquals(PART, st.lastSelected);
        assertEquals(22_400, st.needed(VAMPIRE));
        assertEquals(java.util.Map.of(PART, 22_400.0), st.required);
        assertTrue(RngMeterAdvisor.rank(VAMPIRE, st, settings(), book(RELIC, 50e6)).of(PART).priced());
        RngMeterState burger = state(1000, "?");
        burger.selectedName = BURGER;
        burger.recognise(VAMPIRE);
        assertEquals("?", burger.selected);
        assertEquals(9000, burger.needed(VAMPIRE));
    }

    /** Plays the advice boss by boss, with the wiki's formula, and compares the copies with what the ranking says. */
    @Test
    void playedOutItEarnsWhatItSays() {
        LootTables.Floor ender = RngMeterTable.meter("ENDERMAN");
        PriceBook book = book("ENCHANTMENT_SMARTY_PANTS_1", 1e6);
        RngMeterState st = state(0, "NONE");
        st.magicFind = 200;
        RngMeterAdvisor.Option o = RngMeterAdvisor.rank(ender, st, settings(), book).of("ENCHANTMENT_SMARTY_PANTS_1");
        SplittableRandom random = new SplittableRandom(4);
        double stored = 0, chance = 0.02 * 3;
        long got = 0;
        int bosses = 4_000_000;
        for (int i = 0; i < bosses; i++) {
            boolean selected = stored < o.offScore();
            stored += 500;
            if (stored >= o.required()) {
                got++;
                stored -= o.required();
            } else if (random.nextDouble() < chance * (selected ? 1 + 2 * stored / o.required() : 1)) {
                got++;
                if (selected) stored = 0;
            }
        }
        assertEquals(o.coinsPerRun() / 1e6, (double) got / bosses - chance, 0.0006);
    }

    @Test
    void aDyeIsWorkedOutQuickly() {
        RngMeterState st = state(0, "NONE");
        st.tier = 3;
        RngMeterAdvisor.Option dye = RngMeterAdvisor.rank(ZOMBIE, st, settings(), book("DYE_MATCHA", 1e9)).of("DYE_MATCHA");
        assertEquals(1e9 / 250_000, dye.coinsPerRun(), 1e9 / 250_000 * 0.4);
    }

    @Test
    void saysItOnceAndAgainAfterTenBosses() {
        PriceBook book = book("WARDEN_HEART", 200e6);
        RngMeterState st = state(3_000_000, "NONE");
        RngMeterNotice first = RngMeterNotice.afterRun(ZOMBIE, st, RngMeterAdvisor.rank(ZOMBIE, st, settings(), book), false);
        assertEquals(RngMeterNotice.Kind.FULL, first.kind());
        for (int i = 1; i < RngMeterNotice.REPEAT_BOSSES; i++) assertNull(RngMeterNotice.afterRun(ZOMBIE, st, RngMeterAdvisor.rank(ZOMBIE, st, settings(), book), false));
        assertNotNull(RngMeterNotice.afterRun(ZOMBIE, st, RngMeterAdvisor.rank(ZOMBIE, st, settings(), book), false));
        st.selected = "WARDEN_HEART";
        assertEquals("Meter is full, your next boss drops Warden Heart", RngMeterNotice.afterRun(ZOMBIE, st, RngMeterAdvisor.rank(ZOMBIE, st, settings(), book), false).text());
    }

    @Test
    void theChatsNumberReplacesTheEstimate() {
        RngMeterState st = state(1000, "NONE");
        st.addBoss(1650);
        assertEquals(2650, st.stored);
        assertEquals(1, st.runsSinceMenu);
        assertTrue(st.storedNow(2500));
        assertEquals(0, st.runsSinceMenu);
        assertFalse(st.storedNow(2500));
        // The number was from after the drop, so its line takes nothing off again.
        st.dropReselected(2000, 0);
        assertEquals(2500, st.stored);
    }
}
