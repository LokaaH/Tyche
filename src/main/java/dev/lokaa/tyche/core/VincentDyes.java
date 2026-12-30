package dev.lokaa.tyche.core;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;
import java.util.TreeMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The three dyes that Vincent paints with this SkyBlock year, two of which drop twice and one three times as often for everyone (Hypixel's
 * patch of 6 August 2024).
 *
 * <p>Hypixel shuffles its list of dyes with the year as the seed, so they can be worked out: see {@link #predict}. Lokaa found the rule.
 * It gives the wiki's list exactly for all 47 years from 488 to 534, and no year before, when there were other dyes. A new list would break
 * it again, so Vincent's own menu, which /dyes opens too, always wins for the year it was read in. Once it shows something else than was
 * worked out, that isn't used any more until the mod has the new list or the menu shows all three as worked out again. A year without a
 * reading counts the normal odds then.
 *
 * <p>The way to read the menu follows DyeAddons: each of the three says "This dye is 3x as common during SkyBlock Year 517!".
 */
public final class VincentDyes {

    /** When SkyBlock's first year began, and how long one lasts: 5 days and 4 hours. */
    static final long FIRST_YEAR = 1_560_275_700_000L, YEAR_MS = 446_400_000L;
    /** The first year with these dyes. */
    static final int SINCE = 488;
    /** Hypixel's order of them, half of which can be picked in even and half in odd years. Copper was renamed to Brass and kept its place. */
    private static final List<String> ORDER = List.of("Celeste", "Periwinkle", "Holly", "Brick Red", "Secret", "Sangria", "Celadon", "Pearlescent",
            "Midnight", "Necron", "Matcha", "Archfiend", "Bone", "Pelt", "Nadeshiko", "Frostbitten", "Iceberg", "Brass", "Dark Purple", "Treasure",
            "Flame", "Fossil", "Nyanza", "Wild Strawberry", "Livid", "Emerald", "Mythological", "Mocha", "Byzantium", "Jade", "Aquamarine", "Tentacle",
            "Cyclamen", "Dung", "Mango", "Carmine");
    /** Which order this is, for {@link #wrongOrder}. */
    private static final int THIS_ORDER = ORDER.hashCode();
    /** What a dye was called before, which its id can still say. */
    private static final Map<String, String> RENAMED = Map.of("Copper", "Brass");
    /** How many dyes he picks. With fewer on the menu it is still loading. */
    private static final int PICKED = 3;
    private static final Pattern BOOST = Pattern.compile("This dye is (\\d)x as common during SkyBlock Year (\\d{1,5})\\b");
    private static final Map<Integer, Map<String, Integer>> PREDICTED = new ConcurrentHashMap<>();

    /** The SkyBlock year they were last read for, 0 for never. */
    private int year = 0;
    /** How many times as often each dropped in that year, by the dye's name without "Dye". */
    private Map<String, Integer> times = new TreeMap<>();
    /** Which {@link #ORDER} turned out to be out of date, 0 for none. A version of the mod with another one starts afresh. */
    private int wrongOrder = 0;

    public VincentDyes() {}

    VincentDyes(int year, Map<String, Integer> times) {
        this.year = year;
        this.times = new TreeMap<>(times);
    }

    /** For what takes longer than a SkyBlock year: every dye at its normal odds. */
    static VincentDyes none() {
        VincentDyes none = new VincentDyes();
        none.wrongOrder = THIS_ORDER;
        return none;
    }

    /** Whether a menu with this title can show them. */
    public static boolean isMenu(String title) {
        return title.contains("Dyes");
    }

    /** The dyes on his menu, or null when it doesn't show all of them. */
    public static VincentDyes read(List<BoostReader.MenuItem> items) {
        Map<String, Integer> times = new TreeMap<>();
        int year = 0;
        for (BoostReader.MenuItem it : items) {
            // The sentence is too long for one line.
            Matcher m = BOOST.matcher(String.join(" ", it.lore()).replaceAll("\\s+", " "));
            if (!m.find() || !it.name().endsWith(" Dye") || it.name().startsWith("Bucket of")) continue;
            int says = Integer.parseInt(m.group(2));
            if (year != 0 && says != year) return null;
            year = says;
            times.put(dye(it.id(), it.name()), Integer.parseInt(m.group(1)));
        }
        return times.size() == PICKED ? new VincentDyes(year, times) : null;
    }

    /** What the lists here call a dye. Its id says it even after Hypixel gives it another name. */
    private static String dye(String id, String name) {
        String byId = id == null ? "" : SettingInfo.words(id.replaceFirst("^DYE_|_DYE$", ""));
        for (String known : ORDER) if (known.equalsIgnoreCase(RENAMED.getOrDefault(byId, byId))) return known;
        return plain(name);
    }

    private static String plain(String name) {
        String dye = name.endsWith(" Dye") ? name.substring(0, name.length() - 4) : name;
        return RENAMED.getOrDefault(dye, dye);
    }

    /**
     * Counts what his menu shows, and stops trusting what was worked out when the two differ. A dye that isn't on the list says nothing
     * about that, because it can be an old one with a new name.
     *
     * @return whether anything changed
     */
    public boolean take(VincentDyes seen) {
        int before = wrongOrder;
        if (seen.year >= SINCE) {
            Map<String, Integer> predicted = predict(seen.year);
            if (predicted.equals(seen.times)) wrongOrder = 0;
            for (Map.Entry<String, Integer> e : seen.times.entrySet()) {
                if (ORDER.contains(e.getKey()) && !e.getValue().equals(predicted.get(e.getKey()))) wrongOrder = THIS_ORDER;
            }
        }
        if (year == seen.year && times.equals(seen.times) && wrongOrder == before) return false;
        year = seen.year;
        times = seen.times;
        return true;
    }

    /** Whether his menu showed that the dyes can't be worked out any more. */
    public boolean outdated() {
        return wrongOrder == THIS_ORDER;
    }

    static int yearAt(long now) {
        return (int) Math.floorDiv(now - FIRST_YEAR, YEAR_MS) + 1;
    }

    /** Which dyes he picks in a year and how many times as often each drops. Java's own shuffle and random numbers are part of the rule. */
    static Map<String, Integer> predict(int year) {
        return PREDICTED.computeIfAbsent(year, y -> {
            int years = y - 1;
            List<String> pool = new ArrayList<>();
            for (int i = years % 2; i < ORDER.size(); i += 2) pool.add(ORDER.get(i));
            Collections.shuffle(pool, new Random(years));
            return Map.of(pool.get(0), 2, pool.get(1), 3, pool.get(2), 2);
        });
    }

    /** The dyes of the SkyBlock year it is now, or none when nothing tells. */
    private Map<String, Integer> now(long now) {
        int current = yearAt(now);
        if (year == current) return times;
        return outdated() || current < SINCE ? Map.of() : predict(current);
    }

    /** How many times as often this dye drops now, 1 when it isn't one of them or they aren't known. */
    int times(String dye, long now) {
        return Math.max(1, now(now).getOrDefault(plain(dye), 1));
    }

    /** "Frostbitten 3x, Brass 2x, Emerald 2x", or null when they aren't known. */
    public String describe(long now) {
        return now(now).entrySet().stream().sorted(Map.Entry.<String, Integer>comparingByValue().reversed().thenComparing(Map.Entry.comparingByKey()))
                .map(e -> String.format(Locale.ROOT, "%s %dx", e.getKey(), e.getValue()))
                .reduce((a, b) -> a + ", " + b).orElse(null);
    }

    /** Fills in what a damaged file left out. */
    VincentDyes normalise() {
        // More than Hypixel ever gave would be a mistake.
        if (times == null || times.values().stream().anyMatch(n -> n == null || n < 1 || n > 9)) {
            times = new TreeMap<>();
            year = 0;
        }
        return this;
    }
}
