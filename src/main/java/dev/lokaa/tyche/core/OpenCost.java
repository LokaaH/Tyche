package dev.lokaa.tyche.core;

import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * What a reward chest costs to open. The "Open Reward Chest" button and the chest's own item in a run's Croesus menu say it
 * the same way: "Cost", then "2,000,000 Coins" or "FREE", sometimes with a "Dungeon Chest Key".
 *
 * @param coins  coins to pay, or null when the lore names no price
 * @param key    it also takes a Dungeon Chest Key
 * @param opened it was opened already
 * @param tooLow your class milestone is too low for it, see {@link Milestone}
 */
public record OpenCost(Double coins, boolean key, boolean opened, boolean tooLow) {

    private static final Pattern COINS = Pattern.compile("^([\\d,]+)\\s+Coins?$", Pattern.CASE_INSENSITIVE);

    /** @param lore plain lore lines */
    public static OpenCost read(List<String> lore) {
        boolean afterCost = false, key = false, opened = false, tooLow = false;
        Double first = null, costed = null;
        for (String line : lore) {
            String l = line.trim();
            String ll = l.toLowerCase(Locale.ROOT);
            if (ll.contains("already opened") || ll.contains("already claimed")) opened = true;
            if (Milestone.inLore(l)) tooLow = true;
            if (ll.contains("dungeon chest key")) key = true;
            if (ll.equals("cost") || ll.startsWith("cost:")) {
                afterCost = true;
                ll = ll.replace("cost:", "").trim();
                l = l.substring(Math.min(l.length(), 5)).trim();
            }
            Double v = null;
            if (ll.equals("free")) v = 0.0;
            Matcher m = COINS.matcher(l);
            if (m.find()) v = Double.parseDouble(m.group(1).replace(",", ""));
            if (v == null) continue;
            if (first == null) first = v;
            if (afterCost && costed == null) costed = v;
        }
        return new OpenCost(costed != null ? costed : first, key, opened, tooLow);
    }
}
