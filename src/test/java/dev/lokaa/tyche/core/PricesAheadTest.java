package dev.lokaa.tyche.core;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PricesAheadTest {

    private static CroesusRuns.Run run(String floor, CroesusReader.RunState state) {
        CroesusRuns.Run run = new CroesusRuns.Run();
        run.floor = floor;
        run.state = state;
        return run;
    }

    @Test
    void theRunYouAreInComesNext() {
        assertEquals(Set.of("M7"), PricesAhead.floors(List.of("SKYBLOCK", " \u23E3 The Catacombs (M7)"), false, List.of()));
        assertEquals(Set.of("INFERNAL"), PricesAhead.floors(List.of("Kuudra's Hollow (T5)"), false, List.of()));
        assertEquals(Set.of(), PricesAhead.floors(List.of("Village"), false, List.of(run("M7", CroesusReader.RunState.UNOPENED))));
    }

    @Test
    void inTheHubTheUnopenedRunsAtCroesusDo() {
        List<CroesusRuns.Run> runs = List.of(run("F5", CroesusReader.RunState.UNOPENED), run("F5", CroesusReader.RunState.UNOPENED),
                run("M4", CroesusReader.RunState.OPENED), run("M6", CroesusReader.RunState.DONE), run("E", CroesusReader.RunState.UNOPENED),
                run(CroesusEntry.KUUDRA, CroesusReader.RunState.UNOPENED), run(null, CroesusReader.RunState.UNOPENED));
        assertEquals(Set.of("F5"), PricesAhead.floors(List.of("Dungeon Hub"), true, runs));
    }

    @Test
    void everyChestOfTheFloorCounts() {
        Set<String> ah = PricesAhead.tags(Set.of("M7"), LootItem.Market.AH, new Settings()), bz = PricesAhead.tags(Set.of("M7"), LootItem.Market.BZ, new Settings());
        for (LootTables.Floor f : LootTables.tables()) {
            if (!f.id().equals("M7")) continue;
            for (LootItem it : f.items()) {
                assertEquals(it.market() == LootItem.Market.AH, ah.contains(it.tag()), it.name());
                assertEquals(it.market() == LootItem.Market.BZ, bz.contains(it.tag()), it.name());
            }
        }
        assertTrue(bz.contains("SHARD_APEX_DRAGON"));
        for (KuudraTables.Tier tier : KuudraTables.all().values()) {
            assertFalse(PricesAhead.tags(Set.of(tier.id()), LootItem.Market.AH, new Settings()).isEmpty());
        }
    }
}
