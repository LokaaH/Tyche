package dev.lokaa.tyche.client;

import dev.lokaa.tyche.core.Every;
import dev.lokaa.tyche.core.KismetStock;
import dev.lokaa.tyche.core.LootItem;
import dev.lokaa.tyche.core.LootTables;
import dev.lokaa.tyche.core.RngMeterAdvisor;
import dev.lokaa.tyche.core.RngMeterState;
import dev.lokaa.tyche.core.Slayers;

import java.util.HashMap;
import java.util.Map;

/** What the menu shows and changes besides settings: your Kismets, the floor and tier forced for this session, and the RNG meters. */
public final class MenuData {

    private MenuData() {}

    private static KismetStock.Count kismets = null;
    private static long kismetsAt = 0;

    /** The Kismets you have on this profile, counted again four times a second. */
    public static KismetStock.Count kismets() {
        long now = System.currentTimeMillis();
        if (kismets == null || Every.due(now, kismetsAt, 250)) {
            kismetsAt = now;
            kismets = KismetCount.count();
        }
        return kismets;
    }

    /** The floor set for every dungeon chest until the game restarts, or null. */
    public static String forcedFloor() {
        return KismetClient.floorOverride;
    }

    public static void forceFloor(String id) {
        KismetClient.floorOverride = id;
        Overlay.invalidate();
    }

    /** The same for the Kuudra tier. */
    public static String forcedTier() {
        return KismetClient.kuudraOverride;
    }

    public static void forceTier(String id) {
        KismetClient.kuudraOverride = id;
        Overlay.invalidate();
    }

    /**
     * One floor's or slayer's RNG meter.
     *
     * @param score       what is stored, or -1 while the meter was never read
     * @param estimate    whether runs were added to it since the menu was last open
     * @param selected    name of the selected drop, or null when none is
     * @param selectedPct how far the meter is for it, or -1 when the score it needs isn't known
     * @param read        whether the menu showed what is selected
     * @param best        name of the drop to go for, as beside the meter's own menu, or null while that isn't known
     * @param todo        what to do, in the same words for every place, or why that isn't known
     * @param urgent      whether that can't wait
     * @param bestPct     how far the meter is for that one
     * @param wrong       whether another drop than that one is selected
     */
    public record Meter(double score, boolean estimate, String selected, int selectedPct, boolean read, String best, int bestPct, boolean wrong,
                        String todo, boolean urgent) {}

    private static final Map<String, Meter> METERS = new HashMap<>();
    private static final Map<String, Long> METERS_AT = new HashMap<>();
    private static final long KEEP_MS = 1000;
    private static long rankedAt = 0;

    /** Ranking a floor's drops takes a moment, so it is done for one floor a frame and kept for a second. */
    public static Meter meter(LootTables.Floor floor) {
        long now = System.currentTimeMillis();
        Meter known = METERS.get(floor.id());
        if (known != null && (now - METERS_AT.get(floor.id()) < KEEP_MS || now - rankedAt < 15)) return known;
        rankedAt = now;
        Meter m = read(floor);
        METERS.put(floor.id(), m);
        METERS_AT.put(floor.id(), now);
        return m;
    }

    /** Opens a floor's RNG meter for a click in the menu. The menu closes first, so that the meter's menu can open. */
    public static void openMeter(LootTables.Floor floor) {
        var player = net.minecraft.client.Minecraft.getInstance().player;
        if (player == null) return;
        player.closeContainer();
        RngMeterTracker.open(floor);
    }

    private static Meter read(LootTables.Floor floor) {
        RngMeterState st = KismetClient.meter(floor.id());
        if (st.stored < 0) return new Meter(-1, false, null, -1, false, null, -1, false, null, false);
        String selected = null;
        int selectedPct = -1;
        if (st.hasSelection()) {
            LootItem it = floor.item(st.selected);
            selected = it != null ? it.name() : st.selectedName != null ? st.selectedName : st.selected;
            double required = st.required(floor.id(), it != null ? it.tag() : st.chosen());
            if (required > 0) selectedPct = st.percent(required);
        }
        RngMeterAdvisor.Ranking ranking = RngMeterAdvisor.rank(floor, st, KismetClient.settings(), KismetClient.book());
        boolean loading = RngMeterTracker.loadPrices(floor, ranking) > 0;
        boolean prices = ranking.preferred() != null || KismetClient.prices().bazaarLoaded();
        // As in the chat: without a drop of the player's own, prices alone pick it.
        boolean failed = st.known() && st.chosen() == null && RngMeterTracker.pricesFailed(ranking) > 0;
        RngMeterAdvisor.Advice advice = loading || !prices || failed ? null : RngMeterAdvisor.advise(floor, st, ranking);
        String todo = !st.known() ? Slayers.of(floor.id()) != null ? "open it once" : "open both its pages once" : loading ? "checking prices" : !prices ? "no live prices yet"
                : failed ? "some prices failed to load" : advice == null ? "no best drop known" : advice.inShort(st, Slayers.unit(floor.id()));
        return new Meter(st.stored, st.runsSinceMenu > 0, selected, selectedPct, st.known(), advice == null ? null : advice.target().item().name(),
                advice == null ? -1 : st.percent(advice.target().required()), advice != null && advice.wrong() != null, todo,
                advice != null && advice.urgent());
    }
}
