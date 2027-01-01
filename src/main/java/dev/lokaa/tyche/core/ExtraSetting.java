package dev.lokaa.tyche.core;

import com.google.gson.JsonElement;
import com.google.gson.JsonPrimitive;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.UnaryOperator;

/**
 * A setting that isn't a field of {@link Settings}, because it comes from code outside of this mod's own. Once added it is in the menu and
 * in /tyche set like any other. Its value is in {@link Settings#others}. It has to be added before the menu is first opened.
 */
public final class ExtraSetting {

    private static final Map<String, ExtraSetting> ALL = new LinkedHashMap<>();

    public final SettingInfo info;
    /** What it starts with: a Boolean, an Integer or a String. */
    public final Object start;

    /** The lowest and highest value of a number, or null. */
    public double[] limits = null;
    public SettingInfo.Slider slider = null;
    /** The setting with the upper end of the range that this one starts, or null. Both share this one's row in the menu, whose slider has two handles. */
    public ExtraSetting upTo = null;
    /** A number counts as the nearest multiple of this, which its limits have to be too. */
    public int step = 1;
    /** What stands behind its number, such as " min". */
    public String unit = "";
    /** Words the search finds it by that its texts don't have. */
    public String words = "";
    /** Whether it is the name of a key or mouse button, which the menu lets the player press. */
    public boolean key = false;
    /** Returns what is wrong with a text, or null. */
    public UnaryOperator<String> problem = text -> null;
    /** Called after it was set, for others that have to follow. */
    public Consumer<Settings> changed = s -> {};
    /** Returns the switch that has to be on for it to do something and is off, or null. */
    public Function<Settings, String> needs = s -> null;

    public ExtraSetting(SettingInfo info, Object start) {
        this.info = info;
        this.start = start;
    }

    public static void add(ExtraSetting setting) {
        ALL.put(setting.info.field(), setting);
    }

    public static void remove(ExtraSetting setting) {
        ALL.remove(setting.info.field());
    }

    /** The one with this name, or null. */
    public static ExtraSetting of(String field) {
        return ALL.get(field);
    }

    /** Whether it is the upper end of another one, whose row has it. */
    static boolean endsRange(ExtraSetting setting) {
        return ALL.values().stream().anyMatch(e -> e.upTo == setting);
    }

    public static List<String> names() {
        return new ArrayList<>(ALL.keySet());
    }

    /** Its value, or what it starts with where the file has nothing that makes sense. */
    public Object value(Settings s) {
        if (!(s.others.get(info.field()) instanceof JsonPrimitive p)) return start;
        if (start instanceof Boolean) return p.isBoolean() ? p.getAsBoolean() : start;
        if (start instanceof Integer) {
            if (!p.isNumber()) return start;
            double n = p.getAsDouble();
            return (int) Math.round((limits == null ? n : Math.clamp(n, limits[0], limits[1])) / step) * step;
        }
        return p.isString() && problem.apply(p.getAsString()) == null ? p.getAsString() : start;
    }

    public void set(Settings s, Object value) {
        JsonElement json = value instanceof Boolean b ? new JsonPrimitive(b) : value instanceof Number n ? new JsonPrimitive(n) : new JsonPrimitive(value.toString());
        s.others.put(info.field(), json);
    }
}
