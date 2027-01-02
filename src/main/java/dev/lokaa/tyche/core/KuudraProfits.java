package dev.lokaa.tyche.core;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.Predicate;

/**
 * What the Free and Paid Chest of a Kuudra run make, from the run's menu. The Paid Chest's profit is the one the panel shows
 * once it is open, with its key taken off.
 */
public final class KuudraProfits {

    private KuudraProfits() {}

    /** The tier of a run's menu, from the key its Paid Chest costs or its book, else from the title. Null when neither says it. */
    public static KuudraTables.Tier tier(String title, Collection<CroesusProfits.Seen> chests) {
        for (CroesusProfits.Seen c : chests) {
            KuudraCalculator.TierPick pick = KuudraCalculator.detectTier(c.reading(), null);
            if (!pick.guessed()) return pick.tier();
        }
        for (String word : ChestDetector.plain(title).split("\\W+")) {
            KuudraTables.Tier tier = KuudraTables.tier(word.toUpperCase(Locale.ROOT));
            if (tier != null) return tier;
        }
        return null;
    }

    /** The same three questions about prices as {@link CroesusProfits#of}. A run has one chest, so there is no second one. */
    public static CroesusProfits of(KuudraTables.Tier tier, List<CroesusProfits.Seen> chests, Settings s, PriceBook prices,
                                    Predicate<String> loading, Predicate<String> failed, Predicate<String> unchecked) {
        List<CroesusProfits.Row> rows = new ArrayList<>();
        boolean claimed = claimed(chests);
        for (CroesusProfits.Seen c : chests) {
            ChestReading chest = c.reading();
            String name = chest.title().equals(ChestDetector.PAID) ? "Paid" : "Free";
            if (chest.alreadyOpened()) {
                rows.add(new CroesusProfits.Row(name, c.slot(), CroesusProfits.State.OPENED, 0, false));
                continue;
            }
            if (claimed || chest.tooLow()) {
                rows.add(new CroesusProfits.Row(name, c.slot(), claimed ? CroesusProfits.State.GONE : CroesusProfits.State.LOCKED, 0, false));
                continue;
            }
            Set<String> tags = tags(chest, s);
            List<String> unpriced = tags.stream().filter(t -> !s.manualPrices.containsKey(t) && prices.get(t) == null).toList();
            CroesusProfits.State state = unpriced.stream().anyMatch(failed) ? CroesusProfits.State.FAILED
                    : unpriced.stream().anyMatch(loading) || tags.stream().anyMatch(unchecked) ? CroesusProfits.State.LOADING
                    : CroesusProfits.State.KNOWN;
            boolean partial = chest.items().stream().anyMatch(ci -> ChestEvaluator.extraTag(ci) == null)
                    || tags.stream().anyMatch(t -> ChestEvaluator.extraUnitAfterTax(t, s, prices) <= 0 && CroesusProfits.unsold(t, s, prices));
            double profit;
            if (name.equals("Paid")) {
                KuudraCalculator.Result r = KuudraCalculator.evaluate(tier, s, prices, chest);
                profit = r.current();
                partial |= !r.unknown().isEmpty();
            } else {
                profit = KuudraCalculator.freeProfit(chest, s, prices);
            }
            rows.add(new CroesusProfits.Row(name, c.slot(), state, profit, partial));
        }
        rows.sort(Comparator.comparing(CroesusProfits.Row::state).thenComparing(Comparator.comparingDouble(CroesusProfits.Row::profit).reversed()));
        boolean settled = rows.stream().allMatch(r -> r.state() == CroesusProfits.State.KNOWN);
        CroesusProfits.Row best = settled && !rows.isEmpty() && rows.get(0).profit() > 0 ? rows.get(0) : null;
        String doubt = best == null ? null : rows.stream().filter(r -> r.partial() && r != rows.get(0)).map(CroesusProfits.Row::chest).findFirst().orElse(null);
        return new CroesusProfits(List.copyOf(rows), doubt == null ? best : null, null, null, false, doubt, null);
    }

    /** Whether one of the run's two chests was opened. The game doesn't let you open the other one then. */
    private static boolean claimed(Collection<CroesusProfits.Seen> chests) {
        return chests.stream().anyMatch(c -> c.reading().alreadyOpened());
    }

    /** The run's Free Chest, or null when its menu doesn't show one. */
    public static ChestReading free(Collection<CroesusProfits.Seen> chests) {
        return chests.stream().map(CroesusProfits.Seen::reading).filter(c -> !c.title().equals(ChestDetector.PAID)).findFirst().orElse(null);
    }

    /** The Paid Chest when it is worth the run's reroll, else null. Not whether the reroll is left. */
    public static RunChests.First first(KuudraTables.Tier tier, List<CroesusProfits.Seen> chests, Settings s, PriceBook prices) {
        if (claimed(chests)) return null;
        for (CroesusProfits.Seen c : chests) {
            if (!c.reading().title().equals(ChestDetector.PAID) || c.reading().noRerollReason() != null) continue;
            KuudraCalculator.Result r = KuudraCalculator.evaluate(tier, s, prices, c.reading(), free(chests));
            if (r.kind() == KuudraCalculator.Kind.KISMET && r.unknown().isEmpty()) return new RunChests.First("Paid", r.delta(), r.after(), false);
        }
        return null;
    }

    /** Ids of everything that counts in these chests, to look their prices up. */
    public static Set<String> tags(Collection<CroesusProfits.Seen> chests, Settings s) {
        Set<String> out = new TreeSet<>();
        if (claimed(chests)) return out;
        for (CroesusProfits.Seen c : chests) if (c.reading().canOpen()) out.addAll(tags(c.reading(), s));
        return out;
    }

    private static Set<String> tags(ChestReading chest, Settings s) {
        Set<String> out = new TreeSet<>();
        for (ChestReading.ChestItem ci : chest.items()) {
            for (KuudraCalculator.Amount part : KuudraSalvage.counted(KuudraCalculator.amount(ci), s)) if (part.tag() != null) out.add(part.tag());
        }
        return out;
    }
}
