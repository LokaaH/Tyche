package dev.lokaa.tyche.core;

import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * What a Kuudra Key costs at the Mage or Barbarian Emissary (wiki, Kuudra Keys, December 2026): coins, two Nether Stars and
 * Enchanted Mycelium from the Mage one or as much Enchanted Red Sand from the Barbarian one. Until the
 * mod has seen your faction, in the shop or the tab list, it takes the average of the two. The coins are the ones your own shop last showed, once you opened it,
 * because reputation and accessories such as the Seal of the Family (3%) lower them.
 *
 * @param coins       the shop's price without a discount
 * @param discountPct what the reputation a key of this tier needs takes off the coins at least, for until the shop was read
 * @param material    how much Mycelium or Red Sand it takes
 */
public record KuudraKey(double coins, double discountPct, int material) {

    public static final String MYCELIUM = "ENCHANTED_MYCELIUM";
    public static final String RED_SAND = "ENCHANTED_RED_SAND";
    /** Named Nether Star in the game. */
    public static final String STAR = "CORRUPTED_NETHER_STAR";
    public static final List<String> TAGS = List.of(MYCELIUM, RED_SAND, STAR);
    private static final int STARS = 2;

    /** About what they cost in December 2026, for when there is no live price. */
    private static final double MATERIAL_FALLBACK = 1_900, STAR_FALLBACK = 15_000;

    private static final Pattern NAME = Pattern.compile("(?:(Hot|Burning|Fiery|Infernal) )?Kuudra Key");
    /** The title of a part of the tab list on the Crimson Isle, as SkyHanni knows it. */
    private static final Pattern REPUTATION = Pattern.compile("(Mage|Barbarian) Reputation:.*");
    private static final Pattern COINS = Pattern.compile("([\\d,]{1,15}) Coins");

    /** The tier a key with this name is for, or null for any other item. */
    public static KuudraTables.Tier tier(String name) {
        Matcher m = NAME.matcher(name);
        return m.matches() ? KuudraTables.tier(m.group(1) == null ? "BASIC" : m.group(1).toUpperCase(Locale.ROOT)) : null;
    }

    /** Whether this lore of a chest's button, plain or not, asks for one. */
    static boolean asked(List<String> lore) {
        return lore.stream().anyMatch(l -> ChestDetector.plain(l).toLowerCase(Locale.ROOT).endsWith("kuudra key"));
    }

    /** The coins under "Cost" in a key's shop lore, or null when there are none or they can't be for one key. */
    public Double shopCoins(List<String> lore) {
        boolean cost = false;
        for (String line : lore) {
            String l = line.trim();
            if (l.equals("Cost")) cost = true;
            Matcher m = COINS.matcher(l);
            if (!cost || !m.matches()) continue;
            double shown = Double.parseDouble("0" + m.group(1).replace(",", ""));
            return shown >= coins / 2 && shown <= coins ? shown : null;
        }
        return null;
    }

    /** Whether the tab list says that you are with the Mages, or null when it names no faction. */
    public static Boolean mage(List<String> tabList) {
        for (String line : tabList) {
            // Asked every second, of some eighty lines.
            if (!line.contains("Reputation")) continue;
            Matcher m = REPUTATION.matcher(ChestDetector.plain(line));
            if (m.matches()) return m.group(1).equals("Mage");
        }
        return null;
    }

    /** The same by the lore of a key in the shop, where each Emissary asks for what his own faction uses. */
    public static Boolean mageShop(List<String> lore) {
        for (String line : lore) {
            if (line.contains("Enchanted Mycelium")) return true;
            if (line.contains("Enchanted Red Sand")) return false;
        }
        return null;
    }

    /** The calculated cost of a key of this tier, with its materials bought at once on the Bazaar, or at your manual prices. */
    public static double calculated(KuudraTables.Tier tier, Settings s, PriceBook prices) {
        Double shop = s.kuudraShopCoins.get(tier.id());
        KuudraKey key = tier.key();
        return key.materials(s, prices) + (shop != null ? shop : key.coins * (1 - key.discountPct / 100));
    }

    private double materials(Settings s, PriceBook prices) {
        double mycelium = price(MYCELIUM, MATERIAL_FALLBACK, s, prices), sand = price(RED_SAND, MATERIAL_FALLBACK, s, prices);
        Boolean mage = s.boosts.mage;
        return material * (mage == null ? (mycelium + sand) / 2 : mage ? mycelium : sand) + STARS * price(STAR, STAR_FALLBACK, s, prices);
    }

    /** What a key of this tier costs you: the cost you set yourself, else the calculated one. */
    public static double cost(KuudraTables.Tier tier, Settings s, PriceBook prices) {
        Double own = s.kuudraKeyCost.get(tier.id());
        return own != null ? own : calculated(tier, s, prices);
    }

    private static double price(String tag, double fallback, Settings s, PriceBook prices) {
        Double manual = s.manualPrices.get(tag);
        if (manual != null) return manual;
        PriceBook.Entry e = prices.get(tag);
        return e == null || e.sellOffer() <= 0 ? fallback : e.sellOffer();
    }
}
