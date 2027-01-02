package dev.lokaa.tyche.core;

import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Follows slayer quests by the chat and the sidebar. Text only. Known wording: "SLAYER QUEST COMPLETE!", then "Zombie Slayer LVL 9 - LVL
 * MAXED OUT!" or "Wolf Slayer LVL 5 - Next LVL in 12,000 XP!", then "RNG Meter - 62,181 Stored XP", then "SLAYER QUEST STARTED!" for the
 * next one. SkyHanni hides the line about the meter from the player, but only after this has heard it. The sidebar has "Slayer Quest" and
 * below it "Revenant Horror V", also while that boss is up, which the chat then calls "Atoned Horror". A drop's line ends with
 * "(+170 Magic Find)" or "(+150✯ Magic Find)", both seen by Lokaa. Other mods know "(+233% ✯ Magic Find)", so that is read too.
 */
public final class SlayerWatch {

    private static final Pattern COMPLETE = Pattern.compile("^\\s*SLAYER QUEST COMPLETE!\\s*$");
    private static final Pattern LEVEL = Pattern.compile("^\\s*(\\w+ Slayer) LVL (\\d) - .+$");
    private static final Pattern STORED = Pattern.compile("^\\s*RNG Meter - ([\\d,]+(?:\\.\\d+)?) Stored XP\\s*$");
    private static final Pattern MAGIC_FIND = Pattern.compile("^\\s*[A-Z ]*DROP! \\(?(?:[\\d,]+x )?(.+?)\\)? \\(\\+([\\d,]+)%?\\s*(?:[^\\s\\w()]+\\s*)?Magic Find!?\\)\\s*$");
    private static final Pattern BOSS = Pattern.compile("^(.+) (I|II|III|IV|V)$");
    private static final List<String> TIERS = List.of("I", "II", "III", "IV", "V");
    /** The Vampire's boss without its first word, which is its name by now in SkyHanni. Skyblocker reads both. */
    private static final String VAMPIRE = "Bloodfiend", VAMPIRE_BEFORE = "Riftstalker Bloodfiend";

    /** The slayer and tier of a quest. */
    public record Quest(Slayers.Slayer slayer, int tier) {}

    /**
     * What the chat said about a finished quest.
     *
     * @param slayer whose quest it was
     * @param level  the player's Slayer Level in it, or 0 when this line doesn't say
     * @param stored what is in its RNG meter now, or null when this line doesn't say
     */
    public record Done(Slayers.Slayer slayer, int level, Double stored) {}

    private boolean complete = false;
    private Slayers.Slayer slayer = null;
    /** The quest that was last in the sidebar, which may let go of it before the chat says that it's done. */
    private Quest last = null;

    /** Looks at the sidebar, about once a second. */
    public void sidebar(List<String> lines) {
        Quest q = quest(lines);
        if (q != null) last = q;
    }

    /** The last quest seen, or null. */
    public Quest last() {
        return last;
    }

    /** Returns what a line says about the quest that was just finished, or null. */
    public Done accept(String message) {
        String line = StackedLines.without(message);
        if (COMPLETE.matcher(line).matches()) {
            complete = true;
            slayer = null;
            return null;
        }
        if (!complete) return null;
        Matcher m = LEVEL.matcher(line);
        if (m.matches()) {
            slayer = Slayers.named(m.group(1));
            return slayer == null ? null : new Done(slayer, Integer.parseInt(m.group(2)), null);
        }
        m = STORED.matcher(line);
        if (!m.matches()) return null;
        complete = false;
        return slayer == null ? null : new Done(slayer, 0, Double.parseDouble(m.group(1).replace(",", "")));
    }

    /** The quest in the sidebar, or null without one. */
    public static Quest quest(List<String> sidebar) {
        for (String line : sidebar) {
            Matcher m = BOSS.matcher(ChestDetector.plain(line));
            if (!m.matches()) continue;
            String boss = m.group(1).equals(VAMPIRE) ? VAMPIRE_BEFORE : m.group(1);
            for (Slayers.Slayer s : Slayers.all()) if (s.boss().equals(boss)) return new Quest(s, TIERS.indexOf(m.group(2)) + 1);
        }
        return null;
    }

    /** The Magic Find in the chat line of one of this slayer's drops, or -1. Other mobs have less of it. */
    public static int magicFind(Slayers.Slayer slayer, String message) {
        Matcher m = MAGIC_FIND.matcher(StackedLines.without(message));
        if (!m.matches() || ChestEvaluator.identify(slayer.meter(), new ChestReading.ChestItem(null, m.group(1), List.of(), 1)) == null) return -1;
        return (int) Math.min(10_000, Double.parseDouble(m.group(2).replace(",", "")));
    }
}
