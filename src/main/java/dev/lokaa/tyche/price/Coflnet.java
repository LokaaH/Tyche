package dev.lokaa.tyche.price;

import com.google.gson.JsonElement;

import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Supplier;

/** Coflnet's API. Everything the mod asks there goes through here, so that all of it together stays under its limits. */
final class Coflnet {

    /** The most one refusal can hold everything back. */
    private static final long LONGEST_PAUSE_MS = 120_000;
    /** After a longer wait than this the refused lookup counts as failed. */
    private static final long WORTH_WAITING_MS = 15_000;
    /** The longest sleep while waiting, because a chest may open meanwhile. */
    static final long LOOK_AGAIN_MS = 50;
    /**
     * Rarity to look an item up in, for pets, which share one id across rarities. The top chests of F4 and M4 only drop
     * the Legendary Spirit Pet; the cheaper Epic one is in the Diamond chest and has a name of our own, PET_SPIRIT_EPIC.
     */
    private static final Map<String, String> RARITY = Map.of("PET_SPIRIT", "LEGENDARY", "PET_SPIRIT_EPIC", "EPIC");

    /**
     * After this many 403s in a row Coflnet has shut out the player's address, as it does with one that all together asks for too much.
     * Fewer can be about the items alone: two of them make four, with a listing and a median asked for each.
     */
    private static final int SHUT_OUT_AFTER = 5;
    /** How long to ask for nothing then. More requests get no answer, and could keep the address shut out. */
    private static final long SHUT_OUT_MS = 5 * 60_000;

    private final Site site;
    private final RateLimit limit = new RateLimit();

    Coflnet(Site site) {
        this.site = site;
    }

    /** So many answers in a row were a 403, and when the last one came. */
    private final AtomicInteger forbidden = new AtomicInteger();
    private volatile long forbiddenAt = 0;

    /** Thrown in place of a request while Coflnet has shut out the player. The answers that said so were logged already. */
    static final class ShutOut extends IllegalStateException {
        private ShutOut() {
            super("shut out by Coflnet");
        }
    }

    /** Whether lookups fail without a request for now. */
    boolean shutOut() {
        return forbidden.get() >= SHUT_OUT_AFTER && LookupQueue.within(forbiddenAt, SHUT_OUT_MS);
    }

    /** One request. When the pause is over, a single 403 starts the next one. */
    private JsonElement request(String url) throws Exception {
        if (shutOut()) throw new ShutOut();
        try {
            JsonElement answer = site.json(url);
            forbidden.set(0);
            return answer;
        } catch (Site.Forbidden ex) {
            forbiddenAt = System.currentTimeMillis();
            forbidden.incrementAndGet();
            throw ex;
        } catch (RuntimeException ex) {
            // Any other answer, even a useless one, shows that it still lets the player in. No answer at all says nothing.
            forbidden.set(0);
            throw ex;
        }
    }

    /** Counts a request if the limits allow it now. */
    boolean take(Need need) {
        return limit.take(System.currentTimeMillis(), need);
    }

    /** How long the next request is held back. */
    long delay(Need need) {
        return limit.delay(System.currentTimeMillis(), need);
    }

    /** Waits until the limits allow another request, and counts it. How much it is needed can change meanwhile. */
    void await(Supplier<Need> need) throws InterruptedException {
        while (true) {
            Need now = need.get();
            if (take(now)) return;
            pause(delay(now));
        }
    }

    static void pause(long delay) throws InterruptedException {
        Thread.sleep(Math.clamp(delay, 1, LOOK_AGAIN_MS));
    }

    /**
     * Asks, and once more when it is refused for a short while. The rate limits have to have allowed the request:
     * {@link LookupQueue} sees to that for a lookup's first one, {@link #await} for any other.
     */
    JsonElement ask(String url, Supplier<Need> need) throws Exception {
        try {
            return request(url);
        } catch (Site.TooManyRequests refused) {
            limit.pause(System.currentTimeMillis(), Math.min(refused.retryMs, LONGEST_PAUSE_MS));
            if (refused.retryMs > WORTH_WAITING_MS) throw refused;
            await(need);
            return request(url);
        }
    }

    /** The id the game and Coflnet know an item by. */
    static String id(String tag) {
        return Site.encode(tag.equals("PET_SPIRIT_EPIC") ? "PET_SPIRIT" : tag);
    }

    static String rarity(String tag) {
        return RARITY.get(tag);
    }

    /**
     * What to ask for besides the id, as a part of the address, or "" when the id says it all. Runes have one id for all their levels, and only
     * level I drops. Two merged ones make the next level, so an average of all came out at twice that of a Bite Rune I. Coflnet takes a rune's own
     * id as the name of a filter for its level.
     */
    static String filter(String tag) {
        if (tag.startsWith("RUNE_")) return Site.encode(tag) + "=1";
        String rarity = rarity(tag);
        return rarity == null ? "" : "Rarity=" + rarity;
    }
}
