package dev.lokaa.tyche.core;

import java.util.List;

/**
 * What to tell the player about rerolling the open chest, for dungeons and Kuudra alike: the calculators' answer, held against everything
 * that isn't known for sure. The panel shows it and the blocked rerolls go by it, so nothing else decides whether there is a verdict.
 *
 * @param answer the headline
 * @param firm   the answer is DON'T KISMET or OPEN and hangs on no guess, so a reroll may be held back
 * @param note   why there is no verdict, or what could still turn it around, or null
 */
public record ChestVerdict(Answer answer, boolean firm, String note) {

    public enum Answer { KISMET, DONT_KISMET,
        /** Don't reroll it either: it makes coins, and no other chest of the run that was seen makes more. */
        OPEN,
        /** This chest had the run's reroll. */
        REROLLED,
        /** Another chest of the run had it. */
        REROLL_USED,
        /** Something isn't known that could turn KISMET into a loss. */
        NONE }

    public static final String NO_FLOOR = "Floor unknown, so no verdict: /tyche floor <F1-M7>";
    public static final String SETUP = "Run /tyche setup";
    public static final String SET_FORGES = "Read Cooled Forges: /tyche setup";
    static final String NO_KISMET_PRICE = "No verdict: no price for a Kismet Feather";
    /** A Kuudra run gives one of its two chests, so nothing in this one is worth a Kismet. */
    public static final String TOOK_FREE = "Can't be opened: you took the Free Chest";
    public static final String NO_TIER = "Tier unknown, so no verdict: /tyche kuudra tier <tier>";

    public boolean kismet() {
        return answer == Answer.KISMET;
    }

    /** What to say of a chest that the game won't open, however good it is. A reroll would be wasted on it, so that is held back too. */
    public static ChestVerdict cantOpen(String why) {
        return new ChestVerdict(Answer.NONE, false, why);
    }

    /** Whether the run's reroll is gone, so that only which chest to open is left to say. */
    public boolean rerollUsed() {
        return answer == Answer.REROLLED || answer == Answer.REROLL_USED;
    }

    /** The headline, or null without a verdict. */
    public String headline() {
        return switch (answer) {
            case KISMET -> "KISMET";
            case DONT_KISMET -> "DON'T KISMET";
            case OPEN -> "OPEN";
            case REROLLED -> "ALREADY REROLLED";
            case REROLL_USED -> "REROLL USED";
            case NONE -> null;
        };
    }

    /**
     * What to say of a chest once the run's reroll is used. A click on the feather is held back then too.
     *
     * @param here whether this chest had it
     */
    public static ChestVerdict used(boolean here) {
        return new ChestVerdict(here ? Answer.REROLLED : Answer.REROLL_USED, true, null);
    }

    /**
     * @param j          the chest among the run's others
     * @param maxed      the same with every unread loot boost at its most, or null when there are none
     * @param noReroll   why it can't be rerolled although the run's reroll isn't used, or null
     * @param floorKnown false when nothing confirmed the floor
     * @param pricesOk   whether the prices are good enough for a firm answer
     */
    public static ChestVerdict dungeon(RunChests.Judgement j, RunChests.Judgement maxed, String noReroll, boolean floorKnown, boolean pricesOk) {
        // Opening a chest can't be taken back, so OPEN waits for the floor, the prices and the reroll of another chest, also one that
        // only more loot boosts would make worth it.
        boolean best = floorKnown && pricesOk && j.best() && j.instead() == null, open = best && (maxed == null || maxed.instead() == null);
        if (noReroll != null) return new ChestVerdict(open ? Answer.OPEN : Answer.DONT_KISMET, true, null);
        // The odds of a fresh chest differ too much between floors for a verdict: F6 loses about what M7 gains.
        if (!floorKnown) return new ChestVerdict(Answer.NONE, false, NO_FLOOR);
        if (j.gains() && j.doubt() != null) {
            return new ChestVerdict(Answer.NONE, false, "No verdict: your " + j.doubt() + " chest holds loot without a price");
        }
        if (Double.isInfinite(j.metrics().kismetCost()) && j.verdict().kind() != KismetCalculator.Kind.RNG_GUARANTEED) return new ChestVerdict(Answer.NONE, false, NO_KISMET_PRICE);
        // The prices settle nothing about a guaranteed drop.
        boolean sure = (pricesOk || j.verdict().kind() == KismetCalculator.Kind.RNG_GUARANTEED) && j.reason() != RunChests.Reason.KEY_WITHOUT_PRICE;
        // Where another chest is worth the reroll as it is, that advice stands, whatever boosts would do for this one.
        ChestVerdict v = decide(j.gains(), j.ev().unknown(), maxed == null ? null : maxed.gains() && maxed.doubt() == null && j.instead() == null,
                maxed == null ? 0 : maxed.verdict().delta(), sure, open, SETUP);
        if (v.answer() != Answer.DONT_KISMET || v.note() != null || !best || open) return v;
        return new ChestVerdict(v.answer(), v.firm(), "With every loot boost: reroll " + maxed.instead().chest() + " first. " + SETUP);
    }

    /**
     * @param maxed     the same with every unread boost at its most, or null when there are none
     * @param tierKnown false when neither the chest nor the player named the tier
     */
    public static ChestVerdict kuudra(KuudraCalculator.Result r, KuudraCalculator.Result maxed, String noReroll, boolean tierKnown, boolean pricesOk) {
        return kuudra(r, maxed, noReroll, tierKnown, pricesOk, SETUP);
    }

    /** @param toDo what the player can do about the unread boosts, a sentence without its full stop */
    public static ChestVerdict kuudra(KuudraCalculator.Result r, KuudraCalculator.Result maxed, String noReroll, boolean tierKnown, boolean pricesOk, String toDo) {
        if (noReroll != null) return new ChestVerdict(Answer.DONT_KISMET, true, null);
        if (!tierKnown) return new ChestVerdict(Answer.NONE, false, NO_TIER);
        if (Double.isInfinite(r.kismet())) return new ChestVerdict(Answer.NONE, false, NO_KISMET_PRICE);
        boolean open = r.current() > 0 && r.current() >= r.free() && r.unknown().isEmpty();
        return decide(r.kind() == KuudraCalculator.Kind.KISMET, r.unknown(), maxed == null ? null : maxed.kind() == KuudraCalculator.Kind.KISMET,
                maxed == null ? 0 : maxed.delta(), pricesOk, open, toDo);
    }

    private static ChestVerdict decide(boolean gains, List<String> unknown, Boolean maxedGains, double maxedDelta, boolean sure, boolean open, String toDo) {
        // Unknown loot can only make the chest worth more, so it never speaks against a DON'T KISMET.
        if (gains && !unknown.isEmpty()) return new ChestVerdict(Answer.NONE, false, "No verdict: no price for " + String.join(", ", unknown));
        if (gains && maxedGains != null && !maxedGains && maxedDelta <= 0) {
            return new ChestVerdict(Answer.NONE, false, "No verdict: it depends on boosts I haven't read. " + toDo);
        }
        if (gains) return new ChestVerdict(Answer.KISMET, false, null);
        if (maxedGains != null && maxedGains && unknown.isEmpty()) {
            return new ChestVerdict(Answer.DONT_KISMET, false, "With every loot boost: KISMET, " + KismetCalculator.fmtCoins(maxedDelta, true) + ". " + toDo);
        }
        return new ChestVerdict(sure && open ? Answer.OPEN : Answer.DONT_KISMET, sure, null);
    }
}
