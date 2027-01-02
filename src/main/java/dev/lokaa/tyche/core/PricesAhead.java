package dev.lokaa.tyche.core;

import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/** Which prices to load before a reward chest is opened, so that its verdict doesn't have to wait for them. */
public final class PricesAhead {

    private PricesAhead() {}

    /**
     * The floors and Kuudra tiers whose chests may be opened next: of the run you are in, or in the Dungeon Hub of the
     * runs that wait at Croesus with no chest opened.
     */
    public static Set<String> floors(List<String> sidebar, boolean dungeonHub, Collection<CroesusRuns.Run> runs) {
        Set<String> out = new LinkedHashSet<>();
        String here = FloorDetector.fromSidebar(sidebar);
        if (here == null) here = CroesusEntry.kuudraTier(sidebar);
        if (known(here)) out.add(here);
        if (dungeonHub) {
            for (CroesusRuns.Run run : runs) {
                if (run.state == CroesusReader.RunState.UNOPENED && !run.tooLow() && known(run.floor)) out.add(run.floor);
            }
        }
        return out;
    }

    private static boolean known(String floor) {
        return LootTables.floor(floor) != null || floor != null && KuudraTables.all().containsKey(floor);
    }

    /** Every id sold on this market that a chest of these floors or tiers can hold. */
    public static Set<String> tags(Collection<String> floors, LootItem.Market market, Settings s) {
        Set<String> out = new LinkedHashSet<>();
        for (LootTables.Floor f : LootTables.tables()) {
            if (!floors.contains(f.id())) continue;
            for (LootItem it : f.items()) if (it.market() == market) out.add(it.tag());
            if (market == LootItem.Market.BZ) out.addAll(GuaranteedLoot.floor(f.table()).shards());
        }
        for (String floor : floors) {
            KuudraTables.Tier tier = KuudraTables.all().get(floor);
            if (tier == null) continue;
            out.addAll(KuudraCalculator.tags(tier, market, s));
            if (market == LootItem.Market.BZ) for (KuudraTables.Guaranteed g : tier.guaranteed()) out.add(g.tag());
        }
        return out;
    }
}
