package dev.lokaa.tyche.core;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CroesusTest {

    private final Settings s = new Settings();
    private final PriceBook prices = new PriceBook();

    private static CroesusProfits.Seen chest(int slot, String name, String... lore) {
        return new CroesusProfits.Seen(slot, CroesusReader.chest(name, List.of(lore)));
    }

    /** A chest that makes the Recombobulator's price minus its cost. */
    private static CroesusProfits.Seen recomb(int slot, String name, String cost) {
        return chest(slot, name, "Contents", "Recombobulator 3000", "", "Cost", cost, "", "Click to open!");
    }

    private void price(String tag, double coins) {
        s.manualPrices.put(tag, coins);
    }

    private CroesusProfits f6(CroesusProfits.Seen... chests) {
        s.countEssence = false;
        return CroesusProfits.of("F6", List.of(chests), s, prices, tag -> false, tag -> false, tag -> false);
    }

    private static List<String> order(CroesusProfits p) {
        return p.rows().stream().map(CroesusProfits.Row::chest).toList();
    }

    @Test
    void aRunsStateComesFromItsLore() {
        assertEquals(CroesusReader.RunState.UNOPENED, CroesusReader.state("The Catacombs", List.of("Floor VI", "", "No chests opened yet!")));
        assertEquals(CroesusReader.RunState.OPENED, CroesusReader.state("The Catacombs", List.of("Floor VI", "Opened Chest: Wood", "Click to view chests!")));
        assertEquals(CroesusReader.RunState.DONE, CroesusReader.state("The Catacombs", List.of("Opened Chest: Wood", "No more chests to open!")));
        assertNull(CroesusReader.state("The Catacombs", List.of("Click to go to the next page")));
        assertNull(CroesusReader.state("The Catacombs", List.of()));
    }

    /** A run that was rerolled and had one chest opened, from Lokaa's screenshot of 2 January 2027. Its Kismet Feather is crossed out. */
    @Test
    void readsAnOpenedRunAsTheGameShowsIt() {
        String name = "Master Mode The Catacombs";
        List<String> lore = List.of("Floor I", "", "Players:", "Lokaa: Mage (50)", "", "Completed: 33 secs ago", "", "Opened Chest: Wood", "Chests expire in 2d 23h!", "",
                "Available Modifiers:", "Kismet Feather", "Dungeon Chest Key", "", "Click to view chests!");
        long now = 1_767_326_198_000L, hour = 3_600_000L;
        CroesusEntry run = CroesusEntry.read(name, lore, true, now);
        assertEquals("M1", run.floor());
        assertEquals("Lokaa: Mage", run.players());
        assertEquals(CroesusReader.RunState.OPENED, run.state());
        assertEquals(List.of("Wood"), run.opened());
        assertEquals(now + 72 * hour - 34_000, run.from(), "33 seconds ago, to the second");
        assertEquals(now + 72 * hour - 33_000, run.to());

        List<String> small = lore.stream().map(l -> l.replace("Opened Chest", "Opened chest")).toList();
        assertEquals(run, CroesusEntry.read(name, small, true, now));
        assertEquals(CroesusReader.RunState.DONE, CroesusReader.state("Kuudra's Hollow", List.of("Infernal Tier", "Opened chest: Paid")));
    }

    @Test
    void aChestsLoreReadsLikeTheChest() {
        ChestReading r = chest(0, "Bedrock", "Contents", "Enchanted Book (Swarm I)", "Shiny Necron's Handle", "Wither Essence x40", "Thorn Shard x1",
                "[Lvl 1] Spirit", "", "Cost", "2,000,000 Coins", "Dungeon Chest Key", "", "Click to open!").reading();
        assertEquals("Bedrock", r.title());
        assertEquals(2_000_000, r.shownCost());
        assertTrue(r.needsChestKey());
        assertEquals(5, r.items().size());
        assertEquals("ENCHANTMENT_ULTIMATE_SWARM_1", r.items().get(0).skyblockId());
        assertEquals("NECRON_HANDLE", r.items().get(1).skyblockId());
        assertEquals("ESSENCE_WITHER", ChestEvaluator.extraTag(r.items().get(2)));
        assertEquals(40, ChestEvaluator.count(r.items().get(2)));
        assertEquals("SHARD_THORN", ChestEvaluator.extraTag(r.items().get(3)));
        assertNull(r.items().get(4).skyblockId());
        assertEquals(0, chest(0, "Wood", "Contents", "Undead Essence x5", "", "Cost", "FREE").reading().shownCost());
    }

    /** Every drop of every chest is recognised by the name it has in the lore, and as nothing else. */
    @Test
    void everyDropIsRecognised() {
        for (LootTables.Floor f : LootTables.tables()) {
            for (LootItem it : f.items()) {
                if (it.market() == LootItem.Market.NONE) continue;
                String name = it.aliases().isEmpty() ? it.name() : it.aliases().get(0);
                String line = it.tag().startsWith("ENCHANTMENT_") ? "Enchanted Book (" + name + ")" : name;
                ChestReading r = CroesusReader.chest(f.chestName(), List.of("Contents", line, "", "Cost", "FREE"));
                LootItem found = ChestEvaluator.identify(f, r.items().get(0));
                assertEquals(it, found, f.table() + " " + line);
            }
        }
    }

    /** "Bank II" contains "Bank I". */
    @Test
    void aHigherBookIsNotALowerOne() {
        ChestReading r = chest(0, "Wood", "Contents", "Enchanted Book (Bank III)", "", "Cost", "FREE").reading();
        LootItem found = ChestEvaluator.identify(LootTables.floor("F1"), r.items().get(0));
        assertNull(found);
    }

    @Test
    void otherItemsAreNoChests() {
        assertNull(CroesusReader.chest("Go Back", List.of("To Croesus")));
        assertNull(CroesusReader.chest("Bedrock", List.of())); // its lore isn't here yet
        assertTrue(CroesusReader.chest("Wood", List.of("Already opened!")).alreadyOpened());
    }

    @Test
    void theProfitIsTheOneTheOpenChestShows() {
        price("RECOMBOBULATOR_3000", 9_000_000);
        var row = f6(recomb(3, "Obsidian", "5,000,000 Coins")).rows().get(0);
        LootTables.Floor floor = LootTables.chest("F6", "Obsidian");
        var open = new ChestReading("Obsidian", List.of(new ChestReading.ChestItem("RECOMBOBULATOR_3000", "Recombobulator 3000", List.of(), 1)),
                5_000_000.0, false, true, false, false, List.of());
        assertEquals(ChestEvaluator.evaluate(floor, s, prices, open).net(), row.profit());
        assertFalse(row.partial());
    }

    @Test
    void theMostProfitableChestComesFirst() {
        price("RECOMBOBULATOR_3000", 10_000_000);
        CroesusProfits p = f6(recomb(10, "Emerald", "20,000,000 Coins"), recomb(11, "Obsidian", "5,000,000 Coins"), recomb(12, "Bedrock", "2,000,000 Coins"));
        assertEquals(List.of("Bedrock", "Obsidian", "Emerald"), order(p));
        assertEquals(12, p.best().slot());
        assertNull(p.second()); // nothing says what a key costs
    }

    @Test
    void aSecondChestHasToPayForItsKey() {
        price("RECOMBOBULATOR_3000", 10_000_000);
        var chests = new CroesusProfits.Seen[]{recomb(11, "Obsidian", "9,000,000 Coins"), recomb(12, "Bedrock", "2,000,000 Coins")};
        price("DUNGEON_CHEST_KEY", 200_000);
        CroesusProfits p = f6(chests);
        assertEquals(11, p.second().slot());
        assertSame(p.second(), p.forKey());
        price("DUNGEON_CHEST_KEY", 2_000_000);
        assertNull(f6(chests).second());
        assertNull(f6(chests).forKey(), "the first one takes no key");
    }

    @Test
    void openedChestsComeLastAndCostTheNextOneAKey() {
        price("RECOMBOBULATOR_3000", 10_000_000);
        price("DUNGEON_CHEST_KEY", 500_000);
        var wood = chest(10, "Wood", "Already opened!");
        CroesusProfits p = f6(wood, recomb(12, "Bedrock", "2,000,000 Coins"));
        assertEquals(List.of("Bedrock", "Wood"), order(p));
        assertEquals("Bedrock", p.best().chest());
        assertSame(p.best(), p.forKey());
        assertEquals(7_500_000, p.rows().get(0).profit(), 200_000); // after tax, less the chest and the key
        assertEquals(500_000, f6(recomb(12, "Bedrock", "2,000,000 Coins")).rows().get(0).profit() - p.rows().get(0).profit(), 0.01);
        price("DUNGEON_CHEST_KEY", 50_000_000);
        assertNull(f6(wood, recomb(12, "Bedrock", "2,000,000 Coins")).best());
        price("DUNGEON_CHEST_KEY", 1);
        assertNull(f6(wood, chest(11, "Gold", "Already opened!"), recomb(12, "Bedrock", "2,000,000 Coins")).best());
    }

    @Test
    void nothingIsBestWhenAllLose() {
        price("RECOMBOBULATOR_3000", 1_000);
        CroesusProfits p = f6(recomb(12, "Bedrock", "2,000,000 Coins"));
        assertTrue(p.rows().get(0).profit() < 0);
        assertNull(p.best());
    }

    /**
     * The books and the brooch that a player had at Croesus on Floor I, sold to buy orders: nobody buys the books and the brooch gets 2 coins,
     * so Gold and Diamond lose their cost and Wood makes exactly 0. That one is free, so it is the one to open.
     */
    @Test
    void theWoodChestIsLeftWhenNothingIsWorthOpening() {
        s.countEssence = false;
        s.sellMode = Settings.SellMode.INSTA_SELL;
        prices.put("ENCHANTMENT_INFINITE_QUIVER_6", new PriceBook.Entry(0.5, 0, 0, LootItem.Market.BZ, "Live", 1));
        prices.put("ENCHANTMENT_ULTIMATE_BANK_1", new PriceBook.Entry(0.9, 0, 0, LootItem.Market.BZ, "Live", 1));
        prices.put("NECROMANCER_BROOCH", new PriceBook.Entry(6_699, 1.9, 0, LootItem.Market.BZ, "Live", 1));
        var wood = chest(11, "Wood", "Contents", "Enchanted Book (Infinite Quiver VI)", "Undead Essence x3", "", "Cost", "FREE");
        var gold = chest(13, "Gold", "Contents", "Enchanted Book (Bank I)", "Enchanted Book (Infinite Quiver VI)", "", "Cost", "25,000 Coins");
        var diamond = chest(15, "Diamond", "Contents", "Necromancer's Brooch", "Enchanted Book (Infinite Quiver VI)", "", "Cost", "50,000 Coins");
        CroesusProfits p = f1(tag -> false, wood, gold, diamond);
        assertEquals(List.of("0", "-25.0K", "-50.0K"), p.rows().stream().map(r -> KismetCalculator.fmtCoins(r.profit(), true)).toList());
        assertTrue(p.rows().stream().noneMatch(CroesusProfits.Row::partial), "all three have a price");
        assertNull(p.best());
        assertEquals("Wood", p.free().chest());
        assertEquals(11, p.free().slot());
        // A chest that makes something comes first, Wood included.
        s.sellMode = Settings.SellMode.SELL_OFFER;
        p = f1(tag -> false, wood, gold, diamond);
        assertEquals("Wood", p.best().chest());
        assertNull(p.free());
        assertEquals(-43_400, p.rows().get(2).profit(), 100, "the brooch counts at its sell offer");
        s.sellMode = Settings.SellMode.INSTA_SELL;
        // Not while a price is on its way or failed to load, nor when another chest holds something without one.
        assertNull(f1("ENCHANTMENT_REJUVENATE_1"::equals, wood, gold, chest(15, "Diamond", "Contents", "Enchanted Book (Rejuvenate I)", "", "Cost", "50,000 Coins")).free());
        assertNull(CroesusProfits.of("F1", List.of(wood, chest(15, "Diamond", "Contents", "Enchanted Book (Rejuvenate I)", "", "Cost", "50,000 Coins")), s, prices,
                tag -> false, "ENCHANTMENT_REJUVENATE_1"::equals, tag -> false).free());
        assertNull(f1(tag -> false, wood, gold, chest(15, "Diamond", "Contents", "Something new", "", "Cost", "50,000 Coins")).free());
        // After one was opened it takes a key, and an opened one can't be opened again.
        price("DUNGEON_CHEST_KEY", 1);
        assertNull(f1(tag -> false, wood, chest(13, "Gold", "Already opened!"), diamond).free());
        assertNull(f1(tag -> false, chest(11, "Wood", "Already opened!"), gold, diamond).free());
        assertNull(f1(tag -> false, gold, diamond).free());
    }

    private CroesusProfits f1(java.util.function.Predicate<String> loading, CroesusProfits.Seen... chests) {
        return CroesusProfits.of("F1", List.of(chests), s, prices, loading, tag -> false, tag -> false);
    }

    /** A chest whose drop has no price yet could be the best, so none is before it has one. */
    @Test
    void aPriceOnItsWayHoldsTheChoiceBack() {
        price("RECOMBOBULATOR_3000", 10_000_000);
        s.countEssence = false;
        var chests = List.of(recomb(11, "Obsidian", "5,000,000 Coins"),
                chest(12, "Bedrock", "Contents", "Giant's Sword", "", "Cost", "25,000,000 Coins"));
        CroesusProfits p = CroesusProfits.of("F6", chests, s, prices, "GIANTS_SWORD"::equals, tag -> false, tag -> false);
        assertEquals(CroesusProfits.State.LOADING, p.rows().get(1).state());
        assertNull(p.best());
        assertTrue(CroesusProfits.tags("F6", chests).contains("GIANTS_SWORD"));
    }

    /** One overpriced offer could make the wrong chest green, so a price counts only once its week's median is in. */
    @Test
    void aPriceNotYetCheckedForASpikeHoldsItBackToo() {
        s.countEssence = false;
        prices.put("RECOMBOBULATOR_3000", new PriceBook.Entry(50_000_000, 9_000_000, 0, LootItem.Market.BZ, "Live", 0));
        var chests = List.of(recomb(12, "Bedrock", "20,000,000 Coins"));
        CroesusProfits p = CroesusProfits.of("F6", chests, s, prices, tag -> false, tag -> false, "RECOMBOBULATOR_3000"::equals);
        assertEquals(CroesusProfits.State.LOADING, p.rows().get(0).state());
        assertNull(p.best());
        prices.putAverage("RECOMBOBULATOR_3000", new PriceBook.Entry(10_000_000, 9_000_000, 0, LootItem.Market.BZ, "Week", 0));
        assertTrue(f6(chests.toArray(CroesusProfits.Seen[]::new)).rows().get(0).profit() < 0);
        // M7's shard counts whichever it is.
        var m7 = List.of(recomb(12, "Bedrock", "2,000,000 Coins"));
        assertTrue(CroesusProfits.tags("M7", m7).contains("SHARD_POWER_DRAGON"));
        assertNull(CroesusProfits.of("M7", m7, s, prices, tag -> false, tag -> false, "SHARD_POWER_DRAGON"::equals).best());
    }

    /** Counting it at 0 instead would make the other chest green, and that would be your free one. */
    @Test
    void aPriceThatFailedToLoadHoldsItBackToo() {
        price("RECOMBOBULATOR_3000", 10_000_000);
        s.countEssence = false;
        var chests = List.of(recomb(11, "Obsidian", "5,000,000 Coins"), chest(12, "Bedrock", "Contents", "Giant's Sword", "", "Cost", "25,000,000 Coins"));
        CroesusProfits p = CroesusProfits.of("F6", chests, s, prices, tag -> false, "GIANTS_SWORD"::equals, tag -> false);
        assertEquals(CroesusProfits.State.FAILED, p.rows().get(1).state());
        assertNull(p.best());
        // An older price is still a price. Without any, the drop could be worth more than the best chest.
        price("GIANTS_SWORD", 60_000_000);
        assertEquals("Bedrock", CroesusProfits.of("F6", chests, s, prices, tag -> false, "GIANTS_SWORD"::equals, tag -> false).best().chest());
        s.manualPrices.remove("GIANTS_SWORD");
        CroesusProfits unsold = f6(chests.toArray(CroesusProfits.Seen[]::new));
        assertNull(unsold.best());
        assertEquals("Bedrock", unsold.doubt());
        assertTrue(unsold.rows().get(1).partial());
        // In the best chest itself it can only make it better.
        var rich = List.of(recomb(11, "Obsidian", "5,000,000 Coins"), chest(12, "Bedrock", "Contents", "Recombobulator 3000", "Giant's Sword", "", "Cost", "2,000,000 Coins"));
        assertEquals("Bedrock", f6(rich.toArray(CroesusProfits.Seen[]::new)).best().chest());
    }

    /** The first chest was opened, but no item says so: the others ask for a key. */
    @Test
    void aKeyInTheCostMeansOneWasOpened() {
        price("RECOMBOBULATOR_3000", 10_000_000);
        price("DUNGEON_CHEST_KEY", 50_000_000);
        assertNull(f6(chest(12, "Bedrock", "Contents", "Recombobulator 3000", "", "Cost", "2,000,000 Coins", "Dungeon Chest Key")).best());
    }

    /** Lokaa's Wood chest on Hypixel, 27 December 2026, after the run's Obsidian chest was opened. */
    @Test
    void aFreeChestCostsTheKeyOnceAnotherWasOpened() {
        price("ENCHANTMENT_REJUVENATE_1", 10_000);
        prices.put("ENCHANTMENT_INFINITE_QUIVER_6", new PriceBook.Entry(0, 0, 0, LootItem.Market.BZ, "Live", 0));
        price("DUNGEON_CHEST_KEY", 490_000);
        s.countEssence = false;
        var wood = chest(10, "Wood", "Contents", "Enchanted Book (Rejuvenate I)", "Enchanted Book (Infinite Quiver VI)", "Wither Essence x14",
                "Undead Essence x16", "", "Cost", "Dungeon Chest Key", "", "Click to open!");
        assertTrue(wood.reading().needsChestKey());
        CroesusProfits p = CroesusProfits.of("F1", List.of(chest(14, "Obsidian", "Already opened!"), wood), s, prices, tag -> false, tag -> false, tag -> false);
        assertEquals(-480_125, p.rows().get(0).profit(), 0.01);
        assertNull(p.best());
        assertFalse(p.rows().get(0).partial()); // nobody pays for the other book, which is a price too
        // The chest itself says the same.
        LootTables.Floor floor = LootTables.chest("F1", "Wood");
        assertEquals(-480_125, new RunChests().judge(floor, wood.reading(), s, prices).profit(), 0.01);
    }

    @Test
    void aKeyWithoutAPriceIsSaidSo() {
        price("RECOMBOBULATOR_3000", 10_000_000);
        var bedrock = recomb(12, "Bedrock", "2,000,000 Coins");
        assertFalse(f6(bedrock).keyUnpriced());
        CroesusProfits p = f6(chest(10, "Wood", "Already opened!"), bedrock);
        assertTrue(p.keyUnpriced());
        assertNull(p.best());
        assertFalse(f6(chest(10, "Wood", "Already opened!")).keyUnpriced()); // no profit to leave it out of
    }

    @Test
    void aKuudraRunHasOneChest() {
        String name = "Kuudra's Hollow";
        assertEquals(CroesusReader.RunState.UNOPENED, CroesusReader.state(name, List.of("Infernal Tier", "", "Chests expire in 2d")));
        assertEquals(CroesusReader.RunState.DONE, CroesusReader.state(name, List.of("Infernal Tier", "Opened Chest: Paid")));
        assertEquals(CroesusReader.RunState.DONE, CroesusReader.state(name, List.of("No more chests to open!")));
    }

    @Test
    void whatIsNotCountedIsMarked() {
        price("RECOMBOBULATOR_3000", 10_000_000);
        for (String odd : List.of("Mystery Thing", "Enchanted Book (Mystery IV)")) {
            assertTrue(f6(chest(12, "Bedrock", "Contents", "Recombobulator 3000", odd, "", "Cost", "FREE")).rows().get(0).partial(), odd);
        }
        assertTrue(f6(chest(12, "Bedrock", "Contents", "Fel Skull", "", "Cost", "FREE")).rows().get(0).partial()); // no price
        // Loot from outside the table counts like any other once it has one.
        price("NECRON_HANDLE", 4_000_000);
        var row = f6(chest(12, "Bedrock", "Contents", "Necron's Handle", "", "Cost", "FREE")).rows().get(0);
        assertFalse(row.partial());
        assertTrue(row.profit() > 3_500_000, "it makes " + row.profit());
    }

    private static CroesusProfits.Seen kuudra(int slot, String name, String... lore) {
        return new CroesusProfits.Seen(slot, CroesusReader.kuudraChest(name, List.of(lore)));
    }

    private static final String[] INFERNAL = {"Contents", "Hollow Wand", "Enchanted Book (Strong Vitality V)", "Crimson Essence x2000", "Kuudra Teeth x3",
            "Kraken Shard x1", "", "Cost", "Infernal Kuudra Key", "", "Click to open!"};

    private void kuudraPrices() {
        price("HOLLOW_WAND", 5_000_000);
        price("ENCHANTMENT_STRONG_MANA_5", 2_000_000);
        price("ESSENCE_CRIMSON", 1_000);
        price("KUUDRA_TEETH", 10_000);
        price("SHARD_KRAKEN", 200_000);
        s.kuudraKeyCost.put("INFERNAL", 3_000_000.0);
    }

    private CroesusProfits infernal(CroesusProfits.Seen... chests) {
        return KuudraProfits.of(KuudraTables.tier("INFERNAL"), List.of(chests), s, prices, tag -> false, tag -> false, tag -> false);
    }

    @Test
    void aPaidChestMakesWhatItShowsOnceOpen() {
        kuudraPrices();
        CroesusProfits p = infernal(kuudra(12, "Free Chest", "Contents", "Crimson Essence x2", "", "Cost", "FREE"), kuudra(14, "Paid Chest", INFERNAL));
        ChestReading open = new ChestReading(ChestDetector.PAID, List.of(
                new ChestReading.ChestItem("HOLLOW_WAND", "Hollow Wand", List.of(), 1),
                new ChestReading.ChestItem("ENCHANTMENT_STRONG_MANA_5", "Enchanted Book", List.of("Strong Vitality V"), 1),
                new ChestReading.ChestItem(null, "Crimson Essence x2000", List.of(), 1),
                new ChestReading.ChestItem("KUUDRA_TEETH", "Kuudra Teeth", List.of(), 3),
                new ChestReading.ChestItem("ATTRIBUTE_SHARD", "Kraken Shard", List.of(), 1)), null, false, true, false, false, List.of());
        assertEquals(List.of("Paid", "Free"), order(p));
        assertEquals(KuudraCalculator.evaluate(KuudraTables.tier("INFERNAL"), s, prices, open).current(), p.rows().get(0).profit(), 0.01);
        assertTrue(p.rows().get(0).profit() > 5_000_000);
        assertEquals(KismetCalculator.afterTax(2_000, LootItem.Market.BZ, s, prices), p.rows().get(1).profit(), 0.01);
        assertFalse(p.rows().get(0).partial() || p.rows().get(1).partial());
        assertEquals(14, p.best().slot());
        assertNull(p.second());
    }

    @Test
    void aKeyThatCostsMoreLeavesTheFreeChest() {
        kuudraPrices();
        s.kuudraKeyCost.put("INFERNAL", 50_000_000.0);
        CroesusProfits p = infernal(kuudra(12, "Free Chest", "Contents", "Crimson Essence x2", "", "Cost", "FREE"), kuudra(14, "Paid Chest", INFERNAL));
        assertEquals(12, p.best().slot());
        s.countEssence = false;
        assertEquals(p, infernal(kuudra(12, "Free Chest", "Contents", "Crimson Essence x2", "", "Cost", "FREE"), kuudra(14, "Paid Chest", INFERNAL)));
    }

    @Test
    void everyKuudraDropIsRecognised() {
        for (KuudraTables.Tier tier : KuudraTables.all().values()) {
            for (List<KuudraTables.SlotItem> slot : List.of(tier.slot1(), tier.slot2())) {
                for (KuudraTables.SlotItem it : slot) {
                    if (it.tag().isEmpty()) continue;
                    String name = it.name().replaceFirst("^\\d+x ", "");
                    String line = it.tag().startsWith("ENCHANTMENT_") ? "Enchanted Book (" + (it.aliases().isEmpty() ? name : it.aliases().get(0)) + ")"
                            : it.count() > 1 ? name + " x" + it.count() : name;
                    ChestReading.ChestItem read = CroesusReader.kuudraChest("Paid Chest", List.of("Contents", line)).items().get(0);
                    assertEquals(it, KuudraCalculator.find(slot, read, s), tier.id() + " " + line);
                }
            }
        }
    }

    /** Lokaa claimed a Free Chest: "You've already opened another chest for this run!" */
    @Test
    void theOtherKuudraChestIsGoneOnceOneWasOpened() {
        kuudraPrices();
        CroesusProfits.Seen paid = kuudra(14, "Paid Chest", INFERNAL), free = kuudra(12, "Free Chest", "Contents", "Crimson Essence x2", "", "Cost", "FREE");
        CroesusProfits.Seen freeOpened = kuudra(12, "Free Chest", "Already opened!"), paidOpened = kuudra(14, "Paid Chest", "Already opened!");
        for (List<CroesusProfits.Seen> chests : List.of(List.of(freeOpened, paid), List.of(free, paidOpened))) {
            CroesusProfits p = infernal(chests.toArray(CroesusProfits.Seen[]::new));
            assertEquals(List.of(CroesusProfits.State.OPENED, CroesusProfits.State.GONE), p.rows().stream().map(CroesusProfits.Row::state).toList());
            assertEquals(0, p.rows().get(1).profit());
            assertNull(p.best());
            assertTrue(KuudraProfits.tags(chests, s).isEmpty(), "no price to wait for");
            assertNull(KuudraProfits.first(KuudraTables.tier("INFERNAL"), chests, s, prices));
        }
    }

    @Test
    void aKuudraRunsTierComesFromItsKeyOrTitle() {
        CroesusProfits.Seen free = kuudra(12, "Free Chest", "Contents", "Crimson Essence x2", "", "Cost", "FREE");
        assertEquals("INFERNAL", KuudraProfits.tier("Kuudra - Hot", List.of(free, kuudra(14, "Paid Chest", INFERNAL))).id());
        assertEquals("HOT", KuudraProfits.tier("Kuudra - Hot", List.of(free)).id());
        assertNull(KuudraProfits.tier("Kuudra's Hollow", List.of(free)));
        assertNull(CroesusReader.kuudraChest("Paid Chest", List.of("Click to open!")));
        assertNull(CroesusReader.kuudraChest("Bedrock", List.of(INFERNAL)));
    }

    @Test
    void aKuudraChestWaitsForItsPricesAndSaysWhatIsLeftOut() {
        kuudraPrices();
        s.manualPrices.remove("HOLLOW_WAND");
        List<CroesusProfits.Seen> chests = List.of(kuudra(14, "Paid Chest", INFERNAL));
        KuudraTables.Tier tier = KuudraTables.tier("INFERNAL");
        assertTrue(KuudraProfits.tags(chests, s).contains("HOLLOW_WAND"));
        CroesusProfits p = KuudraProfits.of(tier, chests, s, prices, "HOLLOW_WAND"::equals, t -> false, t -> false);
        assertEquals(CroesusProfits.State.LOADING, p.rows().get(0).state());
        assertNull(p.best());
        assertEquals(CroesusProfits.State.LOADING, KuudraProfits.of(tier, chests, s, prices, t -> false, t -> false, "KUUDRA_TEETH"::equals).rows().get(0).state());
        assertEquals(CroesusProfits.State.FAILED, KuudraProfits.of(tier, chests, s, prices, t -> false, "HOLLOW_WAND"::equals, t -> false).rows().get(0).state());
        assertTrue(infernal(chests.get(0)).rows().get(0).partial()); // nobody sells it
        kuudraPrices();
        assertTrue(infernal(kuudra(14, "Paid Chest", "Contents", "Hollow Wand", "Mystery Thing", "", "Cost", "Infernal Kuudra Key")).rows().get(0).partial());
    }
}
