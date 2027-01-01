package dev.lokaa.tyche.config;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import dev.lokaa.tyche.core.Argb;
import dev.lokaa.tyche.core.DropBoosts;
import dev.lokaa.tyche.core.ExtraSetting;
import dev.lokaa.tyche.core.KuudraTables;
import dev.lokaa.tyche.core.LootTables;
import dev.lokaa.tyche.core.Slayers;
import dev.lokaa.tyche.core.SettingInfo;
import dev.lokaa.tyche.core.Settings;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * Loads and saves the {@link Settings}, and sets single fields for the /tyche set command. What the player chose is in
 * config/tyche.json. What the mod read in the game is beside it in tyche-profiles.json, so that a settings file that was
 * edited, replaced or damaged doesn't take it along.
 */
public final class ConfigIO {

    private static final Logger LOG = LoggerFactory.getLogger("tyche");
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().serializeNulls().create();

    /** Lowest and highest value of the number settings that have limits. */
    private static final Map<String, double[]> LIMITS = Map.ofEntries(
            Map.entry("bzTaxPct", new double[]{0, 100}),
            Map.entry("ahTaxPct", new double[]{0, 100}),
            Map.entry("kismetManualPrice", new double[]{0, Double.MAX_VALUE}),
            Map.entry("priceCacheMinutes", new double[]{1, Settings.MAX_CACHE_MINUTES}),
            Map.entry("keyMinProfit", new double[]{0, Double.MAX_VALUE}),
            Map.entry("bigProfitMin", new double[]{0, Double.MAX_VALUE}),
            Map.entry("overlayScale", new double[]{0.5, 3}),
            Map.entry("trackerScale", new double[]{0.5, 3}),
            Map.entry("unclaimedScale", new double[]{0.5, 3}),
            Map.entry("trackerBackground", new double[]{0, 100}),
            Map.entry("unclaimedBackground", new double[]{0, 100}),
            Map.entry("menuScale", new double[]{0.8, 1.6}),
            Map.entry("menuOpacity", new double[]{50, 100}));

    /** The fields that the mod reads in the game, most of them for each profile. They used to be in the settings file, and still count there until the first save. */
    private static final List<String> READ_IN_GAME = List.of("boosts", "boostsProfile", "otherProfiles", "kuudraShopCoins", "otherShops", "sackKismets", "floors", "vincent", "chestCosts");

    /** Every public field by its name. The menu asks for the value of each setting it shows on every frame. */
    private static final Map<String, Field> FIELDS = Arrays.stream(Settings.class.getFields()).collect(Collectors.toUnmodifiableMap(Field::getName, f -> f));

    /** In the file beside the settings: what the menu's colour starts with. Files without it are from before that changed. */
    private static final String ACCENT_DEFAULT = "menuAccentDefault";

    private ConfigIO() {}

    /** Where the values read in the game are, next to the settings. */
    static Path profiles(Path settings) {
        return settings.resolveSibling(settings.getFileName().toString().replaceFirst("\\.json$", "") + "-profiles.json");
    }

    /** The lowest and highest value of a number setting, or null when it has no limits. */
    public static double[] limits(String field) {
        double[] limit = ExtraSetting.of(field) != null ? ExtraSetting.of(field).limits : LIMITS.get(field);
        return limit == null ? null : limit.clone();
    }

    public static Settings load(Path file) {
        JsonObject chosen = read(file), inGame = read(profiles(file));
        JsonObject all = chosen == null ? new JsonObject() : chosen;
        if (inGame != null) for (String field : READ_IN_GAME) if (inGame.has(field)) all.add(field, inGame.get(field));
        // Without the player's own word on these two, they are what was read or answered in the game.
        DropBoosts boosts = GSON.fromJson(all.get("boosts"), DropBoosts.class);
        if (boosts != null && !all.has("kuudraMandible")) all.addProperty("kuudraMandible", Boolean.TRUE.equals(boosts.mandible));
        if (boosts != null && !all.has("bzTaxPct")) all.addProperty("bzTaxPct", boosts.bazaarTaxPct());
        Settings s = settings(all);
        if (chosen == null) save(file, s);
        return s;
    }

    /** The settings again after the player edited the file, or null when it is there but can't be read. {@link #load} would start over then. */
    public static Settings reload(Path file) {
        return Files.exists(file) && read(file) == null ? null : load(file);
    }

    /** One of the two files, or null without one that makes sense. */
    private static JsonObject read(Path file) {
        return JsonFile.read(file, GSON, JsonObject.class, json -> {
            settings(json);
            return json;
        });
    }

    /** Brings settings from an earlier version up to this one's, in a file or in a copied text. */
    static void update(JsonObject json) {
        splitBackground(json);
        oneTracker(json);
    }

    /** One setting used to be for the background of the tracker and the unclaimed chests, so without their own these start with what it was. */
    private static void splitBackground(JsonObject json) {
        JsonElement shared = json.get("trackerBackground");
        if (shared != null && !json.has("unclaimedBackground")) json.add("unclaimedBackground", shared);
    }

    /**
     * Kuudra's tracker used to be apart, with a place and a look of its own. The one for both has those of the dungeons' tracker,
     * unless Kuudra's was the only one that the player had on. What was off stays off: each still has its switch.
     */
    private static void oneTracker(JsonObject json) {
        // Later files don't have its place anymore, only the switch.
        boolean onlyKuudra = json.has("kuudraTrackerX") && is(json, "kuudraTrackerShown", true) && is(json, "trackerShown", false);
        for (String of : List.of("OnlyAtChests", "Slim", "X", "Y", "Scale", "Background")) {
            JsonElement kuudra = json.remove("kuudraTracker" + of);
            if (onlyKuudra && kuudra != null) json.add("tracker" + of, kuudra);
        }
        if (onlyKuudra) json.addProperty("trackerGame", Settings.TrackerGame.KUUDRA.name());
    }

    private static boolean is(JsonObject json, String field, boolean value) {
        return json.get(field) instanceof JsonPrimitive p && p.getAsString().equals(String.valueOf(value));
    }

    /** The menu had another colour at first, which every file from then holds, chosen or not. */
    static void newAccent(JsonObject json) {
        JsonElement accent = json.get("menuAccent");
        if (accent != null && accent.isJsonPrimitive() && Settings.OLD_MENU_ACCENT.equalsIgnoreCase(accent.getAsString())) json.addProperty("menuAccent", Settings.MENU_ACCENT);
    }

    private static Settings settings(JsonObject json) {
        update(json);
        if (!json.has(ACCENT_DEFAULT)) newAccent(json);
        return GSON.fromJson(json, Settings.class).normalise();
    }

    public static void save(Path file, Settings s) {
        JsonObject chosen, inGame = new JsonObject();
        try {
            chosen = GSON.toJsonTree(s).getAsJsonObject();
        } catch (RuntimeException e) {
            LOG.warn("Couldn't save {}: {}", file, e.toString());
            return;
        }
        for (String field : READ_IN_GAME) inGame.add(field, chosen.remove(field));
        chosen.addProperty(ACCENT_DEFAULT, Settings.MENU_ACCENT);
        // This one first: the settings file may still be the only one that has these.
        JsonFile.write(profiles(file), GSON, inGame);
        JsonFile.write(file, GSON, chosen);
    }

    /** Names of the simple fields /tyche set can change. */
    public static List<String> settableFields() {
        List<String> out = new ArrayList<>();
        for (Field f : Settings.class.getFields()) {
            if (Modifier.isStatic(f.getModifiers())) continue;
            Class<?> t = f.getType();
            if (t.isPrimitive() || t == String.class || t == Double.class || t.isEnum()) out.add(f.getName());
        }
        out.addAll(ExtraSetting.names());
        return out;
    }

    /** Sets one field from text. Returns an error message, or null on success. */
    @SuppressWarnings({"unchecked", "rawtypes"})
    public static String set(Settings s, String name, String value) {
        ExtraSetting extra = ExtraSetting.of(name);
        if (extra != null) return set(s, extra, value.trim());
        Field f;
        try {
            f = Settings.class.getField(name);
        } catch (NoSuchFieldException e) {
            return "Unknown setting '" + name + "'. Settings: " + String.join(", ", settableFields());
        }
        Class<?> t = f.getType();
        String v = value.trim();
        try {
            if (t == boolean.class) {
                Boolean on = bool(v);
                if (on == null) return "Use true or false.";
                f.setBoolean(s, on);
            } else if (t == double.class) {
                f.setDouble(s, number(name, v));
            } else if (t == int.class) {
                // Here an "m" is minutes and not millions.
                String n = name.equals("priceCacheMinutes") ? v.replaceFirst("(?i)\\s*m(?:in(?:ute)?s?)?$", "") : v;
                f.setInt(s, Math.clamp(Math.round(number(name, n)), Integer.MIN_VALUE, Integer.MAX_VALUE));
            } else if (t == Double.class) {
                f.set(s, v.equalsIgnoreCase("clear") || v.equalsIgnoreCase("null") ? null : (Double) number(name, v));
            } else if (t == String.class) {
                if (name.equals("dragButton") && !Settings.isBind(v)) return "Set it in the menu's settings, or use a name like key.keyboard.g or key.mouse.middle.";
                // Either would go back to how it starts, in place of what the player chose.
                if (name.equals("kuudraTier") && KuudraTables.tier(v) == null) return "Use one of: " + String.join(", ", KuudraTables.all().keySet());
                if (name.equals("bedrockDefaultFloor") && LootTables.floor(v) == null) return "Use one of: " + String.join(", ", LootTables.all().keySet());
                if (name.equals("trackerFloor") && !v.equalsIgnoreCase(Settings.ALL_FLOORS) && !Settings.numbers(v, 7)) return "Use ALL, or floors such as 7 or 1/3/7. trackerMaster says whether they are Master Mode ones.";
                if (name.equals("kuudraTrackerTier") && !v.equalsIgnoreCase(Settings.ALL_FLOORS) && !Settings.numbers(v, 5)) return "Use ALL, or tiers such as 5 or 4/5, from 1 for Basic to 5 for Infernal.";
                if (name.equals("preferSlayerDyes")) {
                    if (v.equalsIgnoreCase("clear") || v.equalsIgnoreCase("none")) v = "";
                    if (Settings.slayers(v) == null) return "Use none, or slayers such as zombie or zombie,blaze. There are: " + String.join(", ", Slayers.all().stream().map(sl -> sl.id().toLowerCase(Locale.ROOT)).toList());
                }
                SettingInfo info = SettingInfo.of(name);
                if (info != null && info.color() && Argb.parse(v) == null) return "Use a colour such as #22C55E.";
                f.set(s, v);
            } else if (t.isEnum()) {
                f.set(s, Enum.valueOf((Class<Enum>) t, v.toUpperCase(Locale.ROOT)));
            } else {
                return "That setting can't be changed with this command.";
            }
        } catch (OutOfRange e) {
            return e.getMessage();
        } catch (IllegalArgumentException e) {
            if (t.isEnum()) {
                List<String> names = new ArrayList<>();
                for (Object c : t.getEnumConstants()) names.add(c.toString());
                return "Use one of: " + String.join(", ", names);
            }
            return "Couldn't read '" + value + "' as a number.";
        } catch (IllegalAccessException e) {
            return "That setting can't be changed.";
        }
        s.normalise();
        return null;
    }

    private static String set(Settings s, ExtraSetting extra, String v) {
        String name = extra.info.field();
        if (extra.start instanceof Boolean) {
            Boolean on = bool(v);
            if (on == null) return "Use true or false.";
            extra.set(s, on);
        } else if (extra.start instanceof Integer) {
            String unit = extra.unit.trim(), n = !unit.isEmpty() && v.toLowerCase(Locale.ROOT).endsWith(unit) ? v.substring(0, v.length() - unit.length()) : v;
            try {
                extra.set(s, (int) Math.round(number(name, n)));
            } catch (OutOfRange e) {
                return e.getMessage();
            } catch (IllegalArgumentException e) {
                return "Couldn't read '" + v + "' as a number.";
            }
        } else {
            String text = v.equalsIgnoreCase("clear") ? "" : v, problem = extra.problem.apply(text);
            if (problem != null) return problem;
            extra.set(s, text);
        }
        extra.changed.accept(s);
        return null;
    }

    /** Null for anything but true, false, on and off. */
    private static Boolean bool(String v) {
        return switch (v.toLowerCase(Locale.ROOT)) {
            case "true", "on" -> true;
            case "false", "off" -> false;
            default -> null;
        };
    }

    /** A number that was read but isn't allowed. The message is for the player. */
    private static final class OutOfRange extends IllegalArgumentException {
        OutOfRange(String message) {
            super(message);
        }
    }

    private static double number(String field, String v) {
        double n = parseNumber(v);
        double[] limit = limits(field);
        if (limit == null || n >= limit[0] && n <= limit[1]) return n;
        String low = SettingInfo.number(limit[0]);
        throw new OutOfRange(limit[1] >= Integer.MAX_VALUE ? "Use " + low + " or more."
                : "Use a number from " + low + " to " + SettingInfo.number(limit[1]) + ".");
    }

    /**
     * Reads a price or cost, such as "1.7m", "250k", "2b" or "1,710,000".
     *
     * @throws IllegalArgumentException when it isn't a number or is below 0, with a message for the player
     */
    public static double parseCoins(String v) {
        double coins;
        try {
            coins = parseNumber(v);
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("Couldn't read '" + v + "' as coins (try 3.2m).");
        }
        if (coins < 0) throw new IllegalArgumentException("Coins can't be below 0.");
        return coins;
    }

    private static double parseNumber(String v) {
        String t = v.trim().toLowerCase(Locale.ROOT).replace(",", "").replace("_", "");
        double mult = 1;
        if (t.endsWith("b")) { mult = 1e9; t = t.substring(0, t.length() - 1); }
        else if (t.endsWith("m")) { mult = 1e6; t = t.substring(0, t.length() - 1); }
        else if (t.endsWith("k")) { mult = 1e3; t = t.substring(0, t.length() - 1); }
        double n = Double.parseDouble(t) * mult;
        if (!Double.isFinite(n)) throw new NumberFormatException(v); // 1e999, which the config file can't hold
        return n;
    }

    public static Object get(Settings s, String name) {
        ExtraSetting extra = ExtraSetting.of(name);
        if (extra != null) return extra.value(s);
        try {
            return FIELDS.get(name).get(s);
        } catch (Exception e) {
            return null;
        }
    }
}
