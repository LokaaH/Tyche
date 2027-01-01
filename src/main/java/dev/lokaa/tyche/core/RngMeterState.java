package dev.lokaa.tyche.core;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/** What the mod knows about one floor's or slayer's RNG meter on one profile. Saved as JSON, so fields stay simple. */
public class RngMeterState {

    public static final double DEFAULT_RUN_SCORE = 300;

    /** Dungeon score, or Slayer XP, stored in the meter, or -1 while it has never been read. */
    public double stored = -1;
    /** Calculator key of the selected drop, NONE when nothing is selected, or null while unknown. */
    public String selected = null;
    /** Name of the selected drop as the menu shows it, for drops that aren't in the floor's loot table. */
    public String selectedName = null;
    /** The last drop that was selected, as {@link #chosen} gives it, so a full meter can name it after it was turned off. */
    public String lastSelected = null;
    /** Score requirements read from the player's own menu, by price id, or by name for a drop outside the loot table. They replace {@link RngMeterTable}. */
    public Map<String, Double> required = new HashMap<>();
    /** Average score a finished run adds to the meter, without the Pity attribute. */
    public double runScore = DEFAULT_RUN_SCORE;
    /** Runs added from chat since the number was last read from the menu. */
    public int runsSinceMenu = 0;
    /** The menu was read since the last run ended, whatever its grade, so a drop of that run is off {@link #stored} already. */
    public boolean readSinceRun = false;
    /** The last advice sent in chat, so the same line isn't repeated after every run. */
    public String lastNotice = null;
    /** The drop the last advice was to work towards, by key, or null without one. It stays the one until another earns clearly more. */
    public String goal = null;
    /** The selected drop that advice called wrong, as {@link #chosen} gives it, or null. */
    public String wrong = null;
    /** When drops were heard that are off the meter already, but whose "Reselected" chat line hasn't come: see {@link #dropHeard}. */
    public List<Long> heardDrops = new ArrayList<>();
    /** For a slayer, the tier last killed, the Slayer Level and the Magic Find that a drop showed. 0 while not seen. */
    public int tier = 0, level = 0, magicFind = 0;
    /** For a slayer, price ids of the drops its menu had. Empty while it wasn't read. */
    public Set<String> offered = new HashSet<>();
    /** For a slayer, when the player went from another one to it, in milliseconds, or 0. The latest is the one they are on or did last. */
    public long lastQuest = 0;
    /** For a slayer, the bosses since the last advice in chat. */
    int bossesSinceNotice = 0;
    /** Pages of the floor's menu that showed no selected drop since one was last seen or a run ended. */
    final transient Set<Integer> pagesWithout = new HashSet<>();
    /** The "Reselected" line came since the last run ended. */
    private transient boolean reselected = false;
    /** When the chat last said what was selected, or 0. */
    private transient long chosenAt = 0;

    /** How long an open menu can still show the selection from before the chat line: its items change one by one. */
    static final long MENU_CATCHES_UP = 2_000;

    /** How long a chest can be claimed after its run: Croesus keeps it 72 hours. */
    static final long CLAIMABLE = 72 * 3_600_000L;

    public boolean known() {
        return stored >= 0 && selected != null;
    }

    public boolean hasSelection() {
        return selected != null && !"NONE".equals(selected);
    }

    /** Key of the selected drop, else of the last one selected. A drop outside the loot table goes by its name. */
    public String chosen() {
        if (!hasSelection()) return lastSelected;
        return "?".equals(selected) ? selectedName : selected;
    }

    /**
     * The chat said which drop the player selected. The menu alone isn't enough, as it can be closed before it shows the change.
     *
     * @param item the drop, or null for one outside the floor's loot table
     * @param name its name in chat, or null when nothing is selected anymore
     */
    public void choose(LootItem item, String name, long now) {
        chosenAt = now;
        if (name == null) {
            selected = "NONE";
            selectedName = null;
            return;
        }
        selected = item == null ? "?" : item.key();
        selectedName = item == null ? name : item.name();
        lastSelected = chosen();
    }

    /** A menu reading, without its selection while the menu may still show the one from before the chat line. */
    public RngMeterReader.FloorReading afterChat(RngMeterReader.FloorReading r, long now) {
        return now - chosenAt < MENU_CATCHES_UP ? r.withoutSelection() : r;
    }

    public double required(String floorId, String tag) {
        Double own = required.get(tag);
        if (own != null && own > 0) return own;
        Integer table = RngMeterTable.floor(floorId).get(tag);
        return table == null ? 0 : table;
    }

    /** What the selected drop needs, or 0 when none is selected or that isn't known. A drop outside the loot table goes by its name. */
    public double needed(LootTables.Floor floor) {
        if (!hasSelection()) return 0;
        LootItem it = floor.item(selected);
        return required(floor.id(), it == null ? chosen() : it.tag());
    }

    /** Score a finished run puts in the meter: all of it for S+, 70% for S, nothing below that. */
    public static double credited(int score, String grade) {
        if ("S+".equals(grade)) return score;
        if ("S".equals(grade)) return score * 0.7;
        return 0;
    }

    /** @param fill how much faster the meter fills, from {@link DropBoosts#meterFill}. The score in chat doesn't include it. */
    public void addRun(int score, String grade, double fill) {
        reselected = false;
        readSinceRun = false;
        pagesWithout.clear();
        double add = credited(score, grade);
        if (add <= 0) return;
        runScore = runScore * 0.8 + add * 0.2;
        if (stored < 0) return;
        stored += add * fill;
        runsSinceMenu++;
    }

    /** @param xp what a slayer boss puts in the meter, with everything that raises it */
    public void addBoss(double xp) {
        readSinceRun = false;
        pagesWithout.clear();
        if (stored < 0 || xp <= 0) return;
        stored += xp;
        runsSinceMenu++;
    }

    /** The chat after a slayer boss said what the meter holds now. Returns whether that is new. */
    public boolean storedNow(double xp) {
        boolean changed = stored != xp || runsSinceMenu != 0;
        stored = xp;
        runsSinceMenu = 0;
        readSinceRun = true;
        return changed;
    }

    /**
     * The selected drop was obtained. A meter that had reached the requirement pays it and keeps the rest;
     * a meter that hadn't goes back to zero.
     */
    public void dropObtained(double requiredScore) {
        if (stored < 0) return;
        stored = requiredScore > 0 && stored >= requiredScore ? stored - requiredScore : 0;
        runsSinceMenu++;
    }

    /**
     * The drop was heard as its run ended. Hypixel takes it off the meter then, but its chat line only comes once the chest is
     * claimed, which can be days later.
     */
    public void dropHeard(double requiredScore, long now) {
        if (reselected) return;
        heardDrops.add(now);
        dropObtained(requiredScore);
    }

    /** The chat line that the drop was obtained. Lowers the meter unless the drop was heard, or the menu showed what it left. */
    public void dropReselected(double requiredScore, long now) {
        reselected = true;
        heardDrops.removeIf(t -> now - t > CLAIMABLE);
        if (!heardDrops.isEmpty()) heardDrops.removeFirst();
        else if (!readSinceRun) dropObtained(requiredScore);
    }

    /** Progress as a whole percentage, rounded down so that 100 always means full. */
    public int percent(double requiredScore) {
        if (stored <= 0 || requiredScore <= 0) return 0;
        // The little on top is for the rounding of a score worked out from a percentage.
        return (int) Math.min(stored >= requiredScore ? 100 : 99, Math.floor(100 * stored / requiredScore + 1e-9));
    }

    /** A drop that is in the loot table only since an update went by its name until then. */
    public void recognise(LootTables.Floor meter) {
        for (LootItem it : meter.items()) {
            String name = it.name();
            if (name.equals(lastSelected)) lastSelected = it.key();
            if ("?".equals(selected) && name.equals(selectedName)) {
                selected = it.key();
                // So the menu has it, though it wasn't noted.
                if (!offered.isEmpty()) offered.add(it.tag());
            }
            Double own = required.remove(name);
            if (own != null) required.putIfAbsent(it.tag(), own);
        }
    }

    public void normalise() {
        if (required == null) required = new HashMap<>();
        if (offered == null) offered = new HashSet<>();
        if (heardDrops == null) heardDrops = new ArrayList<>();
        heardDrops.removeIf(Objects::isNull);
        if (!(runScore > 0)) runScore = DEFAULT_RUN_SCORE;
    }
}
