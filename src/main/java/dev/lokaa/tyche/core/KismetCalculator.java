package dev.lokaa.tyche.core;

import dev.lokaa.tyche.core.LootItem.Market;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * The calculator page's computeMetrics and verdict logic, with whole chests ({@link FreshChest}) in place of its sum over items.
 * Nothing here touches Minecraft, so it can be unit-tested on its own.
 */
public final class KismetCalculator {

    private KismetCalculator() {}

    /** @param afterTax value after tax, for the RNG meter's target less the meter progress that getting it uses up */
    public record Row(LootItem item, double rawPrice, double afterTax, double effCost,
                      double netProfit, double adjProb, double evContrib) {}

    /** @param fresh what a fresh chest can hold; the page instead added up every item as if it paid for the chest alone */
    public record Metrics(List<Row> rows, FreshChest fresh, double kismetCost) {
        /** Average profit of a fresh chest, counting one that isn't worth opening as 0. */
        public double evFresh() {
            return fresh.gainOver(0);
        }

        public Row row(String key) {
            for (Row r : rows) if (r.item().key().equals(key)) return r;
            return null;
        }
    }

    /** RNG_GUARANTEED is a DON'T KISMET too, whatever the numbers say. */
    public enum Kind { KISMET, DONT_KISMET, RNG_GUARANTEED }

    /**
     * @param currentProfit      profit of the chest you are looking at
     * @param expectedRerollNet  EV after a reroll, of the fresh chest or a better other one, minus the Kismet cost
     * @param delta              expectedRerollNet minus the best profit you already have (the page's "Net EV of Rerolling")
     * @param breakevenKismet    most a Kismet can cost before rerolling this chest stops paying
     * @param rerollUnder        reroll this chest when its profit is below this, 0 or less for never
     */
    public record Verdict(Kind kind, double currentProfit, double expectedRerollNet, double delta,
                          double breakevenKismet, double rerollUnder, boolean rngTargetGuaranteed) {}

    /** What a reroll costs, or infinity while no price is known: then none is worth it, and {@link ChestVerdict} gives no verdict. */
    public static double kismetCost(Settings s, PriceBook prices) {
        if (s.kismetManualPrice != null) return s.kismetManualPrice;
        PriceBook.KismetPrice k = prices.kismet();
        if (k == null) return Double.POSITIVE_INFINITY;
        return s.kismetMode == Settings.KismetMode.INSTA_BUY ? k.instaBuy() : k.buyOrder();
    }

    public static double rawPrice(LootItem it, Settings s, PriceBook prices) {
        Double unit = it.market() == Market.NONE ? null : prices.unit(it.tag(), s);
        return unit == null ? 0 : unit;
    }

    /**
     * What is left of a price after the tax of the market the item sells on. The Auction House's listing fee for a BIN
     * grows with the price: 1% below 10M, 2% from there and 2.5% above 100M. Collecting costs 1% more, but only of a sale
     * above 1M, and never leaves less than 1M (wiki, Auction House). ahTaxPct is the two together from 1M to 10M, and the
     * steps are worked out from it here.
     *
     * <p>While {@link MayorTaxes} are in force the Bazaar's tax and the one for collecting are higher, but not the listing fee.
     */
    public static double afterTax(double price, Market market, Settings s, PriceBook prices) {
        double times = prices.mayorTaxes() ? MayorTaxes.TIMES : 1;
        if (market == Market.BZ) return Math.max(0, price * (1 - times * s.bzTaxPct / 100));
        if (market != Market.AH || s.ahTaxPct <= 0) return Math.max(0, price);
        double collectPct = Math.min(1, s.ahTaxPct);
        double listPct = s.ahTaxPct - collectPct + (price > 100_000_000 ? 1.5 : price >= 10_000_000 ? 1 : 0);
        double collect = Math.min(price * times * collectPct / 100, Math.max(0, price - 1_000_000));
        return Math.max(0, price * (1 - listPct / 100) - collect);
    }

    public static double afterTax(LootItem it, Settings s, PriceBook prices) {
        return afterTax(it, rawPrice(it, s, prices), s, prices);
    }

    private static double afterTax(LootItem it, double raw, Settings s, PriceBook prices) {
        // The live price knows better than the table which market the item is on.
        return afterTax(raw, prices.market(it.tag(), it.market()), s, prices);
    }

    /** Where the price an item counts at comes from, for the breakdown. */
    public static String priceSource(String tag, Settings s, PriceBook prices) {
        return prices.basis(tag, s).text;
    }

    /** Whether there is any price to count an item at. */
    public static boolean hasPrice(String tag, Settings s, PriceBook prices) {
        return s.manualPrices.containsKey(tag) || prices.get(tag) != null;
    }

    public static Metrics compute(LootTables.Floor floor, Settings s, PriceBook prices) {
        return compute(floor, s, prices, s.floor(floor.id()).rngPct);
    }

    /** @param rngPct how full the floor's RNG meter counts as, 0 to 100 */
    public static Metrics compute(LootTables.Floor floor, Settings s, PriceBook prices, int rngPct) {
        Settings.FloorSettings fs = s.floor(floor.id());
        // A full meter gives you the drop in the next chest anyway. A reroll only brings that forward by a run, which is worth
        // about what the drop's normal odds are, so those count.
        double filled = rngPct >= 100 ? 0 : Math.max(0, rngPct) / 100.0;
        String target = fs.rngTarget == null || filled == 0 ? "NONE" : fs.rngTarget;
        double weight = MeterOdds.weight(filled);
        String raised = ChestRolls.rolls(floor.table(), target) ? target : null;
        Map<String, Double> plain = ChestRolls.chances(floor.table(), ChestRolls.floor(floor.table()).plainQuality());
        Map<String, Double> yours = ChestRolls.chances(floor.table(), ChestQuality.quality(floor.table(), s), raised, weight);

        double discount = ChestDiscount.multiplier(s, prices);
        List<LootItem> items = floor.items();
        List<Row> rows = new ArrayList<>(items.size());
        for (LootItem it : items) {
            double chance = it.baseWeight();
            Double rolled = yours.get(it.key());
            if (it.market() == Market.NONE) chance = Math.max(0.01, chance);
            else if (rolled != null) chance *= rolled / plain.get(it.key());
            // Dyes are rolled separately and don't depend on quality.
            else chance *= DyeOdds.times(it.name(), s);
            // The tables have it in percent.
            double adjProb = Math.clamp(chance / 100, 0, 1);
            // What the chest draws has the meter in its chance already.
            if (rolled == null && it.key().equals(target)) adjProb = MeterOdds.once(adjProb, weight);
            double raw = rawPrice(it, s, prices);
            double after = afterTax(it, raw, s, prices);
            double effCost = it.chestCost() * discount;
            double net = Math.max(0, after - effCost);
            // Getting the target early empties the meter, which costs what its progress was worth.
            if (it.key().equals(target)) {
                after -= progressWorth(floor, it, fs, rngPct, s, prices);
                net = Math.max(0, after - effCost);
            }
            rows.add(new Row(it, raw, after, effCost, net, adjProb, adjProb * net));
        }
        return new Metrics(rows, FreshChest.of(floor, rows, raised, weight, s, prices), kismetCost(s, prices));
    }

    /** What the meter's progress is worth in coins, by the floor's top chest where that holds the drop. */
    private static double progressWorth(LootTables.Floor floor, LootItem it, Settings.FloorSettings fs, int rngPct, Settings s, PriceBook prices) {
        LootTables.Floor top = LootTables.floor(floor.id());
        LootItem there = top.item(it.key());
        return RngMeterAdvisor.progressWorth(there == null ? floor : top, there == null ? it : there, fs, rngPct, s, prices);
    }

    /**
     * The page's verdict banner, without its CONDITIONAL zone around breakeven: rerolling either gains coins on average
     * or it doesn't.
     *
     * @param currentProfit       profit of the chest in front of you
     * @param chestHasRngTarget   whether that chest holds your RNG meter target
     */
    public static Verdict verdict(LootTables.Floor floor, Settings s, Metrics m, double currentProfit,
                                  boolean chestHasRngTarget) {
        return verdict(floor, s, m, currentProfit, chestHasRngTarget, 0);
    }

    /**
     * The same for a run with other chests. This chest, and the fresh one after a reroll, only bring what they make above
     * {@code other}, because claiming them means giving that up.
     *
     * @param other what claiming this chest costs you besides its own price, 0 for nothing: see {@link RunChests}
     */
    public static Verdict verdict(LootTables.Floor floor, Settings s, Metrics m, double currentProfit,
                                  boolean chestHasRngTarget, double other) {
        Settings.FloorSettings fs = s.floor(floor.id());
        double fresh = other + m.fresh().gainOver(other);
        double have = Math.max(currentProfit, other);
        double expectedRerollNet = fresh - m.kismetCost();
        double delta = expectedRerollNet - have;
        boolean atFullMeter = !"NONE".equals(fs.rngTarget) && fs.rngPct >= 100;
        Kind kind;
        if (atFullMeter && chestHasRngTarget) {
            kind = Kind.RNG_GUARANTEED;
        } else {
            kind = delta > 0 ? Kind.KISMET : Kind.DONT_KISMET;
        }
        return new Verdict(kind, currentProfit, expectedRerollNet, delta,
                Math.max(0, fresh - have), other <= 0 || expectedRerollNet > other ? expectedRerollNet : 0, atFullMeter);
    }

    /** The panel's line about which chests to reroll. At 0 or below no chest qualifies, because a losing one can be left closed. */
    public static String rerollLine(double rerollUnder) {
        return rerollUnder > 0 ? "Reroll any chest under " + fmtCoins(rerollUnder, false) : "Never reroll this chest";
    }

    /** The page's fmtCoins, except that what rounds up to 1,000 of a unit is shown as 1 of the next: 1.00B, not 1000.00M. */
    public static String fmtCoins(double val, boolean showSign) {
        if (!Double.isFinite(val)) return "--";
        String sign = showSign ? (val > 0 ? "+" : val < 0 ? "-" : "") : (val < 0 ? "-" : "");
        double abs = Math.abs(val);
        if (abs >= 999_995_000) return sign + String.format(java.util.Locale.ROOT, "%.2fB", abs / 1_000_000_000);
        if (abs >= 999_950) return sign + String.format(java.util.Locale.ROOT, "%.2fM", abs / 1_000_000);
        if (abs >= 999.5) return sign + String.format(java.util.Locale.ROOT, "%.1fK", abs / 1_000);
        return sign + Math.round(abs);
    }
}
