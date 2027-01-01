package dev.lokaa.tyche.core;

import dev.lokaa.tyche.core.LootItem.Market;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeSet;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Matches what is in a reward chest against the floor's loot table and works out the chest's
 * current profit the way the calculator does: value of the table drops after tax, minus the cost.
 */
public final class ChestEvaluator {

    private ChestEvaluator() {}

    public record Match(LootItem item, ChestReading.ChestItem source, double afterTax) {}

    /** Loot outside the table that isn't guaranteed either. It counts like any other: you get it, and a reroll would destroy it. */
    public record Extra(String tag, String name, int count, double afterTax) {}

    /**
     * @param guaranteedValue essence (unless you don't count it) and the floor's guaranteed shard, as the chest shows them,
     *                        and the floor's average of each kind that the chest doesn't show
     * @param guaranteedShown how much of that the chest shows
     * @param net             loot value minus the cost, below 0 for a chest that loses coins
     * @param currentProfit   profit used for the verdict, so what a reroll gives up: net, but at least 0 because a bad chest can be left closed
     * @param cost            the cost used (shown in the chest, else the table's)
     * @param costFromChest   whether {@code cost} was read from the chest
     * @param bestKey         calculator key of the most valuable table drop, or DUD
     * @param hasRngTarget    the chest holds your RNG meter target
     * @param unpriced        ids and names of the drops that nothing gives a price for, extras included. They count as 0
     * @param unrecognised    names of the loot the mod could not identify
     */
    public record Evaluation(List<Match> matches, List<Extra> extras, double tableValue, double guaranteedValue, GuaranteedLoot.Shown guaranteedShown, double extraValue,
                             double cost, boolean costFromChest, double net, double currentProfit, String bestKey,
                             boolean hasRngTarget, Map<String, String> unpriced, List<String> unrecognised) {

        /** Names of the loot that nothing says the worth of. The chest makes at least what the numbers say, and maybe far more. */
        public List<String> unknown() {
            List<String> out = new ArrayList<>(unrecognised);
            out.addAll(unpriced.values());
            return out;
        }
    }

    /** Stands for whichever of a floor's guaranteed shards the chest holds. */
    private static final String SHARD_READ = "SHARD";
    private static final Pattern ESSENCE = Pattern.compile("^(\\w+) Essence(?: x(\\d+))?$", Pattern.CASE_INSENSITIVE);
    private static final Pattern SHARD = Pattern.compile("^(.+) Shard(?: x\\d+)?$", Pattern.CASE_INSENSITIVE);

    /** What a regex takes for a space. */
    private static final String SPACES = " \t\n\u000B\f\r";

    /**
     * Where the number of an "x40" at the end of a name starts, or -1 without one. Every item of a chest is asked for it several times a
     * second, so there is no regex here or in {@link #norm}.
     */
    private static int countAt(String name) {
        int at = name.length();
        while (at > 0 && name.charAt(at - 1) >= '0' && name.charAt(at - 1) <= '9') at--;
        return at < name.length() && at >= 2 && name.charAt(at - 1) == 'x' && SPACES.indexOf(name.charAt(at - 2)) >= 0 ? at : -1;
    }

    /** Lower-case letters and digits only, without an "x40" at the end. */
    static String norm(String s) {
        if (s == null) return "";
        String t = s.trim();
        int count = countAt(t);
        if (count >= 0) t = t.substring(0, count - 1);
        t = t.toLowerCase(Locale.ROOT);
        StringBuilder out = new StringBuilder(t.length());
        for (int i = 0; i < t.length(); i++) {
            char c = t.charAt(i);
            if (c >= 'a' && c <= 'z' || c >= '0' && c <= '9') out.append(c);
        }
        return out.toString();
    }

    /** A table row with its names already normalised. */
    private record Named(LootItem item, String name, List<String> aliases) {}

    /**
     * A table's rows for looking items up. Where two rows share an id or name, the first one has it.
     *
     * @param byId   by id and key, in upper case
     * @param byName by normalised name and alias
     */
    private record Index(List<Named> rows, Map<String, LootItem> byId, Map<String, LootItem> byName) {
        static Index of(LootTables.Floor floor) {
            Index index = new Index(new ArrayList<>(), new HashMap<>(), new HashMap<>());
            for (LootItem it : floor.items()) {
                if (it.market() == Market.NONE) continue;
                Named row = new Named(it, norm(it.name()), it.aliases().stream().map(ChestEvaluator::norm).toList());
                index.rows.add(row);
                index.byId.putIfAbsent(it.tag().toUpperCase(Locale.ROOT), it);
                index.byId.putIfAbsent(it.key().toUpperCase(Locale.ROOT), it);
                index.byName.putIfAbsent(row.name(), it);
                for (String alias : row.aliases()) index.byName.putIfAbsent(alias, it);
            }
            return index;
        }
    }

    private static final Map<String, Index> INDEX = new ConcurrentHashMap<>();

    /** Finds the table row for one chest item, by SkyBlock id first and then by name. */
    public static LootItem identify(LootTables.Floor floor, ChestReading.ChestItem ci) {
        Index index = INDEX.computeIfAbsent(floor.table(), table -> Index.of(floor));
        if (ci.skyblockId() != null) {
            LootItem it = index.byId().get(ci.skyblockId().toUpperCase(Locale.ROOT));
            if (it != null) return it;
        }
        String n = norm(ci.name());
        if (!n.contains("enchantedbook")) return index.byName().get(n);
        Set<String> lore = new HashSet<>();
        for (String line : ci.lore()) lore.add(norm(line));
        for (Named row : index.rows()) {
            if (n.equals(row.name())) return row.item();
            // "Enchanted Book (Swarm I)", or the enchantment on its own lore line
            for (String na : row.aliases()) if (n.contains(na) || lore.contains(na)) return row.item();
        }
        return null;
    }

    /**
     * SkyBlock id used to price loot outside the table. Essence and shards go by name, because a chest gives essence no id
     * and every shard the same one; everything else goes by custom data.
     */
    public static String extraTag(ChestReading.ChestItem ci) {
        Matcher m = ESSENCE.matcher(ci.name() == null ? "" : ci.name().trim());
        if (m.matches()) return "ESSENCE_" + m.group(1).toUpperCase(Locale.ROOT);
        String id = ci.skyblockId();
        if (id != null && !id.equals("ATTRIBUTE_SHARD")) return id;
        m = SHARD.matcher(ci.name() == null ? "" : ci.name().trim());
        if (m.matches()) return "SHARD_" + m.group(1).toUpperCase(Locale.ROOT).replaceAll("[^A-Z0-9]+", "_");
        return id;
    }

    /** Ids of the loot in a chest that isn't in the floor's table. */
    public static List<String> extraTags(LootTables.Floor floor, ChestReading chest) {
        return chest.items().stream().filter(ci -> identify(floor, ci) == null).map(ChestEvaluator::extraTag).filter(Objects::nonNull).toList();
    }

    /**
     * Ids of the loot that {@link #evaluate} counts at a price of its own: all but what is guaranteed and what the mod doesn't know. They
     * hang on no price, so this is for whoever only has to ask for those.
     */
    static Set<String> countedTags(LootTables.Floor floor, ChestReading chest) {
        List<String> shards = GuaranteedLoot.floor(floor.table()).shards();
        Set<String> out = new TreeSet<>();
        for (ChestReading.ChestItem ci : chest.items()) {
            LootItem it = identify(floor, ci);
            String tag = it != null ? it.tag() : extraTag(ci);
            if (it != null || tag != null && !GuaranteedLoot.isEssence(tag) && !shards.contains(tag)) out.add(tag);
        }
        return out;
    }

    /** The item's name, with the enchantment for an enchanted book. Its lore starts with that, or with "Combinable in Anvil" above it. */
    public static String label(ChestReading.ChestItem ci) {
        String first = ci.lore().stream().map(String::trim).filter(l -> !l.isEmpty() && !l.equals("Combinable in Anvil")).findFirst().orElse("");
        return norm(ci.name()).equals("enchantedbook") && !first.isEmpty() ? ci.name() + " (" + first + ")" : ci.name();
    }

    /** How many of the item there are: from an "x40" at the end of its name, else the stack size. */
    public static int count(ChestReading.ChestItem ci) {
        String name = ci.name() == null ? "" : ci.name().trim();
        int at = countAt(name);
        return at >= 0 ? Integer.parseInt(name.substring(at)) : Math.max(1, ci.count());
    }

    public static Evaluation evaluate(LootTables.Floor floor, Settings s, PriceBook prices, ChestReading chest) {
        List<Match> matches = new ArrayList<>();
        List<Extra> extras = new ArrayList<>();
        List<String> unrecognised = new ArrayList<>();
        Map<String, String> unpriced = new LinkedHashMap<>();
        double tableValue = 0, extraValue = 0;
        double guaranteed = 0;
        Set<String> sure = new HashSet<>();
        List<String> shards = GuaranteedLoot.floor(floor.table()).shards();
        String target = s.floor(floor.id()).rngTarget;
        boolean hasTarget = false;

        for (ChestReading.ChestItem ci : chest.items()) {
            LootItem it = identify(floor, ci);
            if (it != null) {
                double v = KismetCalculator.afterTax(it, s, prices);
                matches.add(new Match(it, ci, v));
                tableValue += v;
                if (it.key().equals(target)) hasTarget = true;
                if (!KismetCalculator.hasPrice(it.tag(), s, prices)) unpriced.put(it.tag(), it.name());
                continue;
            }
            String tag = extraTag(ci);
            if (tag == null) {
                unrecognised.add(label(ci));
                continue;
            }
            int count = count(ci);
            double unit = extraUnitAfterTax(tag, s, prices);
            if (GuaranteedLoot.isEssence(tag)) {
                guaranteed += s.countEssence ? unit * count : 0;
                sure.add(tag);
                continue;
            }
            if (shards.contains(tag)) {
                guaranteed += unit * count;
                sure.add(SHARD_READ);
                continue;
            }
            extras.add(new Extra(tag, ci.name(), count, unit * count));
            extraValue += unit * count;
            if (!KismetCalculator.hasPrice(tag, s, prices)) unpriced.put(tag, label(ci));
        }

        // Each kind for itself, so that one the chest didn't show isn't taken for one it doesn't have.
        boolean any = !sure.isEmpty(), all = true;
        for (String kind : List.of(GuaranteedLoot.UNDEAD, GuaranteedLoot.WITHER)) {
            if (sure.contains(kind)) continue;
            guaranteed += GuaranteedLoot.essence(kind, floor, s, prices);
            all &= !s.countEssence;
        }
        if (!shards.isEmpty() && !sure.contains(SHARD_READ)) {
            guaranteed += GuaranteedLoot.shard(floor, s, prices);
            all = false;
        }

        Match best = null;
        double bestNet = -1, discount = ChestDiscount.multiplier(s, prices);
        for (Match mt : matches) {
            double net = mt.afterTax() - mt.item().chestCost() * discount;
            if (net > bestNet) { bestNet = net; best = mt; }
        }

        boolean fromChest = chest.shownCost() != null;
        double cost;
        if (fromChest) {
            cost = chest.shownCost(); // the game already applies Paul's discount to this number
        } else {
            cost = floor.cost(matches.stream().map(Match::item).toList(), s.chestCosts.addUp()) * discount;
        }
        double value = tableValue + guaranteed + extraValue;
        double net = value - cost;
        return new Evaluation(matches, extras, tableValue, guaranteed, GuaranteedLoot.Shown.of(any, all), extraValue, cost, fromChest, net, Math.max(0, net),
                best == null ? "DUD" : best.item().key(), hasTarget, unpriced, unrecognised);
    }

    static double extraUnitAfterTax(String tag, Settings s, PriceBook prices) {
        Double raw = prices.unit(tag, s);
        return raw == null ? 0 : KismetCalculator.afterTax(raw, prices.market(tag, Market.BZ), s, prices);
    }
}
