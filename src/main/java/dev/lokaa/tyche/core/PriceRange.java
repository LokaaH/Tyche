package dev.lokaa.tyche.core;

import java.util.Map;

/**
 * The prices a chest is judged by while some of them are still on their way, at the least and at the most that those can turn out
 * to be. What is the same for both is the same for everything in between, so waiting for the rest changes nothing: see
 * {@link RunChests#settled}.
 */
public final class PriceRange {

    /** More than any drop goes for. Not infinite, because the maths subtracts it. */
    private static final double OUT_OF_REACH = 1e12;
    /** Just above 10M and 100M a listing pays a higher fee, so that a slightly lower price can leave more after tax. */
    private static final double FEE_STEP = 1.02;

    private final PriceBook book;
    private final Map<String, Double> most;

    /** @param most the items whose price isn't final, with the most each can count at. None of them is in a chest you can take */
    public PriceRange(PriceBook book, Map<String, Double> most) {
        this.book = book;
        this.most = Map.copyOf(most);
    }

    /** How many prices aren't final. */
    public int size() {
        return most.size();
    }

    /**
     * Whether a Kuudra chest's verdict is settled.
     *
     * @param free the run's Free Chest, or null when it wasn't seen
     */
    public boolean settles(KuudraTables.Tier tier, ChestReading chest, ChestReading free, Settings s) {
        return KuudraCalculator.evaluate(tier, s, least(), chest, free).kind() == KuudraCalculator.evaluate(tier, s, most(), chest, free).kind();
    }

    PriceBook least() {
        return with(0);
    }

    PriceBook most() {
        return with(FEE_STEP);
    }

    private PriceBook with(double times) {
        PriceBook now = book;
        return new PriceBook() {
            @Override
            public Entry get(String tag) {
                Double top = most.get(tag);
                Entry e = now.get(tag);
                if (top == null) return e;
                double price = Math.min(top, OUT_OF_REACH) * times;
                return new Entry(price, price, 0, e == null ? LootItem.Market.AH : e.market(), "Range", 0);
            }

            @Override
            public Entry average(String tag) {
                return most.containsKey(tag) ? null : now.average(tag);
            }

            @Override
            public Boolean discount() {
                return now.discount();
            }

            @Override
            public boolean mayorTaxes() {
                return now.mayorTaxes();
            }

            @Override
            public KismetPrice kismet() {
                return now.kismet();
            }
        };
    }
}
