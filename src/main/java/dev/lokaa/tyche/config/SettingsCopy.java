package dev.lokaa.tyche.config;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import dev.lokaa.tyche.core.SettingInfo;
import dev.lokaa.tyche.core.Settings;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The player's settings as text for the clipboard, and back. Only what a player sets is in it: not what the mod reads from the
 * game, such as loot boosts, RNG meters and the Kismets in a sack, and not what is true of one profile only. The addresses of the price sources are left out as well, so that
 * settings from somebody else can't change where prices come from.
 */
public final class SettingsCopy {

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();
    private static final String MARK = "kismetSettings", PRICES = "itemPrices", KEYS = "kuudraKeyCosts";
    /** Copies from before 2 have the menu's first colour in them, chosen or not. */
    private static final int VERSION = 2;

    private static final Set<String> ADDRESSES = Set.of("bazaarUrl", "coflBaseUrl", "electionUrl");

    private SettingsCopy() {}

    private static boolean leftOut(String field) {
        return ADDRESSES.contains(field) || SettingInfo.fact(field);
    }

    /**
     * What came of reading a text.
     *
     * @param error   why nothing was changed, or null
     * @param set     how many settings were taken over
     * @param skipped how many weren't, because this version doesn't know them or can't use their value
     */
    public record Result(String error, int set, int skipped) {}

    public static String write(Settings s) {
        JsonObject out = new JsonObject();
        out.addProperty(MARK, VERSION);
        for (String field : ConfigIO.settableFields()) if (!leftOut(field)) out.addProperty(field, text(s, field));
        out.add(PRICES, GSON.toJsonTree(s.manualPrices));
        out.add(KEYS, GSON.toJsonTree(s.kuudraKeyCost));
        return GSON.toJson(out);
    }

    private static String text(Settings s, String field) {
        Object value = ConfigIO.get(s, field);
        return value == null ? "clear" : value.toString();
    }

    /** Takes over the settings in a text that {@link #write} made. Anything it leaves out stays as it is. */
    public static Result read(Settings s, String text) {
        JsonObject in;
        try {
            JsonElement e = JsonParser.parseString(text);
            if (!e.isJsonObject() || !e.getAsJsonObject().has(MARK)) return new Result("The clipboard holds no Tyche settings.", 0, 0);
            in = e.getAsJsonObject();
        } catch (JsonParseException e) {
            return new Result("The clipboard holds no Tyche settings.", 0, 0);
        }
        ConfigIO.update(in);
        if (in.get(MARK).toString().equals("1")) ConfigIO.newAccent(in);
        int set = 0, skipped = 0;
        double tax = s.bzTaxPct;
        for (Map.Entry<String, JsonElement> e : in.entrySet()) {
            JsonElement value = e.getValue();
            if (e.getKey().equals(MARK)) continue;
            boolean ok = switch (e.getKey()) {
                case PRICES -> prices(value, s.manualPrices);
                case KEYS -> prices(value, s.kuudraKeyCost);
                default -> value.isJsonPrimitive() && !leftOut(e.getKey()) && ConfigIO.settableFields().contains(e.getKey()) && ConfigIO.set(s, e.getKey(), value.getAsString()) == null;
            };
            if (ok) set++;
            else skipped++;
        }
        // Read from this player's own Bazaar Flipper level, so another's text says nothing about it.
        if (s.boosts.bazaarFlipper != null) s.bzTaxPct = tax;
        s.normalise();
        return new Result(null, set, skipped);
    }

    /** Replaces the prices by the ones in the text, unless one of them isn't a price. */
    private static boolean prices(JsonElement value, Map<String, Double> out) {
        if (!value.isJsonObject()) return false;
        Map<String, Double> read = new LinkedHashMap<>();
        for (Map.Entry<String, JsonElement> e : value.getAsJsonObject().entrySet()) {
            try {
                double coins = e.getValue().getAsDouble();
                if (!(coins >= 0) || Double.isInfinite(coins)) return false;
                read.put(e.getKey(), coins);
            } catch (RuntimeException x) {
                return false;
            }
        }
        out.clear();
        out.putAll(read);
        return true;
    }

    /** What Edit HUD changes: where the things on screen are and how large. */
    private static final List<String> LAYOUT = List.of("overlayPosition", "overlayX", "overlayY", "overlayScale", "trackerX", "trackerY", "trackerScale",
            "unclaimedX", "unclaimedY", "unclaimedScale");

    /** Keeps only where everything is now. Running what it returns puts that back and leaves the other settings as they are by then. */
    public static Runnable keepLayout(Settings s) {
        Map<String, String> fields = new LinkedHashMap<>();
        for (String field : LAYOUT) fields.put(field, text(s, field));
        return () -> fields.forEach((field, value) -> ConfigIO.set(s, field, value));
    }

    /** Keeps what the player has set now. Running what it returns puts that back. */
    public static Runnable keep(Settings s) {
        Map<String, String> fields = new LinkedHashMap<>();
        for (String field : ConfigIO.settableFields()) fields.put(field, text(s, field));
        Map<String, Double> prices = new LinkedHashMap<>(s.manualPrices), keys = new LinkedHashMap<>(s.kuudraKeyCost);
        return () -> {
            fields.forEach((field, value) -> ConfigIO.set(s, field, value));
            s.manualPrices.clear();
            s.manualPrices.putAll(prices);
            s.kuudraKeyCost.clear();
            s.kuudraKeyCost.putAll(keys);
        };
    }

    /** How the mod starts for this player: their Bazaar tax is that of the level that was read, not a new player's. */
    public static Settings start(Settings s) {
        Settings start = new Settings().normalise();
        start.bzTaxPct = s.boosts.bazaarTaxPct();
        return start;
    }

    /** Puts everything a player sets back to how the mod starts. */
    public static void reset(Settings s) {
        Settings start = start(s);
        for (String field : ConfigIO.settableFields()) if (!SettingInfo.fact(field)) ConfigIO.set(s, field, text(start, field));
        s.manualPrices.clear();
        s.kuudraKeyCost.clear();
    }
}
