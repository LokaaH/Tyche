package dev.lokaa.tyche.core;

import java.math.BigDecimal;
import java.math.MathContext;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.function.Function;

/** What the panel beside the list of slayers says: how far the RNG meter of each is, the one that the player is on first. */
public final class MeterOverview {

    private MeterOverview() {}

    /**
     * One slayer's meter.
     *
     * @param slayer its short name, "Zombie"
     * @param drop   name of the selected drop, or null when none is
     * @param stored Slayer XP in the meter
     * @param needed what fills it for that drop, or 0 when none is selected or that isn't known
     * @param pct    how far that is as a whole percentage, 100 only when it is full, or -1 without {@code needed}
     */
    public record Meter(String slayer, String drop, double stored, double needed, int pct) {

        public boolean ready() {
            return pct >= 100;
        }

        /** How full it is, from 0 to 1. */
        public double share() {
            return needed > 0 ? Math.clamp(stored / needed, 0, 1) : 0;
        }

        /** "23%" or "Ready", or null when that can't be said. */
        public String progress() {
            return pct < 0 ? null : ready() ? "Ready" : pct + "%";
        }

        /** What stands for this meter where it has one row: its progress, else the XP in it. */
        public String inShort() {
            return pct >= 0 ? progress() : brief(stored) + " XP" + (drop == null ? ", off" : "");
        }

        /** "157K XP stored, about 509K to go" */
        public String xp() {
            return brief(stored) + " XP stored" + (pct >= 0 && !ready() ? ", about " + brief(needed - stored) + " to go" : "");
        }
    }

    /**
     * The meters that were read. First the one of the slayer that the player is on or did last, or without any the one closest to done. Then
     * the others, the closest to done first, and at the end those of which that can't be said.
     *
     * @param states the saved state of a slayer by its id
     */
    public static List<Meter> of(Function<String, RngMeterState> states) {
        List<Meter> out = new ArrayList<>();
        Meter current = null;
        long latest = 0;
        for (Slayers.Slayer s : Slayers.all()) {
            RngMeterState st = states.apply(s.id());
            if (!st.known()) continue;
            LootItem it = s.meter().item(st.selected);
            double needed = st.needed(s.meter());
            Meter m = new Meter(s.type(), !st.hasSelection() ? null : it == null ? st.selectedName : it.name(), st.stored, needed, needed > 0 ? st.percent(needed) : -1);
            out.add(m);
            if (st.lastQuest > latest) {
                latest = st.lastQuest;
                current = m;
            }
        }
        out.sort(Comparator.comparingDouble((Meter m) -> m.pct() < 0 ? -1 : m.share()).reversed());
        if (current != null) {
            out.remove(current);
            out.addFirst(current);
        }
        return out;
    }

    /** The player is on a quest of this slayer, or just finished one. Returns whether the one before was another slayer's. */
    public static boolean quest(Slayers.Slayer slayer, Function<String, RngMeterState> states, long now) {
        long latest = 0;
        for (Slayers.Slayer s : Slayers.all()) latest = Math.max(latest, states.apply(s.id()).lastQuest);
        RngMeterState st = states.apply(slayer.id());
        if (latest > 0 && st.lastQuest == latest) return false;
        // Later than the others also when the computer's clock was put back.
        st.lastQuest = Math.max(now, latest + 1);
        return true;
    }

    /** A number in three digits: "820", "38.5K", "157K", "5.36M". */
    static String brief(double n) {
        BigDecimal v = BigDecimal.valueOf(Math.round(n)).round(new MathContext(3, RoundingMode.HALF_UP));
        int unit = v.compareTo(BigDecimal.valueOf(1_000_000_000)) >= 0 ? 3 : v.compareTo(BigDecimal.valueOf(1_000_000)) >= 0 ? 2 : v.compareTo(BigDecimal.valueOf(1_000)) >= 0 ? 1 : 0;
        String digits = v.movePointLeft(unit * 3).stripTrailingZeros().toPlainString();
        return digits + List.of("", "K", "M", "B").get(unit);
    }
}
