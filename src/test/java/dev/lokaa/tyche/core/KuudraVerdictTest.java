package dev.lokaa.tyche.core;

import dev.lokaa.tyche.core.ChestVerdict.Answer;
import dev.lokaa.tyche.core.KuudraCalculator.Kind;
import dev.lokaa.tyche.core.KuudraCalculator.Result;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** When to reroll a Paid Chest, on prices without tax that make the sums easy to follow. */
class KuudraVerdictTest {

    private static final KuudraTables.Tier INFERNAL = KuudraTables.tier("INFERNAL");
    private final Settings s = new Settings().normalise();
    private final PriceBook prices = new PriceBook();

    /** Every rolled drop is worth 1M, apart from the two that the chests here hold. */
    @BeforeEach
    void setPrices() {
        s.bzTaxPct = 0;
        s.auctionFees = false;
        for (KuudraTables.Tier tier : KuudraTables.all().values()) {
            for (List<KuudraTables.SlotItem> slot : List.of(tier.slot1(), tier.slot2())) {
                for (KuudraTables.SlotItem it : slot) price(it.tag(), 1_000_000);
            }
        }
        price("ESSENCE_CRIMSON", 1_000);
        price("KUUDRA_TEETH", 10_000);
        price("SHARD_KRAKEN", 200_000);
        price("AURORA_BOOTS", 100_000);
        price("WHEEL_OF_FATE", 100_000);
        s.kismetManualPrice = 1_000_000.0;
        s.kuudraKeyCost.put("INFERNAL", 2_000_000.0);
        s.boosts = new DropBoosts().unreadMaxed();
        s.boosts.kuudraPetPct = 0.0;
        s.boosts.essenceOfCrimson = s.boosts.kuudrasBox = 0;
        assertNull(s.otherBoosts());
    }

    private void price(String tag, double coins) {
        s.manualPrices.put(tag, coins);
    }

    private static ChestReading.ChestItem item(String id, String name, int count) {
        return new ChestReading.ChestItem(id, name, List.of(), count);
    }

    private static ChestReading paid(int teeth, int shards, String boots, String second, String... lore) {
        List<ChestReading.ChestItem> items = new ArrayList<>(List.of(item(boots, boots, 1), item(second, second, 1),
                item(null, "Crimson Essence x2000", 1), item("KUUDRA_TEETH", "Kuudra Teeth", teeth), item("SHARD_KRAKEN", "Kraken Shard", shards)));
        return new ChestReading(ChestDetector.PAID, items, null, false, true, false, false, List.of(lore));
    }

    /** Boots and a Wheel for 100K each. */
    private static ChestReading poor() {
        return paid(3, 1, "AURORA_BOOTS", "WHEEL_OF_FATE", "Infernal Kuudra Key");
    }

    private static ChestReading free(int essence) {
        return CroesusReader.kuudraChest("Free Chest", List.of("Contents", "Crimson Essence x" + essence, "", "Cost", "FREE"));
    }

    private Result look(ChestReading chest, ChestReading free) {
        return KuudraCalculator.evaluate(INFERNAL, s, prices, chest, free);
    }

    private ChestVerdict verdict(Result r) {
        return ChestVerdict.kuudra(r, null, null, true, true);
    }

    @Test
    void aFreshChestHoldsTheAverageOfWhatARerollRollsAgain() {
        Result low = look(poor(), null), high = look(paid(4, 2, "AURORA_BOOTS", "WHEEL_OF_FATE"), null);
        assertEquals(2_000_000 + 30_000 + 200_000, low.guaranteed(), 1e-6);
        assertEquals(2_000_000 + 40_000 + 400_000, high.guaranteed(), 1e-6);
        assertEquals(2_000_000 + 35_000 + 300_000, low.freshGuaranteed(), 1e-6);
        assertEquals(low.freshGuaranteed(), high.freshGuaranteed(), 1e-6);
        assertEquals(low.rerollEv(), high.rerollEv(), 1e-6, "what this chest holds says nothing about a fresh one");
        assertEquals(low.current() + 210_000, high.current(), 1e-6);
        assertEquals(low.delta() - 210_000, high.delta(), 1e-6);
    }

    /** A Wheel of Fate turned the Kraken Shard into another one, so this chest has none, and a fresh one still does. */
    @Test
    void aShardFromAWheelTakesThePlaceOfTheKrakenShard() {
        price("SHARD_TAURUS", 900_000);
        List<ChestReading.ChestItem> items = new ArrayList<>(poor().items());
        items.set(4, item("ATTRIBUTE_SHARD", "Taurus Shard", 1));
        Result before = look(poor(), null), after = look(new ChestReading(ChestDetector.PAID, items, null, false, true, false, false, poor().openLore()), null);
        assertEquals(before.current() - 200_000 + 900_000, after.current(), 1e-6);
        assertEquals(before.freshGuaranteed(), after.freshGuaranteed(), 1e-6);
        assertEquals(before.rerollEv(), after.rerollEv(), 1e-6);
        assertEquals(before.guaranteedShown(), after.guaranteedShown(), "Nothing of it is from the table");
    }

    /** With the pet bonus already in the number, a fresh chest has it as well. */
    @Test
    void theEssenceIsTheSameInEveryChest() {
        List<ChestReading.ChestItem> items = new ArrayList<>(poor().items());
        items.set(2, item(null, "Crimson Essence x2400", 1));
        Result r = look(new ChestReading(ChestDetector.PAID, items, null, false, true, false, false, List.of()), null);
        assertEquals(r.guaranteed() + 5_000 + 100_000, r.freshGuaranteed(), 1e-6);
    }

    /** The wiki says nothing about the guaranteed drops of the other tiers, so theirs are the chest's own. */
    @Test
    void withoutAnAverageAFreshChestHoldsWhatThisOneDoes() {
        Result r = KuudraCalculator.evaluate(KuudraTables.tier("FIERY"), s, prices, poor(), null);
        assertEquals(r.guaranteed(), r.freshGuaranteed(), 1e-6);
    }

    /** Lokaa's Hot chest of 30 December 2026 showed 250 Crimson Essence, and gave 339. */
    @Test
    void theEssenceBonusCountsOnEveryTier() {
        s.boosts.kuudraPetPct = 20.0;
        s.boosts.essenceOfCrimson = 10;
        double times = s.lootBoosts().crimsonEssence();
        assertTrue(times > 1.2);
        for (KuudraTables.Tier tier : KuudraTables.all().values()) {
            ChestReading chest = new ChestReading(ChestDetector.PAID, List.of(item("AURORA_BOOTS", "Aurora Boots", 1),
                    item("WHEEL_OF_FATE", "Wheel of Fate", 1), item(null, "Crimson Essence x250", 1),
                    item("KUUDRA_TEETH", "Kuudra Teeth", 1), item("SHARD_KRAKEN", "Kraken Shard", 1)),
                    null, false, true, false, false, List.of());
            Result r = KuudraCalculator.evaluate(tier, s, prices, chest, null);
            assertEquals(250_000 * times + 10_000 + 200_000, r.guaranteed(), 1e-6, tier.id());
            assertTrue(KuudraCalculator.paid(tier, s, prices, chest).stream()
                    .anyMatch(a -> KuudraCalculator.CRIMSON_ESSENCE.equals(a.tag()) && Math.abs(a.count() - 250 * times) < 1e-6), tier.id());
        }
    }

    /** Fiery can roll 500 Crimson Essence, and Infernal 5 teeth. A shard that both slots can roll would then have been taken for something extra. */
    @Test
    void aLoneStackOfEssenceOrTeethIsTheGuaranteedOne() {
        KuudraTables.Tier fiery = KuudraTables.tier("FIERY");
        List<ChestReading.ChestItem> items = new ArrayList<>(List.of(item("AURORA_BOOTS", "Aurora Boots", 1), item("ATTRIBUTE_SHARD", "Magma Slug Shard", 1),
                item(null, "Crimson Essence x500", 1), item("KUUDRA_TEETH", "Kuudra Teeth", 3)));
        Result r = KuudraCalculator.evaluate(fiery, s, prices, new ChestReading(ChestDetector.PAID, items, null, false, true, false, false, List.of()));
        assertEquals("SHARD_MAGMA_SLUG", r.slot2().item().tag());
        assertEquals(List.of(), r.extras());
        assertEquals(500_000 + 30_000, r.guaranteed(), 1e-6);
        items.add(item(null, "Crimson Essence x400", 1));
        items.remove(1);
        r = KuudraCalculator.evaluate(fiery, s, prices, new ChestReading(ChestDetector.PAID, items, null, false, true, false, false, List.of()));
        assertEquals("ESSENCE_CRIMSON", r.slot2().item().tag());
        assertEquals(400_000 + 30_000, r.guaranteed(), 1e-6);
        // 4 teeth and the one that Kuudra's Box can add.
        assertEquals("WHEEL_OF_FATE", look(paid(5, 1, "AURORA_BOOTS", "WHEEL_OF_FATE"), null).slot2().item().tag());
    }

    @Test
    void aGuaranteedDropWithoutAPriceCountsOnNeitherSide() {
        s.manualPrices.remove("SHARD_KRAKEN");
        Result r = look(poor(), null);
        assertEquals(5_000, r.freshGuaranteed() - r.guaranteed(), 1e-6);
    }

    @Test
    void theFreeChestIsWhatARerollHasToBeat() {
        Result none = look(poor(), free(0)), usual = look(poor(), free(200)), rich = look(poor(), free(1_000));
        assertEquals(430_000, none.current(), 1e-6);
        assertEquals(0, none.free());
        assertEquals(none.delta(), usual.delta(), 1, "this chest makes more than 200K anyway");
        assertEquals(1_000_000, rich.free(), 1e-6);
        assertEquals(rich.after() - 1_000_000, rich.delta(), 1e-6);
        // Whatever comes out of the reroll, the Free Chest is still there.
        assertTrue(rich.rerollEv() >= none.rerollEv());
        assertEquals(usual, look(poor(), null), "the usual 200 count when it wasn't seen");
        ChestReading opened = new ChestReading("Free Chest", free(1_000).items(), null, false, false, false, true, List.of());
        assertTrue(opened.alreadyOpened());
        assertEquals(0, look(poor(), opened).free());
    }

    @Test
    void aRichEnoughFreeChestTurnsTheVerdictAndTheGoldChest() {
        s.kismetManualPrice = 1_400_000.0;
        Result usual = look(poor(), free(200)), rich = look(poor(), free(1_500));
        assertEquals(Answer.KISMET, verdict(usual).answer());
        assertEquals(Answer.DONT_KISMET, verdict(rich).answer());
        assertNotNull(first(poor(), free(200)));
        assertNull(first(poor(), free(1_500)));
        assertEquals(usual.delta(), first(poor(), free(200)).delta(), 1e-6);
        assertNull(first(poor(), CroesusReader.kuudraChest("Free Chest", List.of("Contents", "Mystery Thing", "", "Cost", "FREE"))),
                "that could be worth more than the reroll");
    }

    @Test
    void openIsForAPaidChestThatBeatsTheFreeOne() {
        s.kismetManualPrice = 1e12;
        Result usual = look(poor(), free(200)), rich = look(poor(), free(1_500));
        assertTrue(usual.current() > usual.free() && rich.current() > 0 && rich.current() < rich.free());
        assertEquals("OPEN", verdict(usual).headline());
        assertTrue(verdict(usual).firm());
        assertEquals(Answer.DONT_KISMET, verdict(rich).answer(), "the Free Chest makes more");
        assertEquals(Answer.DONT_KISMET, ChestVerdict.kuudra(usual, null, null, true, false).answer(), "prices are missing");
        assertEquals(Answer.DONT_KISMET, ChestVerdict.kuudra(usual, null, "Chest already opened.", true, true).answer());
        assertEquals(Answer.DONT_KISMET, verdict(look(poor(), CroesusReader.kuudraChest("Free Chest", List.of("Contents", "Mystery Thing", "", "Cost", "FREE")))).answer(),
                "that could be worth more");
        s.kuudraKeyCost.put("INFERNAL", 1e9);
        assertEquals(Answer.DONT_KISMET, verdict(look(poor(), free(0))).answer(), "it loses coins");
    }

    private RunChests.First first(ChestReading... run) {
        List<CroesusProfits.Seen> seen = new ArrayList<>();
        for (ChestReading c : run) seen.add(new CroesusProfits.Seen(seen.size(), c));
        return KuudraProfits.first(INFERNAL, seen, s, prices);
    }

    @Test
    void nothingIsSaidOnATierNobodyNamed() {
        ChestReading silent = paid(3, 1, "AURORA_BOOTS", "WHEEL_OF_FATE");
        KuudraCalculator.TierPick pick = KuudraCalculator.pickTier(silent, null, "INFERNAL");
        assertTrue(pick.guessed());
        ChestVerdict v = ChestVerdict.kuudra(look(silent, null), null, null, !pick.guessed(), true);
        assertEquals(Answer.NONE, v.answer());
        assertEquals(ChestVerdict.NO_TIER, v.note());
        assertFalse(v.firm(), "so no reroll is blocked");
        // It can't be rerolled on any tier.
        assertEquals(Answer.DONT_KISMET, ChestVerdict.kuudra(look(silent, null), null, "Already rerolled once.", false, true).answer());
    }

    @Test
    void aTierSetByHandOnlyCountsWhereTheChestIsSilent() {
        KuudraCalculator.TierPick own = KuudraCalculator.pickTier(poor(), "BASIC", "HOT"),
                forced = KuudraCalculator.pickTier(paid(3, 1, "AURORA_BOOTS", "WHEEL_OF_FATE"), "BASIC", "HOT");
        assertEquals("INFERNAL", own.tier().id());
        assertFalse(own.forced());
        assertEquals("BASIC", forced.tier().id());
        assertTrue(forced.forced() && !forced.guessed());
    }

    /** Moves the Kismet's price so that a reroll gains just this. */
    private Result gaining(double coins) {
        Result r = look(poor(), null);
        s.kismetManualPrice += r.delta() - coins;
        r = look(poor(), null);
        assertEquals(coins, r.delta(), 1e-3);
        return r;
    }

    @Test
    void aRerollHasToGainMoreThanTheMargin() {
        double margin = KuudraCalculator.MARGIN * gaining(0).kismet();
        for (double little : new double[]{0.9 * margin, 0, -0.9 * margin}) {
            Result r = gaining(little);
            ChestVerdict v = verdict(r);
            assertEquals(Answer.OPEN, v.answer());
            assertTrue(v.firm() && v.note() == null, "like any other chest to keep");
            assertTrue(r.current() > r.rerollUnder(), "The limit says the same");
            assertNull(first(poor(), free(200)), "no gold chest either");
        }
        Result r = gaining(1.1 * margin);
        assertTrue(verdict(r).kismet() && r.current() < r.rerollUnder());
        assertNotNull(first(poor(), free(200)));
    }

    /** Loot without a price can only make the chest better, so it speaks against a KISMET alone. */
    @Test
    void aVerdictMindsWhatIsNotKnown() {
        ChestReading dye = paid(3, 1, "AURORA_BOOTS", "WHEEL_OF_FATE", "Infernal Kuudra Key");
        List<ChestReading.ChestItem> items = new ArrayList<>(dye.items());
        items.add(item("TENTACLE_DYE", "Tentacle Dye", 1));
        dye = new ChestReading(ChestDetector.PAID, items, null, false, true, false, false, List.of());
        gaining(200_000);
        assertEquals(Answer.NONE, verdict(look(dye, null)).answer());
        gaining(1_000);
        assertEquals(Answer.DONT_KISMET, verdict(look(dye, null)).answer());
    }

    @Test
    void unreadBoostsThatMakeItWorthwhileGetANote() {
        s.boosts.kuudraPetPct = null;
        s.kuudraKeyCost.put("INFERNAL", 3_500_000.0);
        Result little = gaining(1_000), maxed = look(poor(), null, s.otherBoosts());
        assertEquals(Kind.KISMET, maxed.kind(), "" + maxed.delta());
        ChestVerdict v = ChestVerdict.kuudra(little, maxed, null, true, true);
        assertEquals(Answer.DONT_KISMET, v.answer());
        assertFalse(v.firm());
        assertTrue(v.note().startsWith("With every loot boost: KISMET, +"), v.note());
    }

    private Result look(ChestReading chest, ChestReading free, Settings with) {
        return KuudraCalculator.evaluate(INFERNAL, with, prices, chest, free);
    }

    @Test
    void theMandibleCountsOnlyOnceUnlocked() {
        price("KUUDRA_MANDIBLE", 20_000_000);
        assertFalse(s.kuudraMandible, "locked is the careful guess: it can only make a reroll look too bad");
        Result locked = look(poor(), null);
        s.kuudraMandible = true;
        Result unlocked = look(poor(), null);
        assertEquals(locked.current(), unlocked.current(), 1e-6);
        // 1.6% of 20M, in place of the million that the others are worth.
        assertEquals(0.016 * 19_000_000, unlocked.rerollEv() - locked.rerollEv(), 0.0002 * 19_000_000);
        s.kuudraMandible = false;
        ChestReading held = paid(3, 1, "AURORA_BOOTS", "KUUDRA_MANDIBLE");
        assertTrue(look(held, null).tier().hasMandible(), "a chest that holds one proves it");
        assertEquals(20_000_000, look(held, null).slot2().value(), 1e-6);
        ChestReading listed = CroesusReader.kuudraChest("Paid Chest", List.of("Contents", "Aurora Boots", "Kuudra Mandible", "", "Cost", "Infernal Kuudra Key"));
        assertTrue(look(listed, null).tier().hasMandible());
    }

    private void salvage(Integer forges) {
        s.manualPrices.keySet().removeIf(KuudraSalvage::isArmor);
        s.kuudraArmour = Settings.KuudraArmour.SALVAGE;
        s.boosts.cooledForges = forges;
    }

    private static ChestReading boots(int stars) {
        List<ChestReading.ChestItem> items = new ArrayList<>(poor().items());
        items.set(0, new ChestReading.ChestItem("AURORA_BOOTS", "Aurora Boots", List.of(), 1, stars));
        return new ChestReading(ChestDetector.PAID, items, null, false, true, false, false, List.of("Infernal Kuudra Key"));
    }

    /** This chest's piece with its stars, and in a fresh Infernal chest every piece with 6, like one here that shows none. */
    @Test
    void salvagedArmorCountsInThisChestAndInAFreshOne() {
        salvage(5);
        for (KuudraTables.SlotItem it : INFERNAL.slot1()) {
            if (KuudraSalvage.isArmor(it.tag())) prices.put(it.tag(), new PriceBook.Entry(1_000_000, 0, 0, LootItem.Market.AH, "Live", System.currentTimeMillis()));
        }
        double share = INFERNAL.slot1().stream().filter(it -> KuudraSalvage.isArmor(it.tag())).mapToDouble(KuudraTables.SlotItem::chance).sum();
        assertEquals(0.592, share, 0.001);
        Result plain = look(boots(0), null), starred = look(boots(7), null), pearls = look(boots(10), null);
        assertEquals(138_000, look(boots(1), null).slot1().value(), 1e-6);
        s.kuudraArmour = Settings.KuudraArmour.SELL;
        Result sold = look(boots(7), null);
        assertEquals(272_000, plain.slot1().value(), 1e-6);
        assertEquals(308_000, starred.slot1().value(), 1e-6);
        assertEquals(452_000 + 4 * 1_000_000, pearls.slot1().value(), 1e-6, "and the pearls of the last three stars");
        assertEquals(1_000_000, sold.slot1().value(), 1e-6);
        assertEquals(sold.current() - 692_000, starred.current(), 1e-6);
        assertEquals(plain.rerollEv(), pearls.rerollEv(), 1e-6, "what this chest holds says nothing about a fresh one");
        // Every fresh chest here is worth taking either way, so the average falls by exactly what its armor loses.
        assertEquals(share * 728_000, sold.rerollEv() - plain.rerollEv(), 1e-3);
        assertEquals(List.of(), starred.unknown());
    }

    /** Nobody has counted the stars of the other tiers' drops, so there a fresh piece has none. */
    @Test
    void onlyInfernalIsKnownToStarItsDrops() {
        double[] seen = {6, 6, 7, 6, 7, 5, 5, 5, 6, 5, 7};
        assertEquals(KuudraSalvage.usualStars(INFERNAL), Math.round(java.util.Arrays.stream(seen).average().orElseThrow()));
        for (int forges = 0; forges <= 5; forges++) {
            assertEquals(KuudraSalvage.essence(6, forges), (KuudraSalvage.essence(5, forges) + KuudraSalvage.essence(6, forges) + KuudraSalvage.essence(7, forges)) / 3.0, 2);
        }
        for (KuudraTables.Tier t : KuudraTables.all().values()) if (t != INFERNAL) assertEquals(0, KuudraSalvage.usualStars(t), t.id());
        salvage(5);
        Result fiery = KuudraCalculator.evaluate(KuudraTables.tier("FIERY"), s, prices, boots(0), null);
        assertEquals(120_000, fiery.slot1().value(), 1e-6);
    }

    /** Only the essence's price is needed for it, so nothing waits for auctions of pieces that won't be sold. */
    @Test
    void salvagedArmorNeedsNoAuctionPrice() {
        salvage(5);
        s.manualPrices.put("TERROR_BOOTS", 3_000_000.0);
        assertEquals(List.of("TERROR_BOOTS"), KuudraCalculator.tags(INFERNAL, LootItem.Market.AH, s).stream().filter(KuudraSalvage::isArmor).toList(), "a price of the player's own stands");
        for (KuudraTables.Tier t : KuudraTables.all().values()) assertTrue(KuudraCalculator.tags(t, LootItem.Market.BZ, s).contains("ESSENCE_CRIMSON"), t.id());
        assertEquals(List.of(), look(boots(7), null).unknown());
        List<CroesusProfits.Seen> run = List.of(new CroesusProfits.Seen(14, boots(10)));
        assertTrue(KuudraProfits.tags(run, s).containsAll(List.of("ESSENCE_CRIMSON", "HEAVY_PEARL")) && !KuudraProfits.tags(run, s).contains("AURORA_BOOTS"));
        s.manualPrices.remove("ESSENCE_CRIMSON");
        assertEquals(List.of("Aurora Boots", "Crimson Essence x2000"), look(boots(7), null).unknown());
        s.kuudraArmour = Settings.KuudraArmour.SELL;
        assertEquals(20, KuudraCalculator.tags(INFERNAL, LootItem.Market.AH, s).stream().filter(KuudraSalvage::isArmor).count());
        assertTrue(KuudraProfits.tags(run, s).contains("AURORA_BOOTS"));
    }

    /** At Croesus the stars come from the piece's name. A piece in the Free Chest, or a second one in the Paid Chest, counts the same way. */
    @Test
    void salvagedArmorCountsWhereverItIs() {
        salvage(5);
        ChestReading listed = CroesusReader.kuudraChest("Paid Chest", List.of("Contents", "Aurora Boots ✪✪✪✪", "Wheel of Fate", "Crimson Essence x2000", "Kuudra Teeth x3", "Kraken Shard", "",
                "Cost", "Infernal Kuudra Key"));
        assertEquals(210_000, look(listed, null).slot1().value(), 1e-6);
        CroesusProfits p = KuudraProfits.of(INFERNAL, List.of(new CroesusProfits.Seen(14, listed)), s, prices, t -> false, t -> false, t -> false);
        assertEquals(look(boots(4), null).current(), p.rows().getFirst().profit(), 1e-6);
        assertFalse(p.rows().getFirst().partial());
        ChestReading free = new ChestReading("Free Chest", List.of(new ChestReading.ChestItem("TERROR_BOOTS", "Terror Boots", List.of(), 1, 1)), 0.0, false, false, false, false, List.of("Cost", "FREE"));
        assertEquals(138_000, look(poor(), free).free(), 1e-6);
        List<ChestReading.ChestItem> two = new ArrayList<>(boots(0).items());
        two.add(new ChestReading.ChestItem("HOLLOW_BOOTS", "Hollow Boots", List.of(), 1, 7));
        Result r = look(new ChestReading(ChestDetector.PAID, two, null, false, true, false, false, List.of("Infernal Kuudra Key")), null);
        assertEquals(look(boots(0), null).current() + 308_000, r.current(), 1e-6);
        assertEquals("Hollow Boots (salvaged)", r.extras().getFirst().name());
        List<String> lines = Breakdown.kuudra(new KuudraCalculator.TierPick(INFERNAL, "from the key"), r, true, false, s, prices).stream().map(Breakdown.Row::toString).toList();
        assertTrue(lines.stream().anyMatch(l -> l.endsWith("Boots (salvaged): 272.0K (your price)")), "" + lines);
    }

    /** A verdict that hangs on the perk's level says so, and holds nothing back. */
    @Test
    void anUnreadPerkCanTurnTheVerdict() {
        salvage(0);
        assertNull(s.otherBoosts());
        salvage(null);
        assertTrue(s.boostsRead() && s.forgesUnread());
        price("ESSENCE_CRIMSON", 100_000);
        s.kuudraKeyCost.put("INFERNAL", 150_000_000.0);
        ChestReading wheel = paid(3, 1, "ANANKE_FEATHER", "WHEEL_OF_FATE", "Infernal Kuudra Key");
        Result none = look(wheel, free(0));
        s.kismetManualPrice += none.delta() - 1_000;
        none = look(wheel, free(0));
        Result maxed = look(wheel, free(0), s.otherBoosts());
        // 45 more essence, 272 for 227, from the piece that 59% of fresh chests have.
        assertEquals(0.592 * 45 * 100_000, maxed.rerollEv() - none.rerollEv(), 0.001 * 45 * 100_000);
        assertEquals(Kind.KISMET, maxed.kind());
        ChestVerdict v = ChestVerdict.kuudra(none, maxed, null, true, true, ChestVerdict.SET_FORGES);
        assertEquals(Answer.DONT_KISMET, v.answer());
        assertFalse(v.firm());
        assertTrue(v.note().endsWith(". Read Cooled Forges: /tyche setup"), v.note());
        s.kuudraArmour = Settings.KuudraArmour.SELL;
        assertNull(s.otherBoosts(), "it changes nothing for a piece that is sold");
    }

    private static VincentDyes thisYear(String three) {
        return new VincentDyes(VincentDyes.yearAt(System.currentTimeMillis()), Map.of(three, 3, "Pelt", 2, "Bone", 2));
    }

    /** Off until the player turns it on. Then a fresh chest has it at its own small odds, whatever else is in it. */
    @Test
    void theTentacleDyeCountsOnlyIfWanted() {
        s.vincent = thisYear("Dung");
        s.boosts.fourLeafClover = s.boosts.bucketOfDye = false;
        s.boosts.miracleChance = 0;
        Result off = look(poor(), null);
        assertFalse(s.countTentacleDye);
        assertFalse(KuudraCalculator.tags(off.tier(), LootItem.Market.AH, s).contains("TENTACLE_DYE"), "so its price isn't waited for either");
        s.countTentacleDye = true;
        assertTrue(KuudraCalculator.tags(look(poor(), null).tier(), LootItem.Market.AH, s).contains("TENTACLE_DYE"));
        assertEquals(off.rerollEv(), look(poor(), null).rerollEv(), 1e-6, "without a price it counts for nothing");
        price("TENTACLE_DYE", 800_000_000);
        assertEquals(80_000, look(poor(), null).rerollEv() - off.rerollEv(), 1e-3);
        assertEquals(off.current(), look(poor(), null).current(), 1e-6);
        s.vincent = thisYear("Tentacle");
        assertEquals(240_000, look(poor(), null).rerollEv() - off.rerollEv(), 1e-3);
        s.boosts.fourLeafClover = true;
        assertEquals(249_600, look(poor(), null).rerollEv() - off.rerollEv(), 1e-3);

        // With a Free Chest that beats every other Paid Chest, only what the dye makes above it counts.
        ChestReading free = free(10_000);
        s.countTentacleDye = false;
        double without = look(poor(), free).rerollEv();
        s.countTentacleDye = true;
        double gained = look(poor(), free).rerollEv() - without;
        assertTrue(gained > 0.95 * 249_600 && gained < 249_600, "" + gained);
    }

    @Test
    void everyTierHasTheGamesOwnOdds() {
        double[] oneIn = {50_000, 40_000, 30_000, 20_000, 10_000};
        int i = 0;
        for (KuudraTables.Tier tier : KuudraTables.all().values()) {
            assertEquals(1, tier.dyes().size());
            assertEquals(1 / oneIn[i++], tier.dyes().getFirst().chance(), 1e-12, tier.id());
        }
    }

    /** One that is really there counts in full, on or off, and doesn't stand in for a rolled drop that is missing. */
    @Test
    void aTentacleDyeInTheChestAlwaysCounts() {
        price("TENTACLE_DYE", 800_000_000);
        for (boolean on : new boolean[]{false, true}) {
            s.countTentacleDye = on;
            Result plain = look(poor(), null);
            List<ChestReading.ChestItem> items = new ArrayList<>(poor().items());
            items.add(item("TENTACLE_DYE", "Tentacle Dye", 1));
            Result r = look(new ChestReading(ChestDetector.PAID, items, null, false, true, false, false, List.of()), null);
            assertEquals(800_000_000, r.current() - plain.current(), 1e-3);
            assertEquals(plain.rerollEv(), r.rerollEv(), 1e-6);
            assertEquals(List.of(), r.unknown());
            assertTrue(!verdict(r).kismet() && verdict(r).firm());
            items.removeIf(it -> it.name().equals("WHEEL_OF_FATE"));
            r = look(new ChestReading(ChestDetector.PAID, items, null, false, true, false, false, List.of()), null);
            assertEquals(List.of("a rolled drop"), r.unknown());
        }
        // Croesus lists it by its name.
        ChestReading listed = CroesusReader.kuudraChest("Paid Chest", List.of("Contents", "Aurora Boots", "Tentacle Dye", "", "Cost", "Infernal Kuudra Key"));
        assertTrue(listed.items().stream().anyMatch(it -> "TENTACLE_DYE".equals(it.skyblockId())), "" + listed.items());
    }

    /** The limit is about the profit. With the key on top it is what bots call the chest's value. */
    @Test
    void aChestAtTheLimitGainsTheMargin() {
        Result r = look(poor(), null);
        assertTrue(r.kismetPays());
        assertEquals(r.after() - KuudraCalculator.MARGIN * r.kismet(), r.rerollUnder(), 1e-6);
        price("AURORA_BOOTS", 100_000 + r.rerollUnder() - r.current());
        Result at = look(poor(), null);
        // The boots are worth more in a fresh chest as well now, by their chance.
        assertEquals(at.after() - at.current(), at.delta(), 1e-6);
        assertEquals(KuudraCalculator.MARGIN * r.kismet() + 0.0296 * (r.rerollUnder() - r.current()), at.delta(), 0.0003 * r.rerollUnder());
        s.kismetManualPrice = 50_000_000.0;
        Result dear = look(poor(), null);
        assertFalse(dear.kismetPays());
        assertEquals(dear.rerollEv(), dear.rerollUnder());
        assertEquals(Kind.KEEP, dear.kind());
    }

    /** Every slot is one draw, so its chances add up to 1, and what a chest always has is no draw at all. */
    @Test
    void everySlotIsAWholeDraw() {
        for (KuudraTables.Tier tier : KuudraTables.all().values()) {
            for (KuudraTables.Tier t : List.of(tier, tier.withoutMandible())) {
                for (List<KuudraTables.SlotItem> slot : List.of(t.slot1(), t.slot2())) {
                    assertEquals(1, slot.stream().mapToDouble(KuudraTables.SlotItem::chance).sum(), 1e-12, t.id());
                    for (KuudraTables.SlotItem it : slot) assertTrue(it.chance() > 0 && it.chance() < 1, t.id() + " " + it.name());
                    assertTrue(slot.stream().noneMatch(it -> it.tag().equals("SHARD_KRAKEN")), t.id());
                }
            }
        }
    }

    /**
     * By hand: two drops for each slot, at 25% and 75% and at 40% and 60%, 500K of guaranteed loot, a key for 1M and a Free Chest with 100K.
     * The four pairs make 2.5M, 1.5M, 1.5M and 0.5M. With a key for 2M the last one loses 0.5M, and you take the Free Chest instead.
     */
    @Test
    void aFreshChestMatchesTheCalculationByHand() {
        price("A", 2_000_000);
        price("B", 1_000_000);
        price("C", 1_000_000);
        price("D", 0);
        price("ESSENCE_CRIMSON", 1_000);
        s.kuudraKeyCost.put("INFERNAL", 1_000_000.0);
        KuudraTables.Tier tier = new KuudraTables.Tier("INFERNAL", "Infernal", List.of(slot("A", 0.25), slot("B", 0.75)), List.of(slot("C", 0.4), slot("D", 0.6)),
                List.of(), List.of(new KuudraTables.Guaranteed("ESSENCE_CRIMSON", 500, 0)), INFERNAL.key(), 100);
        ChestReading chest = new ChestReading(ChestDetector.PAID, List.of(item("B", "B", 1), item("D", "D", 1), item(null, "Crimson Essence x500", 1)),
                null, false, true, false, false, List.of());
        Result r = KuudraCalculator.evaluate(tier, s, prices, chest, null);
        assertEquals(0.1 * 2_500_000 + 0.15 * 1_500_000 + 0.3 * 1_500_000 + 0.45 * 500_000, r.rerollEv(), 1e-6);
        assertEquals(500_000, r.current(), 1e-6);
        // The Kismet comes off once, and what you give up is this chest or the Free Chest, not both.
        assertEquals(r.rerollEv() - 1_000_000 - 500_000, r.delta(), 1e-6);
        s.kuudraKeyCost.put("INFERNAL", 2_000_000.0);
        r = KuudraCalculator.evaluate(tier, s, prices, chest, null);
        assertEquals(0.1 * 1_500_000 + 0.15 * 500_000 + 0.3 * 500_000 + 0.45 * 100_000, r.rerollEv(), 1e-6);
        assertEquals(r.rerollEv() - 1_000_000 - 100_000, r.delta(), 1e-6);
    }

    private static KuudraTables.SlotItem slot(String id, double chance) {
        return new KuudraTables.SlotItem(id, id, LootItem.Market.BZ, chance, 1, 0, List.of());
    }

    /** It counts on neither side, but a chest whose worth isn't known never gets KISMET. */
    @Test
    void aGuaranteedDropWithoutAPriceIsNamed() {
        s.manualPrices.remove("SHARD_KRAKEN");
        assertEquals(List.of("Kraken Shard"), look(poor(), null).unknown());
    }

    /** Only Infernal's table lists them, and a price that isn't checked yet must hold the verdict back on every tier. */
    @Test
    void guaranteedDropsAreNamedOnEveryTier() {
        Set<String> all = Set.of("ESSENCE_CRIMSON", "KUUDRA_TEETH", "SHARD_KRAKEN");
        for (KuudraTables.Tier tier : KuudraTables.all().values()) {
            assertEquals(all, KuudraCalculator.guaranteedTags(tier, paid(3, 1, "AURORA_BOOTS", "WHEEL_OF_FATE")), tier.id());
        }
    }
}
