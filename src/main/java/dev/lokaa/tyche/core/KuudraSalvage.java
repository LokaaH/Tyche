package dev.lokaa.tyche.core;

import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * What a piece of Kuudra's armor gives when it is salvaged: Crimson Essence for the piece, and half of the essence and Heavy Pearls that its
 * stars cost. The Cooled Forges perk raises the essence, that of the piece too. Halves and other fractions are lost, and so are the coins.
 *
 * <p>Read by Lokaa in the salvage menu on 28 December 2026, with Cooled Forges maxed: 210 for Fervor Leggings with 4 stars, 308 for
 * Fervor Boots with 7 and 138 for a Terror Chestplate with 1. Half of the star costs and up to 20% from the perk are the wiki's rules
 * (Salvaging), and 100 for the piece is the only whole number that then fits. Mods that count 108 and 63% of the stars are 15 to 24 short there.
 * His Infernal Crimson Leggings gave 84,722 and 22 Heavy Pearls. The 100 and the rounding fit that too, and so do the pearls: ten stars on each of
 * the four tiers below took 45, and the perk adds none. Chests don't have such pieces.
 */
public final class KuudraSalvage {

    private KuudraSalvage() {}

    /** For a piece without stars or the perk. */
    private static final int PIECE = 100;
    /** Crimson Essence that the stars of a plain piece cost, from the first to the tenth (wiki, Crimson Armor). More take a higher tier. */
    private static final int[] STARS = {30, 35, 40, 45, 50, 55, 60, 70, 80, 90};
    /** Heavy Pearls that they take besides. */
    private static final int[] PEARLS = {0, 0, 0, 0, 0, 0, 0, 2, 3, 4};
    /** Levels of Cooled Forges, and what each adds in percent. */
    public static final int MAX_FORGES = 5;
    private static final int PER_LEVEL = 4;

    /** The plain pieces, which are the only ones that chests have. Hot to Infernal ones are made by prestiging, and their stars cost more. */
    private static final Set<String> ARMOR = Stream.of("AURORA", "CRIMSON", "FERVOR", "HOLLOW", "TERROR")
            .flatMap(set -> Stream.of("HELMET", "CHESTPLATE", "LEGGINGS", "BOOTS").map(piece -> set + "_" + piece)).collect(Collectors.toSet());

    static boolean isArmor(String tag) {
        return tag != null && ARMOR.contains(tag);
    }

    /**
     * Crimson Essence from one piece.
     *
     * @param forges level of the player's Cooled Forges perk
     */
    public static int essence(int stars, int forges) {
        return essenceBack(spent(STARS, stars), forges);
    }

    /** @param spent essence that went into the piece */
    static int essenceBack(int spent, int forges) {
        return (PIECE + spent / 2) * (100 + PER_LEVEL * Math.clamp(forges, 0, MAX_FORGES)) / 100;
    }

    /** Heavy Pearls from one piece. */
    static int pearls(int stars) {
        return spent(PEARLS, stars) / 2;
    }

    private static int spent(int[] costs, int stars) {
        int spent = 0;
        for (int i = 0; i < Math.min(stars, costs.length); i++) spent += costs[i];
        return spent;
    }

    /**
     * How many stars a tier's chests usually put on a piece, or 0 where nobody has counted. Eleven pieces that Lokaa got from Infernal ones had
     * 5 to 7, about as often each (28 December 2026). What those three salvage for is on average within 2 essence of what a piece with 6 does.
     */
    static int usualStars(KuudraTables.Tier tier) {
        return tier.id().equals("INFERNAL") ? 6 : 0;
    }

    /** A chest's item. Armor that shows no stars in a chest where it always has some counts with the usual ones. */
    static ChestReading.ChestItem withStars(ChestReading.ChestItem ci, KuudraTables.Tier tier) {
        int usual = usualStars(tier);
        return usual == 0 || ci.stars() > 0 || !isArmor(ci.skyblockId()) ? ci : new ChestReading.ChestItem(ci.skyblockId(), ci.name(), ci.lore(), ci.count(), usual);
    }

    /** The name of what a piece salvages into. */
    public static String name(String tag) {
        return tag.equals(KuudraCalculator.CRIMSON_ESSENCE) ? "Crimson Essence" : "Heavy Pearl";
    }

    /** Behind the name of a piece that counts at what it salvages for. */
    static final String SALVAGED = " (salvaged)";

    /** Whether this item counts at what it salvages for. A price that the player fixed for a piece stays its price. */
    static boolean applies(String tag, Settings s) {
        return s.kuudraArmour == Settings.KuudraArmour.SALVAGE && isArmor(tag) && !s.manualPrices.containsKey(tag);
    }

    /** What this loot counts as: itself, or what it salvages into when the player chose that. */
    public static List<KuudraCalculator.Amount> counted(KuudraCalculator.Amount loot, Settings s) {
        if (!applies(loot.tag(), s)) return List.of(loot);
        KuudraCalculator.Amount essence = new KuudraCalculator.Amount(KuudraCalculator.CRIMSON_ESSENCE, loot.count() * essence(loot.stars(), s.lootBoosts().forges()), 0);
        int pearls = pearls(loot.stars());
        return pearls == 0 ? List.of(essence) : List.of(essence, new KuudraCalculator.Amount("HEAVY_PEARL", loot.count() * pearls, 0));
    }

    /** What this loot leaves after tax, counted that way. */
    static double value(KuudraCalculator.Amount loot, Settings s, PriceBook prices) {
        double sum = 0;
        for (KuudraCalculator.Amount part : counted(loot, s)) sum += part.count() * ChestEvaluator.extraUnitAfterTax(part.tag(), s, prices);
        return sum;
    }

    /** Whether everything that it counts as has a price. */
    static boolean priced(KuudraCalculator.Amount loot, Settings s, PriceBook prices) {
        return counted(loot, s).stream().allMatch(part -> part.tag() != null && KismetCalculator.hasPrice(part.tag(), s, prices));
    }
}
