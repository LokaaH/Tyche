package dev.lokaa.tyche.core;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

class RngMeterTest {

    private static ChestReading.ChestItem item(String id, String name, String... lore) {
        return new ChestReading.ChestItem(id, name, List.of(lore), 1);
    }

    private static final String F7 = "Catacombs (F7) RNG Meter";

    private static ChestReading.ChestItem handle(boolean selected) {
        return item("NECRON_HANDLE", "\u00a76Necron's Handle", "\u00a77Dungeon Score: \u00a7d150,300\u00a75/\u00a7d281,120",
                selected ? "\u00a7a\u00a7lSELECTED" : "\u00a7eClick to select!");
    }

    private static ChestReading.ChestItem implosion() {
        return item("IMPLOSION_SCROLL", "Implosion", "Dungeon Score: 150,300/205,590", "Click to select!");
    }

    // ---- reading ----

    @Test
    void readsScoreSelectionAndRequirementFromFloorMenu() {
        RngMeterState st = new RngMeterState();
        assertTrue(RngMeterReader.apply(RngMeterReader.readFloorMenu(F7, List.of(handle(true), implosion()), st), st));
        assertEquals(150_300, st.stored);
        assertEquals("NECRON_HANDLE", st.selected);
        assertEquals(281_120, st.required("F7", "NECRON_HANDLE"));
        assertEquals(53, st.percent(281_120));
        assertFalse(RngMeterReader.apply(RngMeterReader.readFloorMenu(F7, List.of(handle(true), implosion()), st), st));
    }

    @Test
    void deselectingIsSeenButRemembersTheDrop() {
        RngMeterState st = new RngMeterState();
        RngMeterReader.apply(RngMeterReader.readFloorMenu(F7, List.of(handle(true)), st), st);
        RngMeterReader.apply(RngMeterReader.readFloorMenu(F7, List.of(handle(false)), st), st);
        assertEquals("NONE", st.selected);
        assertEquals("NECRON_HANDLE", st.lastSelected);
    }

    @Test
    void otherPageDoesNotLookLikeADeselect() {
        RngMeterState st = new RngMeterState();
        RngMeterReader.apply(RngMeterReader.readFloorMenu("(1/2) " + F7, List.of(handle(true)), st), st);
        RngMeterReader.apply(RngMeterReader.readFloorMenu("(2/2) " + F7, List.of(implosion()), st), st);
        assertEquals("NECRON_HANDLE", st.selected);
        RngMeterReader.apply(RngMeterReader.readFloorMenu(F7, List.of(implosion(), item(null, "Next Page")), st), st);
        assertEquals("NECRON_HANDLE", st.selected);
        RngMeterReader.apply(RngMeterReader.readFloorMenu("(1/2) " + F7, List.of(handle(false)), st), st);
        assertEquals("NONE", st.selected);
    }

    @Test
    void menuWithoutItemsYetIsIgnored() {
        assertNull(RngMeterReader.readFloorMenu(F7, List.of(), new RngMeterState()));
        assertNull(RngMeterReader.readFloorMenu(F7, List.of(item(null, "Go Back")), new RngMeterState()));
    }

    @Test
    void readsFloorList() {
        var none = RngMeterReader.readFloorListItem(item(null, "RNG Meter", "\u00a78Catacombs (F1)", "",
                "\u00a7cYou don't have an RNG drop", "\u00a7cselected!"), id -> null);
        assertEquals("F1", none.floor());
        assertEquals("NONE", none.selected());
        var sel = RngMeterReader.readFloorListItem(item(null, "RNG Meter", "Catacombs (M7)", "Selected Drop", "\u00a76Necron's Handle",
                "Dungeon Score: 12.3k/231.6k"), id -> null);
        assertEquals("NECRON_HANDLE", sel.selected());
        assertEquals(12_300, sel.stored(), 1e-6);
        assertNull(RngMeterReader.readFloorListItem(item(null, "Close", "x"), id -> null));

        RngMeterState st = new RngMeterState();
        st.stored = 12_345;
        RngMeterReader.apply(sel, st);
        assertEquals(12_345, st.stored, "a shortened number keeps the exact one");
    }

    @Test
    void recognisesMenuTitles() {
        assertTrue(RngMeterReader.isMeterMenu("Catacombs RNG Meter"));
        assertEquals("M7", RngMeterReader.floorOfMenu("(1/2) Catacombs (M7) RNG Meter"));
        assertFalse(RngMeterReader.isMeterMenu("Frozen Corpses RNG Meter"));
        assertFalse(RngMeterReader.isMeterMenu("Bedrock"));
    }

    // ---- chat ----

    @Test
    void countsARunOnceEvenWithExtraStats() {
        var w = new RngMeterReader.RunWatcher();
        assertNull(w.accept("                  Master Mode The Catacombs - Floor VII"));
        assertEquals(new RngMeterReader.RunEnd("M7", 305, "S+"), w.accept("       Team Score: 305 (S+) (NEW RECORD!)"));
        assertNull(w.accept("       Team Score: 305 (S+)"));
        assertNull(w.accept("       Master Mode The Catacombs - Floor VII Stats"));
        assertNull(w.accept("       Team Score: 305 (S+)"));
        assertNull(w.accept("The Catacombs - Floor V"));
        assertEquals("F5", w.accept("Team Score: 280 (S)").floor());
    }

    @Test
    void playersCannotFakeARunInChat() {
        var w = new RngMeterReader.RunWatcher();
        w.accept("The Catacombs - Floor VII");
        assertNull(w.accept("Party > Someone: Team Score: 300 (S+)"));
        assertNull(RngMeterReader.reselected("Party > A: RNG METER! Reselected the Implosion for Catacombs - Floor 7!"));
    }

    @Test
    void creditsScoreByGrade() {
        assertEquals(300, RngMeterState.credited(300, "S+"));
        assertEquals(196, RngMeterState.credited(280, "S"), 1e-9);
        assertEquals(0, RngMeterState.credited(250, "A"));
    }

    @Test
    void reselectedLine() {
        var a = RngMeterReader.reselected("RNG METER! Reselected the Enchanted Book (Rejuvenate I) for Catacombs - Floor 1! CLICK HERE to select a new drop!");
        assertEquals("F1", a.floor());
        assertEquals("ENCHANTMENT_REJUVENATE_1", ChestEvaluator.identify(LootTables.floor("F1"), item(null, a.item())).key());
        // "Master" in the drop's name must not turn the floor into Master Mode.
        assertEquals("F7", RngMeterReader.reselected("RNG METER! Reselected the Fifth Master Star for Catacombs - Floor VII! CLICK HERE").floor());
        assertEquals("M7", RngMeterReader.reselected("RNG METER! Reselected the Fifth Master Star for Master Mode Catacombs - Floor 7! X").floor());
    }

    @Test
    void reselectedLineInMasterMode() {
        for (int n = 1; n <= 7; n++) {
            var r = RngMeterReader.reselected("RNG METER! Reselected the Recombobulator 3000 for Catacombs - Floor " + n + " (Master Mode)! CLICK HERE to select a new drop!");
            assertEquals("M" + n, r.floor());
            assertEquals("Recombobulator 3000", r.item());
        }
        // Colour codes, Roman numerals and brackets in the drop's name.
        var b = RngMeterReader.reselected("\u00a7d\u00a7lRNG METER! \u00a7aReselected the \u00a75Enchanted Book (Rejuvenate I) \u00a7afor \u00a7cCatacombs - Floor II (Master Mode)\u00a7a! \u00a7e\u00a7lCLICK HERE");
        assertEquals("M2", b.floor());
        assertEquals("Enchanted Book (Rejuvenate I)", b.item());
        assertNull(RngMeterReader.reselected("Party > A: RNG METER! Reselected the Implosion for Catacombs - Floor 7 (Master Mode)!"));
    }

    @Test
    void selectionLinesInChat() {
        var a = RngMeterReader.chosen("\u00a7aYou set your \u00a7cCatacombs (M5) \u00a7dRNG Meter \u00a7ato drop \u00a75Livid Dye\u00a7a!");
        assertEquals(new RngMeterReader.Chosen("M5", "Livid Dye"), a);
        // A chat mod put a count behind it.
        assertEquals("Necron's Handle", RngMeterReader.chosen("You set your Catacombs (F7) RNG Meter to drop Necron's Handle! \u00a78(\u00a77x\u00a7r2\u00a78)").item());
        assertEquals(new RngMeterReader.Chosen("M5", null), RngMeterReader.chosen("You reset your selected drop for your Catacombs (M5) RNG Meter!"));
        assertNull(RngMeterReader.chosen("Party > A: You set your Catacombs (M5) RNG Meter to drop Livid Dye!"));
        assertNull(RngMeterReader.chosen("You set your Frozen Corpses RNG Meter to drop Dwarven Diamond!"));
    }

    @Test
    void everyDropIsKnownByItsNameInChat() {
        for (LootTables.Floor floor : LootTables.all().values()) {
            for (LootItem it : floor.items()) {
                if (it.market() == LootItem.Market.NONE) continue;
                boolean book = it.tag().startsWith("ENCHANTMENT_") && !it.aliases().isEmpty();
                String name = book ? "Enchanted Book (" + it.aliases().get(0) + ")" : it.name();
                assertEquals(it, ChestEvaluator.identify(floor, item(null, name)), floor.id() + " " + name);
            }
        }
    }

    @Test
    void chatHoldsAgainstAMenuThatStillShowsTheOldSelection() {
        RngMeterState st = new RngMeterState();
        RngMeterReader.apply(RngMeterReader.readFloorMenu(F7, List.of(handle(true), implosion()), st), st);
        st.choose(null, null, 10_000);
        assertEquals("NONE", st.selected);
        assertEquals("NECRON_HANDLE", st.lastSelected);
        var old = RngMeterReader.readFloorMenu(F7, List.of(handle(true), implosion()), st);
        RngMeterReader.apply(st.afterChat(old, 10_250), st);
        assertEquals("NONE", st.selected);
        // Later the menu has the last word again.
        RngMeterReader.apply(st.afterChat(old, 10_000 + RngMeterState.MENU_CATCHES_UP), st);
        assertEquals("NECRON_HANDLE", st.selected);
        // Selected again, while the menu still shows nothing selected.
        st.choose(null, null, 20_000);
        st.choose(LootTables.floor("F7").item("NECRON_HANDLE"), "Necron's Handle", 21_000);
        RngMeterReader.apply(st.afterChat(RngMeterReader.readFloorMenu(F7, List.of(handle(false)), st), 21_250), st);
        assertEquals("NECRON_HANDLE", st.selected);
    }

    @Test
    void obtainingTheDropPaysOrEmpties() {
        RngMeterState st = new RngMeterState();
        st.stored = 287_000;
        st.dropObtained(281_120);
        assertEquals(5_880, st.stored);
        st.dropObtained(281_120);
        assertEquals(0, st.stored);
    }

    @Test
    void aHeardDropIsTakenOffOnce() {
        // As on Hypixel on F6: 8,975 of 8,000, a run of 304 with Pity X, and 1,309 left.
        RngMeterState st = new RngMeterState();
        st.stored = 8_975;
        st.addRun(304, "S+", 1.1);
        st.dropHeard(8_000, 0);
        assertEquals(1_309, st.stored, 1);
        // The chest is claimed after two more runs.
        st.addRun(300, "S+", 1);
        st.addRun(300, "S+", 1);
        st.dropReselected(8_000, 60_000);
        assertEquals(1_909, st.stored, 1);
        // The next drop isn't heard, so its line counts.
        st.dropReselected(8_000, 120_000);
        assertEquals(0, st.stored);
    }

    @Test
    void aLineBeforeTheSoundIsLookedAtCountsForIt() {
        RngMeterState st = new RngMeterState();
        st.stored = 17_000;
        st.addRun(300, "S+", 1);
        st.dropReselected(8_000, 0);
        st.dropHeard(8_000, 0);
        assertEquals(9_300, st.stored);
        st.addRun(300, "S+", 1);
        st.dropHeard(8_000, 1_000);
        assertEquals(1_600, st.stored);
    }

    @Test
    void aChestThatWasNeverClaimedIsForgotten() {
        RngMeterState st = new RngMeterState();
        st.stored = 17_000;
        st.dropHeard(8_000, 0);
        st.dropReselected(8_000, RngMeterState.CLAIMABLE + 1);
        assertEquals(1_000, st.stored);
    }

    @Test
    void aHeardDropOnAnUnreadMeterStillCoversItsLine() {
        RngMeterState st = new RngMeterState();
        st.dropHeard(0, 0);
        st.stored = 1_309; // the menu, opened before the chest is claimed
        st.dropReselected(8_000, 1_000);
        assertEquals(1_309, st.stored);
    }

    private static void readMenu(RngMeterState st, double score) {
        RngMeterReader.apply(new RngMeterReader.FloorReading("F6", score, false, null, null, java.util.Map.of(), 1, 1), st);
    }

    @Test
    void anUnheardDropIsNotTakenOffAMenuReading() {
        RngMeterState st = new RngMeterState();
        st.stored = 9_009;
        st.addRun(300, "S+", 1);
        readMenu(st, 1_309); // Hypixel took the drop off as the run ended
        st.dropReselected(8_000, 0);
        assertEquals(1_309, st.stored);
    }

    @Test
    void aLineRightAfterALowGradedRunCounts() {
        RngMeterState st = new RngMeterState();
        readMenu(st, 9_309);
        st.addRun(200, "B", 1);
        st.dropReselected(8_000, 0);
        assertEquals(1_309, st.stored);
    }

    @Test
    void theAverageRunFollowsYourScoresSlowly() {
        RngMeterState st = meter(0, "NONE", null);
        st.addRun(320, "S+", 1.1);
        assertEquals(304, st.runScore, 1e-9);
        st.addRun(200, "A", 1.1);
        assertEquals(304, st.runScore, 1e-9, "a run that adds nothing doesn't count");
        assertEquals(1, st.runsSinceMenu);
        RngMeterReader.apply(RngMeterReader.readFloorMenu(F7, List.of(handle(true)), st), st);
        assertEquals(0, st.runsSinceMenu, "read again, so no longer an estimate");
    }

    @Test
    void aMeterFullToThePointPays() {
        RngMeterState st = meter(8_000, "RECOMBOBULATOR_3000", null);
        assertEquals(100, st.percent(8_000));
        st.dropHeard(8_000, 0);
        assertEquals(0, st.stored);
        st.stored = 8_000 - 1e-8;
        assertEquals(99, st.percent(8_000), "only a full one says 100%");
        st.stored = 8_300;
        st.dropHeard(8_000, 0);
        assertEquals(300, st.stored);
    }

    /** What Hypixel shows on F6 is "Dungeon Score: 1,309/8k". */
    @Test
    void aShortenedRequirementOnlyReplacesOneItContradicts() {
        RngMeterState st = new RngMeterState();
        String f6 = "Catacombs (F6) RNG Meter", m4 = "Catacombs (M4) RNG Meter";
        RngMeterReader.apply(RngMeterReader.readFloorMenu(f6, List.of(
                item("RECOMBOBULATOR_3000", "Recombobulator 3000", "Dungeon Score: 1,309/8k", "SELECTED"),
                item("PRECURSOR_EYE", "Precursor Eye", "Dungeon Score: 1,309/266.7k")), st), st);
        assertEquals(Map.of(), st.required, "both fit the table");
        assertEquals(1_309, st.stored);

        RngMeterState moved = new RngMeterState();
        for (int i = 0; i < 2; i++) {
            RngMeterReader.apply(RngMeterReader.readFloorMenu(m4, List.of(item("SPIRIT_MASK", "Spirit Mask", "Dungeon Score: 500/87.9k")), moved), moved);
            assertEquals(87_900, moved.required("M4", "SPIRIT_MASK"));
        }
        RngMeterReader.apply(RngMeterReader.readFloorMenu(m4, List.of(item("SPIRIT_MASK", "Spirit Mask", "Dungeon Score: 500/87,912")), moved), moved);
        assertEquals(87_912, moved.required("M4", "SPIRIT_MASK"));
        RngMeterReader.apply(RngMeterReader.readFloorMenu(m4, List.of(item("SPIRIT_MASK", "Spirit Mask", "Dungeon Score: 500/87.9k")), moved), moved);
        assertEquals(87_912, moved.required("M4", "SPIRIT_MASK"), "an exact number stays");
        RngMeterReader.apply(RngMeterReader.readFloorMenu(m4, List.of(item(null, "New Thing", "Dungeon Score: 500/100k", "SELECTED")), moved), moved);
        assertEquals(100_000, moved.required("M4", "New Thing"));
        // As exact as the menu writes it.
        RngMeterReader.apply(RngMeterReader.readFloorMenu(f6, List.of(item("RECOMBOBULATOR_3000", "Recombobulator 3000", "Dungeon Score: 1,309/8.2k")), st), st);
        assertEquals(8_200, st.required("F6", "RECOMBOBULATOR_3000"));
    }

    @Test
    void nothingIsSelectedOnceBothPagesSaySo() {
        RngMeterState st = new RngMeterState();
        RngMeterReader.apply(RngMeterReader.readFloorMenu("(1/2) " + F7, List.of(handle(false)), st), st);
        assertFalse(st.known(), "it could be on the other page");
        RngMeterReader.apply(RngMeterReader.readFloorMenu("(1/2) " + F7, List.of(handle(false)), st), st);
        assertFalse(st.known(), "the same page again says nothing new");
        RngMeterReader.apply(RngMeterReader.readFloorMenu("(2/2) " + F7, List.of(implosion()), st), st);
        assertEquals("NONE", st.selected);

        // The same without numbers in the title, by the arrows.
        RngMeterState arrows = new RngMeterState();
        RngMeterReader.apply(RngMeterReader.readFloorMenu(F7, List.of(implosion(), item(null, "Previous Page")), arrows), arrows);
        assertFalse(arrows.known());
        arrows.addRun(300, "S+", 1);
        RngMeterReader.apply(RngMeterReader.readFloorMenu(F7, List.of(handle(false), item(null, "Next Page")), arrows), arrows);
        assertFalse(arrows.known(), "a run ago says nothing about now");
        RngMeterReader.apply(RngMeterReader.readFloorMenu(F7, List.of(implosion(), item(null, "Previous Page")), arrows), arrows);
        assertEquals("NONE", arrows.selected);
    }

    // ---- maths ----

    @BeforeAll
    static void asInTheGame() {
        LootTables.all().values().parallelStream().forEach(f -> prepare(f, new Settings().normalise()));
    }

    /** What the mod works out in the background when the game starts. */
    private static void prepare(LootTables.Floor f, Settings s) {
        for (LootItem it : RngMeterAdvisor.drops(f, new RngMeterState())) MeterOdds.prepare(f.table(), ChestQuality.quality(f.table(), s), it.key());
    }

    /** Prices of 28 December 2026. By price less the chest's cost the Recombobulator looks better, but M6's chests pay for themselves without it. */
    @Test
    void countsWhatADropAddsAndNotWhatItSellsFor() {
        LootTables.Floor m6 = LootTables.floor("M6");
        for (DropBoosts boosts : List.of(new DropBoosts(), DropBoosts.maxed())) {
            Settings s = new Settings().normalise();
            s.boosts = boosts;
            prepare(m6, s);
            var r = RngMeterAdvisor.rank(m6, new RngMeterState(), s, decemberPrices());
            assertEquals("Fourth Master Star", r.best().item().name());
            var recombobulator = r.of("RECOMBOBULATOR_3000");
            assertTrue(recombobulator.netValue() < 3_800_000, "" + recombobulator.netValue());
        }
    }

    private static PriceBook decemberPrices() {
        PriceBook book = new PriceBook();
        Map<String, Double> prices = Map.ofEntries(
                Map.entry("ENCHANTMENT_GIANT_KILLER_7", 50.2e6), Map.entry("ENCHANTMENT_ULTIMATE_LAST_STAND_2", 0.2e6), Map.entry("ENCHANTMENT_ULTIMATE_SWARM_1", 0.8e6),
                Map.entry("ENCHANTMENT_ULTIMATE_WISDOM_1", 0.1e6), Map.entry("ENCHANTMENT_ULTIMATE_WISDOM_2", 0.3e6), Map.entry("FEL_SKULL", 3.7e6),
                Map.entry("FOURTH_MASTER_STAR", 50.8e6), Map.entry("FUMING_POTATO_BOOK", 1.4e6), Map.entry("GIANTS_SWORD", 45.0e6),
                Map.entry("MASTER_SKULL_TIER_4", 7.0e6), Map.entry("NECROMANCER_LORD_BOOTS", 0.2e6), Map.entry("NECROMANCER_LORD_CHESTPLATE", 7.8e6),
                Map.entry("NECROMANCER_LORD_HELMET", 0.1e6), Map.entry("NECROMANCER_LORD_LEGGINGS", 2.6e6), Map.entry("NECROMANCER_SWORD", 7.3e6),
                Map.entry("PRECURSOR_EYE", 24.0e6), Map.entry("RECOMBOBULATOR_3000", 10.1e6), Map.entry("SADAN_BROOCH", 0.1e6),
                Map.entry("SOULWEAVER_GLOVES", 3.9e6), Map.entry("SUMMONING_RING", 9.5e6));
        LootTables.tables().stream().filter(f -> f.id().equals("M6")).flatMap(f -> f.items().stream()).filter(LootItem::rngEligible).forEach(it ->
                book.put(it.tag(), new PriceBook.Entry(prices.getOrDefault(it.tag(), 1.0), prices.getOrDefault(it.tag(), 1.0), 0, it.market(), "Test", 1)));
        // Without the run's other chests in it, the Recombobulator would still be first once the essence counts.
        book.put(GuaranteedLoot.WITHER, new PriceBook.Entry(3_300, 3_300, 0, LootItem.Market.BZ, "Test", 1));
        book.put(GuaranteedLoot.UNDEAD, new PriceBook.Entry(1_100, 1_100, 0, LootItem.Market.BZ, "Test", 1));
        return book;
    }

    /** Read in game by Lokaa on 28 December 2026. The list the mod had before said 22,200, which made the mask M4's best drop. */
    @Test
    void theSpiritMaskNeedsWhatItsWeightSays() {
        RngMeterState st = new RngMeterState();
        assertEquals(87_900, st.required("M4", "SPIRIT_MASK"));
        LootTables.Floor m4 = LootTables.floor("M4");
        Map<String, Double> prices = Map.of("SPIRIT_MASK", 77e6, "SECOND_MASTER_STAR", 18.8e6, "RECOMBOBULATOR_3000", 10.1e6);
        PriceBook book = new PriceBook();
        for (LootItem it : m4.items()) book.put(it.tag(), new PriceBook.Entry(prices.getOrDefault(it.tag(), 1.0), 1, 0, it.market(), "Test", 1));
        assertEquals("SECOND_MASTER_STAR", RngMeterAdvisor.rank(m4, st, new Settings().normalise(), book).best().item().tag());
        // What the player's own menu says still wins.
        st.required.put("SPIRIT_MASK", 22_200.0);
        assertEquals("SPIRIT_MASK", RngMeterAdvisor.rank(m4, st, new Settings().normalise(), book).best().item().tag());
    }

    /** Lokaa: "if prices change will this update back to recomb". It does, both ways, once the other drop earns over 10% more. */
    @Test
    void thePickFollowsThePricesBothWays() {
        LootTables.Floor m6 = LootTables.floor("M6");
        PriceBook book = decemberPrices();
        RngMeterState st = meter(100, "FOURTH_MASTER_STAR", null);
        assertNull(advise(m6, st, book).wrong());
        book.putAverage("RECOMBOBULATOR_3000", new PriceBook.Entry(13e6, 13e6, 0, LootItem.Market.BZ, "Test", 2));
        var a = advise(m6, st, book);
        assertEquals("RECOMBOBULATOR_3000", a.target().item().key());
        assertEquals("FOURTH_MASTER_STAR", a.wrong().item().key());
        st.selected = "RECOMBOBULATOR_3000";
        assertNull(advise(m6, st, book).wrong());
        book.putAverage("RECOMBOBULATOR_3000", new PriceBook.Entry(9e6, 9e6, 0, LootItem.Market.BZ, "Test", 3));
        a = advise(m6, st, book);
        assertEquals("FOURTH_MASTER_STAR", a.target().item().key());
        assertEquals("RECOMBOBULATOR_3000", a.wrong().item().key());
    }

    /** Until the odds are worked out in the background the order is only estimated, so the panel, the chat and the menu wait. */
    @Test
    void waitsUntilTheOddsAreWorkedOut() throws InterruptedException {
        LootTables.Floor m6 = LootTables.floor("M6");
        Settings s = new Settings().normalise();
        s.boosts.bossLuckTier = 1; // no other test has this one
        RngMeterState st = meter(100, "NONE", null);
        var early = RngMeterAdvisor.rank(m6, st, s, decemberPrices());
        assertFalse(early.ready());
        RngMeterAdvisor.advise(m6, st, early);
        assertNull(st.goal, "an estimate isn't remembered");
        assertNull(st.wrong);
        ChestQuality.warmUpMeter(m6, s);
        for (int i = 0; i < 600 && !RngMeterAdvisor.rank(m6, st, s, decemberPrices()).ready(); i++) Thread.sleep(50);
        var ranking = RngMeterAdvisor.rank(m6, st, s, decemberPrices());
        assertTrue(ranking.ready());
        assertEquals("FOURTH_MASTER_STAR", RngMeterAdvisor.advise(m6, st, ranking).target().item().key());
        assertEquals("FOURTH_MASTER_STAR", st.goal);
    }

    /** Checked against a separate calculation that tries every point: 54% for both, and 74% if the drop were ten times as likely. */
    @Test
    void aDropOutsideTheLootTableIsSwitchedOffByItsRequirement() {
        LootTables.Floor f7 = LootTables.floor("F7");
        for (double required : new double[]{30_000, 99_900}) {
            RngMeterState st = meter(required * 0.53, "?", null);
            st.selectedName = "New Thing";
            st.required.put("New Thing", required);
            var a = advise(f7, st, new PriceBook());
            assertEquals(54, a.target().offPercent(), 1, "" + required);
            assertEquals(RngMeterAdvisor.Action.KEEP, a.action());
            st.stored = required * 0.56;
            assertEquals(RngMeterAdvisor.Action.TURN_OFF, advise(f7, st, new PriceBook()).action());
        }
    }

    /** A cheap drop can add a lot by the room it leaves for a dear one. Without a price it still isn't what the mod sends you after. */
    @Test
    void neverSendsYouAfterADropWithoutAPrice() {
        LootTables.Floor f7 = LootTables.floor("F7");
        PriceBook book = new PriceBook();
        for (LootItem it : f7.items()) if (!List.of("WITHER_HELMET", "WITHER_BLOOD").contains(it.tag())) book.putAverage(it.tag(), auction(it.tag().equals("GOLDOR_THE_FISH") ? 50_000_000_000.0 : 5_000_000));
        for (String selected : List.of("NECRON_HANDLE", "NONE")) {
            RngMeterState st = meter(100, selected, null);
            var r = RngMeterAdvisor.rank(f7, st, new Settings().normalise(), book);
            assertFalse(r.options().get(0).priced(), "or this proves nothing");
            assertTrue(RngMeterAdvisor.advise(f7, st, r).target().priced(), selected);
        }
    }

    /** Checked against a separate calculation of every drop on every floor, without boosts. */
    @Test
    void switchesOffWhereASeparateCalculationDoes() {
        Map<String, Integer> points = Map.of("F1", 52, "F3", 50, "F5", 56, "F6", 56, "F7", 55, "M1", 52, "M2", 52, "M6", 57, "M7", 57);
        points.forEach((id, percent) -> {
            var r = RngMeterAdvisor.rank(LootTables.floor(id), new RngMeterState(), new Settings().normalise(), new PriceBook());
            assertEquals(percent, r.of("RECOMBOBULATOR_3000").offPercent(), id);
        });
        assertEquals(54, RngMeterAdvisor.rank(LootTables.floor("M7"), new RngMeterState(), new Settings().normalise(), new PriceBook()).of("NECRON_HANDLE").offPercent());
        assertEquals(500, RngMeterPolicy.solve(w -> MeterOdds.once(0.05, w), 500, 300).offScore(), "a meter that the next run fills is never worth switching off");
        assertEquals(200, RngMeterPolicy.solve(w -> MeterOdds.once(0.05, w), 200, 300).offScore(), "nor one that every run fills");
        assertEquals(300, RngMeterPolicy.solve(w -> MeterOdds.once(0.05, w), 300, 300).offScore(), "just so");
    }

    /** A meter fills over many runs, so what its progress is worth doesn't depend on how one of them scored. */
    @Test
    void progressIsWorthTheSameAfterARunBelowSPlus() {
        LootTables.Floor m6 = LootTables.floor("M6");
        Settings s = new Settings().normalise();
        s.floor("M6").rngTarget = "RECOMBOBULATOR_3000";
        s.floor("M6").rngRequired = 6_770;
        double[] lost = new double[2];
        for (int i = 0; i < 2; i++) {
            Settings run = s.forGrade(i == 0);
            lost[i] = KismetCalculator.compute(m6, run, decemberPrices(), 0).row("RECOMBOBULATOR_3000").afterTax()
                    - KismetCalculator.compute(m6, run, decemberPrices(), 60).row("RECOMBOBULATOR_3000").afterTax();
        }
        assertTrue(lost[0] > 500_000, "" + lost[0]);
        assertEquals(lost[0], lost[1], 1);
    }

    /** The point to switch off at, the percentage shown and the advice change together, for every drop on every floor. */
    @Test
    void theAdviceChangesAtThePercentageItNames() {
        for (LootTables.Floor f : LootTables.all().values()) {
            for (double run : new double[]{190, 255, 300, 317}) {
                RngMeterState st = meter(0, "NONE", null);
                st.runScore = run;
                for (var o : RngMeterAdvisor.rank(f, st, new Settings().normalise(), UsualPrices.of(f.id())).options()) {
                    String at = f.id() + " " + o.item().name() + " with " + run;
                    for (double stored : new double[]{0, o.offScore() - 1, o.offScore() - 0.1, o.offScore(), o.offScore() + 1, o.required() - 1, o.required() - 0.1, o.required(), o.required() * 2}) {
                        if (stored < 0) continue;
                        st.stored = stored;
                        int shown = st.percent(o.required());
                        var selected = RngMeterAdvisor.action(o, st, true);
                        var not = RngMeterAdvisor.action(o, st, false);
                        boolean full = stored >= o.required();
                        assertEquals(full, shown == 100, at + " at " + stored);
                        assertEquals(!full && shown >= o.offPercent(), selected == RngMeterAdvisor.Action.TURN_OFF, at + " at " + stored);
                        assertEquals(selected == RngMeterAdvisor.Action.TURN_OFF, not == RngMeterAdvisor.Action.WAIT, at + " at " + stored);
                        assertEquals(full, not == RngMeterAdvisor.Action.CLAIM, at + " at " + stored);
                    }
                }
            }
        }
    }

    /** Scores differ from run to run, and with them the average that the switch-off point goes by. The advice may not go back and forth. */
    @Test
    void theAdviceNeverGoesBackWhileTheMeterFills() {
        Random random = new Random(5);
        for (LootTables.Floor f : LootTables.all().values()) {
            PriceBook book = UsualPrices.of(f.id());
            var drops = RngMeterAdvisor.rank(f, new RngMeterState(), new Settings().normalise(), book).options();
            for (var drop : drops) {
                if (drop.required() > 60_000) continue; // the longer, the less one run matters
                RngMeterState st = meter(0, drop.item().key(), null);
                int stage = 0;
                while (stage < 2) {
                    boolean plus = random.nextInt(4) > 0;
                    st.addRun(plus ? 300 + random.nextInt(18) : 270 + random.nextInt(30), plus ? "S+" : "S", 1);
                    var o = RngMeterAdvisor.rank(f, st, new Settings().normalise(), book).of(drop.item().key());
                    int now = st.stored >= o.required() ? 2 : RngMeterAdvisor.action(o, st, true) == RngMeterAdvisor.Action.TURN_OFF ? 1 : 0;
                    assertTrue(now >= stage, f.id() + " " + drop.item().name() + " at " + st.stored);
                    stage = now;
                }
            }
        }
    }

    /** With whole runs only, the point jumped by 3% of the meter when the average run changed by a point. */
    @Test
    void theSwitchOffPointMovesSmoothlyWithTheAverageRun() {
        double before = 0;
        for (double run = 200; run <= 320; run += 1) {
            double off = RngMeterPolicy.solve(w -> MeterOdds.once(0.068, w), 8_000, run).offScore();
            if (before > 0) assertEquals(before, off, 125, "at " + run);
            before = off;
        }
    }

    /**
     * Plays the meter as Hypixel describes it: a full one pays in the next run and keeps the rest, and one run's score comes after its chest.
     * The point has to be nearly the best there too, although it is worked out more simply.
     */
    @Test
    void theSwitchOffPointIsNearlyTheBestByHypixelsOwnRules() {
        double p0 = 0.03, req = 10_599;
        double off = RngMeterPolicy.solve(w -> MeterOdds.once(p0, w), req, 300).offScore();
        double best = 0;
        for (double share = 0.3; share <= 1.01; share += 0.05) best = Math.max(best, asHypixelSays(p0, req, share * req));
        double ours = asHypixelSays(p0, req, off);
        // Of what the meter adds, above the drop's own chance.
        assertTrue(ours - p0 > (best - p0) * 0.98, ours + " of " + best);
        assertTrue(ours > asHypixelSays(p0, req, 2 * req), "always on");
        assertTrue(ours > asHypixelSays(p0, req, 0), "always off");
    }

    private static double asHypixelSays(double p0, double req, double off) {
        Random r = new Random(8);
        double stored = 0;
        long got = 0;
        int runs = 8_000_000;
        for (int i = 0; i < runs; i++) {
            double luck = r.nextDouble();
            if (stored >= req) {
                got++;
                stored += 300 - req;
                continue;
            }
            boolean on = stored < off;
            boolean fell = luck < MeterOdds.once(p0, on ? MeterOdds.weight(stored / req) : 1);
            if (fell) got++;
            stored = fell && on ? 0 : stored + 300;
        }
        return got / (double) runs;
    }

    /** Plays a fixed switch-off point for many runs and returns copies of the drop per run. */
    private static double simulate(double p0, double req, double off, int runs, long seed) {
        return simulate(p0, req, off, 0, runs, new Random(seed));
    }

    private static double simulate(double p0, double req, double off, double stored, int runs, Random r) {
        double s = stored;
        long got = 0;
        for (int i = 0; i < runs; i++) {
            boolean on = s < off;
            if (s >= req) {
                got++;
                s = 0;
            } else {
                double w = on ? 1 + 2 * s / req : 1;
                if (r.nextDouble() < p0 * w / (1 + p0 * (w - 1))) {
                    got++;
                    if (on) s = 0;
                }
            }
            s += 300;
        }
        return got / (double) runs;
    }

    @Test
    void handleSwitchOffPointMatchesPublishedSimulations() {
        var r = RngMeterPolicy.solve(w -> MeterOdds.once(0.001094, w), 274_000, 300);
        double pct = r.offScore() / 274_000;
        assertTrue(pct > 0.52 && pct < 0.60, "was " + pct);
    }

    @Test
    void policyRateMatchesSimulationAndBeatsAlternatives() {
        double p0 = 0.02, req = 15_000; // short meter, so the simulation settles quickly
        var r = RngMeterPolicy.solve(w -> MeterOdds.once(p0, w), req, 300);
        double best = simulate(p0, req, r.offScore(), 20_000_000, 1);
        assertEquals(p0 + r.gainPerRun(), best, best * 0.005);
        assertTrue(best > simulate(p0, req, 0, 20_000_000, 2), "always off");
        assertTrue(best > simulate(p0, req, req, 20_000_000, 3), "always on");
    }

    /** Plays on from a part-filled meter and from one just emptied, and compares the copies. */
    @Test
    void progressIsWorthWhatPlayingOnFromItBrings() {
        double p0 = 0.1, req = 3_000;
        var r = RngMeterPolicy.solve(w -> MeterOdds.once(p0, w), req, 300);
        assertEquals(0, r.worth(0), 1e-6);
        for (double stored : new double[]{900, 1_800, 2_700}) {
            Random random = new Random(4);
            double more = 0;
            int games = 300_000, runs = 60;
            // The next chest is rolled with one more run in the meter.
            for (int i = 0; i < games; i++) {
                more += runs * (simulate(p0, req, r.offScore(), stored + 300, runs, random) - simulate(p0, req, r.offScore(), 300, runs, random));
            }
            assertEquals(more / games, r.worth(stored), 0.02, "at " + stored);
        }
    }

    @Test
    void adviceFollowsTheMeter() {
        LootTables.Floor f = LootTables.floor("M7");
        RngMeterState st = new RngMeterState();
        st.stored = 0;
        st.selected = "NONE";
        var o = RngMeterAdvisor.rank(f, st, new Settings().normalise(), UsualPrices.of("M7")).of("NECRON_HANDLE");
        assertEquals(RngMeterAdvisor.Action.SELECT, RngMeterAdvisor.action(o, st, false));
        assertEquals(RngMeterAdvisor.Action.KEEP, RngMeterAdvisor.action(o, st, true));
        st.stored = o.required() * 0.8;
        assertEquals(RngMeterAdvisor.Action.TURN_OFF, RngMeterAdvisor.action(o, st, true));
        assertEquals(RngMeterAdvisor.Action.WAIT, RngMeterAdvisor.action(o, st, false));
        st.stored = o.required();
        assertEquals(RngMeterAdvisor.Action.CLAIM, RngMeterAdvisor.action(o, st, false));
        assertEquals(RngMeterAdvisor.Action.KEEP, RngMeterAdvisor.action(o, st, true));
    }

    @Test
    void ranksByCoinsPerRunWithCalculatorPrices() {
        RngMeterState st = new RngMeterState();
        var m7 = RngMeterAdvisor.rank(LootTables.floor("M7"), st, new Settings().normalise(), UsualPrices.of("M7"));
        assertEquals("NECRON_HANDLE", m7.best().item().key());
        assertEquals(List.of(), m7.notCompared());
        for (int i = 1; i < m7.options().size(); i++) {
            assertTrue(m7.options().get(i - 1).coinsPerRun() >= m7.options().get(i).coinsPerRun());
        }
    }

    private static PriceBook.Entry auction(double price) {
        return new PriceBook.Entry(price, price, 0, LootItem.Market.AH, "Test", 1);
    }

    @Test
    void pityFillsTheMeterFaster() {
        LootTables.Floor m7 = LootTables.floor("M7");
        Settings plain = new Settings().normalise(), pity = new Settings().normalise();
        pity.boosts.pity = 10;
        RngMeterState st = meter(10_000, "NECRON_HANDLE", null);
        st.addRun(300, "S+", pity.boosts.meterFill());
        assertEquals(10_330, st.stored, 1e-6);
        st.addRun(280, "S", pity.boosts.meterFill());
        assertEquals(10_330 + 280 * 0.7 * 1.1, st.stored, 1e-6);

        RngMeterState fresh = meter(0, "NECRON_HANDLE", null);
        var without = RngMeterAdvisor.rank(m7, fresh, plain, UsualPrices.of("M7"));
        var with = RngMeterAdvisor.rank(m7, fresh, pity, UsualPrices.of("M7"));
        assertEquals(330, with.perRun(), 1e-9);
        assertEquals(1_000, without.runsTo(fresh, 300_000));
        assertEquals(910, with.runsTo(fresh, 300_000));
        assertTrue(with.best().coinsPerRun() > without.best().coinsPerRun());

        // The chat counts it as well: M3 needs 5,925 for a Recombobulator.
        RngMeterState m3 = meter(4_200, "RECOMBOBULATOR_3000", null);
        LootTables.Floor f = LootTables.floor("M3");
        RngMeterNotice n = RngMeterNotice.afterRun(f, m3, RngMeterAdvisor.rank(f, m3, pity, new PriceBook()), false);
        assertEquals("Meter is at 70%, deselect for " + (int) Math.ceil(1_725 / 330.0) + " runs", n.text());
    }

    @Test
    void picksTheDropByAveragePrices() {
        LootTables.Floor m7 = LootTables.floor("M7");
        Settings s = new Settings().normalise();
        PriceBook book = UsualPrices.of("M7");
        book.put("NECRON_HANDLE", auction(600_000_000));
        // Someone cornered the market: today this skull sells for a thousand times its worth.
        book.put("MASTER_SKULL_TIER_5", auction(30_000_000_000.0));
        assertEquals("MASTER_SKULL_TIER_5", RngMeterAdvisor.rank(m7, new RngMeterState(), s, book).best().item().key());
        double fresh = KismetCalculator.compute(m7, s, book).evFresh();

        book.putAverage("MASTER_SKULL_TIER_5", auction(30_000_000));
        var ranking = RngMeterAdvisor.rank(m7, new RngMeterState(), s, book);
        assertEquals("NECRON_HANDLE", ranking.best().item().key());
        double alone = 600_000_000 * (1 - 3.5 / 100) - m7.item("NECRON_HANDLE").chestCost();
        assertEquals(alone, ranking.best().netValue(), alone * 0.01, "without an average the current price counts");
        assertEquals(fresh, KismetCalculator.compute(m7, s, book).evFresh(), "chests go by the lowest BIN, whatever it is");
        s.useAhSoldAverage = true;
        assertTrue(KismetCalculator.compute(m7, s, book).evFresh() < fresh / 10, "unless they are to go by the sales");
        s.useAhSoldAverage = false;

        s.manualPrices.put("MASTER_SKULL_TIER_5", 30_000_000_000.0);
        assertEquals("MASTER_SKULL_TIER_5", RngMeterAdvisor.rank(m7, new RngMeterState(), s, book).best().item().key(),
                "a price set by hand wins");
    }

    @Test
    void onlyDropsThatCouldWinAreWaitedFor() {
        LootTables.Floor m3 = LootTables.floor("M3");
        Settings s = new Settings().normalise();
        PriceBook book = new PriceBook();
        // M3 has no fallback prices, so a drop without a live price could be worth anything.
        for (LootItem it : RngMeterAdvisor.drops(m3, new RngMeterState())) {
            if (it.market() == LootItem.Market.BZ) book.put(it.tag(), new PriceBook.Entry(1, 1, 0, LootItem.Market.BZ, "Test", 1));
        }
        book.put("RECOMBOBULATOR_3000", new PriceBook.Entry(10_000_000, 10_000_000, 0, LootItem.Market.BZ, "Test", 1));
        List<String> tags = RngMeterAdvisor.contenders(RngMeterAdvisor.rank(m3, new RngMeterState(), s, book), s, book)
                .stream().map(LootItem::tag).toList();
        assertEquals("RECOMBOBULATOR_3000", tags.get(0));
        assertTrue(tags.contains("MASTER_SKULL_TIER_3"), tags.toString());
        assertFalse(tags.contains("HOT_POTATO_BOOK"), tags.toString());
        assertEquals(6, tags.size(), tags.toString());
    }

    @Test
    void anAverageIsTaxedByItsMarketAndFollowsTheSellMode() {
        LootTables.Floor m7 = LootTables.floor("M7");
        Settings s = new Settings().normalise();
        PriceBook book = new PriceBook();
        book.putAverage("FIFTH_MASTER_STAR", new PriceBook.Entry(100_000_000, 80_000_000, 0, LootItem.Market.BZ, "Test", 1));
        double cost = m7.item("FIFTH_MASTER_STAR").chestCost();
        // A chest with another dear drop beside it costs what that one asks, so it is a little less.
        double value = 100_000_000 * (1 - s.bzTaxPct / 100) - cost;
        assertEquals(value, RngMeterAdvisor.rank(m7, new RngMeterState(), s, book).of("FIFTH_MASTER_STAR").netValue(), value * 0.02);
        s.sellMode = Settings.SellMode.INSTA_SELL;
        value = 80_000_000 * (1 - s.bzTaxPct / 100) - cost;
        assertEquals(value, RngMeterAdvisor.rank(m7, new RngMeterState(), s, book).of("FIFTH_MASTER_STAR").netValue(), value * 0.02);
    }

    @Test
    void everyFloorHasRequirements() {
        for (LootTables.Floor f : LootTables.all().values()) {
            RngMeterState st = new RngMeterState();
            assertTrue(RngMeterAdvisor.rank(f, st, new Settings().normalise(), new PriceBook()).options().size() >= 10, f.id());
        }
    }

    /** The menu's list of meters says the same as the panel and the chat. */
    @Test
    void theMenuSaysWhatToDoWithTheMeter() {
        LootTables.Floor m1 = LootTables.floor("M1");
        PriceBook book = live(m1, Map.of("RECOMBOBULATOR_3000", 20_000_000.0, "BONZO_MASK", 6_000_000.0));
        String[][] said = {
                {"RECOMBOBULATOR_3000", "the right drop", "deselect it until it's full", "drops in your next run"},
                {"NONE", "select Recombobulator 3000", "select Recombobulator 3000 once full", "full, select Recombobulator 3000"},
                {"BONZO_MASK", "Go for Recombobulator 3000", "Go for Recombobulator 3000", "Go for Recombobulator 3000"}};
        for (String[] of : said) {
            double[] stored = {100, 5_000, 6_450};
            for (int i = 0; i < 3; i++) {
                RngMeterState st = meter(stored[i], of[0], of[0].equals("NONE") ? "RECOMBOBULATOR_3000" : of[0]);
                var a = advise(m1, st, book);
                assertEquals(of[i + 1], a.inShort(st, "run"));
                RngMeterNotice n = notice(m1, st, book, false);
                assertEquals(a.urgent(), n != null && n.button() != null && n.kind() != RngMeterNotice.Kind.NOTHING_SELECTED, of[0] + " at " + stored[i]);
            }
        }
    }

    // ---- messages ----

    private static RngMeterState meter(double stored, String selected, String last) {
        RngMeterState st = new RngMeterState();
        st.stored = stored;
        st.selected = selected;
        st.lastSelected = last;
        return st;
    }

    private static RngMeterNotice notice(String floorId, RngMeterState st) {
        LootTables.Floor f = LootTables.floor(floorId);
        return RngMeterNotice.afterRun(f, st, RngMeterAdvisor.rank(f, st, new Settings().normalise(), new PriceBook()), false);
    }

    @Test
    void saysDeselectAfterEveryRunWithOneTitle() {
        // M3 needs 5,925 for a Recombobulator.
        RngMeterState st = meter(4_200, "RECOMBOBULATOR_3000", null);
        RngMeterNotice n = notice("M3", st);
        assertEquals("Meter is at 70%, deselect for 6 runs", n.text());
        assertEquals("Deselect", n.button());
        assertEquals("Deselect meter", n.title());
        st.stored = 5_900;
        n = notice("M3", st);
        assertEquals("Meter is at 99%, deselect for 1 run", n.text());
        assertNull(n.title(), "only the first time");
        st.stored = 100;
        assertNull(notice("M3", st));
        st.stored = 4_200;
        assertEquals("Deselect meter", notice("M3", st).title(), "news again");
    }

    @Test
    void saysFullAfterEveryRunUntilClaimed() {
        RngMeterState st = meter(5_925, "NONE", "RECOMBOBULATOR_3000");
        for (int i = 0; i < 2; i++) {
            RngMeterNotice n = notice("M3", st);
            assertEquals("Meter is full, select to claim", n.text());
            assertEquals("Select", n.button());
            assertEquals("Select Recombobulator 3000 to claim", n.subtitle());
        }
    }

    @Test
    void saysOnceThatAFullMeterWithItsDropSelectedWillDrop() {
        RngMeterState st = meter(1_000, "RECOMBOBULATOR_3000", null);
        assertNull(notice("M3", st));
        st.stored = 5_925;
        assertEquals("Meter is full, your next run drops Recombobulator 3000", notice("M3", st).text());
        assertNull(notice("M3", st));
    }

    @Test
    void fullMeterIsNeverSilentWhenNothingWasEverSelected() {
        // M3 has no fallback prices, so without a price fetch there is no best drop to name.
        for (LootTables.Floor f : LootTables.all().values()) {
            RngMeterNotice n = notice(f.id(), meter(2_000_000, "NONE", null));
            assertNotNull(n, f.id());
            assertEquals(RngMeterNotice.Kind.FULL, n.kind(), f.id());
        }
    }

    @Test
    void dropOutsideTheLootTableGetsTheSameMessages() {
        RngMeterState st = new RngMeterState();
        ChestReading.ChestItem on = item("NEW_THING", "New Thing", "Dungeon Score: 80,000/100,000", "SELECTED");
        ChestReading.ChestItem off = item("NEW_THING", "New Thing", "Dungeon Score: 100,000/100,000");
        RngMeterReader.apply(RngMeterReader.readFloorMenu(F7, List.of(on), st), st);
        assertEquals("Meter is at 80%, deselect for 67 runs", notice("F7", st).text());
        RngMeterReader.apply(RngMeterReader.readFloorMenu(F7, List.of(off), st), st);
        RngMeterNotice n = notice("F7", st);
        assertEquals(RngMeterNotice.Kind.FULL, n.kind());
        assertEquals("New Thing", n.drop());
    }

    @Test
    void namesNoDropWhenPricesThatPickItFailed() {
        LootTables.Floor m7 = LootTables.floor("M7");
        for (double stored : new double[]{100, 2_000_000}) {
            RngMeterState st = meter(stored, "NONE", null);
            RngMeterNotice n = RngMeterNotice.afterRun(m7, st, RngMeterAdvisor.rank(m7, st, new Settings().normalise(), new PriceBook()), true);
            assertTrue(n.text().endsWith("(some prices failed to load)"), n.text());
            assertNull(n.drop());
            assertEquals(stored > 100 ? "Select a drop to claim" : null, n.subtitle());
        }
        // The player's own full drop has nothing to do with prices.
        RngMeterState own = meter(2_000_000, "NONE", "RECOMBOBULATOR_3000");
        RngMeterNotice n = RngMeterNotice.afterRun(m7, own, RngMeterAdvisor.rank(m7, own, new Settings().normalise(), new PriceBook()), true);
        assertEquals("Meter is full, select to claim", n.text());
        assertEquals("Recombobulator 3000", n.drop());
    }

    /** Live prices for every drop of a floor: 5M, but these. */
    private static PriceBook live(LootTables.Floor f, Map<String, Double> prices) {
        PriceBook book = new PriceBook();
        for (LootItem it : f.items()) book.putAverage(it.tag(), auction(prices.getOrDefault(it.tag(), 5_000_000.0)));
        return book;
    }

    private static RngMeterNotice notice(LootTables.Floor f, RngMeterState st, PriceBook book, boolean unsure) {
        return RngMeterNotice.afterRun(f, st, RngMeterAdvisor.rank(f, st, new Settings().normalise(), book), unsure);
    }

    private static RngMeterAdvisor.Advice advise(LootTables.Floor f, RngMeterState st, PriceBook book) {
        return RngMeterAdvisor.advise(f, st, RngMeterAdvisor.rank(f, st, new Settings().normalise(), book));
    }

    /** Lokaa's example: Bonzo's Mask selected on M1, where the Recombobulator earns more. */
    @Test
    void aWrongDropIsOnlyToldToBeDeselected() {
        LootTables.Floor m1 = LootTables.floor("M1");
        PriceBook book = live(m1, Map.of("RECOMBOBULATOR_3000", 20_000_000.0, "BONZO_MASK", 6_000_000.0));
        RngMeterState st = meter(100, "BONZO_MASK", null);
        RngMeterNotice n = notice(m1, st, book, false);
        assertEquals("Deselect Bonzo's Mask, select Recombobulator 3000", n.text());
        assertEquals("Recombobulator 3000", n.drop());
        assertEquals("Switch", n.button());
        assertEquals("Wrong meter drop", n.title());
        assertEquals("Deselect Bonzo's Mask, focus on Recombobulator 3000", n.subtitle());
        n = notice(m1, st, book, false);
        assertNotNull(n, "after every run");
        assertNull(n.title(), "with one title");

        st.stored = 5_000;
        n = notice(m1, st, book, false);
        assertEquals("Deselect Bonzo's Mask, focus on Recombobulator 3000", n.text());
        assertEquals("Bonzo's Mask", n.drop());
        assertEquals("Deselect", n.button());
        assertNotNull(n.title(), "what to do changed");
        st.stored = 9_000;
        n = notice(m1, st, book, true);
        assertEquals("Deselect Bonzo's Mask, select Recombobulator 3000", n.text());
    }

    @Test
    void thePreferredDyeBeatsWhateverEarnsMore() {
        LootTables.Floor m7 = LootTables.floor("M7");
        PriceBook book = new PriceBook();
        for (LootItem it : m7.items()) if (!it.tag().equals("DYE_NECRON")) book.putAverage(it.tag(), auction(it.key().equals("NECRON_HANDLE") ? 5e9 : 5e6));
        Settings s = new Settings().normalise();
        RngMeterState st = meter(1_000, "NECRON_HANDLE", null);
        assertEquals("NECRON_HANDLE", RngMeterAdvisor.advise(m7, st, RngMeterAdvisor.rank(m7, st, s, book)).target().item().key(), "off by default");
        s.preferNecronDye = true;
        RngMeterAdvisor.Ranking r = RngMeterAdvisor.rank(m7, st, s, book);
        RngMeterAdvisor.Advice a = RngMeterAdvisor.advise(m7, st, r);
        assertEquals("DYE_NECRON", a.target().item().tag());
        assertFalse(a.target().priced(), "without a price either");
        assertEquals("NECRON_HANDLE", a.wrong().item().key());
        assertEquals(List.of(), RngMeterAdvisor.contenders(r, s, book), "no price to wait for");
        assertEquals("Deselect Necron's Handle, select Necron Dye", RngMeterNotice.afterRun(m7, st, r, false).text());

        RngMeterState dye = meter(1_000, "NECRON_DYE", null), off = meter(1_000, "NONE", "NECRON_HANDLE");
        a = RngMeterAdvisor.advise(m7, dye, RngMeterAdvisor.rank(m7, dye, s, book));
        assertNull(a.wrong());
        assertEquals(RngMeterAdvisor.Action.KEEP, a.action());
        a = RngMeterAdvisor.advise(m7, off, RngMeterAdvisor.rank(m7, off, s, book));
        assertEquals(RngMeterAdvisor.Action.SELECT, a.action());
        assertEquals("DYE_NECRON", a.target().item().tag());

        // Off again, the last drop of the player's own is back.
        s.preferNecronDye = false;
        assertEquals("NECRON_HANDLE", RngMeterAdvisor.advise(m7, off, RngMeterAdvisor.rank(m7, off, s, book)).target().item().key());
        // Each switch is about its own floor alone.
        for (String on : List.of("", "M5", "M7", "M5 M7")) {
            s.preferLividDye = on.contains("M5");
            s.preferNecronDye = on.contains("M7");
            for (LootTables.Floor f : LootTables.all().values()) {
                RngMeterAdvisor.Option o = RngMeterAdvisor.rank(f, new RngMeterState(), s, book).preferred();
                assertEquals(!on.contains(f.id()) ? null : f.id().equals("M5") ? "DYE_LIVID" : "DYE_NECRON", o == null ? null : o.item().tag(), f.id() + " with " + on);
            }
        }
    }

    @Test
    void knowsTheButtonThatDeselects() {
        assertTrue(RngMeterReader.isReset("\u00a7cReset RNG Drop"));
        assertFalse(RngMeterReader.isReset("Necron's Handle"));
    }

    @Test
    void everyWrongDropIsCalledWrongAllAlongTheMeter() {
        for (LootTables.Floor f : LootTables.all().values()) {
            for (LootItem right : RngMeterAdvisor.drops(f, new RngMeterState())) {
                PriceBook book = live(f, Map.of(right.tag(), 50_000_000_000.0));
                if (RngMeterAdvisor.rank(f, new RngMeterState(), new Settings().normalise(), book).best().item() != right) {
                    // Its chance is far above its weight, because it still fits once little quality is left. Then a drop that leaves such room does more for it.
                    assertTrue(right.name().endsWith("the Fish"), right.name());
                    continue;
                }
                for (LootItem wrong : RngMeterAdvisor.drops(f, new RngMeterState())) {
                    if (wrong == right) continue;
                    double required = new RngMeterState().required(f.id(), right.tag());
                    for (double share : new double[]{0, 0.3, 0.6, 0.9, 1, 3}) {
                        String at = f.id() + " " + wrong.key() + " for " + right.key() + " at " + share;
                        RngMeterState st = meter(required * share, wrong.key(), wrong.key());
                        var a = advise(f, st, book);
                        assertEquals(right, a.target().item(), at);
                        assertEquals(wrong, a.wrong().item(), at);
                        assertTrue(a.action() != RngMeterAdvisor.Action.KEEP && a.action() != RngMeterAdvisor.Action.TURN_OFF, at);
                        assertEquals(RngMeterNotice.Kind.WRONG_DROP, notice(f, st, book, false).kind(), at);
                        // Deselected, the wrong drop is forgotten.
                        st.selected = "NONE";
                        assertEquals(right, advise(f, st, book).target().item(), at);
                        assertNull(advise(f, st, book).wrong(), at);
                    }
                }
            }
        }
    }

    @Test
    void theRightDropIsNeverCalledWrong() {
        for (LootTables.Floor f : LootTables.all().values()) {
            for (LootItem right : RngMeterAdvisor.drops(f, new RngMeterState())) {
                PriceBook book = live(f, Map.of(right.tag(), 50_000_000_000.0));
                if (right.name().endsWith("the Fish")) continue; // see above
                for (double stored = 0; stored < 20_000; stored += 1_000) {
                    var a = advise(f, meter(stored, right.key(), right.key()), book);
                    assertEquals(right, a.target().item());
                    assertNull(a.wrong());
                }
            }
        }
    }

    @Test
    void aDropAboutAsGoodIsLeftAlone() {
        LootTables.Floor m1 = LootTables.floor("M1");
        RngMeterState st = meter(100, "BONZO_MASK", null);
        // Finds the mask's price from which it earns as much as the best drop, and stays just below it.
        double price = 20_000_000;
        while (RngMeterAdvisor.rank(m1, st, new Settings().normalise(), live(m1, Map.of("BONZO_MASK", price))).best().item().tag().equals("BONZO_MASK")) price *= 0.99;
        PriceBook book = live(m1, Map.of("BONZO_MASK", price));
        assertNotEquals("BONZO_MASK", RngMeterAdvisor.rank(m1, st, new Settings().normalise(), book).best().item().tag());
        assertNull(advise(m1, st, book).wrong());
        assertEquals("BONZO_MASK", advise(m1, st, book).target().item().tag());
        // From 10% on it is called wrong.
        double ratio = 1;
        while (ratio < 1.25) {
            price *= 0.995;
            book = live(m1, Map.of("BONZO_MASK", price));
            var ranking = RngMeterAdvisor.rank(m1, st, new Settings().normalise(), book);
            ratio = ranking.best().coinsPerRun() / ranking.of("BONZO_MASK").coinsPerRun();
            assertEquals(ratio > 1.1, advise(m1, st, book).wrong() != null, "at " + ratio);
        }
    }

    /** Told to go for the Recombobulator, the player deselects the mask. A little less for the first then doesn't bring the second back. */
    @Test
    void aWrongDropStaysWrongWhenPricesMoveALittle() {
        LootTables.Floor m1 = LootTables.floor("M1");
        PriceBook much = null, little = null, less = null;
        for (double price = 40_000_000; much == null; price *= 0.995) {
            PriceBook book = live(m1, Map.of("RECOMBOBULATOR_3000", 20_000_000.0, "BONZO_MASK", price));
            var r = RngMeterAdvisor.rank(m1, new RngMeterState(), new Settings().normalise(), book);
            double ratio = r.of("RECOMBOBULATOR_3000").coinsPerRun() / r.of("BONZO_MASK").coinsPerRun();
            if (ratio < 0.97) less = book;
            if (ratio > 1.04 && little == null) little = book;
            if (ratio > 1.12) much = book;
        }
        for (double stored : new double[]{100, 5_000, 20_000}) {
            RngMeterState st = meter(stored, "BONZO_MASK", "BONZO_MASK");
            assertNull(advise(m1, st, little).wrong(), "about as good, so left alone");
            assertEquals("RECOMBOBULATOR_3000", advise(m1, st, much).target().item().key());
            assertNotNull(advise(m1, st, little).wrong(), "still wrong while it is selected");
            assertNull(advise(m1, st, less).wrong(), "until it earns more itself");
            assertNotNull(advise(m1, st, much).wrong());
            st.selected = "NONE";
            assertEquals("RECOMBOBULATOR_3000", advise(m1, st, little).target().item().key(), "deselected as told");
            // The player's own choice counts again.
            st.selected = "RECOMBOBULATOR_3000";
            advise(m1, st, little);
            st.selected = "BONZO_MASK";
            assertNull(advise(m1, st, little).wrong());
            st.selected = "NONE";
            assertEquals("BONZO_MASK", advise(m1, st, little).target().item().key());
        }
    }

    @Test
    void aDropWithoutALivePriceIsNotCalledWrong() {
        LootTables.Floor m1 = LootTables.floor("M1");
        PriceBook book = new PriceBook();
        book.putAverage("RECOMBOBULATOR_3000", auction(20_000_000));
        assertNull(advise(m1, meter(100, "BONZO_MASK", null), book).wrong());
        book.putAverage("BONZO_MASK", auction(1_000_000));
        assertNotNull(advise(m1, meter(100, "BONZO_MASK", null), book).wrong(), "the others can't make it right");
    }

    @Test
    void asksToOpenAMeterItHasNotRead() {
        RngMeterState st = new RngMeterState();
        assertEquals("Open", notice("M3", st).button());
        assertNull(notice("M3", st));
    }

    /** Filling a meter takes far longer than the five days that Vincent's dyes last. The player's own dye boosts stay. */
    @Test
    void aMeterCountsYourDyeBoostsButNotVincents() {
        PriceBook prices = UsualPrices.of("M7");
        LootTables.Floor m7 = LootTables.floor("M7");
        Settings plain = new Settings().normalise(), year = new Settings().normalise(), own = new Settings().normalise();
        plain.vincent = VincentDyes.none();
        own.vincent = VincentDyes.none();
        year.vincent = new VincentDyes(VincentDyes.yearAt(System.currentTimeMillis()), Map.of("Necron", 3, "Bone", 2, "Pelt", 2));
        own.boosts.fourLeafClover = true;
        RngMeterState st = new RngMeterState();
        RngMeterAdvisor.Ranking a = RngMeterAdvisor.rank(m7, st, plain, prices), b = RngMeterAdvisor.rank(m7, st, year, prices), c = RngMeterAdvisor.rank(m7, st, own, prices);
        assertTrue(a.of("DYE_NECRON").coinsPerRun() > 0);
        for (RngMeterAdvisor.Option o : a.options()) assertEquals(o.coinsPerRun(), b.of(o.item().key()).coinsPerRun(), 1e-6, o.item().name());
        // Less than the 4%, because most of what a meter adds is the drop that a full one guarantees.
        double more = c.of("DYE_NECRON").coinsPerRun() / a.of("DYE_NECRON").coinsPerRun();
        assertTrue(more > 1.001 && more < 1.04, "" + more);

        // What a selected dye's progress is worth doesn't move either, but the open chest's verdict counts the year.
        double[] worth = new double[2], fresh = new double[2];
        int i = 0;
        for (Settings s : List.of(plain, year)) {
            Settings.FloorSettings fs = s.floor("M7");
            fs.rngTarget = "NECRON_DYE";
            fs.rngPct = 50;
            fs.rngRequired = 1_000_000;
            worth[i] = RngMeterAdvisor.progressWorth(m7, m7.item("NECRON_DYE"), fs, 50, s, prices);
            fresh[i++] = KismetCalculator.compute(m7, s, prices, 0).evFresh();
        }
        assertEquals(worth[0], worth[1], 1e-6);
        assertTrue(worth[0] > 0 && fresh[1] > fresh[0]);
    }

    /** A meter of three runs, with every way to play it worked out by hand: a round's copies by the runs it takes. */
    @Test
    void copiesAreToldApartByHowTheyCome() {
        for (double p0 : new double[]{0, 0.02, 0.1, 0.4, 1}) {
            RngMeterPolicy.Result r = RngMeterPolicy.solve(w -> MeterOdds.once(p0, w), 900, 300);
            double early = MeterOdds.once(p0, 5 / 3.0), late = MeterOdds.once(p0, 7 / 3.0);
            RngMeterPolicy.Copies best = null;
            for (int play = 0; play < 4; play++) {
                double first = (play & 1) != 0 ? early : 0, second = (play & 2) != 0 ? late : 0;
                double runs = 1 + (1 - first) + (1 - first) * (1 - second);
                double more1 = first > 0 ? early - p0 : 0, more2 = second > 0 ? (1 - first) * (late - p0) : 0;
                var c = new RngMeterPolicy.Copies((1 - first) * (1 - second) * (1 - p0) / runs, (more1 + more2) / runs, (more1 * -1 / 3 + more2 / 3) / runs);
                if (best == null || c.all() > best.all() + 1e-12) best = c;
            }
            assertEquals(best.all(), r.gainPerRun(), 1e-9, "" + p0);
            assertEquals(best.sure(), r.gain().sure(), 1e-9, "" + p0);
            assertEquals(best.lucky(), r.gain().lucky(), 1e-9, "" + p0);
            assertEquals(best.tilt(), r.gain().tilt(), 1e-9, "" + p0);
            assertEquals(0, r.progress(0).all(), 1e-9);
        }
        // 5 coins for one from a full meter, 7 for a lucky one at twice the weight and 9 at three times, so 7.5 at 2.25 times.
        assertEquals(2 * 5 + 4 * 7.5, new RngMeterPolicy.Copies(2, 4, 4 * 0.25).coins(new RngMeterPolicy.Added(5, 7, 9)), 1e-12);
        assertEquals(0, new RngMeterPolicy.Copies(1, 0, 0).coins(RngMeterPolicy.Added.always(-5)));
    }
}
