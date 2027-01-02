package dev.lokaa.tyche.core;

import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The chests of one run that were looked at. The run has one reroll for all of them, and you claim one, or two with a
 * Dungeon Chest Key, so a chest's verdict depends on the others. They are judged again each time, with the prices and
 * settings of that moment.
 *
 * <p>A key always counts at its Bazaar price. Whether you have one can't be told, because the game also takes it from your sack.
 */
public final class RunChests {

    /** A chest as it was last seen. */
    public record Seen(LootTables.Floor floor, ChestReading reading) {}

    /**
     * The run's chest to use the reroll on.
     *
     * @param delta what the reroll gains
     * @param after what the run's next claimed chest makes on average after it, before a key
     * @param gradeUnseen nothing says how the run scored, so it counts as S+
     */
    public record First(String chest, double delta, double after, boolean gradeUnseen) {}

    /** How the run's other chests decide the verdict of one that is worth rerolling on its own. */
    public enum Reason {
        NONE, OTHER_CHEST,
        /** The only one that goes with KISMET: another chest makes more, so it takes a key to claim both. */
        COUNTS_ON_KEY,
        KEY, KEY_WITHOUT_PRICE, ALL_CLAIMED
    }

    /**
     * @param other        the run's most profitable other chest, or null when none makes a profit before a key
     * @param otherProfit  its profit, less the key once a chest of the run is claimed, else 0
     * @param keyDue       opening this chest takes a key, or took one: another of the run was claimed first
     * @param key          what claiming a second chest costs, infinity when the price of a key isn't known
     * @param reason       what about the run decides the verdict, apart from {@code instead}
     * @param instead      the other chest that gains most from the reroll, if that is more than this one gains, or null. It doesn't
     *                     look at whether the reroll was used already
     * @param doubt        another chest whose loot the mod can't price or place, and that could turn this chest's KISMET around, or null
     * @param others       what the run's other chests hold, leaving out claimed ones
     * @param unpricedOther one of those that holds loot without a price, so that it may make more than it seems, or null
     * @param claims       how many of the run's chests are claimed
     * @param claimed      this chest is one of them
     * @param grade        the grade of the run's score, or null when that isn't known. It counts as S+ then
     * @param toBeat       what claiming this chest costs besides its own price, see {@link RunChests#toBeat}
     */
    public record Judgement(ChestEvaluator.Evaluation ev, KismetCalculator.Metrics metrics, KismetCalculator.Verdict verdict,
                            String other, double otherProfit, boolean keyDue, double key, Reason reason, First instead, String doubt,
                            List<ChestEvaluator.Evaluation> others, String unpricedOther, int claims, boolean claimed, String grade, double toBeat) {

        /** Whether the numbers say to use the run's reroll on this chest. Loot without a price can still speak against it. */
        public boolean gains() {
            return verdict.kind() == KismetCalculator.Kind.KISMET && instead == null;
        }

        /** What opening the chest makes you, with the key if it takes one. A key without a price counts as 0. */
        public double profit() {
            return ev.net() - keyCost();
        }

        /** Whether another chest makes more than this one. */
        private boolean otherIsBetter() {
            return other != null && otherProfit > Math.max(0, ev.currentProfit() - keyCost());
        }

        /**
         * Whether this chest makes coins and no other that was seen makes more, so that it is the one to open if nothing gets rerolled.
         * Never while loot or a key without a price leaves that open.
         */
        public boolean best() {
            return !claimed && claims < 2 && profit() > 0 && !otherIsBetter() && ev.unknown().isEmpty()
                    && unpricedOther == null && !(keyDue && Double.isInfinite(key));
        }

        /**
         * Why this chest isn't the one to open although it makes coins, in one line. Null when nothing about the run's other chests speaks
         * against it, or when another line of the panel says it: the reason, the chest to reroll first, or this chest's own loot or key without a price.
         */
        public String whyNotOpen() {
            if (profit() <= 0 || instead != null) return null;
            if (claims >= 2) return reason == Reason.ALL_CLAIMED ? null : ALL_CLAIMED;
            if (claimed || !ev.unknown().isEmpty() || keyDue && Double.isInfinite(key)) return null;
            if (otherIsBetter()) return reason == Reason.OTHER_CHEST ? null : "Your " + other + " chest makes more: " + KismetCalculator.fmtCoins(otherProfit, true);
            return unpricedOther == null ? null : "Your " + unpricedOther + " chest holds loot without a price";
        }

        /**
         * Which chest to open once the reroll is gone, in one line, or null when loot or a key without a price leaves that open.
         * It goes by the chests that were seen.
         */
        public String toOpen() {
            if (claims >= 2) return ALL_CLAIMED;
            if (!ev.unknown().isEmpty() || unpricedOther != null || keyDue && Double.isInfinite(key)) return null;
            double here = ev.currentProfit() - keyCost();
            if (otherIsBetter()) return "Open " + other + " instead: " + KismetCalculator.fmtCoins(otherProfit, true);
            // The Wood Chest costs nothing, so when no chest makes anything it is the one to open.
            return here > 0 || claims == 0 && other == null && ev.cost() == 0 ? OPEN : LEAVE;
        }

        /** The part of that a key costs. */
        public double keyCost() {
            return keyDue && Double.isFinite(key) ? key : 0;
        }

        /** The verdict's reroll limit, to compare with {@link #profit}. */
        public double rerollUnder() {
            return verdict.rerollUnder() > 0 ? verdict.rerollUnder() - keyCost() : 0;
        }
    }

    public static final String KEY = "DUNGEON_CHEST_KEY";
    /** What to do with a chest that can't be rerolled any more, for Kuudra's too. */
    public static final String OPEN = "Open this chest", LEAVE = "Not worth opening";
    public static final String ALL_CLAIMED = "You already claimed this run's chests.";
    /** More than any chest makes. Not infinite, because the maths subtracts it. */
    static final double OUT_OF_REACH = 1e15;

    /** By chest name. */
    private final Map<String, Seen> seen = new LinkedHashMap<>();

    /** Names of the chests only known from the run's menu at Croesus, which shows less of an item than the open chest. */
    private final Set<String> listed = new HashSet<>();

    /** Names of the chests bought. They are yours already, so they are no longer something to choose. */
    private final Set<String> bought = new HashSet<>();

    /** Names of the claimed chests that took a key. Once opened, a chest no longer says what it cost. */
    private final Set<String> tookKey = new HashSet<>();

    /** Names of the chests that your class milestone is too low for, and whether the chat said that of the whole run. An open chest may not say it itself. */
    private final Set<String> tooLow = new HashSet<>();
    private boolean refused = false;

    /** The grade of the run's score, or null when that isn't known. */
    private String grade = null;

    /** Tells what the run scored, or with null that nothing says it. */
    public void graded(String grade) {
        this.grade = grade;
    }

    static boolean sPlus(String grade) {
        return grade == null || grade.equals(ChestQuality.S_PLUS);
    }

    public void forget() {
        grade = null;
        seen.clear();
        listed.clear();
        bought.clear();
        tookKey.clear();
        tooLow.clear();
        refused = false;
    }

    /** A chest's lore says that your class milestone is too low for it. */
    public void tooLow(String chest) {
        tooLow.add(chest);
    }

    /** The chat says that your class milestone is too low for the run's chests. */
    void refused() {
        refused = true;
    }

    /** Whether this chest can't be opened for that reason. It is then none to choose or to reroll. */
    public boolean isTooLow(String chest) {
        return refused || tooLow.contains(chest);
    }

    /** The chests of the run's menu, with each that can't be opened saying so itself. */
    public List<CroesusProfits.Seen> withTooLow(List<CroesusProfits.Seen> listed) {
        for (CroesusProfits.Seen c : listed) if (c.reading().tooLow()) tooLow(c.reading().title());
        return listed.stream().map(c -> c.reading().canOpen() && isTooLow(c.reading().title()) ? new CroesusProfits.Seen(c.slot(), c.reading().withTooLow()) : c).toList();
    }

    public void bought(String chest) {
        Seen last = seen.get(chest);
        if (last != null && last.reading().needsChestKey() || bought.stream().anyMatch(b -> !b.equals(chest))
                || seen.values().stream().anyMatch(c -> c != last && c.reading().alreadyOpened())) tookKey.add(chest);
        bought.add(chest);
    }

    public Collection<Seen> all() {
        return seen.values();
    }

    /** Remembers the open chest, in place of what it held before. */
    public void see(LootTables.Floor floor, ChestReading reading) {
        // Another floor means another run, or that the floor was read wrong before.
        seen.values().removeIf(c -> !c.floor().id().equals(floor.id()));
        listed.remove(floor.chestName());
        Seen last = seen.put(floor.chestName(), new Seen(floor, reading));
        if (last != null && last.reading().needsChestKey() && reading.alreadyOpened()) tookKey.add(floor.chestName());
    }

    /** Remembers a chest as the run's menu at Croesus lists it, unless it was opened itself since its last change. */
    public void list(LootTables.Floor floor, ChestReading reading) {
        String name = floor.chestName();
        Seen last = seen.get(name);
        if (last == null || listed.contains(name) || !last.floor().id().equals(floor.id()) || reading.alreadyOpened() && !last.reading().alreadyOpened()) {
            see(floor, reading);
            listed.add(name);
        }
    }

    /** A chest was rerolled, so the menu knows better what it holds until it is looked at again. */
    void changed(String chest) {
        if (seen.containsKey(chest)) listed.add(chest);
    }

    /** One of the run's chests with what it holds. */
    private record Chest(LootTables.Floor floor, ChestReading reading, ChestEvaluator.Evaluation ev) {
        String name() {
            return floor.chestName();
        }

        boolean known() {
            return ev.unknown().isEmpty();
        }
    }

    /**
     * The run as it stands.
     *
     * @param open    its chests that can still be claimed, by name
     * @param profits what each of them gives when it is claimed instead of another
     * @param fresh   see {@link #metrics}
     * @param claims  how many are claimed
     * @param key     what a key costs, infinity when that isn't known
     */
    private record Standing(Map<String, Chest> open, Map<String, Double> profits, Map<String, KismetCalculator.Metrics> fresh, int claims, double key,
                            String grade, Settings s, PriceBook prices) {

        Standing(Map<String, Chest> open, int claims, double key, String grade, Settings s, PriceBook prices) {
            this(open, new LinkedHashMap<>(), new HashMap<>(), claims, key, grade, s, prices);
            for (Chest c : open.values()) profits.put(c.name(), c.ev().currentProfit());
        }

        /** What a fresh chest in place of this one makes, worked out once. */
        KismetCalculator.Metrics metrics(LootTables.Floor floor) {
            return fresh.computeIfAbsent(floor.chestName(), name -> KismetCalculator.compute(floor, s, prices));
        }

        KismetCalculator.Verdict verdict(Chest c, KismetCalculator.Metrics m, double toBeat) {
            return KismetCalculator.verdict(c.floor(), s, m, c.ev().currentProfit(), c.ev().hasRngTarget(), toBeat);
        }

        KismetCalculator.Verdict verdict(Chest c, KismetCalculator.Metrics m) {
            return verdict(c, m, toBeat(profits, c.name(), claims, key));
        }

        /**
         * Another chest with loot that nothing gives a price for, which leaves it open whether the reroll belongs on this one, or null: that
         * loot could make this one not worth rerolling, or if it is worth nothing, the other chest gains more.
         */
        String doubt(Chest c, KismetCalculator.Metrics m, double delta) {
            Map<String, Double> most = new LinkedHashMap<>(profits);
            String unknown = null;
            for (Chest other : open.values()) {
                if (other.name().equals(c.name()) || other.known()) continue;
                KismetCalculator.Verdict theirs = verdict(other, metrics(other.floor()));
                if (other.reading().noRerollReason() == null && theirs.kind() == KismetCalculator.Kind.KISMET && theirs.delta() > delta) return other.name();
                most.put(other.name(), OUT_OF_REACH);
                unknown = other.name();
            }
            if (unknown == null) return null;
            return verdict(c, m, toBeat(most, c.name(), claims, key)).kind() == KismetCalculator.Kind.KISMET ? null : unknown;
        }

        /** The chest that gains most from the reroll. One is left out when unknown loot could speak against it. */
        First first() {
            First most = null;
            for (Chest c : open.values()) {
                if (c.reading().noRerollReason() != null || !c.known()) continue;
                KismetCalculator.Metrics m = metrics(c.floor());
                KismetCalculator.Verdict v = verdict(c, m);
                if (v.kind() != KismetCalculator.Kind.KISMET || most != null && v.delta() <= most.delta() || doubt(c, m, v.delta()) != null) continue;
                most = new First(c.name(), v.delta(), v.expectedRerollNet(), grade == null);
            }
            return most;
        }
    }

    /** @param reading of the chest that is open now, on {@code floor}, or null for only what was seen before */
    private Standing standing(LootTables.Floor floor, ChestReading reading, String grade, Settings any, PriceBook prices) {
        Settings s = any.forGrade(sPlus(grade));
        Map<String, Seen> now = new LinkedHashMap<>();
        if (reading != null) now.put(floor.chestName(), new Seen(floor, reading));
        for (Seen c : seen.values()) if (c.floor().id().equals(floor.id())) now.putIfAbsent(c.floor().chestName(), c);
        Set<String> claimed = new HashSet<>(bought);
        Map<String, Chest> open = new LinkedHashMap<>();
        boolean asksForKey = false;
        for (Seen c : now.values()) {
            String name = c.floor().chestName();
            if (c.reading().alreadyOpened()) claimed.add(name);
            // The button asks for a key once a chest of the run is claimed, also when the mod didn't see that happen.
            asksForKey |= c.reading().needsChestKey();
            if (!claimed.contains(name) && !c.reading().tooLow() && !isTooLow(name)) open.put(name, new Chest(c.floor(), c.reading(), ChestEvaluator.evaluate(c.floor(), s, prices, c.reading())));
        }
        return new Standing(open, Math.max(claimed.size(), asksForKey ? 1 : 0), keyPrice(s, prices), grade, s, prices);
    }

    /** The chest to use the run's reroll on, going by all that were seen, or null when none gains from it. Not whether the reroll is left. */
    public First first(Settings s, PriceBook prices) {
        return seen.isEmpty() ? null : standing(seen.values().iterator().next().floor(), null, grade, s, prices).first();
    }

    /** Whether rerolling any of them would leave a chest that pays for a key and what it has to make on top, at these prices or at any lower ones of what a reroll could bring. */
    boolean worthKey(Settings any, PriceBook prices) {
        if (seen.isEmpty()) return false;
        Standing run = standing(seen.values().iterator().next().floor(), null, grade, any, prices);
        for (Chest c : run.open().values()) {
            if (c.reading().noRerollReason() != null || !c.known()) continue;
            KismetCalculator.Verdict v = run.verdict(c, run.metrics(c.floor()));
            double left = v.expectedRerollNet() - run.key();
            if (v.kind() == KismetCalculator.Kind.KISMET && left > 0 && left >= any.keyMinProfit) return true;
        }
        return false;
    }

    /**
     * Whether the chest to reroll first, and the verdict of the open one, are the same for every price in the range. A fresh chest never
     * gains from a lower price, so a chest gains the least with all of them at their least. The one to reroll first is certain when even
     * that is more than any other can gain.
     *
     * @param reading of the chest that is open now, on {@code floor}, or null for only the chest to reroll first
     */
    public boolean settled(LootTables.Floor floor, ChestReading reading, Settings s, PriceRange range) {
        if (reading == null) {
            if (seen.isEmpty()) return true;
            floor = seen.values().iterator().next().floor();
        }
        Standing low = standing(floor, reading, grade, s, range.least()), high = standing(floor, reading, grade, s, range.most());
        Map<String, Double> least = new HashMap<>(), most = new HashMap<>();
        for (Chest c : low.open().values()) {
            boolean own = reading != null && c.name().equals(floor.chestName());
            // Loot without a price leaves more open than these prices, unless there is no other chest to choose.
            if (!c.known() && low.open().size() > 1) return false;
            KismetCalculator.Verdict worst = low.verdict(c, low.metrics(c.floor()));
            KismetCalculator.Verdict best = high.verdict(high.open().get(c.name()), high.metrics(c.floor()));
            if (own && worst.kind() != best.kind()) return false;
            if (c.reading().noRerollReason() != null || !c.known() || best.kind() != KismetCalculator.Kind.KISMET) continue;
            least.put(c.name(), worst.delta());
            most.put(c.name(), best.delta());
        }
        if (most.isEmpty()) return true; // none gains, whatever the prices
        for (String first : most.keySet()) {
            double sure = least.get(first);
            if (sure > 0 && most.entrySet().stream().allMatch(e -> e.getKey().equals(first) || e.getValue() < sure)) return true;
        }
        return false;
    }

    /** Judges a chest as if the run had scored below S+, or returns null when what it scored is known. */
    public Judgement judgeBelowSPlus(LootTables.Floor floor, ChestReading reading, Settings s, PriceBook prices) {
        return grade != null ? null : judge(floor, reading, "below S+", s, prices);
    }

    /** Judges a chest against the others that were seen. */
    public Judgement judge(LootTables.Floor floor, ChestReading reading, Settings s, PriceBook prices) {
        return judge(floor, reading, grade, s, prices);
    }

    private Judgement judge(LootTables.Floor floor, ChestReading reading, String grade, Settings any, PriceBook prices) {
        Standing run = standing(floor, reading, grade, any, prices);
        Settings s = run.s();
        String name = floor.chestName();
        boolean isClaimed = !run.open().containsKey(name);
        Chest chest = isClaimed ? new Chest(floor, reading, ChestEvaluator.evaluate(floor, s, prices, reading)) : run.open().get(name);
        ChestEvaluator.Evaluation ev = chest.ev();
        Map<String, Double> profits = run.profits();
        int claims = run.claims();
        double key = run.key();
        KismetCalculator.Metrics m = run.metrics(floor);
        KismetCalculator.Verdict v = run.verdict(chest, m);
        boolean gains = v.kind() == KismetCalculator.Kind.KISMET;
        String other = best(profits, name);
        double otherProfit = other == null ? 0 : profits.get(other);
        Reason reason = Reason.NONE;
        if (gains) {
            double noKey = toBeat(profits, name, 0, Double.POSITIVE_INFINITY);
            if (claims == 0 && run.verdict(chest, m, noKey).kind() != KismetCalculator.Kind.KISMET) reason = Reason.COUNTS_ON_KEY;
        } else if (run.verdict(chest, m, 0).kind() == KismetCalculator.Kind.KISMET) {
            if (claims >= 2) {
                reason = Reason.ALL_CLAIMED;
            } else if (claims == 1) {
                reason = Double.isInfinite(key) ? Reason.KEY_WITHOUT_PRICE : otherProfit > key ? Reason.OTHER_CHEST : Reason.KEY;
            } else {
                // Without its price, a key may or may not be cheap enough. If even a free one wouldn't do, it doesn't matter.
                boolean keyMatters = Double.isInfinite(key)
                        && run.verdict(chest, m, toBeat(profits, name, 0, 0)).kind() == KismetCalculator.Kind.KISMET;
                reason = keyMatters ? Reason.KEY_WITHOUT_PRICE : Reason.OTHER_CHEST;
            }
        }
        First instead = run.first();
        String doubt = gains ? run.doubt(chest, m, v.delta()) : null;
        boolean sure = gains && doubt == null && chest.known() && !isClaimed && reading.noRerollReason() == null;
        if (instead != null && (instead.chest().equals(name) || sure && v.delta() >= instead.delta())) instead = null;
        // The first chest you claimed took no key, even if the others ask for one since.
        boolean keyDue = isClaimed ? reading.needsChestKey() || tookKey.contains(name) : claims > 0;
        if (claims > 0 && other != null && Double.isFinite(key)) otherProfit -= key;
        List<ChestEvaluator.Evaluation> others = run.open().values().stream().filter(c -> !c.name().equals(name)).map(Chest::ev).toList();
        String unpricedOther = run.open().values().stream().filter(c -> !c.name().equals(name) && !c.known()).map(Chest::name).findFirst().orElse(null);
        return new Judgement(ev, m, v, other, otherProfit, keyDue, key, reason, instead, doubt, others, unpricedOther, claims, isClaimed, grade, toBeat(profits, name, claims, key));
    }

    /** What a Dungeon Chest Key costs to buy at once. Infinity when its price isn't known. */
    static double keyPrice(Settings s, PriceBook prices) {
        Double manual = s.manualPrices.get(KEY);
        if (manual != null) return manual;
        PriceBook.Entry e = prices.get(KEY);
        return e == null || e.sellOffer() <= 0 ? Double.POSITIVE_INFINITY : e.sellOffer();
    }

    private static int claims(double key) {
        return Double.isFinite(key) ? 2 : 1;
    }

    /**
     * What claiming a chest costs besides its own price. You claim the best chest for free and the second best for a key
     * where it makes more than that. So a chest that is to be claimed pushes out the best other one or needs the key,
     * whichever is cheaper, and the key it needs may have paid for the second best other one.
     *
     * @param claimed how many of the run's chests are bought
     */
    static double toBeat(Map<String, Double> profits, String chest, int claimed, double key) {
        if (claimed >= claims(key)) return OUT_OF_REACH;
        double first = 0, second = 0;
        for (Map.Entry<String, Double> p : profits.entrySet()) {
            if (p.getKey().equals(chest)) continue;
            double profit = p.getValue();
            second = Math.max(second, Math.min(first, profit));
            first = Math.max(first, profit);
        }
        return claimed == 0 ? Math.min(first, Math.max(second, key)) : Math.max(first, key);
    }

    /** The most profitable chest besides this one, or null when none makes a profit. */
    private static String best(Map<String, Double> profits, String besides) {
        String best = null;
        for (Map.Entry<String, Double> p : profits.entrySet()) {
            if (p.getKey().equals(besides) || p.getValue() <= 0) continue;
            if (best == null || p.getValue() > profits.get(best)) best = p.getKey();
        }
        return best;
    }
}
