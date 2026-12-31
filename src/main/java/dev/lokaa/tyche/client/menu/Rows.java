package dev.lokaa.tyche.client.menu;

import dev.lokaa.tyche.client.KismetClient;
import dev.lokaa.tyche.client.MenuData;
import dev.lokaa.tyche.client.TrackerWatcher;
import dev.lokaa.tyche.client.draw.Icon;
import dev.lokaa.tyche.config.ConfigIO;
import dev.lokaa.tyche.core.Argb;
import dev.lokaa.tyche.core.CommandInfo;
import dev.lokaa.tyche.core.DropBoosts;
import dev.lokaa.tyche.core.KismetStock;
import dev.lokaa.tyche.core.KuudraKey;
import dev.lokaa.tyche.core.KuudraTables;
import dev.lokaa.tyche.core.LootTables;
import dev.lokaa.tyche.core.PriceBook;
import dev.lokaa.tyche.core.SettingInfo;
import dev.lokaa.tyche.core.Settings;
import dev.lokaa.tyche.core.Slayers;
import dev.lokaa.tyche.core.TrackerStats;

import net.minecraft.client.Minecraft;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Consumer;
import java.util.function.Supplier;

import static dev.lokaa.tyche.core.KismetCalculator.fmtCoins;

/** The rows of the menu that aren't a setting. */
final class Rows {

    private Rows() {}

    /** A row with a button. */
    static final class Action extends Row {
        private final Supplier<String> help, button;
        private final Icon icon;
        private final Runnable run;
        /** Whether it asks for a second click. */
        private final boolean confirm;

        Action(MenuScreen m, String id, String label, Supplier<String> help, Supplier<String> button, Icon icon, boolean confirm, Runnable run) {
            super(m, id, label);
            this.help = help;
            this.button = button;
            this.icon = icon;
            this.confirm = confirm;
            this.run = run;
        }

        Action(MenuScreen m, String id, String label, String help, String button, Icon icon, Runnable run) {
            this(m, id, label, () -> help, () -> button, icon, false, run);
        }

        @Override
        String help() {
            return help.get();
        }

        @Override
        float controlWidth() {
            float w = m.buttonWidth(button.get(), icon);
            return confirm ? Math.max(w, m.buttonWidth("Click to reset", null)) : w;
        }

        @Override
        void control(float right, float middle) {
            float w = controlWidth(), h = MenuScreen.CONTROL_H;
            if (confirm) m.confirm(id, id, button.get(), right - w, middle - h / 2, w, h, run);
            else m.button(id, button.get(), icon, right - w, middle - h / 2, w, h, false, run);
        }
    }

    /** A row that others fold out of with a click. */
    static final class Folder extends Row {
        private final Supplier<String> help, state;
        private final MenuMemory memory;

        /** @param state a few words on what is inside */
        Folder(MenuScreen m, String id, String label, Supplier<String> help, Supplier<String> state, MenuMemory memory) {
            super(m, id, label);
            this.help = help;
            this.state = state;
            this.memory = memory;
        }

        @Override
        String help() {
            return help.get();
        }

        @Override
        boolean open() {
            return memory.open.contains(id);
        }

        @Override
        Runnable press() {
            return () -> {
                if (memory.open.remove(id)) return;
                memory.open.add(id);
                m.opened(id);
            };
        }

        @Override
        float controlWidth() {
            return m.c.width(state.get(), Theme.CONTROL, false) + 16;
        }

        @Override
        void control(float right, float middle) {
            m.c.right(state.get(), right - 14, middle, Theme.CONTROL, false, Theme.MUTED);
            m.c.push(right - 5, middle, 1, 1);
            m.c.rotate((float) Math.PI / 2 * m.motion.slide(id + ":arrow", open(), 0.14f));
            m.c.icon(Icon.CHEVRON, -5, -5, 10, Theme.SOFT);
            m.c.pop();
        }
    }

    /** A row with a list to pick from that is no setting, such as the floor forced for this session. */
    static final class Force extends Row {
        private final String help, auto;
        private final Map<String, String> choices;
        private final Supplier<String> now;
        private final Consumer<String> set;

        /** @param choices value to label. {@code auto} is the label for none of them. */
        Force(MenuScreen m, String id, String label, String help, String auto, Map<String, String> choices, Supplier<String> now, Consumer<String> set) {
            super(m, id, label);
            this.help = help;
            this.auto = auto;
            this.choices = choices;
            this.now = now;
            this.set = set;
        }

        @Override
        String help() {
            return help;
        }

        @Override
        boolean changed() {
            return now.get() != null;
        }

        @Override
        void reset() {
            set.accept(null);
        }

        @Override
        float controlWidth() {
            return 92;
        }

        @Override
        void control(float right, float middle) {
            List<MenuScreen.Item> items = new ArrayList<>();
            String is = now.get();
            items.add(new MenuScreen.Item(auto, "", null, is == null, this::reset));
            choices.forEach((value, name) -> items.add(new MenuScreen.Item(name, "", null, value.equals(is), () -> set.accept(value))));
            m.dropdown(id, is == null ? auto : choices.getOrDefault(is, is), right - 92, middle, 92, items);
        }
    }

    /** How many Kismets the profile being played has. */
    static final class Kismets extends Row {
        /** The pill's feather, with the room left and right of it and of the count. */
        private static final float FEATHER = 12, BEFORE = 4, BETWEEN = 3, AFTER = 7;
        /** Made on first use, as items can't be made before a world is joined. */
        private static ItemStack feather;

        Kismets(MenuScreen m) {
            super(m, "kismets", "Kismet Feathers");
            words("how many count stock amount kismets left have inventory dungeon sack buy more bazaar bz");
        }

        @Override
        String help() {
            KismetStock.Count n = MenuData.kismets();
            return n.sack() == null ? "Open your Dungeon Sack once to count it too" : n.inventory() + " in your inventory, " + n.sack() + " in your sack";
        }

        @Override
        String detail() {
            return "Each SkyBlock profile has its own Dungeon Sack, so open it once on each. Bazaar opens the feather there for you to buy, "
                    + "which needs a Booster Cookie.";
        }

        /** Without the sack it isn't all you have, so it says what it is. */
        private String text() {
            KismetStock.Count n = MenuData.kismets();
            return n.sack() == null ? n.inventory() + " in inventory" : String.valueOf(n.inventory() + n.sack());
        }

        @Override
        float controlWidth() {
            return countWidth() + 6 + m.buttonWidth("Bazaar", null);
        }

        private float countWidth() {
            return BEFORE + FEATHER + BETWEEN + m.c.width(text(), Theme.CONTROL, true) + AFTER;
        }

        /** The game's own feather and the count in one pill, as high as the button beside it. */
        @Override
        void control(float right, float middle) {
            if (feather == null) {
                feather = new ItemStack(Items.FEATHER);
                feather.set(DataComponents.ENCHANTMENT_GLINT_OVERRIDE, true);
            }
            float w = m.buttonWidth("Bazaar", null), h = MenuScreen.CONTROL_H, width = countWidth(), x = right - w - 6 - width;
            m.c.fill(x, middle - h / 2, width, h, 4.5f, Theme.WELL);
            m.c.item(feather, x + BEFORE, middle - FEATHER / 2, FEATHER);
            m.c.text(text(), x + BEFORE + FEATHER + BETWEEN, middle, Theme.CONTROL, true, MenuData.kismets().sack() == null ? Theme.SOFT : Theme.TEXT);
            m.button("kismets:bazaar", "Bazaar", null, right - w, middle - h / 2, w, h, false, Kismets::openBazaar);
        }

        /** Hypixel's own command, sent only for this click. The menu closes first, so that its answer can be seen. */
        private static void openBazaar() {
            var mc = Minecraft.getInstance();
            if (mc.player == null) return;
            mc.gui.setScreen(null);
            mc.player.connection.sendCommand("bz Kismet Feather");
        }
    }

    /** What one menu of the boost check found. */
    static final class Boost extends Row {
        private final DropBoosts.Source source;

        Boost(MenuScreen m, DropBoosts.Source source) {
            super(m, "boost:" + source, source.menu);
            this.source = source;
            words(source.looksFor);
        }

        private DropBoosts boosts() {
            return KismetClient.settings().boosts;
        }

        @Override
        String help() {
            if (!boosts().checked(source)) return source.looksFor;
            // Both of its perks, of which only one is needed for the row to count as read.
            if (source == DropBoosts.Source.BOSS_LUCK) return "Boss Luck " + boosts().bossLuckTier + ", Cooled Forges " + (boosts().cooledForges == null ? "not read" : boosts().cooledForges);
            return isLong() ? source.looksFor : found();
        }

        @Override
        String detail() {
            return boosts().checked(source) && isLong() ? found() + "." : super.detail();
        }

        private String found() {
            String found = boosts().describe(source);
            return Character.toUpperCase(found.charAt(0)) + found.substring(1);
        }

        /** The attributes are too many for one line. */
        private boolean isLong() {
            return found().length() > 40;
        }

        @Override
        float controlWidth() {
            return m.c.width(boosts().checked(source) ? "Read" : "Not read", Theme.CONTROL, true) + 13;
        }

        @Override
        void control(float right, float middle) {
            boolean read = boosts().checked(source);
            float w = controlWidth();
            if (read) m.c.icon(Icon.CHECK, right - w, middle - 4.5f, 9, Theme.GOOD);
            m.c.right(read ? "Read" : "Not read", right, middle, Theme.CONTROL, true, read ? Theme.GOOD : Theme.WARN);
        }
    }

    /** The dyes that drop more often this SkyBlock year. */
    static final class Vincent extends Row {

        Vincent(MenuScreen m) {
            super(m, "vincent", "Vincent's dyes");
            words("rotation tentacle livid necron");
            more("They drop more often for everyone, until the SkyBlock year ends. The mod works them out, and what /dyes shows you always wins.");
        }

        private static String dyes() {
            return KismetClient.settings().vincent.describe(System.currentTimeMillis());
        }

        @Override
        String help() {
            return dyes() == null ? "Open /dyes to read them" : dyes();
        }

        @Override
        float controlWidth() {
            return m.c.width(dyes() == null ? "Not read" : "This year", Theme.CONTROL, true);
        }

        @Override
        void control(float right, float middle) {
            boolean known = dyes() != null;
            m.c.right(known ? "This year" : "Not read", right, middle, Theme.CONTROL, true, known ? Theme.GOOD : Theme.WARN);
        }
    }

    /** What a Kismet costs right now. */
    static final class KismetPrice extends Row {
        /** When it last had the prices looked at, so that they come while the menu is open. */
        private long askedAt = 0;

        KismetPrice(MenuScreen m) {
            super(m, "kismetPrice", "Price right now");
            words("live refresh update bazaar kismet feather buy order insta-buy");
        }

        @Override
        String help() {
            PriceBook.KismetPrice k = KismetClient.book().kismet();
            boolean loaded = KismetClient.prices().bazaarLoaded(), failed = KismetClient.prices().bazaarFailed();
            if (k == null) return failed ? "Couldn't load, trying again" : loaded ? "The Bazaar has no price for it" : "Loading";
            // The last one known can be from an earlier session.
            return failed || !loaded ? "From " + PriceBook.age(k.at()) + (failed ? ", retrying" : ", loading") : "Updated " + PriceBook.age(k.at());
        }

        @Override
        String detail() {
            // An older price can show while none could be fetched, and then this says why.
            if (!KismetClient.prices().bazaarLoaded() && !(KismetClient.prices().bazaarFailed() && KismetClient.book().kismet() != null)) return "";
            String status = KismetClient.prices().status().replaceFirst("^Prices: ", "");
            return Character.toUpperCase(status.charAt(0)) + status.substring(1) + ".";
        }

        @Override
        float controlWidth() {
            return KismetClient.book().kismet() != null ? 154 : 17;
        }

        @Override
        void control(float right, float middle) {
            Settings s = KismetClient.settings();
            PriceBook.KismetPrice k = KismetClient.book().kismet();
            if (System.currentTimeMillis() - askedAt > 1000) {
                askedAt = System.currentTimeMillis();
                KismetClient.prices().refreshBazaar(s);
            }
            if (k != null) {
                float x = right - controlWidth();
                price("Insta-buy", fmtCoins(k.instaBuy(), false), x, middle, s.kismetManualPrice == null && s.kismetMode == Settings.KismetMode.INSTA_BUY);
                price("Buy order", fmtCoins(k.buyOrder(), false), x + 62, middle, s.kismetManualPrice == null && s.kismetMode == Settings.KismetMode.BUY_ORDER);
            }
            m.iconButton("refresh", Icon.REFRESH, right - 17, middle - 8.5f, 17, "Fetch prices now", () -> {
                KismetClient.prices().refreshIfStale(s, null, null, true);
                m.say("Fetching Bazaar prices.", null, null);
            });
        }

        /** The one that verdicts use stands out. */
        private void price(String label, String coins, float x, float middle, boolean used) {
            m.c.centered(label, x, 60, middle - 5, 6.8f, false, used ? Theme.SOFT : Theme.FAINT);
            m.c.centered(coins, x, 60, middle + 5, 9, true, used ? Theme.accentText() : Theme.MUTED);
        }
    }

    /** A price in coins that the player can fix, such as a Kuudra key's or an item's. */
    static class Coins extends Row {
        private final Map<String, Double> prices;
        private final String key;
        private final Supplier<String> placeholder;

        Coins(MenuScreen m, String id, String label, Map<String, Double> prices, String key, Supplier<String> placeholder) {
            super(m, id, label);
            this.prices = prices;
            this.key = key;
            this.placeholder = placeholder;
        }

        @Override
        String error() {
            return m.error(id);
        }

        @Override
        boolean changed() {
            return prices.containsKey(key);
        }

        @Override
        void reset() {
            Double was = prices.remove(key);
            m.clearError(id);
            if (was == null) return;
            KismetClient.saveSettings();
            m.say("Removed your price for " + label + ".", "Undo", () -> {
                prices.put(key, was);
                KismetClient.saveSettings();
            });
        }

        @Override
        float controlWidth() {
            return 92;
        }

        @Override
        void control(float right, float middle) {
            Double now = prices.get(key);
            String text = now == null ? "" : SettingInfo.number(now);
            m.field(id, text, text, placeholder.get(), right - 92, middle, 92, false, typed -> {
                if (typed.isEmpty()) {
                    reset();
                    return null;
                }
                try {
                    prices.put(key, ConfigIO.parseCoins(typed));
                } catch (IllegalArgumentException e) {
                    return e.getMessage();
                }
                KismetClient.saveSettings();
                return null;
            });
        }
    }

    static Row key(MenuScreen m, KuudraTables.Tier tier) {
        Row row = new Coins(m, "key:" + tier.id(), tier.name() + " key", KismetClient.settings().kuudraKeyCost, tier.id(),
                () -> KismetClient.prices().bazaarLoaded() ? "Now " + fmtCoins(KuudraKey.calculated(tier, KismetClient.settings(), KismetClient.book()), false) : "Loading");
        return row.words("kuudra key cost price").more("Type what a key costs you to count that instead of live prices.");
    }

    /** The row that adds a fixed price: a name to look for, and below it what fits. */
    static final class FindItem extends Row {
        /** What is typed, kept while the menu is open. */
        private final StringBuilder query;

        FindItem(MenuScreen m, StringBuilder query) {
            super(m, "itemPrice:add", "Add an item");
            this.query = query;
        }

        @Override
        String help() {
            return "By name or SkyBlock id";
        }

        @Override
        float controlWidth() {
            return 128;
        }

        @Override
        void control(float right, float middle) {
            m.field(id, query.toString(), query.toString(), "Necron's Handle", right - 128, middle, 128, true, text -> {
                query.setLength(0);
                query.append(text);
                m.opened(id);
                return null;
            });
        }
    }

    /** One floor's or slayer's RNG meter. */
    static final class Meter extends Row {
        private static final float BAR = 56;
        private final LootTables.Floor floor;
        private final boolean slayer;
        /** The button's. A slayer's name takes more room than a floor's. */
        private final float wide;

        Meter(MenuScreen m, LootTables.Floor floor) {
            super(m, "meter:" + floor.id(), Slayers.label(floor));
            this.floor = floor;
            slayer = Slayers.of(floor.id()) != null;
            wide = slayer ? 46 : 22;
            words("rng meter " + floor.name() + " selected drop score progress");
        }

        @Override
        float controlWidth() {
            return BAR;
        }

        @Override
        float height(float w) {
            return 28;
        }

        @Override
        void light(float x, float y, float w, float h, float[] corners) {}

        @Override
        void draw(float x, float y, float w, float h) {
            var c = m.c;
            MenuData.Meter t = MenuData.meter(floor);
            floorButton(x + PAD_X, y + h / 2 - 7);
            float tx = x + PAD_X + wide + 8, tw = w - PAD_X * 2 - wide - 8 - BAR - 40;
            if (t.score() < 0) {
                c.text("Not read yet", tx, y + h / 2 - 5, Theme.NAME, true, Theme.FAINT);
                c.text(c.fit("Open its RNG meter once", Theme.HELP, false, tw), tx, y + h / 2 + 5.5f, Theme.HELP, false, Theme.FAINT);
                return;
            }
            // Without a selection the meter still fills, so the row shows how far it is for the drop to go for.
            boolean selected = t.selected() != null;
            c.text(c.fit(selected ? t.selected() : t.read() ? "Nothing selected" : "Selection not read yet", Theme.NAME, true, tw), tx, y + h / 2 - 5, Theme.NAME, true, selected ? Theme.TEXT : Theme.SOFT);
            String score = String.format(Locale.ROOT, "%,.0f", t.score()) + (t.estimate() ? (slayer ? " XP, about" : " score, about") : slayer ? " XP" : " score");
            // The wrong drop's own progress would only mislead.
            boolean own = selected && !t.wrong();
            c.text(c.fit(t.wrong() ? t.todo() : score + " \u2022 " + t.todo(), Theme.HELP, false, tw + 6), tx, y + h / 2 + 5.5f, Theme.HELP, false, t.urgent() ? Theme.WARN : Theme.MUTED);
            int pct = own ? t.selectedPct() : t.bestPct();
            if (pct < 0) return;
            float bx = x + w - PAD_X - BAR - 28, by = y + h / 2 - 2.2f;
            int color = pct >= 100 ? Theme.GOOD : own ? Theme.accent() : Theme.FAINT;
            c.fill(bx, by, BAR, 4.4f, 2.2f, 0xFF3A4254);
            if (pct > 0) c.fill(bx, by, Math.max(4.4f, BAR * Math.min(pct, 100) / 100), 4.4f, 2.2f, color);
            c.right(pct + "%", x + w - PAD_X, y + h / 2, Theme.CONTROL, true, pct >= 100 ? Theme.GOOD : Theme.SOFT);
            if (m.over(bx, y, BAR + 28, h)) m.tip(own ? "Progress for the selected drop" : "Progress for " + t.best());
        }

        /** The floor's name, which opens its RNG meter. It fills in and gets an edge under the mouse. */
        private void floorButton(float x, float y) {
            var c = m.c;
            String id = "meter:" + floor.id() + ":open";
            int ink = !slayer && floor.id().startsWith("M") ? Theme.BAD : Theme.accentText();
            boolean over = m.over(x, y, wide, 14);
            float hover = m.motion.fade(id + ":hover", over, 0.1f);
            float grow = hover, w = wide + 2 * grow, h = 14 + 2 * grow;
            c.fill(x - grow, y - grow, w, h, 4 + grow, Argb.alpha(ink, 0.16f + 0.24f * hover));
            if (hover > 0) c.outline(x - grow, y - grow, w, h, 4 + grow, 0.8f, Argb.alpha(ink, hover));
            c.centered(Slayers.label(floor), x, wide, y + 7, Theme.CONTROL, true, Argb.lerp(ink, 0xFFFFFFFF, 0.6f * hover));
            if (over) m.tip("Open the " + Slayers.label(floor) + " RNG meter");
            m.click(id, x, y, wide, 14, () -> MenuData.openMeter(floor));
        }

        @Override
        void control(float right, float middle) {}
    }

    /** The numbers of a profit tracker. */
    abstract static class Statistics extends Row {
        Statistics(MenuScreen m, String id) {
            super(m, id, "Statistics");
            words("profit runs chests rerolls loot cost kismet key");
        }

        abstract TrackerStats.Bucket bucket();

        /** What they cover, as "M7, session". */
        abstract String covers();

        /** The second and the fifth number, which are not the same for both trackers. */
        abstract String[] chests(TrackerStats.Bucket b);

        abstract String costs();

        static String period(Settings.TrackerPeriod period) {
            return period == Settings.TrackerPeriod.SESSION ? ", session" : ", lifetime";
        }

        @Override
        float controlWidth() {
            return 0;
        }

        @Override
        void control(float right, float middle) {}

        @Override
        float height(float w) {
            return 61 + (bucket().judged > 0 ? 11 : 0) + (bucket().missing > 0 ? 11 : 0);
        }

        @Override
        void light(float x, float y, float w, float h, float[] corners) {}

        @Override
        void draw(float x, float y, float w, float h) {
            var c = m.c;
            TrackerStats.Bucket b = bucket();
            double profit = b.profit();
            float inner = w - PAD_X * 2, side = Math.min(110, inner * 0.36f), step = (inner - side) / 3;
            c.text("Profit", x + PAD_X, y + 14, Theme.HELP, false, Theme.MUTED);
            c.text(c.fit(b.profitText(), 17, true, side - 6), x + PAD_X, y + 31, 17, true, profit < 0 ? Theme.BAD : Theme.GOOD);
            c.text(c.fit(covers(), Theme.HELP, false, side - 6), x + PAD_X, y + 47, Theme.HELP, false, Theme.FAINT);
            String[][] cells = {{"Runs", String.format(Locale.ROOT, "%,d", b.runs)}, chests(b), {"Rerolls", String.format(Locale.ROOT, "%,d", b.rerolls)},
                    {"Loot after tax", fmtCoins(b.loot, false)}, {costs(), fmtCoins(b.costs, false)}, {"Kismet cost", fmtCoins(b.kismets, false)}};
            for (int i = 0; i < cells.length; i++) {
                float cx = x + PAD_X + side + i % 3 * step, cy = y + (i < 3 ? 0 : 24);
                c.text(c.fit(cells[i][0], 7, false, step - 5), cx, cy + 13, 7, false, Theme.MUTED);
                c.text(c.fit(cells[i][1], 8.8f, true, step - 5), cx, cy + 23, 8.8f, true, Theme.TEXT);
            }
            if (b.judged > 0) {
                String words = c.fit(b.judgedText() + (b.gained < 0 ? " lost " : " gained "), Theme.HELP, false, inner);
                c.text(words, x + PAD_X, y + 62, Theme.HELP, false, Theme.MUTED);
                float at = x + PAD_X + c.width(words, Theme.HELP, false);
                String coins = fmtCoins(Math.abs(b.gained), false);
                c.text(coins, at, y + 62, Theme.HELP, true, b.gained < 0 ? Theme.BAD : Theme.GOOD);
                float rest = at + c.width(coins, Theme.HELP, true);
                c.text(c.fit(" after paying for the Kismets", Theme.HELP, false, x + w - PAD_X - rest), rest, y + 62, Theme.HELP, false, Theme.MUTED);
            }
            if (b.missing > 0) {
                c.text(c.fit(b.leftOut(), Theme.HELP, false, inner), x + PAD_X, y + (b.judged > 0 ? 73 : 62), Theme.HELP, false, Theme.WARN);
            }
        }

    }

    static final class DungeonStatistics extends Statistics {
        DungeonStatistics(MenuScreen m) {
            super(m, "statistics");
        }

        @Override
        TrackerStats.Bucket bucket() {
            return TrackerWatcher.tracker().view();
        }

        @Override
        String covers() {
            Settings s = KismetClient.settings();
            return floors(s) + period(s.trackerPeriod);
        }

        @Override
        String[] chests(TrackerStats.Bucket b) {
            return new String[]{"Chests", String.format(Locale.ROOT, "%,d", b.chests)};
        }

        @Override
        String costs() {
            return "Chest costs";
        }

        static String floors(Settings s) {
            if (s.trackedFloor() == null) return "All floors";
            return s.trackedFloor().endsWith("1-7") ? s.trackerMaster ? "All of Master Mode" : "All normal floors" : s.trackedFloor();
        }
    }

    /** The Kuudra tracker's, for the profile being played. */
    static final class KuudraStatistics extends Statistics {
        KuudraStatistics(MenuScreen m) {
            super(m, "kuudraStatistics");
        }

        @Override
        TrackerStats.Bucket bucket() {
            return TrackerWatcher.kuudra().view();
        }

        @Override
        String covers() {
            Settings s = KismetClient.settings();
            return (s.trackedTier() == null ? "All tiers" : s.trackedTier()) + period(s.kuudraTrackerPeriod);
        }

        @Override
        String[] chests(TrackerStats.Bucket b) {
            return new String[]{"Paid Chests", String.format(Locale.ROOT, "%,d", b.paid == null ? 0 : b.paid)};
        }

        @Override
        String costs() {
            return "Key cost";
        }
    }

    /** One of several that can be on together, such as a floor. */
    private static void chip(MenuScreen m, String id, String label, float x, float y, float w, boolean on, Runnable run) {
        boolean over = m.over(x, y, w, 13);
        m.c.fill(x, y, w, 13, 4, on ? Argb.alpha(Theme.accent(), 0.85f) : over ? 0x24FFFFFF : Theme.WELL);
        m.c.centered(label, x, w, y + 6.5f, 7.2f, true, on ? Argb.textOn(Theme.accent()) : over ? Theme.TEXT : Theme.MUTED);
        m.click(id, x, y, w, 13, () -> {
            run.run();
            KismetClient.saveSettings();
        });
    }

    /** Which Kuudra tiers the statistics cover. */
    static final class Tiers extends Row {
        private static final float CHIP = 19, ALL = 24;

        Tiers(MenuScreen m) {
            super(m, "tiers", "Tiers");
            words("basic hot burning fiery infernal all filter pick one t1 t2 t3 t4 t5");
            more("Pick any of them. T1 is Basic, T2 Hot, T3 Burning, T4 Fiery and T5 Infernal.");
        }

        @Override
        String help() {
            return "Which tiers to count";
        }

        @Override
        boolean changed() {
            return KismetClient.settings().trackedTier() != null;
        }

        @Override
        void reset() {
            KismetClient.settings().kuudraTrackerTier = Settings.ALL_FLOORS;
            KismetClient.saveSettings();
        }

        @Override
        float controlWidth() {
            return ALL + (CHIP + 3) * KuudraTables.all().size();
        }

        @Override
        void control(float right, float middle) {
            Settings s = KismetClient.settings();
            float x = right - controlWidth(), y = middle - 6.5f;
            chip(m, "tiers:ALL", "All", x, y, ALL, s.trackedTier() == null, () -> s.kuudraTrackerTier = Settings.ALL_FLOORS);
            x += ALL + 3;
            int number = 0;
            for (KuudraTables.Tier t : KuudraTables.all().values()) {
                int tier = ++number;
                chip(m, "tier:" + tier, "T" + tier, x, y, CHIP, s.tracksTier(tier), () -> s.toggleTrackedTier(tier));
                if (m.over(x, y, CHIP, 13)) m.tip(t.name());
                x += CHIP + 3;
            }
        }
    }

    /** Which floors the statistics cover. */
    static final class Floors extends Row {
        private static final float CHIP = 19;

        Floors(MenuScreen m) {
            super(m, "floors", "Floors");
            words("normal master mode all filter pick one");
            more("Pick any of them, or switch between all of them and one mode.");
        }

        @Override
        String help() {
            return "Which floors to count";
        }

        @Override
        float height(float w) {
            return Math.max(super.height(w), MenuScreen.CONTROL_H + 18 + PAD_Y * 2);
        }

        @Override
        boolean changed() {
            return KismetClient.settings().trackedFloor() != null;
        }

        @Override
        void reset() {
            KismetClient.settings().trackerFloor = Settings.ALL_FLOORS;
            KismetClient.settings().trackerMaster = false;
            KismetClient.saveSettings();
        }

        private static final List<SettingInfo.Choice> MODES = List.of(new SettingInfo.Choice("ALL", "All", "Every floor of both modes"),
                new SettingInfo.Choice("NORMAL", "Normal", "Only normal floors"), new SettingInfo.Choice("MASTER", "Master Mode", "Only Master Mode floors"));

        @Override
        float controlWidth() {
            return Math.max(m.segmentsWidth(MODES), CHIP * 7 + 3 * 6);
        }

        @Override
        void control(float right, float middle) {
            Settings s = KismetClient.settings();
            int mode = s.trackedFloor() == null ? 0 : s.trackerMaster ? 2 : 1;
            m.segments(id, MODES, MODES.get(mode), right, middle - 10, value -> {
                if (value.equals("ALL")) {
                    s.trackerFloor = Settings.ALL_FLOORS;
                    s.trackerMaster = false;
                } else s.trackMode(value.equals("MASTER"));
                KismetClient.saveSettings();
            });
            float x = right - CHIP * 7 - 3 * 6, y = middle + 5;
            for (int i = 1; i <= 7; i++) {
                int floor = i;
                chip(m, "floor:" + i, (s.trackerMaster ? "M" : "F") + i, x, y, CHIP, s.tracksFloor(i), () -> s.toggleTrackedFloor(floor));
                x += CHIP + 3;
            }
        }
    }

    /** One command and what it does. */
    static final class Command extends Row {
        private final CommandInfo info;

        Command(MenuScreen m, CommandInfo info) {
            super(m, "command:" + info.usage(), info.usage());
            this.info = info;
            words("command chat " + info.section() + (info.usage().contains("/m1") ? " master mode" : ""));
        }

        @Override
        String help() {
            return info.what();
        }

        @Override
        float controlWidth() {
            return 0;
        }

        @Override
        void control(float right, float middle) {}

        @Override
        void draw(float x, float y, float w, float h) {
            super.draw(x, y, w, h);
            m.note(id, x, y, w, h);
        }
    }

    /** The marks as they look on slots, so that a colour can be judged beside the others. */
    static final class Marks extends Row {
        Marks(MenuScreen m) {
            super(m, "marks", "Preview");
        }

        @Override
        float controlWidth() {
            return 4 * 34;
        }

        @Override
        String help() {
            return "How they look over slots";
        }

        @Override
        float height(float w) {
            return 38;
        }

        @Override
        void control(float right, float middle) {
            Settings s = KismetClient.settings();
            String[] colors = {s.markOpen, s.markOpened, s.markDone, s.markKey}, names = {"Open", "Opened", "Done", "Key"};
            for (int i = 0; i < 4; i++) {
                float x = right - 34 * (4 - i) + 8;
                m.c.fill(x, middle - 13, 18, 18, 1, 0xFF8B8B8B);
                m.c.fill(x + 1, middle - 12, 16, 16, 0, Argb.alpha(Argb.parse(colors[i]), i == 3 ? 0.75f : 0.565f));
                m.c.centered(names[i], x - 8, 34, middle + 11, 7, false, Theme.MUTED);
            }
        }
    }
}
