package dev.lokaa.tyche.core;

import dev.lokaa.tyche.core.LootItem.Market;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Kuudra paid chest tables. A paid chest holds one item from each of two slots, plus guaranteed essence, teeth
 * and shards. The reroll model is the one on the calculator page's "T5 Kuudra" tab: every pair of slot items,
 * weighted by the product of their chances.
 * The chances come from the weights on the Hypixel SkyBlock Wiki's Kuudra/Loot page, by way of {@link LootData}. The wiki marks
 * those weights as not confirmed.
 * <ul>
 *   <li>Infernal (T5) has the calculator page's usual prices and the guaranteed drops that a chest holds on average.</li>
 *   <li>Basic, Hot, Burning and Fiery have no usual prices, and the wiki doesn't say what they guarantee. It is read from the chest.</li>
 * </ul>
 */
public final class KuudraTables {

    /**
     * One possible item in a paid chest slot.
     *
     * @param chance       chance as a fraction (0.0432 for 4.32%)
     * @param count        how many of the item (500 for 500x Crimson Essence)
     * @param defaultPrice what the whole stack usually goes for, 0 when unknown. Never counted as a price
     */
    public record SlotItem(String name, String tag, Market market, double chance, int count, double defaultPrice,
                           List<String> aliases) {}

    /**
     * A guaranteed drop with its average amount. A chest holds 1 or 2 Kraken Shards, and a fresh one 1.5 of them on average.
     *
     * @param defaultUnitPrice what one usually goes for, only used when the chest's own items can't be read
     */
    public record Guaranteed(String tag, double amount, double defaultUnitPrice) {}

    /**
     * @param dyes        what is rolled apart from the two slots, by the game's own odds for a run without boosts: see {@link DyeOdds}
     * @param freeEssence the Crimson Essence in the run's Free Chest, on average. You claim that one or the Paid Chest
     */
    public record Tier(String id, String name, List<SlotItem> slot1, List<SlotItem> slot2,
                       List<SlotItem> dyes, List<Guaranteed> guaranteed, KuudraKey key, double freeEssence) {

        /** Whether the tier can drop the Mandible at all. */
        public boolean hasMandible() {
            return slot2.stream().anyMatch(it -> it.tag().equals(MANDIBLE));
        }

        /** The same tier for a player who hasn't unlocked the Mandible: the second slot rolls only its other drops. */
        public Tier withoutMandible() {
            if (!hasMandible()) return this;
            List<SlotItem> others = slot2.stream().filter(it -> !it.tag().equals(MANDIBLE)).toList();
            double left = others.stream().mapToDouble(SlotItem::chance).sum();
            return new Tier(id, name, slot1, others.stream().map(it -> new SlotItem(it.name(), it.tag(), it.market(), it.chance() / left,
                    it.count(), it.defaultPrice(), it.aliases())).toList(), dyes, guaranteed, key, freeEssence);
        }

        /** The same tier for a player who doesn't want its dyes in a fresh chest. */
        public Tier withoutDyes() {
            return dyes.isEmpty() ? this : new Tier(id, name, slot1, slot2, List.of(), guaranteed, key, freeEssence);
        }
    }

    /** The tier's dye with this id, or null. */
    static SlotItem dye(Tier tier, String tag) {
        return tier.dyes().stream().filter(it -> it.tag().equals(tag)).findFirst().orElse(null);
    }

    /** Drops only once you own the Kuudra Follower Relic and maxed the Kuudra Teeth Plaque. */
    static final String MANDIBLE = "KUUDRA_MANDIBLE";

    private static final Map<String, Tier> TIERS = new LinkedHashMap<>();

    static {
        for (Tier t : LootData.BUNDLED.tiers()) TIERS.put(t.id(), t);
    }

    private KuudraTables() {}

    public static Tier tier(String id) {
        return id == null ? null : TIERS.get(id.toUpperCase(Locale.ROOT));
    }

    public static Map<String, Tier> all() {
        return Collections.unmodifiableMap(TIERS);
    }
}
