package dev.lokaa.tyche.core;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;
import java.util.function.Supplier;

import dev.lokaa.tyche.core.TrackerStats.Run;

/** The reward chests of a run whose menus were open, for a tracker: what each held and cost when last seen, through a reroll and until it is bought. */
final class SeenChests {

    /** A reward chest whose menu was open. */
    static final class Chest {
        final String name;
        final Run run;
        private final Object menu;
        /** What it held and cost when last seen, as long as it could still be bought. */
        private ChestReading reading;
        /** What it held when its feather was last clicked. */
        private String clicked;
        /** It was rerolled and still showed these items, so its reading is out of date. */
        private String rerolledFrom;
        boolean bought;

        private Chest(String name, Run run, Object menu) {
            this.name = name;
            this.run = run;
            this.menu = menu;
        }

        /** Whether its contents were seen at all, even from before a reroll. */
        boolean seen() {
            return reading != null;
        }

        /** What it holds, or null when that was never seen, or not since it was rerolled. */
        ChestReading reading() {
            return rerolledFrom == null ? reading : null;
        }

        /** Its contents as last seen, whether they still count or not, or null. */
        ChestReading lastSeen() {
            return reading;
        }
    }

    /** The last chest of each kind, and the last one of all. */
    private final Map<String, Chest> chests = new HashMap<>();
    private Chest current = null;
    /** Whether a reading says what the chest costs. */
    private final Predicate<ChestReading> showsCost;

    SeenChests(Predicate<ChestReading> showsCost) {
        this.showsCost = showsCost;
    }

    /** Another run's chests come next, and what was in the last one's says nothing about them. */
    void forget() {
        chests.clear();
        current = null;
    }

    Chest get(String name) {
        return chests.get(name);
    }

    /** The last one that was open, or null. */
    Chest current() {
        return current;
    }

    /**
     * A reward chest is open. Call it as often as you like.
     *
     * @param menu the open menu itself; another one means the chest was opened again
     * @param run  gives the run that a chest opened now belongs to
     * @return whether its feather was just seen changing to "already rerolled"
     */
    boolean look(String name, ChestReading reading, Object menu, Supplier<Run> run) {
        Chest c = chests.get(name);
        if (c == null || c.menu != menu) {
            Chest old = c;
            chests.put(name, c = new Chest(name, run.get(), menu));
            // A reroll may open the menu anew, before or after the chat tells of it.
            if (old != null && old.run == c.run && !old.bought) c.clicked = old.clicked;
        }
        current = c;
        boolean rerolled = false;
        if (reading.rerollButton()) {
            if (!reading.alreadyRerolled()) {
                c.run.sawFeather = true;
            } else if (c.run.sawFeather && !c.run.sawRerolled) {
                c.run.sawRerolled = rerolled = true;
            }
        }
        if (c.bought || reading.alreadyOpened() || reading.items().isEmpty()) return rerolled;
        if (c.rerolledFrom != null && !reading.alreadyRerolled() && items(reading).equals(c.rerolledFrom)) return rerolled;
        c.rerolledFrom = null;
        // Once it is bought the button may lose its cost before the chat says so.
        if (c.reading != null && showsCost.test(c.reading) && !showsCost.test(reading)) return rerolled;
        c.reading = reading;
        return rerolled;
    }

    /** The open chest's feather is clicked. Its new items may come before the chat says that it was rerolled. */
    void rerollClicked() {
        if (current != null) current.clicked = items(current.reading);
    }

    /** The chat says that the open chest was rerolled. */
    void rerolled() {
        if (current == null || current.bought) return;
        // Unless its new items are here already, what was seen is from before.
        String seen = items(current.reading);
        if (current.clicked == null || current.clicked.equals(seen)) current.rerolledFrom = seen;
        current.clicked = null;
    }

    private static String items(ChestReading reading) {
        StringBuilder out = new StringBuilder();
        if (reading != null) for (ChestReading.ChestItem i : reading.items()) out.append(i.skyblockId()).append(i.name()).append(i.lore()).append(i.count());
        return out.toString();
    }

    /** What the open chest holds while it can still be bought, to load prices for. */
    List<ChestReading.ChestItem> open() {
        return current != null && current.reading != null && !current.bought ? current.reading.items() : new ArrayList<>();
    }
}
