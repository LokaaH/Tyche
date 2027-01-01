package dev.lokaa.tyche.core;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Ranks the drops of a slayer's RNG meter for {@link RngMeterAdvisor}, which treats them like a floor's from there on.
 *
 * <p>What a selected drop does is simpler than in a chest. The wiki has its chance as base x (1 + Magic Find / 100) x (1 + 2 x progress),
 * and as every drop is rolled on its own, one more copy adds just what it sells for, or what the item it crafts does ({@link Slayers.Drop#sold}).
 */
final class SlayerMeter {

    private SlayerMeter() {}

    /** Bosses are counted in groups when a meter takes more of them than this, as for a dye. The maths goes boss by boss otherwise. */
    private static final int MOST_STEPS = 4000;
    private static final int MAX_CACHE = 2000;

    /** @param chance of the drop in millionths of a percent, with Magic Find */
    private record Asked(long chance, long required, long perBoss) {}

    /** @param gain extra copies per boss that the meter brings */
    private record Play(double offScore, double gain) {}

    private static final Map<Asked, Play> PLAYS = new HashMap<>();

    static RngMeterAdvisor.Ranking rank(Slayers.Slayer slayer, RngMeterState st, Settings s, PriceBook week) {
        int tier = slayer.tier(st);
        double perBoss = slayer.xp(tier) * s.boosts.meterFill();
        List<RngMeterAdvisor.Option> out = new ArrayList<>();
        for (Slayers.Drop d : slayer.drops()) {
            LootItem it = d.item(), sold = d.sold();
            // A menu that was read says what the meter has. The wiki can be behind.
            if (!st.offered.isEmpty() && !st.offered.contains(it.tag())) continue;
            double required = st.required(slayer.id(), it.tag());
            if (required <= 0) continue;
            boolean drops = d.chances().get(tier - 1) > 0 && (st.level == 0 || st.level >= d.level());
            Play play = drops ? play(d.chances().get(tier - 1) * (1 + st.magicFind / 100.0), required, perBoss) : new Play(required, 0);
            double value = KismetCalculator.afterTax(sold, s, week) * d.amounts().get(tier - 1);
            boolean priced = KismetCalculator.hasPrice(sold.tag(), s, week);
            out.add(new RngMeterAdvisor.Option(it, required, (int) Math.round(100 * play.offScore() / required), value, play.gain() * value, priced));
        }
        out.sort(Comparator.comparingDouble(RngMeterAdvisor.Option::coinsPerRun).reversed());
        List<String> unsold = new ArrayList<>(slayer.unsold().keySet());
        if (s.goesForBurger(slayer)) {
            // It has no value to rank it by, and needs none to be the one to go for.
            double required = st.required(slayer.id(), Slayers.BURGER);
            LootItem burger = new LootItem(Slayers.BURGER, Slayers.BURGER, Slayers.BURGER, LootItem.Market.NONE, 0, 0, 1, 0, List.of());
            Play play = play(100.0 * slayer.xpPerDrop() / slayer.unsold().get(Slayers.BURGER) * (1 + st.magicFind / 100.0), required, perBoss);
            out.add(new RngMeterAdvisor.Option(burger, required, (int) Math.round(100 * play.offScore() / required), 0, 0, false));
            unsold.remove(Slayers.BURGER);
        }
        return RngMeterAdvisor.ranking(out, unsold, perBoss, perBoss, true, s, tag -> s.prefers(slayer, tag));
    }

    private static Play play(double percent, double required, double perBoss) {
        if (PLAYS.size() > MAX_CACHE) PLAYS.clear();
        return PLAYS.computeIfAbsent(new Asked(Math.round(percent * 1e6), Math.round(required), Math.round(perBoss)), k -> {
            double chance = k.chance() / 1e8;
            int group = (int) Math.max(1, Math.ceil((double) k.required() / k.perBoss() / MOST_STEPS));
            RngMeterPolicy.Result r = RngMeterPolicy.solve(weight -> 1 - Math.pow(1 - Math.min(1, chance * weight), group), k.required(), (double) k.perBoss() * group);
            return new Play(r.offScore(), r.gainPerRun() / group);
        });
    }
}
