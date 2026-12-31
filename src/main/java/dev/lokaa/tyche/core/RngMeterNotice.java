package dev.lokaa.tyche.core;

import dev.lokaa.tyche.core.RngMeterAdvisor.Advice;
import dev.lokaa.tyche.core.RngMeterAdvisor.Option;

/**
 * What to tell the player about a floor's RNG meter after a run.
 *
 * @param text     the chat line, without its button
 * @param button   label of the button that opens the meter, or null for no button
 * @param drop     the drop to click there, or null
 * @param news     the words in the text that say what is up, or null
 * @param title    title for the middle of the screen, or null when the line needs no attention right now
 * @param subtitle line under the title
 */
public record RngMeterNotice(Kind kind, String text, String button, String drop, String news, String title, String subtitle) {

    /** What costs progress or a sure drop is said again after this many slayer bosses. */
    static final int REPEAT_BOSSES = 10;

    public enum Kind { UNREAD, WRONG_DROP, DESELECT, FULL, FULL_SELECTED, NOTHING_SELECTED, DROPPED }

    /** The run's last sounds say that the selected drop fell. See {@link DropSound}. The drop is null when its name isn't known. */
    public static RngMeterNotice dropped(String drop) {
        return new RngMeterNotice(Kind.DROPPED, (drop == null ? "Your RNG meter drop fell" : drop + " dropped") + ", check your chests", null, drop,
                drop == null ? "fell" : "dropped", drop == null ? "RNG meter drop" : drop, "Dropped! Check your chests");
    }

    /**
     * Returns null when there is nothing to say, and remembers in the state what was said. What costs progress or a
     * guaranteed drop is repeated after every run, but only the first time with a title. The rest is said once.
     *
     * @param unsure whether a drop that could be the best has no price because it failed to load
     */
    public static RngMeterNotice afterRun(LootTables.Floor floor, RngMeterState st, RngMeterAdvisor.Ranking ranking, boolean unsure) {
        Advice a = RngMeterAdvisor.advise(floor, st, ranking);
        if (a == null) {
            // Read, nothing selected and no drop worth it.
            if (st.known() && !st.hasSelection()) return null;
            return news(st, "UNREAD") ? new RngMeterNotice(Kind.UNREAD, "Open your " + Slayers.label(floor) + " meter once so I can read it",
                    "Open", null, null, null, null) : null;
        }
        Option o = a.target();
        boolean full = st.stored >= o.required();
        // A meter that fills while its drop stays selected is news, although the action is KEEP before and after.
        boolean news = news(st, a.action() + (full ? "_FULL:" : ":") + o.item().key() + (a.wrong() == null ? "" : ", not " + a.wrong().item().key()));
        String name = o.item().name();
        String pct = st.percent(o.required()) + "%";
        int left = ranking.runsTo(st, o.required());
        String runs = Slayers.count(left, floor.id()), next = "your next " + Slayers.unit(floor.id()), label = Slayers.label(floor);
        // Bosses follow each other within a minute, so not after each one.
        if (Slayers.of(floor.id()) != null) {
            if (!news && ++st.bossesSinceNotice < REPEAT_BOSSES) return null;
            st.bossesSinceNotice = 0;
        }
        if (a.wrong() != null) {
            String wrong = a.wrong().item().name();
            boolean wait = a.action() == RngMeterAdvisor.Action.WAIT;
            return new RngMeterNotice(Kind.WRONG_DROP, "Deselect " + wrong + (wait ? ", focus on " : ", select ") + name, wait ? "Deselect" : "Switch",
                    wait ? wrong : name, "Deselect", news ? "Wrong meter drop" : null, "Deselect " + wrong + ", focus on " + name);
        }
        // Without a drop of the player's own, prices alone pick it, so it isn't named while some are missing.
        boolean unnamed = unsure && st.chosen() == null;
        String why = unnamed ? " (some prices failed to load)" : "";
        return switch (a.action()) {
            case TURN_OFF -> new RngMeterNotice(Kind.DESELECT, "Meter is at " + pct + ", deselect for " + runs, "Deselect", name, "deselect",
                    news ? "Deselect meter" : null, label + " is at " + pct + ", for " + runs);
            case CLAIM -> new RngMeterNotice(Kind.FULL, "Meter is full, select to claim" + why, "Select", unnamed ? null : name, "full",
                    "Meter full", "Select " + (unnamed ? "a drop" : name) + " to claim");
            case KEEP -> news && full ? new RngMeterNotice(Kind.FULL_SELECTED, "Meter is full, " + next + " drops " + name, null, name, "full",
                    "Meter full", "Your next " + Slayers.unit(floor.id()) + " drops " + name) : null;
            case SELECT -> news ? new RngMeterNotice(Kind.NOTHING_SELECTED, "Meter is at " + pct + " with nothing selected" + why, "Select",
                    unnamed ? null : name, "nothing selected", null, null) : null;
            case WAIT -> null;
        };
    }

    private static boolean news(RngMeterState st, String notice) {
        boolean changed = !notice.equals(st.lastNotice);
        st.lastNotice = notice;
        return changed;
    }
}
