package dev.lokaa.tyche.core;

import dev.lokaa.tyche.core.KuudraTables.Guaranteed;
import dev.lokaa.tyche.core.KuudraTables.SlotItem;
import dev.lokaa.tyche.core.KuudraTables.Tier;
import dev.lokaa.tyche.core.LootItem.Market;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The calculator page's T5 Kuudra maths, for every tier. A Kismet rerolls everything in the Paid Chest, and you claim that chest or the
 * run's Free Chest, never both:
 * <pre>
 *   free  = the Free Chest's profit, 0 when it has none
 *   fresh = guaranteed drops of an average chest after tax - key cost
 *   EV    = sum over slot-1 items a and slot-2 items b of  P(a) * P(b) * max(free, fresh + value(a) + value(b))
 *           and the same again with the Tentacle Dye on top, which has a small roll of its own: see {@link #dyes}
 *   chest = this chest's guaranteed drops - key cost + value(its slot 1) + value(its slot 2) + anything else in it
 *   use the Kismet when EV - Kismet price - 5% of it > max(free, chest)
 * </pre>
 * Essence always counts here, whatever "Count Essence" says: the key costs more than all the rest is worth. Armor counts at what it sells or
 * what it salvages for, as the player chose: see {@link KuudraSalvage}.
 */
public final class KuudraCalculator {

    private KuudraCalculator() {}

    /**
     * A reroll has to gain more than this part of a Kismet's price. The prices alone make that much of a difference: when the Kismet, or
     * all the loot, is 5% dearer or cheaper than the mod thinks, an Infernal chest's limit moves by about as much. Keeping the chests that
     * gain less costs at most about 6,000 coins a run, at the prices of 28 December 2026.
     */
    static final double MARGIN = 0.05;

    public enum Kind { KISMET, KEEP, DONT_KISMET }

    /** A slot item found in the chest, with its value after tax. */
    public record Pick(SlotItem item, ChestReading.ChestItem source, double value) {
        private Amount amount() {
            return new Amount(item.tag(), item.count(), source.stars());
        }

        /** What its value is made of: itself, or what it salvages into. */
        public List<Amount> counted(Settings s) {
            return KuudraSalvage.counted(amount(), s);
        }
    }

    private static final String BY_HAND = "set with /tyche kuudra tier";

    /** @param guessed nothing in the chest named the tier, so this is only the default */
    public record TierPick(Tier tier, String how, boolean guessed) {
        /** Whether the player set it. */
        public boolean forced() {
            return how.equals(BY_HAND);
        }

        public TierPick(Tier tier, String how) {
            this(tier, how, false);
        }
    }

    /**
     * @param guaranteed  value of the drops every Paid Chest of the tier has, in this chest. Each that it doesn't show counts as the tier's
     *                    average. On a tier whose average isn't known, only missing essence is noticed, and is one of {@code unknown}
     * @param guaranteedShown how much of them this chest shows
     * @param freshGuaranteed the same in an average fresh one
     * @param extras      other loot, such as a dye. Only this chest has it, so a reroll loses it
     * @param unknown     names of the loot that nothing says the worth of: no price, or not recognised
     * @param after       reroll EV minus the Kismet price
     * @param free        what the run's Free Chest makes, which you can take instead
     * @param delta       net gain of rerolling over not doing it: after - max(free, current)
     * @param rerollUnder reroll any chest making less than this, by enough (EV when the Kismet doesn't pay for itself)
     * @param kismetPays  false when a bought Kismet costs more than a reroll is worth on average
     */
    public record Result(Tier tier, Pick slot1, Pick slot2, double guaranteed, double freshGuaranteed, GuaranteedLoot.Shown guaranteedShown,
                         List<ChestEvaluator.Extra> extras, List<String> unknown,
                         double keyCost, double current, double rerollEv, double kismet, double after,
                         double free, double delta, Kind kind, double rerollUnder, boolean kismetPays) {}

    private static final Pattern KEY = Pattern.compile("\\b(basic|hot|burning|fiery|infernal)?\\s*kuudra key\\b");
    private static final Pattern VITALITY = Pattern.compile("^ENCHANTMENT_(STRONG_MANA|HARDENED_MANA|FEROCIOUS_MANA|MANA_VAMPIRE)_(\\d)$");
    static final String CRIMSON_ESSENCE = "ESSENCE_CRIMSON";
    /**
     * What a Paid Chest has next to its two rolled drops. The wiki lists it for Infernal only (Kuudra/Loot), and the Basic chest that Lokaa
     * showed on 30 December 2026 had all three as well.
     */
    private static final Set<String> ALWAYS = Set.of(CRIMSON_ESSENCE, "KUUDRA_TEETH", "SHARD_KRAKEN");
    private static final String[] TIER_BY_LEVEL = {null, "BASIC", "HOT", "BURNING", "FIERY", "INFERNAL"};

    /**
     * Works out the tier from the key the chest asks for or the Vitality book's level. Armor says nothing: every tier
     * drops the plain pieces, and Hot to Infernal ones only come from prestiging.
     */
    public static TierPick detectTier(ChestReading chest, String fallback) {
        List<String> text = new ArrayList<>(chest.openLore());
        for (ChestReading.ChestItem ci : chest.items()) {
            text.addAll(ci.lore());
            if (ci.name() != null) text.add(ci.name());
        }
        for (String line : text) {
            Matcher m = KEY.matcher(line.toLowerCase(Locale.ROOT));
            if (m.find()) {
                String t = m.group(1) == null ? "BASIC" : m.group(1).toUpperCase(Locale.ROOT);
                return new TierPick(KuudraTables.tier(t), "from the key");
            }
        }
        for (ChestReading.ChestItem ci : chest.items()) {
            String id = ci.skyblockId();
            if (id == null) continue;
            Matcher v = VITALITY.matcher(id);
            if (v.matches()) {
                int lvl = Integer.parseInt(v.group(2));
                if (lvl >= 1 && lvl <= 5) return new TierPick(KuudraTables.tier(TIER_BY_LEVEL[lvl]), "from the book");
            }
        }
        Tier t = KuudraTables.tier(fallback);
        return new TierPick(t == null ? KuudraTables.tier("INFERNAL") : t, "guessed", true);
    }

    /** The tier to judge a chest by: what it says itself, else the one the player set, or null for none, else the default. */
    public static TierPick pickTier(ChestReading chest, String byHand, String fallback) {
        TierPick own = detectTier(chest, fallback);
        return own.guessed() && byHand != null ? new TierPick(KuudraTables.tier(byHand), BY_HAND) : own;
    }

    /**
     * The tier with this player's odds, as a fresh chest counts it. A chest that holds a Mandible proves that it is unlocked. One that
     * holds a dye proves nothing about the next one.
     */
    public static Tier odds(Tier any, Settings s, ChestReading chest) {
        return odds(any, s, read(any, chest));
    }

    private static Tier odds(Tier any, Settings s, List<Read> chest) {
        Tier tier = s.countTentacleDye ? any : any.withoutDyes();
        if (s.kuudraMandible || !tier.hasMandible()) return tier;
        for (Read ci : chest) {
            SlotItem it = find(tier.slot2(), ci, s);
            if (it != null && it.tag().equals(KuudraTables.MANDIBLE)) return tier;
        }
        return tier.withoutMandible();
    }

    /**
     * How much of an item you get per one that the table lists or a Paid Chest shows: more than 1 for Crimson Essence with a Kuudra pet. A Hot
     * chest that showed 250 gave Lokaa 339, with a bonus of 35.6% (30 December 2026).
     */
    static double amountBoost(String tag, Settings s) {
        return CRIMSON_ESSENCE.equals(tag) ? s.lootBoosts().crimsonEssence() : 1;
    }

    /** Value of a slot item after tax, without stars. */
    public static double value(SlotItem it, Settings s, PriceBook prices) {
        return value(it, 0, s, prices);
    }

    /** Value of a slot item after tax, the way the calculator's val() works. */
    private static double value(SlotItem it, int stars, Settings s, PriceBook prices) {
        if (KuudraSalvage.applies(it.tag(), s)) return KuudraSalvage.value(new Amount(it.tag(), it.count(), stars), s, prices);
        Double p = prices.unit(it.tag(), s);
        double raw = (p != null ? p * it.count() : 0) * amountBoost(it.tag(), s);
        return KismetCalculator.afterTax(raw, prices.market(it.tag(), it.market()), s, prices);
    }

    /** The table's own names, normalised. There are only so many. */
    private static final Map<String, String> NORMS = new ConcurrentHashMap<>();

    private static String tableNorm(String name) {
        return NORMS.computeIfAbsent(name, ChestEvaluator::norm);
    }

    /**
     * A chest item with what every table row is compared to.
     *
     * @param item with its usual stars when it shows none
     * @param tag  the id its price goes by, or null
     * @param lore its normalised lines, only for an enchanted book
     */
    private record Read(ChestReading.ChestItem item, int count, String tag, String name, boolean book, Set<String> lore) {
        static Read of(ChestReading.ChestItem ci) {
            String name = ChestEvaluator.norm(ci.name());
            boolean book = name.contains("enchantedbook");
            Set<String> lore = new HashSet<>();
            if (book) for (String line : ci.lore()) lore.add(ChestEvaluator.norm(line));
            return new Read(ci, ChestEvaluator.count(ci), ChestEvaluator.extraTag(ci), name, book, lore);
        }

        String id() {
            return item.skyblockId();
        }

        Amount amount() {
            return new Amount(tag, count, item.stars());
        }
    }

    private static List<Read> read(Tier tier, ChestReading chest) {
        return chest.items().stream().map(ci -> Read.of(KuudraSalvage.withStars(ci, tier))).toList();
    }

    private static boolean matches(SlotItem it, Read ci, Settings s) {
        if (ci.id() != null && !it.tag().isEmpty() && it.tag().equalsIgnoreCase(ci.id())) return it.count() == 1 || it.count() == ci.count();
        if (ci.tag() != null && ci.tag().equals(it.tag()) && ci.tag().startsWith("ESSENCE_")) {
            // A chest shows its guaranteed essence without the bonus. Nobody has checked a rolled stack, so accept both.
            return it.count() == ci.count() || Math.abs(it.count() * amountBoost(it.tag(), s) - ci.count()) <= 1;
        }
        if (it.count() == 1 && ci.name().equals(tableNorm(it.name()))) return true;
        for (String a : it.aliases()) {
            String na = tableNorm(a);
            if (ci.name().equals(na) || ci.book() && (ci.name().contains(na) || ci.lore().contains(na))) return true;
        }
        return false;
    }

    private static SlotItem find(List<SlotItem> slot, Read ci, Settings s) {
        for (SlotItem it : slot) if (matches(it, ci, s)) return it;
        return null;
    }

    static SlotItem find(List<SlotItem> slot, ChestReading.ChestItem ci, Settings s) {
        return find(slot, Read.of(ci), s);
    }

    /** A chest's items by what they are: the two rolled drops, null where there is none, and everything else. */
    private record Placed(Pick slot1, Pick slot2, List<Read> rest) {}

    private static Pick pick(SlotItem it, Read ci, Settings s, PriceBook prices) {
        return new Pick(it, ci.item(), value(it, ci.item().stars(), s, prices));
    }

    private static Placed place(Tier tier, Settings s, PriceBook prices, List<Read> items) {
        Pick p1 = null, p2 = null;
        List<Read> rest = new ArrayList<>(), both = new ArrayList<>();
        // A lone stack of essence or teeth is the guaranteed one, also when it is as large as one that can be rolled.
        Map<String, Integer> stacks = new HashMap<>();
        for (Read ci : items) stacks.merge(String.valueOf(ci.tag()), 1, Integer::sum);
        for (Read ci : items) {
            if (ci.tag() != null && ALWAYS.contains(ci.tag()) && stacks.get(ci.tag()) == 1) {
                rest.add(ci);
                continue;
            }
            SlotItem a = find(tier.slot1(), ci, s), b = find(tier.slot2(), ci, s);
            if (a != null && b != null) both.add(ci);
            else if (a != null && p1 == null) p1 = pick(a, ci, s, prices);
            else if (b != null && p2 == null) p2 = pick(b, ci, s, prices);
            else rest.add(ci);
        }
        for (Read ci : both) {
            if (p1 == null) p1 = pick(find(tier.slot1(), ci, s), ci, s, prices);
            else if (p2 == null) p2 = pick(find(tier.slot2(), ci, s), ci, s, prices);
            else rest.add(ci);
        }
        return new Placed(p1, p2, rest);
    }

    /** Some of one item, or an item that nothing says the id of. */
    public record Amount(String tag, double count, int stars) {}

    /**
     * What a Paid Chest gives you, item by item, each in the amount that {@link #evaluate} counts it at. Priced one by one as
     * {@link KuudraSalvage#counted} has them, and with the key taken off, that is its {@link Result#current}.
     */
    public static List<Amount> paid(Tier any, Settings s, PriceBook prices, ChestReading chest) {
        List<Read> items = read(any, chest);
        Tier tier = odds(any, s, items);
        Placed placed = place(tier, s, prices, items);
        List<Amount> out = new ArrayList<>();
        for (Pick p : new Pick[]{placed.slot1(), placed.slot2()}) {
            if (p != null) out.add(new Amount(p.item().tag(), p.item().count() * amountBoost(p.item().tag(), s), p.source().stars()));
        }
        for (Read ci : placed.rest()) {
            out.add(new Amount(ci.tag(), ci.count() * amountBoost(ci.tag(), s), ci.item().stars()));
        }
        return out;
    }

    /** Ids of the guaranteed drops that {@link #evaluate} counts: the tier's, and those that only this chest shows. */
    public static Set<String> guaranteedTags(Tier tier, ChestReading chest) {
        Set<String> out = new LinkedHashSet<>();
        for (Guaranteed g : tier.guaranteed()) out.add(g.tag());
        for (ChestReading.ChestItem ci : chest.items()) {
            String tag = ChestEvaluator.extraTag(ci);
            if (tag != null && (ALWAYS.contains(tag) || GuaranteedLoot.isEssence(tag))) out.add(tag);
        }
        return out;
    }

    /** The same for a Free Chest, as {@link #freeProfit} counts it. */
    public static List<Amount> free(ChestReading chest) {
        return chest.items().stream().map(KuudraCalculator::amount).toList();
    }

    /** As the chest shows it. */
    static Amount amount(ChestReading.ChestItem ci) {
        return new Amount(ChestEvaluator.extraTag(ci), ChestEvaluator.count(ci), ci.stars());
    }

    /** With what the tier's Free Chest usually holds. */
    public static Result evaluate(Tier tier, Settings s, PriceBook prices, ChestReading chest) {
        return evaluate(tier, s, prices, chest, null);
    }

    /** @param freeChest the run's Free Chest, or null when it wasn't seen */
    public static Result evaluate(Tier any, Settings s, PriceBook prices, ChestReading chest, ChestReading freeChest) {
        List<Read> items = read(any, chest);
        Tier tier = odds(any, s, items);
        Placed placed = place(tier, s, prices, items);
        Pick p1 = placed.slot1(), p2 = placed.slot2();
        // Guaranteed drops: each as the chest shows it, else the tier's average. Anything else is only in this chest.
        double g = 0, extra = 0;
        Map<String, Integer> shown = new HashMap<>();
        Set<String> there = new HashSet<>();
        List<ChestEvaluator.Extra> extras = new ArrayList<>();
        List<String> unknown = new ArrayList<>();
        for (Pick p : new Pick[]{p1, p2}) {
            if (p != null && !KuudraSalvage.priced(p.amount(), s, prices)) unknown.add(p.item().name());
        }
        int unplaced = (p1 == null ? 1 : 0) + (p2 == null ? 1 : 0);
        for (Read ci : placed.rest()) {
            String tag = ci.tag();
            if (tag == null || !ALWAYS.contains(tag) && !GuaranteedLoot.isEssence(tag)
                    && tier.guaranteed().stream().noneMatch(gd -> gd.tag().equals(tag))) {
                SlotItem dye = KuudraTables.dye(any, tag);
                // It comes on top of the two rolled drops, not in place of one.
                if (dye == null) unplaced--;
                Amount loot = ci.amount();
                if (!KuudraSalvage.priced(loot, s, prices)) unknown.add(ChestEvaluator.label(ci.item()));
                if (tag == null) continue;
                String name = ChestEvaluator.label(ci.item()) + (KuudraSalvage.applies(tag, s) ? KuudraSalvage.SALVAGED : "");
                for (Amount part : KuudraSalvage.counted(loot, s)) {
                    double value = (dye != null ? value(dye, s, prices) : ChestEvaluator.extraUnitAfterTax(part.tag(), s, prices)) * part.count();
                    extras.add(new ChestEvaluator.Extra(part.tag(), name, value));
                    extra += value;
                }
                continue;
            }
            there.add(tag);
            if (!KismetCalculator.hasPrice(tag, s, prices)) unknown.add(ChestEvaluator.label(ci.item()));
            double unit = ChestEvaluator.extraUnitAfterTax(tag, s, prices);
            if (unit <= 0) continue;
            int count = ci.count();
            g += unit * count * amountBoost(tag, s);
            shown.merge(tag, count, Integer::sum);
        }
        if (unplaced > 0) unknown.add(unplaced == 1 ? "a rolled drop" : "its rolled drops");
        boolean all = there.contains(CRIMSON_ESSENCE);
        // A Wheel of Fate turns a shard into another one. So a chest with one drop more than it rolls holds that one in place of the Kraken Shard.
        boolean wheeled = unplaced < 0 && items.stream().anyMatch(ci -> ci.tag() != null && ci.tag().startsWith("SHARD_"));
        double gone = 0;
        for (Guaranteed gd : tier.guaranteed()) {
            if (there.contains(gd.tag())) continue;
            Double p = prices.unit(gd.tag(), s);
            double usual = KismetCalculator.afterTax(average(gd, s) * (p != null ? p : gd.defaultUnitPrice()), Market.BZ, s, prices);
            if (wheeled && gd.tag().startsWith("SHARD_")) {
                gone += usual;
                continue;
            }
            all = false;
            g += usual;
        }
        // Nobody knows what the other tiers' chests all have, but none was seen without essence, and it pays for most of the key.
        if (tier.guaranteed().isEmpty() && !all) unknown.add("its Crimson Essence");
        // A reroll rolls their amounts again. The essence is the same in every chest, so what this one shows is right for a fresh one too.
        double fresh = g + gone;
        for (Guaranteed gd : tier.guaranteed()) {
            if (gd.tag().equals(CRIMSON_ESSENCE) || !shown.containsKey(gd.tag())) continue;
            fresh += (average(gd, s) - shown.get(gd.tag())) * ChestEvaluator.extraUnitAfterTax(gd.tag(), s, prices);
        }

        double free = 0;
        if (freeChest == null) {
            free = tier.freeEssence() * ChestEvaluator.extraUnitAfterTax(CRIMSON_ESSENCE, s, prices);
        } else if (!freeChest.alreadyOpened()) {
            free = freeProfit(freeChest, s, prices);
            for (ChestReading.ChestItem ci : freeChest.items()) {
                if (!KuudraSalvage.priced(amount(ci), s, prices)) unknown.add(ChestEvaluator.label(ci));
            }
        }

        double key = KuudraKey.cost(tier, s, prices);
        double ev = afterReroll(tier, fresh - key, free, s, prices);
        double cur = g - key + (p1 == null ? 0 : p1.value()) + (p2 == null ? 0 : p2.value()) + extra;
        double kis = KismetCalculator.kismetCost(s, prices);
        double after = ev - kis;
        double keep = Math.max(free, cur);
        double limit = after - MARGIN * kis;
        Kind kind = limit > keep ? Kind.KISMET : cur > 0 ? Kind.KEEP : Kind.DONT_KISMET;
        return new Result(tier, p1, p2, g, fresh, GuaranteedLoot.Shown.of(!there.isEmpty(), all), extras, unknown, key, cur, ev, kis, after, free, after - keep, kind,
                limit > free ? limit : ev, limit > free);
    }

    /**
     * What a fresh chest makes on average, over every pair of rolled drops and every dye it can come with.
     *
     * @param always what each of them makes before its rolled drops: the guaranteed ones without the key
     * @param free   what the Free Chest makes, which is opened instead where that is more
     */
    private static double afterReroll(Tier tier, double always, double free, Settings s, PriceBook prices) {
        int stars = KuudraSalvage.usualStars(tier);
        double[] v1 = new double[tier.slot1().size()];
        double[] v2 = new double[tier.slot2().size()];
        for (int i = 0; i < v1.length; i++) v1[i] = value(tier.slot1().get(i), stars, s, prices);
        for (int j = 0; j < v2.length; j++) v2[j] = value(tier.slot2().get(j), stars, s, prices);
        double[] c2 = tier.slot2().stream().mapToDouble(SlotItem::chance).toArray();
        Dyes dyes = dyes(tier, s, prices);
        double[] dyeChances = dyes.chances(), dyeValues = dyes.values();
        double ev = 0;
        for (int i = 0; i < v1.length; i++) {
            double ca = tier.slot1().get(i).chance();
            for (int j = 0; j < v2.length; j++) {
                double profit = always + v1[i] + v2[j], chance = ca * c2[j];
                for (int d = 0; d < dyeChances.length; d++) ev += chance * dyeChances[d] * Math.max(free, profit + dyeValues[d]);
            }
        }
        return ev;
    }

    /**
     * What dyes add to a fresh chest, one entry for each set of them it can hold.
     *
     * @param chances how likely each is, adding up to 1
     */
    record Dyes(double[] chances, double[] values) {}

    /**
     * How a fresh Paid Chest counts its dyes: in full, each at its own odds and price. {@link #odds} leaves them out unless the player
     * turned them on. A Kismet rolls the chest anew and the dye with it, as Lokaa and the DyeAddons mod have it. No source has one in a
     * Free Chest.
     */
    static Dyes dyes(Tier tier, Settings s, PriceBook prices) {
        double[] chances = {1}, values = {0};
        for (SlotItem dye : tier.dyes()) {
            double chance = Math.min(1, dye.chance() * DyeOdds.times(dye.name(), s)), value = value(dye, s, prices);
            int n = chances.length;
            chances = Arrays.copyOf(chances, 2 * n);
            values = Arrays.copyOf(values, 2 * n);
            for (int i = 0; i < n; i++) {
                chances[n + i] = chances[i] * chance;
                chances[i] *= 1 - chance;
                values[n + i] = values[i] + value;
            }
        }
        return new Dyes(chances, values);
    }

    /** How many of a guaranteed drop a chest gives you on average. */
    private static double average(Guaranteed gd, Settings s) {
        return gd.amount() * amountBoost(gd.tag(), s) + (gd.tag().equals("KUUDRA_TEETH") ? s.lootBoosts().extraTeeth() : 0);
    }

    /** What a Free Chest makes. Nobody has seen yet whether the essence boosts count for it, so its essence counts as shown. */
    static double freeProfit(ChestReading chest, Settings s, PriceBook prices) {
        double sum = 0;
        for (ChestReading.ChestItem ci : chest.items()) {
            Amount loot = amount(ci);
            if (loot.tag() != null) sum += KuudraSalvage.value(loot, s, prices);
        }
        return sum;
    }

    /** Every id the tier needs a price for, split by market, for the price fetcher. Armor that is salvaged needs only that of its essence. */
    public static List<String> tags(Tier tier, Market market, Settings s) {
        Set<String> out = new LinkedHashSet<>();
        for (List<SlotItem> slot : List.of(tier.slot1(), tier.slot2(), tier.dyes())) {
            for (SlotItem it : slot) {
                if (KuudraSalvage.applies(it.tag(), s)) {
                    if (market == Market.BZ) out.add(CRIMSON_ESSENCE);
                } else if (it.market() == market && !it.tag().isEmpty()) {
                    out.add(it.tag());
                }
            }
        }
        return new ArrayList<>(out);
    }
}
