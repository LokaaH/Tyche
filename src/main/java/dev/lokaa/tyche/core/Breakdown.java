package dev.lokaa.tyche.core;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import static dev.lokaa.tyche.core.KismetCalculator.fmtCoins;

/** The lines behind a verdict, shown when the panelDetails setting is on. */
public final class Breakdown {

    private Breakdown() {}

    public enum Kind {
        /** Starts a group whose amounts add up to one of the panel's numbers. */
        HEADING,
        AMOUNT,
        /** Only text. */
        INFO
    }

    /**
     * @param amount in coins as it is shown, or null
     * @param note   where the amount is from or what it leaves out, or null. A heading's is about every row of its group without one
     */
    public record Row(Kind kind, String label, String amount, String note) {
        /** "Necron's Handle: 579.00M (lowest BIN, 3m ago)" */
        @Override
        public String toString() {
            return label + (amount == null ? "" : ": " + amount) + (note == null ? "" : " (" + note + ")");
        }
    }

    /** A drop before it is known which source most of them share. */
    private record Drop(String name, double value, String tag) {}

    /**
     * What the chest holds and costs adds up to its Profit, and what a reroll brings and costs to the Net EV.
     *
     * @param canReroll  false once the chest was rerolled or opened, when a fresh chest no longer matters
     * @param scoreNamed whether the panel already says that the score wasn't seen
     */
    public static List<Row> dungeon(FloorPicker.Pick pick, RunChests.Judgement j, boolean canReroll, boolean scoreNamed, Settings s, PriceBook prices) {
        ChestEvaluator.Evaluation ev = j.ev();
        List<Row> out = new ArrayList<>();
        info(out, "Floor: " + pick.floor().id() + " (" + pick.how() + ")");
        if (canReroll && !(j.grade() == null && scoreNamed)) {
            info(out, "Score: " + (j.grade() == null ? "not seen, counted as S+" : j.grade().equals(ChestQuality.S_PLUS) ? "S+" : j.grade() + ", without the S+ bonus"));
        }
        if (canReroll) {
            for (KismetCalculator.Row r : j.metrics().rows()) if (r.item().rngEligible() && !ChestRolls.rolls(pick.floor().table(), r.item().key())) dyeOdds(out, r.item().name(), s);
        }

        List<Drop> drops = new ArrayList<>();
        for (ChestEvaluator.Match d : ev.matches()) drops.add(new Drop(d.item().name(), d.afterTax(), d.item().tag()));
        for (ChestEvaluator.Extra x : ev.extras()) drops.add(new Drop(x.name(), x.afterTax(), x.tag()));
        loot(out, drops, s, prices);
        if (ev.guaranteedValue() > 0) amount(out, "Essence and shards", fmtCoins(ev.guaranteedValue(), false), ev.guaranteedShown().note);
        amount(out, "Opening cost", fmtCoins(-ev.cost(), true), ev.costFromChest() ? null : "not shown, from the table");
        if (j.keyDue()) amount(out, "Dungeon Chest Key", Double.isFinite(j.key()) ? fmtCoins(-j.key(), true) : "no price", null);

        if (canReroll) {
            // Both chests only count with what they make above that, so that the rows add up to the Net EV.
            double toBeat = j.toBeat();
            String above = toBeat <= 0 ? null : toBeat >= RunChests.OUT_OF_REACH ? j.claims() < 2 ? "no price for a key" : "no chest left to claim"
                    : toBeat == j.key() ? "after a key for " + fmtCoins(toBeat, false) : "above your other chest's " + fmtCoins(toBeat, false);
            reroll(out, j.metrics().fresh().gainOver(toBeat), above, j.metrics().kismetCost(), s);
            double here = j.verdict().currentProfit() - toBeat;
            if (here > 0) amount(out, "Giving up this chest", fmtCoins(-here, true), above);
        }
        return out;
    }

    /**
     * The verdict and everything behind it, for /tyche debug.
     *
     * @param verdict the panel's headline, or why there is none
     */
    public static List<String> debug(String verdict, FloorPicker.Pick pick, RunChests.Judgement j, Settings s, PriceBook prices) {
        List<String> out = new ArrayList<>();
        LootTables.Floor floor = pick.floor();
        out.add("Verdict: " + verdict + ", Net EV " + fmtCoins(j.verdict().delta(), true) + ", Profit " + fmtCoins(j.profit(), true));
        for (Row r : dungeon(pick, j, true, false, s, prices)) out.add(r.toString());
        if (j.other() != null) out.add("Your best other chest: " + j.other() + " " + fmtCoins(j.otherProfit(), true));
        out.add("Paul's chest discount: " + ChestDiscount.describe(s, prices));
        Settings.FloorSettings fs = s.floor(floor.id());
        out.add("RNG meter: " + ("NONE".equals(fs.rngTarget) ? "nothing selected" : fs.rngTarget + " at " + fs.rngPct + "%"
                + (fs.rngPct > 0 && fs.rngPct < 100 ? ", which getting it would empty" : "")));
        out.add("Chest quality: " + ChestQuality.quality(floor.table(), s.forGrade(RunChests.sPlus(j.grade()))) + (s.boosts.qualityKnown() ? ", from your boosts" : ", with unread boosts as none"));
        out.add("Bazaar tax " + s.bzTaxPct + "%, auction tax " + s.ahTaxPct + "%" + (prices.mayorTaxes() ? " before Mayor Derpy's x4" : "") + ", loot at " + s.sellMode + ", essence " + (s.countEssence ? "counted" : "not counted"));
        out.add("Fresh chests worth opening: " + Math.round(j.metrics().fresh().worthOpening() * 100) + "%");
        out.add("What pays for a fresh chest alone, on average:");
        j.metrics().rows().stream().filter(r -> r.evContrib() > 0)
                .sorted(Comparator.comparingDouble(KismetCalculator.Row::evContrib).reversed()).limit(5)
                .forEach(r -> out.add("- " + fmtCoins(r.evContrib(), false) + " from " + r.item().name() + ": "
                        + String.format(Locale.ROOT, "%.2f%%", r.adjProb() * 100) + " of " + fmtCoins(r.afterTax(), false)
                        + " (" + KismetCalculator.priceSource(r.item().tag(), s, prices) + ") less " + fmtCoins(r.effCost(), false)));
        return out;
    }

    /**
     * The same for a Paid Chest.
     *
     * @param seenFree whether the run's Free Chest was seen
     */
    public static List<Row> kuudra(KuudraCalculator.TierPick pick, KuudraCalculator.Result r, boolean canReroll, boolean seenFree,
                                   Settings s, PriceBook prices) {
        List<Row> out = new ArrayList<>();
        info(out, "Tier: " + r.tier().name() + " (" + pick.how() + ")");
        boolean givesUpFree = canReroll && r.free() > 0 && r.free() >= r.current();
        String freeFrom = seenFree ? null : "from the table";
        if (!givesUpFree) info(out, new Row(Kind.AMOUNT, "Free Chest", fmtCoins(r.free(), false), freeFrom).toString());
        if (canReroll) {
            info(out, "Odds: the wiki's, not confirmed");
            if (KuudraTables.tier(r.tier().id()).hasMandible()) info(out, "Kuudra Mandible: " + (r.tier().hasMandible() ? "counted" : "not counted, turn it on once you unlock it"));
            for (KuudraTables.SlotItem dye : r.tier().dyes()) dyeOdds(out, dye.name(), s);
        }

        List<Drop> drops = new ArrayList<>();
        for (KuudraCalculator.Pick p : new KuudraCalculator.Pick[]{r.slot1(), r.slot2()}) {
            if (p == null) continue;
            // The Heavy Pearls of a piece with many stars sell on the Bazaar too.
            String tag = p.counted(s).getFirst().tag();
            drops.add(new Drop(p.item().name() + (tag.equals(p.item().tag()) ? "" : KuudraSalvage.SALVAGED), p.value(), tag));
        }
        for (ChestEvaluator.Extra x : r.extras()) drops.add(new Drop(x.name(), x.afterTax(), x.tag()));
        loot(out, drops, s, prices);
        String average = canReroll && Math.abs(r.freshGuaranteed() - r.guaranteed()) >= 1 ? fmtCoins(r.freshGuaranteed(), false) + " on average" : null;
        String from = r.guaranteedShown().note;
        amount(out, "Guaranteed drops", fmtCoins(r.guaranteed(), false), from == null ? average : average == null ? from : from + ", " + average);
        amount(out, "Key", fmtCoins(-r.keyCost(), true), s.kuudraKeyCost.containsKey(r.tier().id()) ? "your price" : "calculated");

        if (canReroll) {
            reroll(out, r.rerollEv(), null, r.kismet(), s);
            if (givesUpFree) amount(out, "Giving up the Free Chest", fmtCoins(-r.free(), true), freeFrom);
            else if (r.current() > 0) amount(out, "Giving up this chest", fmtCoins(-r.current(), true), null);
        }
        return out;
    }

    private static void info(List<Row> out, String text) {
        out.add(new Row(Kind.INFO, text, null, null));
    }

    private static void amount(List<Row> out, String label, String amount, String note) {
        out.add(new Row(Kind.AMOUNT, label, amount, note));
    }

    /** Only when something raises them. */
    private static void dyeOdds(List<Row> out, String dye, Settings s) {
        String raised = DyeOdds.describe(dye, s);
        if (raised != null) info(out, dye + " odds: " + raised);
    }

    private static void reroll(List<Row> out, double fresh, String note, double kismet, Settings s) {
        out.add(new Row(Kind.HEADING, "Rerolling", null, null));
        amount(out, "Average fresh chest", fmtCoins(fresh, false), note);
        if (Double.isInfinite(kismet)) {
            amount(out, "Kismet", "no price", null);
            return;
        }
        amount(out, "Kismet", fmtCoins(-kismet, true), s.kismetManualPrice != null ? "your price"
                : s.kismetMode == Settings.KismetMode.INSTA_BUY ? "insta-buy" : "buy order");
    }

    /** The drops. Where most of the Bazaar's prices are from stands once, in the heading, and only the others say it themselves. */
    private static void loot(List<Row> out, List<Drop> drops, Settings s, PriceBook prices) {
        Map<String, Integer> bazaar = new LinkedHashMap<>();
        for (Drop d : drops) {
            PriceBook.Entry e = prices.get(d.tag());
            if (e != null && e.market() == LootItem.Market.BZ && !s.manualPrices.containsKey(d.tag())) bazaar.merge(source(d.tag(), s, prices), 1, Integer::sum);
        }
        String most = null;
        for (String source : bazaar.keySet()) if (most == null || bazaar.get(source) > bazaar.get(most)) most = source;
        out.add(new Row(Kind.HEADING, "This chest", null, most));
        for (Drop d : drops) {
            String source = source(d.tag(), s, prices);
            if (source == null) amount(out, d.name(), "no price", null);
            else amount(out, d.name(), fmtCoins(d.value(), false), source.equals(most) ? null : source);
        }
    }

    /** "lowest BIN, 3m ago", or null without a price. */
    private static String source(String tag, Settings s, PriceBook prices) {
        if (!KismetCalculator.hasPrice(tag, s, prices)) return null;
        PriceBook.Entry e = s.manualPrices.containsKey(tag) ? null : prices.get(tag);
        return KismetCalculator.priceSource(tag, s, prices) + (e == null ? "" : ", " + PriceBook.age(e.fetchedAt()));
    }
}
