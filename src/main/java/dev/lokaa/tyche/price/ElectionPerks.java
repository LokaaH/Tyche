package dev.lokaa.tyche.price;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import dev.lokaa.tyche.core.ChestDiscount;
import dev.lokaa.tyche.core.MayorTaxes;
import dev.lokaa.tyche.core.PriceBook;
import dev.lokaa.tyche.core.Settings;

import java.util.LinkedHashSet;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.function.Consumer;

/** The mayor's and minister's perks: Hypixel's public {@code /v2/resources/skyblock/election}, for {@link ChestDiscount} and {@link MayorTaxes}. */
final class ElectionPerks {

    /** A term lasts days, but a new mayor should count soon. */
    private static final long TTL_MS = 15 * 60_000L;

    private final PriceBook book;
    private final Site site;
    private final ExecutorService worker;
    private final Consumer<String> log;
    /** When the perks were last asked for, and whether that worked. */
    private volatile long triedAt = 0;
    private volatile boolean failed = false;

    ElectionPerks(PriceBook book, Site site, ExecutorService worker, Consumer<String> log) {
        this.book = book;
        this.site = site;
        this.worker = worker;
        this.log = log;
    }

    void refresh(Settings s, long retryMs) {
        if (LookupQueue.within(triedAt, failed ? retryMs : TTL_MS)) return;
        triedAt = System.currentTimeMillis();
        worker.submit(() -> fetch(s));
    }

    private void fetch(Settings s) {
        try {
            Set<String> perks = activePerks(site.json(s.electionUrl));
            book.electedDiscount(ChestDiscount.among(perks));
            book.electedTaxes(MayorTaxes.among(perks));
            failed = false;
        } catch (Exception ex) {
            // Nothing to tell the player: the chest's own cost says it too.
            log.accept("Election fetch failed: " + ex);
            failed = true;
        }
    }

    /** Names of the perks that are active: the mayor's, and the one the minister brings. */
    static Set<String> activePerks(JsonElement response) {
        JsonObject mayor = response.getAsJsonObject().getAsJsonObject("mayor");
        if (mayor == null) throw new IllegalStateException("no mayor in response");
        Set<String> out = new LinkedHashSet<>();
        if (mayor.get("perks") instanceof JsonArray perks) for (JsonElement p : perks) addPerk(out, p);
        if (mayor.get("minister") instanceof JsonObject minister) addPerk(out, minister.get("perk"));
        return out;
    }

    private static void addPerk(Set<String> out, JsonElement perk) {
        if (perk instanceof JsonObject o && o.get("name") != null && o.get("name").isJsonPrimitive()) out.add(o.get("name").getAsString());
    }
}
