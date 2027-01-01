package dev.lokaa.tyche.client.menu;

import com.mojang.blaze3d.platform.InputConstants;
import dev.lokaa.tyche.client.GameInput;
import dev.lokaa.tyche.client.MenuData;
import dev.lokaa.tyche.client.TrackerWatcher;
import dev.lokaa.tyche.client.TycheClient;
import dev.lokaa.tyche.client.draw.Icon;
import dev.lokaa.tyche.config.ConfigIO;
import dev.lokaa.tyche.config.SettingsCopy;
import dev.lokaa.tyche.core.Argb;
import dev.lokaa.tyche.core.CommandInfo;
import dev.lokaa.tyche.core.DropBoosts;
import dev.lokaa.tyche.core.KuudraTables;
import dev.lokaa.tyche.core.LootNames;
import dev.lokaa.tyche.core.LootTables;
import dev.lokaa.tyche.core.Slayers;
import dev.lokaa.tyche.core.MenuCategory;
import dev.lokaa.tyche.core.SettingInfo;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * What /tyche opens: a sidebar with the categories, a search over all of them and the rows of the one that is chosen. The
 * settings place themselves by {@link SettingInfo}; the other rows are added in {@link #sections}.
 */
public final class TycheMenu extends PagedMenu {

    private static final float TOP = 36, PAD = 12;
    private static final String VERSION = FabricLoader.getInstance().getModContainer(TycheClient.MOD_ID)
            .map(mod -> mod.getMetadata().getVersion().getFriendlyString()).orElse("?");

    private static final List<SettingInfo.Choice> TRACKERS = List.of(new SettingInfo.Choice("DUNGEONS", "Dungeons", "What your dungeon chests made"),
            new SettingInfo.Choice("KUUDRA", "Kuudra", "What your Kuudra chests made, on this profile"));

    private static final String SLAYER_METERS = "Your slayer meters";

    private final MenuMemory memory = MenuMemory.get();
    /** Everything on each page. The one of the profit trackers shows only a part of it, see {@link #page}. */
    private final Map<MenuCategory, List<Section>> pages = new LinkedHashMap<>();
    /** Which rows of that page are only about one of the two: true for Kuudra's. */
    private final Map<Row, Boolean> modes = new IdentityHashMap<>();
    /** That page for the dungeons and for Kuudra. */
    private List<Section> dungeons = List.of(), kuudra = List.of();
    /** Not on any page, because the button is always in the sidebar, but found by the search. */
    private final Row hud = new Rows.Action(this, "editHud", "Move and resize", "Place everything on one screen", "Edit HUD", Icon.MOVE, this::editHud)
            .words("edit hud position drag layout all").more("The chest panel, the profit tracker and the unclaimed chests.");
    private final StringBuilder itemQuery = new StringBuilder();
    /** The item that is about to get a fixed price and has no live one to start from, or null. */
    private String adding = null;
    /** What the row of fixed prices was last made from. */
    private List<String> pricesShown = null;
    /** What the search found, and for what. The help of some rows changes by itself, so it is looked through again a few times a second. */
    private List<Section> found = List.of();
    private String foundFor = null;
    private List<String> foundWith = null;
    private long foundAt = 0;

    /** Opens it where it was left. */
    public TycheMenu(Screen parent) {
        super("Tyche", parent);
        scroll = memory.scroll;
        // Off SkyBlock nothing else asks for them.
        TycheClient.prices().refreshBazaar(TycheClient.settings());
        rebuild();
    }

    /** Opens a category from its top. */
    public static TycheMenu at(Screen parent, MenuCategory category) {
        TycheMenu menu = new TycheMenu(parent);
        menu.show(category);
        return menu;
    }

    /** Opens it at the row of a setting, and marks that. */
    public static Screen at(Screen parent, String field) {
        TycheMenu menu = new TycheMenu(parent);
        menu.reveal(field);
        return menu;
    }

    /** Opens it at the statistics of the dungeons or of Kuudra. */
    public static TycheMenu tracker(Screen parent, boolean kuudra) {
        TycheMenu menu = at(parent, MenuCategory.TRACKER);
        menu.memory.kuudra = kuudra;
        return menu;
    }

    /** Opens it at the list of commands. */
    public static TycheMenu commands(Screen parent) {
        TycheMenu menu = new TycheMenu(parent);
        menu.unfold(MenuCategory.GENERAL, null, "commands");
        return menu;
    }

    /** Opens a folder and shows as much of it as fits. */
    private void unfold(MenuCategory category, Boolean mode, String folder) {
        show(category);
        if (mode != null) memory.kuudra = mode;
        memory.open.add(folder);
        opened(folder);
    }

    private void show(MenuCategory category) {
        if (memory.category != category || !memory.search.isEmpty()) {
            motion.set("page", 0);
            motion.set("page-slide", 0);
        }
        memory.category = category;
        memory.search = "";
        if (typingIn("search")) stopTyping();
        top();
    }

    @Override
    void reveal(String field) {
        for (Map.Entry<MenuCategory, List<Section>> page : pages.entrySet()) {
            for (Section s : page.getValue()) {
                for (Row r : s.rows()) {
                    boolean below = r.under.stream().anyMatch(u -> u.id.equals(field));
                    if (!below && !r.id.equals(field)) continue;
                    show(page.getKey());
                    if (below && r instanceof Rows.Folder) memory.open.add(r.id);
                    if (below) memory.closed.remove(r.id);
                    if (modes.containsKey(r)) memory.kuudra = modes.get(r);
                    // It is there at once, because a row that is still folding out can't be scrolled to.
                    if (below && r.open()) motion.set(r.id + ":fold", 1);
                    // A row that is folded away can't be shown, so its switch is.
                    goTo(below && !(r instanceof Rows.Folder) && !r.open() ? r.id : field);
                    return;
                }
            }
        }
    }

    // ---- What is in it

    private void rebuild() {
        pages.clear();
        foundFor = null;
        Map<MenuCategory, Map<String, List<Row>>> rows = new LinkedHashMap<>();
        for (MenuCategory category : MenuCategory.all()) rows.put(category, new LinkedHashMap<>());
        for (String section : List.of("Statistics", "Start over")) at(rows, MenuCategory.TRACKER, section);
        Map<String, Row> made = new LinkedHashMap<>();
        for (SettingInfo i : SettingInfo.list(ConfigIO.settableFields())) {
            Row row = i.upTo() != null ? new RangeRow(this, i) : new SettingRow(this, i);
            made.put(i.field(), row);
            if (i.parent() != null && made.containsKey(i.parent())) made.get(i.parent()).under(List.of(row));
            else at(rows, i.category(), i.section()).add(row);
        }
        sections(rows);
        rows.forEach((category, sections) -> {
            List<Section> out = new ArrayList<>();
            sections.forEach((title, list) -> {
                if (!list.isEmpty()) out.add(new Section(title, list));
            });
            pages.put(category, out);
        });
        dungeons = trackers(false);
        kuudra = trackers(true);
        itemPrices();
    }

    /** The page of the profit trackers without the rows that are only about the other one. */
    private List<Section> trackers(boolean kuudra) {
        return pages.get(MenuCategory.TRACKER).stream().map(s -> new Section(s.title(), s.rows().stream().filter(r -> modes.getOrDefault(r, kuudra) == kuudra).toList()))
                .filter(s -> !s.rows().isEmpty()).toList();
    }

    /** Without the slayers' meters while there is no advice on them. */
    private static List<Section> advised(List<Section> sections) {
        return TycheClient.settings().slayerMeters ? sections : sections.stream().filter(s -> !s.title().equals(SLAYER_METERS)).toList();
    }

    /** What a page shows. */
    private List<Section> page(MenuCategory category) {
        return category != MenuCategory.TRACKER ? advised(pages.get(category)) : memory.kuudra ? kuudra : dungeons;
    }

    /** Marks a row of the profit trackers' page as only about one of them. */
    private Row only(boolean kuudra, Row row) {
        modes.put(row, kuudra);
        return row;
    }

    private static List<Row> at(Map<MenuCategory, Map<String, List<Row>>> rows, MenuCategory category, String section) {
        return rows.get(category).computeIfAbsent(section, s -> new ArrayList<>());
    }

    /** Adds everything that isn't a setting. */
    private void sections(Map<MenuCategory, Map<String, List<Row>>> rows) {
        Rows.Folder commands = new Rows.Folder(this, "commands", "Commands", () -> "Everything you can type in chat", () -> CommandInfo.ALL.size() + " commands", memory);
        commands.under(CommandInfo.ALL.stream().map(command -> new Rows.Command(this, command)).toList());
        at(rows, MenuCategory.GENERAL, "Chat").add(commands.words("list help"));

        List<Row> boosts = at(rows, MenuCategory.VERDICT, "Your boosts");
        // The settings of this heading belong in the folder, which isn't one that SettingInfo could name as their parent.
        List<Row> facts = new ArrayList<>(boosts);
        boosts.clear();
        boosts.add(setup());
        Rows.Folder found = new Rows.Folder(this, "boosts", "Loot boosts found", () -> "With your taxes and the Kuudra Mandible",
                () -> read() + " of " + DropBoosts.Source.values().length + " read", memory);
        found.under(Arrays.stream(DropBoosts.Source.values()).map(source -> new Rows.Boost(this, source)).toList()).under(facts);
        found.under(List.of(new Rows.Action(this, "palette", "Refractive Paint Palette", () -> "+1% dye odds once you used one up",
                () -> palette() ? "Used" : "Not used", null, false, () -> TycheClient.usedPalette(!palette())).more("No menu says it, so the boost check asks you once. Click to change it."),
                new Rows.Vincent(this)));
        boosts.add(found.words("treasure talisman catacombs box boss luck bazaar flipper pity attributes hypixel menus dye clover bucket miracle chance palette vincent"));

        Map<String, String> floors = new LinkedHashMap<>(), tiers = new LinkedHashMap<>();
        for (LootTables.Floor f : LootTables.all().values()) floors.put(f.id(), f.id());
        for (KuudraTables.Tier t : KuudraTables.all().values()) tiers.put(t.id(), t.name());
        List<Row> forced = at(rows, MenuCategory.VERDICT, "Floor overrides");
        forced.add(new Rows.Force(this, "forcedFloor", "Force the floor", "Until you restart, for every dungeon chest",
                "Automatic", floors, MenuData::forcedFloor, MenuData::forceFloor).words("set floor override").more("Whatever the chest looks like."));

        forced.add(new Rows.Force(this, "forcedTier", "Force the Kuudra tier", "Until you restart, for chests that don't show theirs",
                "Automatic", tiers, MenuData::forcedTier, MenuData::forceTier).words("set tier override treats as this tier"));

        List<Row> kismets = at(rows, MenuCategory.PRICES, "Kismet Feather");
        kismets.addFirst(new Rows.Kismets(this));
        // After the switch for showing that count.
        kismets.add(Math.min(2, kismets.size()), new Rows.KismetPrice(this));
        List<Row> keys = at(rows, MenuCategory.PRICES, "Kuudra keys");
        for (KuudraTables.Tier t : KuudraTables.all().values()) keys.add(Rows.key(this, t));
        List<Row> own = at(rows, MenuCategory.PRICES, "Your own prices");
        own.add(new Rows.Folder(this, "items", "Fixed item prices", () -> "Used instead of live prices",
                () -> count(TycheClient.settings().manualPrices.size(), "fixed", "None"), memory).words("manual price item count").more("Wherever the item turns up."));
        pricesShown = null;

        at(rows, MenuCategory.LOOK, "Marks on slots").addFirst(new Rows.Marks(this));

        List<Row> meters = at(rows, MenuCategory.RNG_METER, "Your meters");
        for (LootTables.Floor f : LootTables.all().values()) meters.add(new Rows.Meter(this, f));
        List<Row> slayers = at(rows, MenuCategory.SLAYERS, SLAYER_METERS);
        for (Slayers.Slayer s : Slayers.all()) slayers.add(new Rows.Meter(this, s.meter()));

        trackers(rows);

        List<Row> yours = at(rows, MenuCategory.ADVANCED, "Your settings");
        yours.add(new Rows.Action(this, "copySettings", "Copy your settings", "As text, to keep or to share", "Copy", Icon.COPY, () -> {
            minecraft.keyboardHandler.setClipboard(SettingsCopy.write(TycheClient.settings()));
            say("Your settings are on the clipboard.", null, null);
        }).words("export backup puts").more("They go on the clipboard. The addresses of the price sources are left out."));
        yours.add(new Rows.Action(this, "pasteSettings", "Paste settings", "Loads settings copied from this menu", "Paste", null, this::paste).words("import takes over before"));
        yours.add(new Rows.Action(this, "resetAll", "Reset all settings", () -> "Keeps your statistics, meters and boosts", () -> "Reset all", null, true, () -> {
            Runnable before = SettingsCopy.keep(TycheClient.settings());
            SettingsCopy.reset(TycheClient.settings());
            TycheClient.saveSettings();
            say("All settings are back to their defaults.", "Undo", () -> undo(before));
        }).words("default restore rng loot stay"));
    }

    /** The statistics of both profit trackers, of which the page shows one at a time. */
    private void trackers(Map<MenuCategory, Map<String, List<Row>>> rows) {
        List<Row> statistics = at(rows, MenuCategory.TRACKER, "Statistics"), settings = new ArrayList<>(statistics);
        statistics.clear();
        statistics.add(only(false, new Rows.DungeonStatistics(this)));
        statistics.add(only(true, new Rows.KuudraStatistics(this)));
        for (Row row : settings) if (row.id.equals("trackerPeriod")) statistics.add(only(false, row));
        for (Row row : settings) if (row.id.equals("kuudraTrackerPeriod")) statistics.add(only(true, row));
        statistics.add(only(false, new Rows.Floors(this)));
        statistics.add(only(true, new Rows.Tiers(this)));

        List<Row> over = at(rows, MenuCategory.TRACKER, "Start over");
        over.add(only(false, new Rows.Action(this, "resetSession", "Reset the session", "Lifetime statistics stay", "Reset", null, () -> {
            TrackerWatcher.tracker().resetSession();
            say("Session statistics reset.", null, null);
        })));
        over.add(only(false, new Rows.Action(this, "resetLifetime", "Reset lifetime", () -> "Keeps a copy of the old statistics", () -> "Reset", null, true,
                () -> say(TrackerWatcher.resetLifetime() != null ? "Lifetime statistics reset. The old file was kept." : "Not reset: the old file couldn't be kept.", null, null))));
        over.add(only(true, new Rows.Action(this, "resetKuudraSession", "Reset the session", "Lifetime statistics stay", "Reset", null, () -> {
            TrackerWatcher.kuudra().resetSession();
            say("Kuudra's session statistics reset.", null, null);
        })));
        over.add(only(true, new Rows.Action(this, "resetKuudraLifetime", "Reset lifetime", () -> "Only this profile's, and keeps a copy", () -> "Reset", null, true,
                () -> say(TrackerWatcher.resetKuudraLifetime() != null ? "Kuudra's lifetime statistics reset. The old file was kept." : "Not reset: the old file couldn't be kept.", null, null))));
    }

    private static String count(int n, String some, String none) {
        return n == 0 ? none : n + " " + some;
    }

    private static int read() {
        return DropBoosts.Source.values().length - TycheClient.settings().boosts.missing().size();
    }

    private static boolean palette() {
        return Boolean.TRUE.equals(TycheClient.settings().boosts.paintPalette);
    }

    /** Reads the player's loot boosts. What isn't read counts as none, and what is read stays saved for the profile. */
    private Row setup() {
        int all = DropBoosts.Source.values().length;
        return new Rows.Action(this, "setup", "Loot boost setup", () -> read() == all ? TycheClient.settings().boosts.dyesKnown() ? "Done and saved for this profile" : "Run it again to read your dye boosts" : read() == 0 ? "Boosts count as none until you run it" : (all - read()) + " unread, counted as none",
                () -> read() == all ? "Run again" : "Run setup", null, false, () -> {
            // The setup has its own first screen, and its links are in chat behind it.
            minecraft.gui.setScreen(null);
            TycheClient.startBoostCheck();
        }).words("boost check read start loot boosts raises chest luck").more("Reads five of Hypixel's menus. Each profile's result is saved, so run it once on each, and again only after an upgrade.");
    }

    /** Has the fixed prices follow what is saved and what is typed in the box that adds one. */
    private void itemPrices() {
        Map<String, Double> prices = TycheClient.settings().manualPrices;
        if (prices.containsKey(adding)) adding = null;
        List<String> want = new ArrayList<>(prices.keySet());
        if (adding != null) want.add(adding);
        want.sort(Comparator.comparing(LootNames::of));
        want.add("?" + itemQuery);
        if (want.equals(pricesShown)) return;
        pricesShown = want;
        for (Section s : pages.get(MenuCategory.PRICES)) {
            for (Row folder : s.rows()) {
                if (!folder.id.equals("items")) continue;
                folder.under.clear();
                // First, so that it stays where it is while the list grows.
                folder.under.add(new Rows.FindItem(this, itemQuery));
                for (String tag : LootNames.find(itemQuery.toString(), 6)) {
                    if (prices.containsKey(tag)) continue;
                    folder.under.add(new Rows.Action(this, "add:" + tag, LootNames.of(tag), tag, "Set price", Icon.PLUS, () -> addPrice(tag)));
                }
                for (String tag : want.subList(0, want.size() - 1)) {
                    folder.under.add(new Rows.Coins(this, "item:" + tag, LootNames.of(tag), prices, tag, () -> tag.equals(adding) ? "Type a price" : "Live price") {
                        @Override
                        String help() {
                            return tag;
                        }
                    });
                }
                if (!prices.isEmpty()) folder.under.add(new Rows.Action(this, "clearItems", "Remove all fixed prices", () -> "Every item goes back to its live price", () -> "Clear all", null, true, this::clearPrices));
            }
        }
    }

    /** Starts an item's fixed price from its live one. Without one the player has to type it, because 0 would make the item worthless. */
    private void addPrice(String tag) {
        itemQuery.setLength(0);
        var live = TycheClient.book().get(tag);
        double coins = live == null ? 0 : Math.round(live.sellOffer());
        if (coins > 0) {
            TycheClient.settings().manualPrices.put(tag, coins);
            TycheClient.saveSettings();
        } else {
            adding = tag;
            say("No live price yet, so type one for " + LootNames.of(tag) + ".", null, null);
        }
        // The search may not list the new row, so it is shown on its page.
        itemPrices();
        if (memory.search.isBlank()) goTo("item:" + tag);
        else reveal("item:" + tag);
    }

    private void clearPrices() {
        Map<String, Double> prices = TycheClient.settings().manualPrices, before = new LinkedHashMap<>(prices);
        prices.clear();
        TycheClient.saveSettings();
        say("Your fixed item prices are gone.", "Undo", () -> {
            before.forEach(prices::putIfAbsent);
            TycheClient.saveSettings();
        });
    }

    private void editHud() {
        minecraft.gui.setScreen(new EditHudScreen(this));
    }

    private void paste() {
        Runnable before = SettingsCopy.keep(TycheClient.settings());
        SettingsCopy.Result r = SettingsCopy.read(TycheClient.settings(), minecraft.keyboardHandler.getClipboard());
        if (r.error() != null) {
            say(r.error(), null, null);
            return;
        }
        TycheClient.saveSettings();
        say("Took over " + r.set() + (r.set() == 1 ? " setting" : " settings") + (r.skipped() > 0 ? ", " + r.skipped() + " didn't fit." : "."), "Undo", () -> undo(before));
    }

    private void undo(Runnable before) {
        before.run();
        TycheClient.saveSettings();
        say("Your settings are back.", null, null);
    }

    // ---- Drawing

    private float sidebar() {
        return Math.clamp(winW * 0.26f, 122, 160);
    }

    @Override
    void body() {
        itemPrices();
        float side = sidebar();
        c.fill(0, 0, side, winH, new float[]{RADIUS, 0, 0, RADIUS}, 0x38000000);
        c.upright(side, 0, winH, Theme.LINE);
        c.rule(side, TOP, winW - side, Theme.LINE);
        side(side);
        bar(side + PAD, winW - side - PAD);

        float x = side + PAD, w = winW - x - 5, y = TOP;
        boolean searching = !memory.search.isBlank();
        float in = motion.fade("page", true, 0.14f), slide = (1 - motion.slide("page-slide", true, 0.16f)) * 6;
        c.push(0, slide, 1, in);
        if (!searching) title(x, w - 9);
        List<Section> shown = searching ? results() : page(memory.category);
        float list = y + (searching ? 6 : 27 + jumps(x, y + 25, w - 9 - trackers(x + w - 9, y + 25), shown));
        if (shown.isEmpty()) {
            c.centered("Nothing matches \u201c" + c.fit(memory.search, Theme.NAME, true, 150) + "\u201d", x, w, winH / 2, Theme.NAME, true, Theme.SOFT);
            c.centered("Try one word, such as \u201cprice\u201d or \u201csize\u201d.", x, w, winH / 2 + 13, Theme.HELP, false, Theme.MUTED);
        } else {
            list(x, list, w, winH - list - 5, shown, searching);
        }
        c.pop();
    }

    private void title(float x, float w) {
        c.text(memory.category.title, x + 1, TOP + 12, Theme.TITLE, true, Theme.TEXT);
        float from = x + 1 + c.width(memory.category.title, Theme.TITLE, true) + 7, button = 74;
        List<Row> changed = changed(pages.get(memory.category));
        boolean any = !changed.isEmpty();
        c.text(c.fit(memory.category.about, Theme.HELP, false, x + w - from - (any ? button + 6 : 0)), from, TOP + 13, Theme.HELP, false, Theme.FAINT);
        if (any) confirm("resetCategory", memory.category.name(), "Reset category", x + w - button, TOP + 5.5f, button, 14, () -> {
            Runnable before = SettingsCopy.keep(TycheClient.settings());
            // What is forced for this session is no setting, so it is kept beside them.
            String floor = MenuData.forcedFloor(), tier = MenuData.forcedTier();
            TycheClient.saveOnce(() -> changed.forEach(Row::reset));
            boolean clearedFloor = floor != null && MenuData.forcedFloor() == null, clearedTier = tier != null && MenuData.forcedTier() == null;
            say(memory.category.title + " is back to its defaults.", "Undo", () -> undo(() -> {
                before.run();
                if (clearedFloor) MenuData.forceFloor(floor);
                if (clearedTier) MenuData.forceTier(tier);
            }));
        });
    }

    /** Which profit tracker the page is about, beside the buttons of its headings. The one on screen stays as it is. Returns the room it takes. */
    private float trackers(float right, float y) {
        if (memory.category != MenuCategory.TRACKER) return 0;
        return 6 + segments("trackerMode", TRACKERS, TRACKERS.get(memory.kuudra ? 1 : 0), right, y + 6.5f, value -> memory.kuudra = value.equals("KUUDRA"));
    }

    /** A button for each heading of the page, to get to it without scrolling. Two headings only get them where they don't fit. Returns the room they take. */
    private float jumps(float x, float y, float w, List<Section> page) {
        if (page.size() < 2 || page.size() == 2 && content(page, w) <= winH - y - 7) return 0;
        float at = x, row = y, h = 13;
        // The list says it only once it was drawn, and a new page starts at its top.
        String now = heading() == null ? page.getFirst().title() : heading();
        for (Section s : page) {
            float width = c.width(s.title(), Theme.CONTROL, false) + 12;
            if (at > x && at + width > x + w) {
                at = x;
                row += h + 3;
            }
            String id = "jump:" + s.title();
            boolean is = s.title().equals(now), over = over(at, row, width, h);
            float hover = motion.fade(id + ":hover", over, 0.1f);
            c.fill(at, row, width, h, h / 2, is ? Argb.alpha(Theme.accent(), 0.3f) : Argb.lerp(Theme.WELL, 0x24FFFFFF, hover));
            c.centered(s.title(), at, width, row + h / 2, Theme.CONTROL, false, is ? Theme.TEXT : Argb.lerp(Theme.MUTED, Theme.TEXT, hover));
            click(id, at, row, width, h, () -> jumpTo(s.title()));
            at += width + 4;
        }
        return row + h - y + 3;
    }

    private static List<Row> changed(List<Section> page) {
        List<Row> out = new ArrayList<>();
        for (Section s : page) {
            for (Row r : s.rows()) {
                if (r.changed()) out.add(r);
                // The player's own prices are no choice between defaults, and have a button of their own.
                if (r.id.equals("items")) continue;
                for (Row u : r.under) if (u.changed()) out.add(u);
            }
        }
        return out;
    }

    private void side(float w) {
        c.logo(11, 9, 19);
        c.text("Tyche", 36, TOP / 2 - 0.5f, 9.6f, true, Theme.TEXT);

        float bottom = winH - 42, step = Math.min(19.5f, (bottom - TOP - 8) / (pages.size() + 1.1f)), y = TOP + 4;
        boolean searching = !memory.search.isBlank();
        Map<MenuCategory, Float> places = new LinkedHashMap<>();
        for (MenuCategory category : pages.keySet()) {
            if (category.startsGroup()) {
                c.rule(14, y + step * 0.14f, w - 28, Theme.LINE);
                y += step * 0.32f;
            }
            places.put(category, y);
            y += step;
        }
        if (!searching) {
            float at = motion.follow("side", places.get(memory.category));
            c.fill(7, at + 0.7f, w - 14, step - 1.4f, 5, Argb.alpha(Theme.accent(), 0.24f));
            c.fill(7, at + step * 0.27f, 2, step * 0.46f, 1, Theme.accentText());
        }
        places.forEach((category, at) -> {
            boolean is = category == memory.category && !searching, over = over(7, at, w - 14, step);
            float hover = motion.fade("side:" + category + ":hover", over, 0.1f);
            if (hover > 0 && !is) c.fill(7, at + 0.7f, w - 14, step - 1.4f, 5, Argb.fade(0x12FFFFFF, hover));
            int ink = is ? Theme.TEXT : Argb.lerp(Theme.MUTED, Theme.TEXT, hover);
            c.icon(icon(category), 14, at + step / 2 - 5, 10, is ? Theme.accentText() : ink);
            c.text(category.title, 30, at + step / 2, 8.5f, true, ink);
            click("side:" + category, 7, at, w - 14, step, () -> show(category));
        });

        button("editHudSide", "Edit HUD", Icon.MOVE, 9, winH - 38, w - 18, 18, false, this::editHud);
        c.centered("Version " + VERSION, 0, w, winH - 11, 7, false, Theme.FAINT);
    }

    private static Icon icon(MenuCategory category) {
        return switch (category) {
            case GENERAL -> Icon.GENERAL;
            case VERDICT -> Icon.FEATHER;
            case PRICES -> Icon.COINS;
            case CROESUS -> Icon.CROESUS;
            case EXTRA -> Icon.CHEST;
            case RNG_METER -> Icon.METER;
            case SLAYERS -> Icon.SLAYERS;
            case TRACKER -> Icon.TRACKER;
            case ADVANCED -> Icon.ADVANCED;
            case LOOK -> Icon.LOOK;
        };
    }

    /** The top bar: search and close. */
    private void bar(float x, float w) {
        float middle = TOP / 2, end = x + w;
        iconButton("close", Icon.CLOSE, end - 25, middle - 9, 18, "Close", this::onClose);

        float sw = Math.min(210, w - 38), sh = 18, sy = middle - sh / 2;
        boolean active = typingIn("search"), empty = memory.search.isBlank();
        c.framed(x, sy, sw, sh, 5.5f, active ? 0x40000000 : over(x, sy, sw, sh) ? 0x24FFFFFF : Theme.WELL, active ? 1 : 0.7f, active ? Theme.accent() : Theme.LINE);
        c.icon(Icon.SEARCH, x + 6, middle - 4.5f, 9, active ? Theme.TEXT : Theme.MUTED);
        // The sign belongs to the box too, so a click on it doesn't leave that.
        if (active) click("search", x, sy, sw, sh, () -> {});
        if (active) typing("search", x + 17, sy, sw - (empty ? 19 : 34), sh, 3);
        if (empty) c.text("Search all settings", x + 20, middle, Theme.CONTROL, false, Theme.FAINT);
        else if (!active) c.text(c.fit(memory.search, Theme.CONTROL, true, sw - 40), x + 20, middle, Theme.CONTROL, true, Theme.TEXT);
        if (!active) click("search", x, sy, sw, sh, () -> type("search", memory.search, this::search));
        if (!empty) iconButton("searchClear", Icon.CLOSE, x + sw - 16, middle - 7, 14, "Clear", () -> {
            search("");
            stopTypingIfOpen();
        });
    }

    private void stopTypingIfOpen() {
        if (typingIn("search")) stopTyping();
    }

    // ---- Search

    private String search(String text) {
        if (text.isBlank() != memory.search.isBlank()) motion.set("page", 0.3f);
        memory.search = text;
        top();
        return null;
    }

    /**
     * Every row that has all the words, under its page and heading, which a click goes to. Those with the words in their names come
     * first. One that others belong to comes with those that match.
     */
    private List<Section> results() {
        long now = System.currentTimeMillis();
        if (memory.search.equals(foundFor) && pricesShown == foundWith && now - foundAt < 250) return found;
        foundFor = memory.search;
        foundWith = pricesShown;
        foundAt = now;
        return found = search();
    }

    private List<Section> search() {
        String[] words = memory.search.trim().toLowerCase(Locale.ROOT).split("\\s+");
        List<Section> named = new ArrayList<>(), other = new ArrayList<>();
        pages.forEach((category, sections) -> {
            if (category != MenuCategory.TRACKER) {
                for (Section s : advised(sections)) search(words, category, null, s.title(), s.rows(), named, other);
                return;
            }
            // Both trackers have rows of the same names, so each has headings of its own.
            for (Boolean mode : new Boolean[]{false, true, null}) {
                for (Section s : sections) search(words, category, mode, s.title(), s.rows().stream().filter(r -> modes.get(r) == mode).toList(), named, other);
            }
        });
        if (hud.matches(words, "")) (hud.named(words) ? named : other).add(new Section("Edit HUD", List.of(hud)));
        named.addAll(other);
        return named;
    }

    /** Adds the rows under one heading that have the words. {@code mode} is which profit tracker they are about, or null. */
    private void search(String[] words, MenuCategory category, Boolean mode, String heading, List<Row> rows, List<Section> named, List<Section> other) {
        String page = category.title + (mode == null ? "" : "  \u203a  " + (mode ? "Kuudra" : "Dungeons"));
        String more = heading + " " + page;
        List<Row> found = new ArrayList<>(), rest = new ArrayList<>();
        for (Row r : rows) {
            boolean folder = r instanceof Rows.Folder, self = r.matches(words, more);
            // Under a switch that matches, everything is listed. A folder has too much in it for that, so its rows need one of
            // the words themselves, and all of them where the folder's own name has them.
            List<Row> below = r.under.stream().filter(u -> !folder ? self || u.matches(words, r.label + " " + more)
                    : r.named(words) ? u.matches(words, "") : u.mentions(words) && u.matches(words, r.label + " " + more)).toList();
            if (!self && below.isEmpty()) continue;
            Row row = folder ? new Part(r, below, () -> {
                leaveSearch();
                unfold(category, mode, r.id);
            }) : below.size() == r.under.size() ? r : new Part(r, below, null);
            (r.named(words) || below.stream().anyMatch(u -> u.named(words)) ? found : rest).add(row);
        }
        if (found.isEmpty() && rest.isEmpty()) return;
        List<Section> into = found.isEmpty() ? other : named;
        found.addAll(rest);
        into.add(new Section(page + "  \u203a  " + heading, found, () -> {
            leaveSearch();
            show(category);
            if (mode != null) memory.kuudra = mode;
            jumpTo(heading);
        }));
    }

    private void leaveSearch() {
        search("");
        stopTypingIfOpen();
    }

    /** A row with only some of those that belong to it. */
    private static final class Part extends Row {
        private final Row whole;
        /** What a click on it does in place of what the whole row does, or null. */
        private final Runnable press;

        Part(Row whole, List<Row> some, Runnable press) {
            super(whole.m, whole.id, whole.label);
            this.whole = whole;
            this.press = press;
            under(some);
        }

        @Override
        boolean open() {
            return whole.open();
        }

        @Override
        float height(float w) {
            return whole.height(w);
        }

        @Override
        void light(float x, float y, float w, float h, float[] corners) {
            whole.light(x, y, w, h, corners);
        }

        @Override
        void draw(float x, float y, float w, float h) {
            // Drawn by the whole row, a click would do what that one does.
            if (press == null) whole.draw(x, y, w, h);
            else super.draw(x, y, w, h);
        }

        @Override
        String help() {
            return whole.help();
        }

        @Override
        String detail() {
            return whole.detail();
        }

        @Override
        SettingInfo.Idle idle() {
            return whole.idle();
        }

        @Override
        String error() {
            return whole.error();
        }

        @Override
        boolean changed() {
            return whole.changed();
        }

        @Override
        boolean resettable() {
            return whole.resettable();
        }

        @Override
        void reset() {
            whole.reset();
        }

        @Override
        Runnable press() {
            return press != null ? press : whole.press();
        }

        @Override
        float controlWidth() {
            return whole.controlWidth();
        }

        @Override
        void control(float right, float middle) {
            whole.control(right, middle);
        }
    }

    // ---- Keys

    @Override
    boolean key(KeyEvent event) {
        if (GameInput.letter(event) == 'f' && event.hasControlDownWithQuirk()) {
            type("search", memory.search, this::search);
            return true;
        }
        if (event.isEscape() && !memory.search.isBlank()) {
            search("");
            return true;
        }
        return switch (event.key()) {
            case InputConstants.KEY_PAGEUP -> {
                scroll(6);
                yield true;
            }
            case InputConstants.KEY_PAGEDOWN -> {
                scroll(-6);
                yield true;
            }
            default -> false;
        };
    }

    /** Escape empties the search first, and leaves it when it is empty. */
    @Override
    boolean escapeTyping(String id) {
        if (id.equals("search")) search("");
        return false;
    }

    /** Typing anywhere searches. */
    @Override
    boolean letterTyped(String text) {
        if (text.isBlank()) return false;
        search(memory.search + text);
        type("search", memory.search, this::search);
        return true;
    }

    @Override
    public void removed() {
        super.removed();
        memory.scroll = scroll;
        memory.save();
    }
}
