package dev.lokaa.tyche.core;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** When a verdict no longer hangs on the prices still on their way. */
class PriceRangeTest {

    private static final Settings S = new Settings().normalise(), SALVAGED = new Settings().normalise();

    static {
        SALVAGED.kuudraArmour = Settings.KuudraArmour.SALVAGE;
    }

    private static ChestReading chest(String title, String... ids) {
        return new ChestReading(title, Stream.of(ids).map(id -> new ChestReading.ChestItem(id, "", List.of(), 1)).toList(),
                null, false, true, false, false, List.of());
    }

    private static void put(PriceBook book, String tag, LootItem.Market market, double price) {
        book.put(tag, new PriceBook.Entry(price, price, 0, market, "Live", System.currentTimeMillis()));
    }

    private static PriceBook book() {
        PriceBook book = new PriceBook();
        book.setKismet(new PriceBook.KismetPrice(1_460_000, 1_400_000, 0));
        return book;
    }

    @Test
    void aPriceThatCannotTurnTheVerdictIsNotWaitedFor() {
        LootTables.Floor m7 = LootTables.floor("M7");
        ChestReading cheap = chest(m7.chestName(), "WITHER_BOOTS");
        PriceBook book = book();
        put(book, "WITHER_BOOTS", LootItem.Market.AH, 400_000);
        put(book, "NECRON_HANDLE", LootItem.Market.AH, 4_000_000_000.0);
        put(book, "RECOMBOBULATOR_3000", LootItem.Market.BZ, 10_600_000);
        RunChests run = new RunChests();
        assertEquals(KismetCalculator.Kind.KISMET, run.judge(m7, cheap, S, book).verdict().kind());
        // More loot only makes a fresh chest better, and the Recombobulator isn't what it hangs on.
        assertTrue(run.settled(m7, cheap, S, new PriceRange(book, Map.of("SHADOW_WARP_SCROLL", Double.POSITIVE_INFINITY, "RECOMBOBULATOR_3000", 10_600_000.0))));
        // One overpriced Handle does all of it.
        assertFalse(run.settled(m7, cheap, S, new PriceRange(book, Map.of("NECRON_HANDLE", 4_000_000_000.0))));

        ChestReading rich = chest(m7.chestName(), "RECOMBOBULATOR_3000");
        put(book, "NECRON_HANDLE", LootItem.Market.AH, 400_000_000);
        assertEquals(KismetCalculator.Kind.DONT_KISMET, run.judge(m7, rich, S, book).verdict().kind());
        assertTrue(run.settled(m7, rich, S, new PriceRange(book, Map.of("WITHER_CLOAK", 9_000_000.0))));
        assertFalse(run.settled(m7, rich, S, new PriceRange(book, Map.of("WITHER_CLOAK", Double.POSITIVE_INFINITY))), "Nothing is known of it");
    }

    /** The first M7 chest at Croesus is judged against the run's others, each with a table of its own. */
    @Test
    void whichChestToRerollFirstNeverChangesOnceItIsSettled() {
        Random random = new Random(64);
        List<LootTables.Floor> floors = Stream.of("Bedrock", "Obsidian", "Emerald").map(chest -> LootTables.chest("M7", chest)).toList();
        int settled = 0, open = 0, some = 0;
        for (int round = 0; round < 80; round++) {
            PriceBook book = book();
            put(book, RunChests.KEY, LootItem.Market.BZ, 300_000);
            Map<String, Double> most = new HashMap<>();
            for (LootTables.Floor f : floors) {
                for (LootItem it : f.items()) if (it.rngEligible()) put(book, it.tag(), LootItem.Market.BZ, Math.pow(10, 4 + 3.3 * random.nextDouble()));
            }
            RunChests run = new RunChests();
            List<String> own = new ArrayList<>();
            for (LootTables.Floor f : floors) {
                List<LootItem> drops = f.items().stream().filter(LootItem::rngEligible).toList();
                String tag = drops.get(random.nextInt(drops.size())).tag();
                own.add(tag);
                run.list(f, chest(f.chestName(), tag));
            }
            for (String tag : book.all().keySet()) {
                if (!own.contains(tag) && !tag.equals(RunChests.KEY) && random.nextInt(6) == 0) most.put(tag, book.get(tag).sellOffer() * (random.nextBoolean() ? 1 : 2));
            }
            LootTables.Floor first = floors.get(0);
            ChestReading chest = chest(first.chestName(), own.get(0));
            PriceRange range = new PriceRange(book, most);
            assertEquals(run.settled(null, null, S, range) && run.judge(first, chest, S, range.least()).verdict().kind()
                    == run.judge(first, chest, S, range.most()).verdict().kind(), run.settled(first, chest, S, range));
            if (!run.settled(first, chest, S, range)) {
                open++;
                continue;
            }
            settled++;
            String before = null;
            for (int i = 0; i < 10; i++) {
                PriceBook now = book();
                book.all().forEach((tag, e) -> put(now, tag, e.market(), most.containsKey(tag) ? most.get(tag) * random.nextDouble() : e.sellOffer()));
                RunChests.First best = run.first(S, now);
                String says = run.judge(first, chest, S, now).verdict().kind() + " " + (best == null ? null : best.chest());
                if (i == 0 && best != null) some++;
                if (before == null) before = says;
                assertEquals(before, says, "Round " + round);
            }
        }
        assertTrue(settled >= 15 && open >= 15 && some >= 8, settled + " settled, " + open + " open, " + some + " with one to reroll");
    }

    /** Whatever the missing prices turn out to be, a settled verdict has to be the final one. */
    @Test
    void aSettledVerdictNeverChanges() {
        Random random = new Random(20261228);
        int settled = 0, open = 0;
        for (int round = 0; round < 60; round++) {
            boolean kuudra = round % 3 == 0;
            LootTables.Floor floor = LootTables.floor(round % 3 == 1 ? "M7" : "F5");
            KuudraTables.Tier tier = KuudraTables.tier("INFERNAL");
            Settings s = kuudra && round % 2 == 0 ? SALVAGED : S;
            List<String> tags = new ArrayList<>();
            if (kuudra) for (LootItem.Market m : List.of(LootItem.Market.AH, LootItem.Market.BZ)) tags.addAll(KuudraCalculator.tags(tier, m, s));
            else for (LootItem it : floor.items()) if (it.rngEligible()) tags.add(it.tag());
            PriceBook book = book();
            for (String tag : tags) put(book, tag, random.nextBoolean() ? LootItem.Market.AH : LootItem.Market.BZ, Math.pow(10, 3 + 4 * random.nextDouble()));
            String own = tags.get(random.nextInt(tags.size()));
            ChestReading chest = chest(kuudra ? "Paid Chest" : floor.chestName(), own);
            Map<String, Double> most = new HashMap<>();
            for (String tag : tags) {
                if (!tag.equals(own) && random.nextInt(3) == 0) most.put(tag, book.get(tag).sellOffer() * (random.nextBoolean() ? 1 : 3));
            }
            PriceRange range = new PriceRange(book, most);
            RunChests run = new RunChests();
            boolean same = kuudra ? range.settles(tier, chest, null, s) : run.settled(floor, chest, S, range);
            if (!same) {
                open++;
                continue;
            }
            settled++;
            Object verdict = null;
            for (int i = 0; i < 12; i++) {
                PriceBook now = book();
                for (String tag : tags) {
                    PriceBook.Entry e = book.get(tag);
                    Double top = most.get(tag);
                    put(now, tag, e.market(), top == null ? e.sellOffer() : top * (i == 0 ? 0 : i == 1 ? 1 : random.nextDouble()));
                }
                KuudraCalculator.Result r = kuudra ? KuudraCalculator.evaluate(tier, s, now, chest) : null;
                Object kind = kuudra ? r.kind() : run.judge(floor, chest, S, now).verdict().kind();
                if (verdict == null) verdict = kind;
                assertEquals(verdict, kind, "Round " + round);
            }
        }
        assertTrue(settled >= 10 && open >= 5, settled + " settled, " + open + " open");
    }
}
