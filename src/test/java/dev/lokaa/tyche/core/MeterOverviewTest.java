package dev.lokaa.tyche.core;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The panel beside the list of slayers. */
class MeterOverviewTest {

    private final Map<String, RngMeterState> states = new HashMap<>();

    private RngMeterState state(String slayer) {
        return states.computeIfAbsent(slayer, k -> new RngMeterState());
    }

    private RngMeterState set(String slayer, double stored, String selected, String name) {
        RngMeterState st = state(slayer);
        st.stored = stored;
        st.selected = selected;
        st.selectedName = name;
        return st;
    }

    /** What Lokaa had on 2 January 2027. */
    private void lokaa() {
        set("ZOMBIE", 5_355_250, "DYE_MATCHA", "Matcha Dye");
        set("SPIDER", 38_463, "SHRIVELED_WASP", "Shriveled Wasp");
        set("WOLF", 339_638, "SHARD_PACKMASTER", "Packmaster Shard");
        set("ENDERMAN", 157_250, "JUDGEMENT_CORE", "Judgement Core");
        set("VAMPIRE", 820, "?", "McGrubber's Burger");
        set("BLAZE", 2_483_250, "DYE_FLAME", "Flame Dye");
    }

    private List<MeterOverview.Meter> meters() {
        return MeterOverview.of(this::state);
    }

    private List<String> rows() {
        return meters().stream().map(m -> m.slayer() + " " + m.inShort()).toList();
    }

    private boolean quest(String slayer, long now) {
        return MeterOverview.quest(Slayers.of(slayer), this::state, now);
    }

    @Test
    void theClosestToDoneComesFirst() {
        lokaa();
        assertEquals(List.of("Wolf Ready", "Enderman 23%", "Zombie 21%", "Spider 15%", "Blaze 9%", "Vampire 9%"), rows());
        assertEquals("340K XP stored", meters().getFirst().xp());
        assertEquals(1, meters().getFirst().share());
    }

    @Test
    void theSlayerYouAreOnGoesOnTop() {
        lokaa();
        assertTrue(quest("ENDERMAN", 1000));
        assertEquals(List.of("Enderman 23%", "Wolf Ready", "Zombie 21%", "Spider 15%", "Blaze 9%", "Vampire 9%"), rows());
        MeterOverview.Meter top = meters().getFirst();
        assertEquals("Judgement Core", top.drop());
        assertEquals("157K XP stored, about 509K to go", top.xp());
        assertEquals(157_250 / 666_666.0, top.share(), 1e-9);
        // The sidebar is read every second, but only another slayer is news.
        assertFalse(quest("ENDERMAN", 2000));
        assertEquals(1000, state("ENDERMAN").lastQuest);
        assertTrue(quest("BLAZE", 3000));
        assertEquals("Blaze 9%", rows().getFirst());
        // The computer's clock was put back.
        assertTrue(quest("SPIDER", 5));
        assertEquals("Spider 15%", rows().getFirst());
        assertFalse(quest("SPIDER", 6));
    }

    @Test
    void aMeterThatWasNeverReadIsLeftOut() {
        assertEquals(List.of(), meters());
        quest("WOLF", 1000);
        set("SPIDER", 0, "NONE", null);
        assertEquals(List.of("Spider 0 XP, off"), rows());
    }

    @Test
    void sortsWhatHasNoPercentageLast() {
        lokaa();
        set("WOLF", 339_638, "NONE", null);
        set("ENDERMAN", 157_250, "?", "Brand New Drop");
        assertEquals(List.of("Zombie 21%", "Spider 15%", "Blaze 9%", "Vampire 9%", "Wolf 340K XP, off", "Enderman 157K XP"), rows());
        quest("ENDERMAN", 1);
        MeterOverview.Meter top = meters().getFirst();
        assertEquals("Brand New Drop", top.drop());
        assertNull(top.progress());
        assertEquals("157K XP stored", top.xp());
        quest("WOLF", 2);
        top = meters().getFirst();
        assertNull(top.drop());
        assertNull(top.progress());
        assertEquals("340K XP stored", top.xp());
    }

    /** Rounded, a meter that is nearly full would read as a full one. */
    @Test
    void onlyAFullMeterIsReady() {
        set("ENDERMAN", 666_600, "JUDGEMENT_CORE", "Judgement Core");
        assertEquals("99%", meters().getFirst().progress());
        assertEquals("667K XP stored, about 66 to go", meters().getFirst().xp());
        state("ENDERMAN").stored = 666_666;
        assertEquals("Ready", meters().getFirst().progress());
    }

    @ParameterizedTest
    @CsvSource({"0,0", "0.4,0", "820,820", "999.6,1K", "1000,1K", "2250,2.25K", "38463,38.5K", "157250,157K", "339638,340K", "999499,999K", "999500,1M", "5355250,5.36M",
            "25000000,25M", "999999999,1B"})
    void shortensNumbers(double number, String brief) {
        assertEquals(brief, MeterOverview.brief(number));
    }
}
