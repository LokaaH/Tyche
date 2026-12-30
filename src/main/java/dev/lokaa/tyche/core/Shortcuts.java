package dev.lokaa.tyche.core;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/** Short names for longer Hypixel commands: dh warps to the Dungeon Hub, and f1-f7, m1-m7 and t1-t5 queue. */
public final class Shortcuts {

    private static final String[] FLOORS = {"ONE", "TWO", "THREE", "FOUR", "FIVE", "SIX", "SEVEN"};
    /** Hypixel calls the Basic tier NORMAL here; KUUDRA_BASIC is not accepted. */
    private static final String[] KUUDRA = {"NORMAL", "HOT", "BURNING", "FIERY", "INFERNAL"};

    private static final Map<String, String> COMMANDS = build();

    private Shortcuts() {}

    /** Shortcut to the command it stands for, both without the slash, e.g. m5 to joininstance MASTER_CATACOMBS_FLOOR_FIVE. */
    public static Map<String, String> all() {
        return COMMANDS;
    }

    private static Map<String, String> build() {
        Map<String, String> m = new LinkedHashMap<>();
        m.put("dh", "warp dungeon_hub");
        for (int i = 0; i < FLOORS.length; i++) m.put("f" + (i + 1), "joininstance CATACOMBS_FLOOR_" + FLOORS[i]);
        for (int i = 0; i < FLOORS.length; i++) m.put("m" + (i + 1), "joininstance MASTER_CATACOMBS_FLOOR_" + FLOORS[i]);
        for (int i = 0; i < KUUDRA.length; i++) m.put("t" + (i + 1), "joininstance KUUDRA_" + KUUDRA[i]);
        return Collections.unmodifiableMap(m);
    }
}
