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
        s.ahTaxPct = 0;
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
            "VAMPIRE,ENCHANTMENT_ULTIMATE_THE_ONE_4,12857", "VAMPIRE,BUBBA_BLISTER,3000", "VAMPIRE,DYE_SANGRIA,500000", "BLAZE,HIGH_CLASS_ARCHFIEND_DICE,200000"})
    void requirements(String slayer, String tag, double xp) {
        assertEquals(xp, new RngMeterState().required(slayer, tag));
    }

    @Test
    void readsTheMenus() {
        assertEquals("ZOMBIE", RngMeterReader.floorOfMenu(REVENANT));
        assertEquals("ENDERMAN", RngMeterReader.floorOfMenu("Voidgloom Seraph RNG Meter"));
        assertEquals("WOLF", RngMeterReader.floorOfMenu("Wolf Slayer RNG Meter"));
        assertTrue(RngMeterReader.isMeterMenu("Slayer RNG Meter"));
        assertNull(RngMeterReader.floorOfMenu("Slayer RNG Meter"));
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
                "Tarantula Broodfather III or higher!", "You don't have an RNG drop", "selected.", "", "Stored Slayer XP: 1,500"), 1));
        assertEquals("SPIDER", none.floor());
        assertEquals(1500, none.stored());
        assertEquals("NONE", none.selected());
        var some = RngMeterReader.readFloorListItem(new ChestReading.ChestItem(null, "RNG Meter", List.of("Voidgloom Seraph", "", "Selected Drop",
                "Judgement Core", "", "Slayer XP: 10,000/666.6k"), 1));
        assertEquals("JUDGEMENT_CORE", some.selected());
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
        assertEquals(List.of("McGrubber's Burger", "Unfanged Vampire Part"), RngMeterAdvisor.rank(vampire, new RngMeterState(), settings(), book).notCompared());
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
