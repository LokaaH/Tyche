package dev.lokaa.tyche.core;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * What Hypixel refuses a click in a reward chest for, both sold at the Bazaar. Only the chat says so: "You need a Dungeon Chest Key to open
 * another chest!" and "You need a Kismet Feather to reroll this chest.". A Kuudra Key isn't one of them, because the Bazaar doesn't sell it.
 */
public enum MissingItem {

    CHEST_KEY("Dungeon Chest Key"),
    KISMET("Kismet Feather");

    private static final Pattern REFUSED = Pattern.compile("You need an? (Dungeon Chest Key|Kismet Feather) to (?:open|reroll) .*");

    public final String itemName;

    MissingItem(String itemName) {
        this.itemName = itemName;
    }

    /** The item that this chat line says you lack, or null for any other line. A player's own has their name in front. */
    public static MissingItem in(String line) {
        Matcher m = REFUSED.matcher(ChestDetector.plain(line));
        if (!m.matches()) return null;
        return m.group(1).equals(KISMET.itemName) ? KISMET : CHEST_KEY;
    }

    /** Hypixel's own command, which looks the item up in the Bazaar and buys nothing. */
    public String bazaar() {
        return "/bz " + itemName;
    }
}
