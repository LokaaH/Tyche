package dev.lokaa.tyche.core;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Predicate;

/** Ranks a floor's or slayer's RNG meter drops and says what to do with the meter right now. */
public final class RngMeterAdvisor {

    private RngMeterAdvisor() {}

    /**
     * @param required   score the drop needs
     * @param offPercent how full the meter is, in whole percent, when it should be deselected until it is full. 100 for never
     * @param netValue   what one from a full meter adds to the run it comes in, after tax: see {@link #value}
     * @param coinsPerRun coins per run the meter adds with this drop, deselected from {@code offPercent} on
     * @param priced      whether it has a live price or one the player set. Without one it can't be shown to be better or worse
     */
    public record Option(LootItem item, double required, int offPercent, double netValue, double coinsPerRun, boolean priced) {
        /** The score that is that full. It goes by whole percent so that the advice changes just when the percentage shown gets there. */
        public double offScore() {
            return required * offPercent / 100;
        }

        /** Whether it should ever be deselected. A drop that is likely anyway, or a meter that fills in a few runs, isn't worth the trouble. */
        public boolean everOff() {
            return offPercent < 100;
        }
    }

    /** SELECT it, KEEP it selected, turn it OFF, leave it off and WAIT, or CLAIM a full meter. */
    public enum Action { SELECT, KEEP, TURN_OFF, WAIT, CLAIM }

    /**
     * What to do with a floor's meter. Its menu and the chat both go by this, so they always say the same.
     *
     * @param target the drop to work towards
     * @param action what to do about it
     * @param wrong  the selected drop when that isn't the target and should be deselected, else null
     */
    public record Advice(Option target, Action action, Option wrong) {

        /** What to do in a few words, for the menu's list of meters. It goes beside the selected drop, so it doesn't repeat that one's name.
         * @param unit {@link Slayers#unit}. */
        public String inShort(RngMeterState st, String unit) {
            String name = target.item().name();
            if (wrong != null) return "Go for " + name;
            return switch (action) {
                case KEEP -> st.stored >= target.required() ? "drops in your next " + unit : "the right drop";
                case TURN_OFF -> "deselect it until it's full";
                case SELECT -> "select " + name;
                case WAIT -> "select " + name + " once full";
                case CLAIM -> "full, select " + name;
            };
        }

        /** Whether something has to be changed in the meter now, or progress or a sure drop is lost. */
        public boolean urgent() {
            return wrong != null || action == Action.TURN_OFF || action == Action.CLAIM;
        }
    }

    /** How many times as much per run a drop has to earn before it replaces the player's own, so that small price moves don't flip the advice. */
    static final double CLEARLY_BETTER = 1.1;

    /**
     * @param notCompared meter drops of this floor that the mod's loot table has no value for
     * @param perRun      score an average run puts in the meter
     * @param usualRun    the same for a run of 300 points, which the points to deselect at go by. The player's own average makes no
     *                    difference worth having there, and it moves after every run, which would turn the advice back and forth
     * @param ready       whether every drop's odds are worked out. For a few seconds after the start, or after a boost changed, some are
     *                    only estimated, and then the order can be wrong: see {@link ChestQuality#warmUpMeter}
     * @param preferred   the drop to go for whatever the others earn, or null: a dye or the burger by {@link Settings#prefers}
     */
    public record Ranking(List<Option> options, List<String> notCompared, double perRun, double usualRun, boolean ready, Option preferred) {
        /** Runs left until the stored score reaches a goal. */
        public int runsTo(RngMeterState st, double score) {
            return (int) Math.max(0, Math.ceil((score - Math.max(0, st.stored)) / perRun));
        }

        /** The drop that earns the most of those with a price, or null when none earns anything. */
        public Option best() {
            for (Option o : options) if (o.priced()) return o.coinsPerRun() > 0 ? o : null;
            return null;
        }

        public Option of(String keyOrTag) {
            if (keyOrTag == null) return null;
            for (Option o : options) {
                if (o.item().key().equals(keyOrTag) || o.item().tag().equals(keyOrTag)) return o;
            }
            return null;
        }
    }

    private static final int MAX_CACHE = 2000;
    private static final Map<Meter, RngMeterPolicy.Result> POLICIES = new HashMap<>();

    /**
     * What a policy hangs on, rounded so that next to nothing changes it.
     *
     * @param drop   the chance that the meter raises, or null for one of a chest that draws once
     * @param plain  in millionths
     * @param perRun rounded to 10, so that small changes in the average run score don't trigger a new solve
     */
    private record Meter(Drop drop, long plain, long required, double perRun) {}

    private record Drop(String table, int quality, String key) {}

    private record Asked(String key, double other) {}

    /** By chest as long as that is kept, what its drops add. The panel asks a few times a second, nearly always with the same prices. */
    private static final Map<FreshChest, Map<Asked, RngMeterPolicy.Added>> ADDED = Collections.synchronizedMap(new WeakHashMap<>());

    /**
     * How likely a run gives a drop, by its top chest.
     *
     * @param table the chest's loot table, or null for a drop that none has
     * @param plain chance without the meter, 0 to 1
     */
    record Chance(String table, int quality, String key, double plain) {
        /** Whether what the meter does to it is worked out for this chest. Until then it counts as a drop of a chest that draws once. */
        boolean exact() {
            return table != null && MeterOdds.ready(table, quality, key);
        }
    }

    private static int offPercent(Chance chance, double required, double usualRun) {
        return (int) Math.round(100 * policy(chance, required, usualRun).offScore() / required);
    }

    private static RngMeterPolicy.Result policy(Chance chance, double required, double perRun) {
        double run = Math.max(10, Math.round(perRun / 10) * 10);
        boolean exact = chance.exact();
        Meter key = new Meter(exact ? new Drop(chance.table(), chance.quality(), chance.key()) : null, Math.round(chance.plain() * 1e6), Math.round(required), run);
        if (POLICIES.size() > MAX_CACHE) POLICIES.clear();
        return POLICIES.computeIfAbsent(key, k -> RngMeterPolicy.solve(weight -> exact
                ? MeterOdds.raised(chance.table(), chance.quality(), chance.key(), chance.plain(), weight) : MeterOdds.once(chance.plain(), weight), required, run));
    }

    /**
     * What the progress in a meter that isn't full is worth in coins: what a reroll that gets the drop early costs. From the same maths as
     * the advice, by the top chest and what it holds on average. The filled share of a drop where the score it needs isn't known.
     */
    static double progressWorth(LootTables.Floor top, LootItem it, Settings.FloorSettings fs, double pct, Settings any, PriceBook prices) {
        Settings s = any.forGrade(true).overManyRuns(); // which it fills over
        KismetCalculator.Metrics m = KismetCalculator.compute(top, s, prices, 0);
        KismetCalculator.Row row = m.row(it.key());
        int quality = ChestQuality.quality(top.table(), s);
        MeterOdds.prepare(top.table(), quality, it.key()); // one drop is worked out in no time, unlike all of a meter's
        RngMeterPolicy.Added one = value(top, quality, m, row, others(top, s, prices));
        double share = Math.clamp(pct / 100, 0, 1);
        if (fs.rngRequired <= 0) return share * Math.max(0, one.sure());
        return policy(new Chance(top.table(), quality, it.key(), row.adjProb()), fs.rngRequired, fs.rngRunScore * s.boosts.meterFill())
                .progress(share * fs.rngRequired).coins(one);
    }

    /**
     * What one of a drop adds to a run. Until that is worked out it is what the drop makes on its own.
     *
     * @param m     the top chest without anything selected
     * @param other from {@link #others}
     */
    private static RngMeterPolicy.Added value(LootTables.Floor top, int quality, KismetCalculator.Metrics m, KismetCalculator.Row row, double other) {
        String key = row.item().key();
        if (!MeterOdds.ready(top.table(), quality, key)) return RngMeterPolicy.Added.always(row.netProfit());
        return ADDED.computeIfAbsent(m.fresh(), f -> new ConcurrentHashMap<>())
                .computeIfAbsent(new Asked(key, other), a -> m.fresh().adds(key, top.table(), quality, other));
    }

    /** What the best of a run's lower chests makes on average. You only claim one, so what the top chest makes on top of that counts. */
    private static double others(LootTables.Floor top, Settings s, PriceBook prices) {
        double best = 0;
        for (LootTables.Floor f : LootTables.tables()) {
            if (f.id().equals(top.id()) && f != top) best += KismetCalculator.compute(f, s, prices, 0).fresh().gainOver(best);
        }
        return best;
    }

    /** The drops the floor's meter offers, as far as the loot table has them. */
    public static List<LootItem> drops(LootTables.Floor floor, RngMeterState st) {
        return floor.items().stream().filter(it -> offered(floor, st, it)).toList();
    }

    private static boolean offered(LootTables.Floor floor, RngMeterState st, LootItem it) {
        return it.rngEligible() && st.required(floor.id(), it.tag()) > 0;
    }

    /**
     * Every drop the floor's meter offers, best first. Filling a meter takes far longer than a price spike lasts, so
     * this goes by the week's average prices where the book has them. Client thread only.
     */
    public static Ranking rank(LootTables.Floor floor, RngMeterState st, Settings now, PriceBook prices) {
        Settings s = now.overManyRuns();
        PriceBook week = prices.averaged();
        Slayers.Slayer slayer = Slayers.of(floor.id());
        if (slayer != null) return SlayerMeter.rank(slayer, st, s, week);
        KismetCalculator.Metrics m = KismetCalculator.compute(floor, s, week, 0);
        double perRun = st.runScore * s.boosts.meterFill(), usualRun = RngMeterState.DEFAULT_RUN_SCORE * s.boosts.meterFill();
        int quality = ChestQuality.quality(floor.table(), s);
        double other = others(floor, s, week);
        List<Option> out = new ArrayList<>();
        Set<String> priced = new HashSet<>();
        boolean ready = true;
        for (KismetCalculator.Row row : m.rows()) {
            LootItem it = row.item();
            if (!offered(floor, st, it)) continue;
            double required = st.required(floor.id(), it.tag());
            priced.add(it.tag());
            Chance chance = new Chance(floor.table(), quality, it.key(), row.adjProb());
            ready &= chance.exact();
            RngMeterPolicy.Added one = value(floor, quality, m, row, other);
            out.add(new Option(it, required, offPercent(chance, required, usualRun), Math.max(0, one.sure()), policy(chance, required, perRun).gain().coins(one),
                    s.manualPrices.containsKey(it.tag()) || week.get(it.tag()) != null));
        }
        out.sort(Comparator.comparingDouble(Option::coinsPerRun).reversed());
        List<String> missing = new ArrayList<>();
        for (String tag : RngMeterTable.floor(floor.id()).keySet()) if (!priced.contains(tag)) missing.add(tag);
        return ranking(out, missing, perRun, usualRun, ready, now, now::prefers);
    }

    /** @param prefers whether the player goes for the drop with this id whatever the others earn */
    static Ranking ranking(List<Option> options, List<String> notCompared, double perRun, double usualRun, boolean ready, Settings s, Predicate<String> prefers) {
        List<Option> out = options.stream().map(o -> !s.keeps(o.item().tag()) ? o
                : new Option(o.item(), o.required(), 100, o.netValue(), o.coinsPerRun(), o.priced())).toList();
        return new Ranking(out, notCompared, perRun, usualRun, ready, out.stream().filter(o -> prefers.test(o.item().tag())).findFirst().orElse(null));
    }

    /**
     * The drops, by what they count as ({@link Slayers#sold}), that can turn out to be the best once their average prices are in: those without any price yet, and
     * those worth at least a fifth of the best one now. For the rest the current price would have to be a crash to
     * under a fifth of the usual one. None with a drop that the player prefers, because no price changes that.
     */
    public static List<LootItem> contenders(Ranking ranking, Settings s, PriceBook prices) {
        if (ranking.preferred() != null) return List.of();
        List<LootItem> unpriced = new ArrayList<>(), close = new ArrayList<>();
        PriceBook week = prices.averaged();
        double best = ranking.options().isEmpty() ? 0 : ranking.options().get(0).coinsPerRun();
        for (Option o : ranking.options()) {
            LootItem it = Slayers.sold(o.item());
            boolean priced = s.manualPrices.containsKey(it.tag()) || week.forItem(it).sellOffer() > 0;
            if (!priced) unpriced.add(it);
            else if (o.coinsPerRun() * 5 >= best) close.add(it);
        }
        close.addAll(unpriced);
        return close;
    }

    /**
     * What to do with the meter: work towards the drop that earns the most. The player's own drop stays the target when
     * it earns about as much, and when its value isn't known, because then nothing shows that it is wrong. Null while
     * the meter or what the selected drop needs hasn't been read, and when no drop is worth it. A {@link Ranking#preferred} drop is always the target.
     *
     * <p>Remembers in the state what it said. Otherwise a price that moves a little would bring a drop back right after the player
     * deselected it on this advice.
     */
    public static Advice advise(LootTables.Floor floor, RngMeterState st, Ranking ranking) {
        if (!st.known()) return null;
        Option own = own(floor, st, ranking, st.hasSelection() || st.goal == null ? st.chosen() : st.goal);
        if (own == null && st.hasSelection()) return null;
        if (ranking.preferred() != null) {
            // Prices have no say in it, so there is nothing to remember.
            st.goal = st.wrong = null;
            return advice(ranking.preferred(), own, st);
        }
        Option target = own;
        if (own == null) {
            target = ranking.best() != null ? ranking.best() : ranking.of(floor.defaultRngTarget());
        } else if (own.priced()) {
            // Once called wrong, a drop stays wrong until it earns as much as the one to go for.
            Option goal = st.hasSelection() && st.chosen().equals(st.wrong) ? ranking.of(st.goal) : null;
            if (goal != null && goal.priced() && goal.coinsPerRun() > own.coinsPerRun()) target = goal;
            Option best = ranking.best();
            if (best != null && best.coinsPerRun() > target.coinsPerRun() * CLEARLY_BETTER) target = best;
        }
        // An estimate isn't worth remembering.
        st.goal = target == null || !target.priced() || !ranking.ready() ? null : target.item().key();
        st.wrong = ranking.ready() && target != null && target != own && st.hasSelection() ? st.chosen() : null;
        return target == null ? null : advice(target, own, st);
    }

    private static Advice advice(Option target, Option own, RngMeterState st) {
        Option wrong = st.hasSelection() && target != own ? own : null;
        return new Advice(target, action(target, st, st.hasSelection() && wrong == null), wrong);
    }

    /** @return null when there is no such drop or its requirement isn't known */
    private static Option own(LootTables.Floor floor, RngMeterState st, Ranking ranking, String chosen) {
        if (chosen == null) return null;
        Option o = ranking.of(chosen);
        if (o != null) return o;
        double required = st.required(floor.id(), chosen);
        return required > 0 ? unlisted(chosen, required, ranking.usualRun(), Slayers.of(floor.id())) : null;
    }

    /**
     * A drop outside the loot table. Nothing shows that one is wrong, except for a slayer's that can't be sold: it is known to earn nothing.
     * Requirements are 300 points per drop chance, or a slayer's XP for it, so they give its chance too.
     */
    private static Option unlisted(String name, double required, double usualRun, Slayers.Slayer slayer) {
        LootItem it = new LootItem(name, name, name, LootItem.Market.NONE, 0, 0, 1, 0, List.of());
        return new Option(it, required, offPercent(new Chance(null, 0, name, Math.min(1, (slayer == null ? 300 : slayer.xpPerDrop()) / required)), required, usualRun), 0, 0, slayer != null && slayer.unsold().containsKey(name));
    }

    /** What to do about one drop, given whether it is the selected one. */
    static Action action(Option o, RngMeterState st, boolean selected) {
        if (st.stored >= o.required()) return selected ? Action.KEEP : Action.CLAIM;
        if (st.stored >= o.offScore()) return selected ? Action.TURN_OFF : Action.WAIT;
        return selected ? Action.KEEP : Action.SELECT;
    }
}
