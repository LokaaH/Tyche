package dev.lokaa.tyche.client.menu;

import com.mojang.blaze3d.platform.InputConstants;
import dev.lokaa.tyche.client.DragBind;
import dev.lokaa.tyche.client.TycheClient;
import dev.lokaa.tyche.client.draw.Icon;
import dev.lokaa.tyche.config.ConfigIO;
import dev.lokaa.tyche.config.SettingsCopy;
import dev.lokaa.tyche.core.Argb;
import dev.lokaa.tyche.core.LootItem;
import dev.lokaa.tyche.core.SettingInfo;
import dev.lokaa.tyche.core.SettingInfo.Choice;
import dev.lokaa.tyche.core.SettingInfo.Idle;
import dev.lokaa.tyche.core.Settings;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

/** The row of a setting. Its control follows from the type of the field and from {@link SettingInfo}. */
final class SettingRow extends Row {

    private static final float SLIDER = 74, BOX = 38, FIELD = 92, MANY = 122, ADDRESS = 150;

    private static final float ARROW = 18;

    /** How every setting starts. Nothing changes this one. */
    private static final Settings START = new Settings().normalise();

    private final SettingInfo info;
    private final Object start;
    /** What it can be set to, or empty for anything. */
    private final List<Choice> choices;

    SettingRow(MenuScreen m, SettingInfo info) {
        super(m, info.field(), info.label());
        this.info = info;
        start = ConfigIO.get(START, info.field());
        choices = !info.choices().isEmpty() ? info.choices() : start instanceof Enum<?> e
                ? Arrays.stream(e.getDeclaringClass().getEnumConstants()).map(v -> new Choice(v.toString(), SettingInfo.words(v.toString()), "")).toList() : List.of();
        StringBuilder more = new StringBuilder(info.words());
        for (Choice ch : choices) more.append(' ').append(ch.label()).append(' ').append(ch.help());
        words(more.toString());
        more(info.detail());
    }

    private Object value() {
        return ConfigIO.get(TycheClient.settings(), id);
    }

    private static boolean choiceRow(List<Choice> choices) {
        return choices.size() > 1 && choices.size() <= 3;
    }

    /** Sets it from text and saves. Returns what is wrong with the text, or null. */
    static String set(String field, String text) {
        String error = ConfigIO.set(TycheClient.settings(), field, text);
        if (error == null) saved(field);
        return error;
    }

    static void saved(String field) {
        TycheClient.saveSettings();
        // These decide what is looked up, so the prices there are no longer fit.
        if (List.of("useAhSoldAverage", "bazaarUrl", "coflBaseUrl", "electionUrl").contains(field)) {
            List<String> auction = new ArrayList<>();
            TycheClient.book().all().forEach((tag, price) -> {
                if (price.market() == LootItem.Market.AH) auction.add(tag);
            });
            TycheClient.prices().refreshIfStale(TycheClient.settings(), null, auction, true);
        }
    }

    private void pick(String value) {
        set(id, value);
    }

    @Override
    String help() {
        return info.help();
    }

    @Override
    Idle idle() {
        return info.idle(TycheClient.settings());
    }

    /** What it goes back to. For the Bazaar tax that is the level that was read, as in {@link SettingsCopy#start}. */
    private Object start() {
        return id.equals("bzTaxPct") ? (Object) TycheClient.settings().boosts.bazaarTaxPct() : start;
    }

    @Override
    String error() {
        return m.error(id);
    }

    @Override
    boolean changed() {
        if (SettingInfo.fact(id)) return false;
        Object now = value();
        Choice is = info.chosen(now);
        return is != null ? !is.equals(info.chosen(start())) : !Objects.equals(now, start());
    }

    @Override
    boolean resettable() {
        return !(start instanceof Boolean) && choices.size() != 2;
    }

    @Override
    void reset() {
        Object start = start();
        pick(start == null ? "clear" : start.toString());
        m.clearError(id);
    }

    /** Whether the setting is at a value that has rows below it. */
    private boolean leads() {
        return Boolean.TRUE.equals(value());
    }

    @Override
    boolean open() {
        return leads() && !MenuMemory.get().closed.contains(id);
    }

    /** Whether it has the arrow that folds its rows away. A search shows them all. */
    private boolean foldable() {
        return !under.isEmpty() && leads() && MenuMemory.get().search.isBlank();
    }

    private void fold() {
        Set<String> closed = MenuMemory.get().closed;
        if (closed.remove(id)) m.opened(id);
        else closed.add(id);
    }

    @Override
    Runnable press() {
        return value() instanceof Boolean on ? () -> {
            pick(String.valueOf(!on));
            // Turning it on shows what belongs to it, even if that was folded away before.
            if (!on && !under.isEmpty()) {
                MenuMemory.get().closed.remove(id);
                m.opened(id);
            }
        } : null;
    }

    @Override
    float controlWidth() {
        return valueWidth() + (foldable() ? ARROW : 0);
    }

    private float valueWidth() {
        Object now = value();
        if (now instanceof Boolean) return 25;
        if (choiceRow(choices)) return m.segmentsWidth(choices);
        if (info.slider() != null) return SLIDER + BOX + 9;
        if (info.color()) return 64;
        if (info.many()) return MANY;
        if (now instanceof String && choices.isEmpty() && !info.key()) return ADDRESS;
        return FIELD;
    }

    /** A number as it is shown and typed, without its unit. */
    private static String number(Object value) {
        return value instanceof Number n ? SettingInfo.number(n.doubleValue()) : value == null ? "" : value.toString();
    }

    /** The arrow left of the control, which points down while the rows below show. */
    private void arrow(float x, float middle) {
        float size = 13, y = middle - size / 2;
        boolean over = m.over(x, y, size, size);
        float hover = m.motion.fade(id + ":collapse", over, 0.1f);
        if (hover > 0) m.c.fill(x, y, size, size, 4.5f, Argb.fade(0x1CFFFFFF, hover));
        m.c.push(x + size / 2, middle, 1, 1);
        m.c.rotate((float) Math.PI / 2 * m.motion.slide(id + ":arrow", open(), 0.14f));
        m.c.icon(Icon.CHEVRON, -5, -5, 10, Argb.lerp(Theme.SOFT, Theme.TEXT, hover));
        m.c.pop();
        if (over) m.tip(open() ? "Hide its settings" : "Show its settings");
        m.click(id + ":collapse", x, y, size, size, this::fold);
    }

    @Override
    void control(float right, float middle) {
        if (foldable()) arrow(right - valueWidth() - ARROW + 1, middle);
        Object now = value();
        if (now instanceof Boolean on) {
            m.toggle(id, on, right, middle, press());
        } else if (choiceRow(choices)) {
            m.segments(id, choices, info.chosen(now), right, middle, this::pick);
        } else if (info.many()) {
            List<String> on = List.of(String.valueOf(now).split(","));
            String shown = String.join(", ", choices.stream().filter(ch -> on.contains(ch.value())).map(Choice::label).toList());
            m.checklist(id, shown.isEmpty() ? "None" : shown, right - MANY, middle, MANY, this::ticks);
        } else if (!choices.isEmpty()) {
            Choice is = info.chosen(now);
            List<MenuScreen.Item> items = new ArrayList<>();
            for (Choice ch : choices) items.add(new MenuScreen.Item(ch.label(), ch.help(), null, ch.equals(is), () -> pick(ch.value())));
            m.dropdown(id, is == null ? String.valueOf(now) : is.label(), right - FIELD, middle, FIELD, items);
        } else if (info.color()) {
            Integer color = Argb.parse(String.valueOf(now));
            m.swatch(id, color, Argb.parse(String.valueOf(start)), right, middle, c -> {
                ConfigIO.set(TycheClient.settings(), id, Argb.hex(c));
                m.clearError(id + ":hex");
            }, () -> saved(id));
        } else if (id.equals("dragButton")) {
            m.bind(id, DragBind.shown(), right - FIELD, middle, FIELD, this::pick);
        } else if (info.key()) {
            m.bind(id, keyName(String.valueOf(now)), right - FIELD, middle, FIELD, this::pick);
        } else if (info.slider() != null && now instanceof Number n) {
            String preview = List.of("overlayScale", "trackerScale", "unclaimedScale", "trackerBackground", "unclaimedBackground").contains(id) ? id : null;
            m.slider(id, n.doubleValue(), info.slider(), right - BOX - 9 - SLIDER, middle, SLIDER, preview,
                    v -> ConfigIO.set(TycheClient.settings(), id, String.valueOf(v)), () -> {
                        saved(id);
                        m.clearError(id); // of a number typed before
                    });
            box(now, right, middle, BOX);
        } else {
            box(now, right, middle, controlWidth());
        }
    }

    /** The lines of a list where several can be ticked. */
    private List<MenuScreen.Item> ticks() {
        List<String> on = List.of(String.valueOf(value()).split(","));
        List<MenuScreen.Item> items = new ArrayList<>();
        for (Choice ch : choices) {
            boolean ticked = on.contains(ch.value());
            items.add(new MenuScreen.Item(ch.label(), ch.help(), null, ticked, () -> pick(choices.stream().map(Choice::value)
                    .filter(v -> v.equals(ch.value()) ? !ticked : on.contains(v)).collect(Collectors.joining(",")))));
        }
        return items;
    }

    private void box(Object now, float right, float middle, float w) {
        String text = number(now);
        m.field(id, text.isEmpty() ? "" : text + info.unit(), text, "Not set", right - w, middle, w, false, this::typed);
    }

    /** An emptied box goes back to the default. */
    private String typed(String text) {
        String t = text;
        String unit = info.unit().trim();
        if (!unit.isEmpty() && t.toLowerCase(Locale.ROOT).endsWith(unit)) t = t.substring(0, t.length() - unit.length()).trim();
        if (t.isEmpty()) {
            reset();
            return null;
        }
        return set(id, t);
    }

    /** As Minecraft's own controls name it. */
    private static String keyName(String key) {
        try {
            return key.isEmpty() ? "Not set" : InputConstants.getKey(key).getDisplayName().getString();
        } catch (IllegalArgumentException e) { // a key that doesn't exist, in a file edited by hand
            return "Not set";
        }
    }
}
