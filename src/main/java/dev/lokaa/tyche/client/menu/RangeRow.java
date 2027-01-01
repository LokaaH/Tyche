package dev.lokaa.tyche.client.menu;

import dev.lokaa.tyche.client.TycheClient;
import dev.lokaa.tyche.config.ConfigIO;
import dev.lokaa.tyche.core.SettingInfo;
import dev.lokaa.tyche.core.SettingInfo.Idle;
import dev.lokaa.tyche.core.Settings;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** The row of two settings that are the ends of a range: a box with both numbers, and below it a slider with two handles as wide as the row. */
final class RangeRow extends Row {

    private static final Settings START = new Settings().normalise();
    /** "500 - 750 ms", also with the unit behind both or as "500 to 750". */
    private static final Pattern BOTH = Pattern.compile("([\\d.,]+[a-z ]*?) *(?:-|\u2013|to) *([\\d.,]+[a-z ]*)", Pattern.CASE_INSENSITIVE);

    private final SettingInfo info;
    /** The field with the upper end. The row has the name of the lower one. */
    private final String upper;

    RangeRow(MenuScreen m, SettingInfo info) {
        super(m, info.field(), info.label());
        this.info = info;
        upper = info.upTo();
        words(info.words());
        more(info.detail());
    }

    private static double value(Settings s, String field) {
        return ((Number) ConfigIO.get(s, field)).doubleValue();
    }

    private double low() {
        return value(TycheClient.settings(), id);
    }

    private double high() {
        return value(TycheClient.settings(), upper);
    }

    private static String number(double value) {
        return value == Math.rint(value) ? String.valueOf((long) value) : String.valueOf(value);
    }

    private static String text(double low, double high) {
        return number(low) + " - " + number(high);
    }

    @Override
    String help() {
        return info.help();
    }

    @Override
    Idle idle() {
        return info.idle(TycheClient.settings());
    }

    @Override
    String error() {
        return m.error(id);
    }

    @Override
    boolean changed() {
        return low() != value(START, id) || high() != value(START, upper);
    }

    @Override
    boolean resettable() {
        return true;
    }

    @Override
    void reset() {
        set(value(START, id), value(START, upper));
        saved();
    }

    private void set(double low, double high) {
        ConfigIO.set(TycheClient.settings(), id, number(low));
        ConfigIO.set(TycheClient.settings(), upper, number(high));
    }

    private void saved() {
        SettingRow.saved(id);
        m.clearError(id); // of what was typed before
    }

    /** Wide enough for the longest it can show, so that the box keeps its size. */
    @Override
    float controlWidth() {
        return m.c.width(text(info.slider().max(), info.slider().max()) + info.unit(), Theme.CONTROL, true) + 14;
    }

    @Override
    void control(float right, float middle) {
        String now = text(low(), high());
        float w = controlWidth();
        m.field(id, now + info.unit(), now, "", right - w, middle, w, false, this::typed);
    }

    @Override
    float below() {
        return 11;
    }

    @Override
    void below(float x, float middle, float w) {
        m.range(id, low(), high(), info.slider(), x, middle, w, this::set, this::saved);
    }

    /** Two numbers, or one for both ends. An emptied box goes back to the default. */
    private String typed(String text) {
        if (text.isBlank()) {
            reset();
            return null;
        }
        Matcher both = BOTH.matcher(text.trim());
        boolean two = both.matches();
        String low = two ? both.group(1).trim() : text.trim(), high = two ? both.group(2).trim() : low;
        double before = low(), after = high();
        String error = ConfigIO.set(TycheClient.settings(), id, low);
        double first = low();
        if (error == null) error = ConfigIO.set(TycheClient.settings(), upper, high);
        // Typed the wrong way round, the second would have taken the first along.
        if (error == null && high() < first) set(high(), first);
        // Neither changes when one of them can't be.
        if (error != null) set(before, after);
        else saved();
        return error;
    }
}
