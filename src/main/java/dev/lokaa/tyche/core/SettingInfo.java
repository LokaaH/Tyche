package dev.lokaa.tyche.core;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Where each field of {@link Settings} is in the menu, and what the menu says about it. A new field needs no entry here: it
 * then appears under "{@value #OTHER}" in Advanced, with a label made from its name.
 *
 * @param section the heading it is under
 * @param help    one short line below the name, or empty where the name says enough
 * @param detail  what else there is to know, shown when you point at the row, or empty
 * @param choices the only values it can take, or empty for anything
 * @param parent  the switch whose row it folds out of, or null
 */
public record SettingInfo(String field, MenuCategory category, String section, String label, String help, String detail, List<Choice> choices, String parent) {

    public static final String OTHER = "Other settings";

    /** @param help says more about the choice when you point at it, or is empty */
    public record Choice(String value, String label, String help) {}

    /**
     * Why a setting does nothing right now.
     *
     * @param by the setting to change for it to do something again
     */
    public record Idle(String by, String why) {}

    /** The ends of a slider and how far apart its values are. A number typed beside it may go on to the limits in ConfigIO. */
    public record Slider(double min, double max, double step) {}

    /** Set by dragging things or by buttons of their own, so they are not listed. */
    private static final Set<String> HIDDEN = Set.of("overlayX", "overlayY", "trackerX", "trackerY", "unclaimedX", "unclaimedY",
            "trackerGame", "trackerFloor", "trackerMaster", "kuudraTrackerTier");

    private static final Slider SIZE = new Slider(0.5, 3, 0.1), OPACITY = new Slider(0, 100, 1);
    private static final Map<String, Slider> SLIDERS = Map.of("overlayScale", SIZE, "unclaimedScale", SIZE, "trackerScale", SIZE,
            "trackerBackground", OPACITY, "unclaimedBackground", OPACITY, "priceCacheMinutes", new Slider(1, 30, 1),
            "menuScale", new Slider(0.8, 1.6, 0.05), "menuOpacity", new Slider(50, 100, 1));

    private static final Set<String> COLORS = Set.of("menuAccent", "markOpen", "markProfit", "markDone", "markKey");
    private static final Set<String> COINS = Set.of("kismetManualPrice", "keyMinProfit", "bigProfitMin");

    /** Words the search finds a setting by that its texts don't have. */
    private static final Map<String, String> WORDS = Map.ofEntries(
            Map.entry("trackerBackground", "hud transparency"), Map.entry("unclaimedBackground", "hud transparency"), Map.entry("enabled", "hide disable turn off"),
            Map.entry("dragButton", "keybind key mouse move"), Map.entry("rngMessages", "notification notify remind"), Map.entry("preferLividDye", "rng meter advice best drop"), Map.entry("preferNecronDye", "rng meter advice best drop"), Map.entry("slayerMeters", "rng meters hide disable turn off best drop reminders"), Map.entry("preferSlayerDyes", "rng meter advice best drop matcha brick red celeste byzantium sangria flame"), Map.entry("preferBurger", "rng meter advice best drop riftstalker grubber stack"), Map.entry("keepDyeSelected", "rng meter advice deselect turn off kuudra slayer dungeon"), Map.entry("clickAnywhere", "press deselect select screen"), Map.entry("rngDropAlert", "sound alert notification"),
            Map.entry("overlayPosition", "chest panel beside place move"), Map.entry("overlayScale", "chest panel scrolling changes"),
            Map.entry("trackerScale", "scrolling changes"), Map.entry("unclaimedScale", "scrolling changes"), Map.entry("blockRerolls", "chest panel reroll verdict holds back"),
            Map.entry("unclaimedShown", "anywhere on skyblock"),
            Map.entry("unclaimedInHub", "unclaimed chests"), Map.entry("unclaimedInDungeons", "unclaimed chests"), Map.entry("unclaimedInKuudra", "unclaimed chests"),
            Map.entry("unclaimedElsewhere", "unclaimed chests"), Map.entry("bedrockDefaultFloor", "doesn't say"),
            Map.entry("kuudraTier", "doesn't say"), Map.entry("kismetMode", "decides"), Map.entry("kismetManualPrice", "counts instead"),
            Map.entry("bzTaxPct", "once read prices"), Map.entry("panelDetails", "chest panel reroll verdict"), Map.entry("ahTaxPct", "auction house prices"), Map.entry("kismetCount", "your kismets"), Map.entry("priceCacheMinutes", "update"),
            Map.entry("croesusProfits", "slot marked colour chests run's menu"), Map.entry("croesusRuns", "whether chests"),
            Map.entry("keyMinProfit", "chest make"), Map.entry("bigProfitMin", "gold highlight million minimum"), Map.entry("rngAlerts", "audio noise notification"), Map.entry("trackerPeriod", "screen"), Map.entry("kuudraTrackerPeriod", "screen session lifetime"),
            Map.entry("kuudraTrackerShown", "hide profit counts either way"), Map.entry("kuudraArmour", "loot value reroll verdict armor sell salvage auction essence stars tracker"), Map.entry("kuudraMandible", "kuudra rerolls"), Map.entry("countTentacleDye", "kuudra infernal rerolls"), Map.entry("trackerShown", "counts either way kuudra vesuvius forgotten skull"),
            Map.entry("recordRunSounds", "correct"), Map.entry("chestLog", "record csv spreadsheet odds statistics"), Map.entry("sellMode", "price insta-sell instasell"), Map.entry("menuAccent", "chosen"), Map.entry("markOpen", "best run's"));

    private static final Map<String, SettingInfo> KNOWN = new LinkedHashMap<>();

    private static void add(MenuCategory category, String section, String field, String label, String help, String detail, Choice... choices) {
        KNOWN.put(field, new SettingInfo(field, category, section, label, help, detail, List.of(choices), null));
    }

    /** One that folds out of the row of the switch before it. */
    private static void under(String parent, String field, String label, String help, String detail, Choice... choices) {
        SettingInfo p = KNOWN.get(parent);
        KNOWN.put(field, new SettingInfo(field, p.category, p.section, label, help, detail, List.of(choices), parent));
    }

    private static Choice choice(String value, String label, String help) {
        return new Choice(value, label, help);
    }

    /** Values that are their own label, such as floors. */
    private static Choice[] plain(Collection<String> values) {
        return values.stream().map(v -> new Choice(v, v.length() <= 2 ? v : words(v), "")).toArray(Choice[]::new);
    }

    static {
        MenuCategory c = MenuCategory.GENERAL;
        add(c, "On screen", "enabled", "Show panels at chests and Croesus", "Off also stops the reroll block and Croesus colours",
                "Turning it off also stops the Kismet count and the RNG meter advice.");
        add(c, "On screen", "dragButton", "Drag button", "Hold it to move the mod's panels", "Works in your inventory and beside a chest, on anything the mod draws.");
        add(c, "Chat", "shortcuts", "Use chat shortcuts", "Such as /dh, /f7, /m7 and /t5",
                "/dh warps to the Dungeon Hub. /f1 to /f7, /m1 to /m7 and /t1 to /t5 queue for a floor or Kuudra tier.");
        add(c, "Chat", "clickAnywhere", "Click anywhere for a chat button", "Open the chat and click any empty spot", "It presses the last button Tyche put in the chat, such as Deselect or Select, for up to a minute.");

        c = MenuCategory.VERDICT;
        // These three fold out of the row of the loot boosts, see TycheMenu.
        add(c, "Your boosts", "kuudraMandible", "Kuudra Mandible unlocked", "Counts it in fresh Infernal chests",
                "You unlock it with the Kuudra Follower Relic and a maxed Kuudra Teeth Plaque. It is kept for each SkyBlock profile.");
        add(c, "Your boosts", "bzTaxPct", "Bazaar tax", "The boost check sets it for you", "It follows your Bazaar Flipper level. While Mayor Derpy is in office it counts 4 times.");
        add(c, "Your boosts", "ahTaxPct", "Auction tax", "For items from 1M to 10M", "Set it by hand, the boost check doesn't read it. The tax on cheaper and dearer items follows from it. 0% means none. Mayor Derpy makes collecting a sale cost more, which counts by itself.");
        add(c, "What counts", "paulDiscount", "Mayor Paul's discount", "20% off opening chests", "",
                choice("AUTO", "Auto", "Read from the chest or the election"), choice("ON", "On", "Always count it"), choice("OFF", "Off", "Never count it"));
        add(c, "What counts", "countEssence", "Count Essence", "In dungeon chests, Kuudra always counts it", "Both in this chest and in the average fresh one.");
        add(c, "What counts", "countTentacleDye", "Count the Tentacle Dye", "A small EV gain most players never see",
                "1 in 10,000 Infernal chests has one. Counting it makes KISMET show more often. One in your chest always counts.");
        add(c, "Floor overrides", "bedrockDefaultFloor", "Unknown Bedrock floor", "Used for its prices, never for a verdict", "Its loot table prices the chest until the floor is known.",
                plain(List.of("F5", "F6", "F7", "M5", "M6", "M7")));
        add(c, "Floor overrides", "kuudraTier", "Unknown Kuudra tier", "Used for its profit, never for a verdict", "When neither the chest nor its key shows the tier.", plain(KuudraTables.all().keySet()));

        c = MenuCategory.PRICES;
        add(c, "Kismet Feather", "kismetCount", "Count your Kismets", "Shown on the reroll feather", "Open your Dungeon Sack once so that those count too.");
        add(c, "Kismet Feather", "kismetMode", "How you buy Kismets", "Sets what a reroll costs you", "",
                choice("INSTA_BUY", "Insta-buy", "Pay the lowest sell offer"), choice("BUY_ORDER", "Buy order", "Wait for a buy order to fill"));
        add(c, "Kismet Feather", "kismetManualPrice", "Fixed Kismet price", "Replaces the Bazaar price, such as 1.6m", "Leave it empty to use the Bazaar.");
        add(c, "Loot", "sellMode", "How you sell loot", "Sets what Bazaar drops count at", "Essence, shards, books and everything else the Bazaar buys. The profit trackers follow it too.",
                choice("SELL_OFFER", "Sell offer", "Wait for a sell offer to fill"), choice("INSTA_SELL", "Insta-sell", "Sell at once for less"));
        add(c, "Loot", "useAhSoldAverage", "Use auction sold average", "Instead of the lowest BIN", "Counts auction drops at their 7-day sold median. Off, they count at the lowest BIN, and the panel warns when that is far off.");
        add(c, "Loot", "kuudraArmour", "Armour pieces", "From Kuudra, at lowest BIN or salvage value",
                "For the chest panel, its verdict, Croesus and the tracker, there from the next chest you claim. A fixed price you gave a piece stays its price. The loot boost setup reads the perk that raises what salvaging gives.",
                choice("SELL", "Sell", "At the lowest BIN, or the sold average if you use that"), choice("SALVAGE", "Salvage", "For the Crimson Essence and Heavy Pearls it gives, stars included"));

        c = MenuCategory.CROESUS;
        add(c, "Reward chests", "blockRerolls", "Block bad rerolls", "Stops your click on DON'T KISMET and OPEN", "On the reroll feather. The key that lets a click through is in Controls.");
        add(c, "Reward chests", "panelDetails", "Show the breakdown", "Every price and cost behind the verdict", "Also the floor and each drop.");
        add(c, "Reward chests", "overlayPosition", "Panel position", "", "",
                choice("LEFT", "Left", "Left of the chest"), choice("RIGHT", "Right", "Right of the chest"), choice("CUSTOM", "Custom", "Where you last dragged it"));
        add(c, "Reward chests", "overlayScale", "Panel size", "Or scroll on the panel", "");
        add(c, "Reward chests", "croesusProfits", "Show every chest's profit", "Also marks the best chest to open", "The best chest comes first in the list. A gold slot is the one to reroll first.");
        add(c, "List of runs", "croesusRuns", "Colour the runs", "Shows which are unopened or done", "One without a colour has an opened chest, and the mod can't tell yet whether a second one is worth a key: open its menu once. A feather marks a used reroll.");
        under("croesusRuns", "bigProfitMin", "Big profit above", "Turns its run gold, 0 for off", "Such as 10m. It goes by the profit that the run's menu shows, so a second chest has its Dungeon Chest Key taken off. The mod knows a run's chests once you opened its menu.");
        add(c, "List of runs", "croesusKeys", "Highlight runs worth a key", "When a second chest pays for its key", "Light blue, when that chest makes more than its Dungeon Chest Key costs.");
        under("croesusKeys", "keyMinProfit", "Profit needed for a key", "On top of the key's price", "Such as 500k. At 0, any profit will do.");
        add(c, "Unclaimed runs", "croesusCounter", "Warn about unclaimed runs", "Before Croesus throws one out", "Beside the list and in chat.");
        add(c, "Unclaimed runs", "unclaimedShown", "Show unclaimed chests", "Dungeon and Kuudra chests, out of 60", "They share the 60 places at Croesus.");
        under("unclaimedShown", "unclaimedInHub", "In the Dungeon Hub", "", "");
        under("unclaimedShown", "unclaimedInDungeons", "In dungeons", "", "During a run, and until you leave it.");
        under("unclaimedShown", "unclaimedInKuudra", "In Kuudra", "", "During a fight, and until you leave it.");
        under("unclaimedShown", "unclaimedElsewhere", "Everywhere else", "", "Anywhere else on SkyBlock.");
        under("unclaimedShown", "unclaimedScale", "Unclaimed size", "Or scroll on them", "");
        under("unclaimedShown", "unclaimedBackground", "Unclaimed opacity", "How solid the background is", "At 0% only the text is left.");

        c = MenuCategory.RNG_METER;
        add(c, "Messages", "rngMessages", "Send chat reminders", "When a meter needs something from you", "Such as when to select or deselect a drop, or to claim a full meter.");
        add(c, "Messages", "rngAlerts", "Play a sound and show a title", "For urgent reminders and your selected drop", "Urgent ones are those to act on now.");
        add(c, "Messages", "rngDropAlert", "Announce your selected drop", "As soon as the run ends", "It goes by the sound that Hypixel plays for the drop.");
        add(c, "Best drop", "preferLividDye", "Prefer Livid Dye", "On M5, even if another drop earns more", "The advice for M5's meter then always goes for it.");
        add(c, "Best drop", "preferNecronDye", "Prefer Necron Dye", "On M7, even if another drop earns more", "The advice for M7's meter then always goes for it.");
        add(c, "Best drop", "keepDyeSelected", "Keep dyes selected", "Dungeon and slayer dyes, while the meter fills",
                "The advice never says to deselect one, for when you only want one. Deselecting past the halfway mark brings more dyes in the long run, but you then get none before the meter is full.");

        c = MenuCategory.SLAYERS;
        add(c, "Advice", "slayerMeters", "Slayer meter advice", "The panel, outlines and reminders for slayers", "Turned off, only the dungeons' meters get advice. The mod still keeps the slayers' XP up to date for when you turn it on again. The reminders also need the switch for them on the RNG Meter page.");
        under("slayerMeters", "preferSlayerDyes", "Prefer slayer dyes", "In the slayers you tick", "The advice for their meters then always goes for the dye, even if another drop earns more.",
                Slayers.all().stream().map(s -> choice(s.id(), s.type(), s.drops().stream().map(d -> d.item()).filter(it -> it.tag().startsWith("DYE_")).map(LootItem::name).findFirst().orElse(""))).toArray(Choice[]::new));
        under("slayerMeters", "preferBurger", "Prefer McGrubber's Burger", "On the Vampire, even if another drop earns more",
                "It can't be sold, so the advice never picks it otherwise. If you tick the Vampire's dye too, the burger comes first. Turn this off once you have eaten all 5.");

        c = MenuCategory.TRACKER;
        add(c, "Statistics", "trackerPeriod", "Period", "What the statistics and tracker cover", "",
                choice("SESSION", "Session", "Since Minecraft started"), choice("LIFETIME", "Lifetime", "Everything, whenever it was"));
        add(c, "Statistics", "kuudraTrackerPeriod", "Period", "What the statistics and tracker cover", "",
                choice("SESSION", "Session", "Since Minecraft started"), choice("LIFETIME", "Lifetime", "Everything on this profile, whenever it was"));
        add(c, "On screen", "trackerShown", "Show Dungeon Tracker", "It keeps counting while hidden", "After a run, beside dungeon chests and in the Dungeon Hub. Both trackers share one box, which switches between them. While it would show dungeons and this is off, it is gone.");
        add(c, "On screen", "kuudraTrackerShown", "Show Kuudra Tracker", "It keeps counting while hidden", "After a fight, beside Kuudra's chests, in the Forgotten Skull, and in the Dungeon Hub if Kuudra came last. Both trackers share one box, which switches between them. While it would show Kuudra and this is off, it is gone.");
        add(c, "On screen", "trackerOnlyAtChests", "Only in chest menus", "At Croesus, Vesuvius and in reward chests", "It has its buttons there then, and is gone from the rest of the screen and your inventory.");
        add(c, "On screen", "trackerSlim", "Slim bar while playing", "One thin line until you open a menu", "The rest of it and its buttons are there with your inventory open.");
        add(c, "On screen", "trackerScale", "Tracker size", "Or scroll on the tracker", "");
        add(c, "On screen", "trackerBackground", "Tracker opacity", "How solid the background is", "At 0% only the text is left.");

        c = MenuCategory.ADVANCED;
        add(c, "Logs and debugging", "recordRunSounds", "Record run-end sounds", "Helps to fix a wrong drop alert", "The alert for your selected drop goes by them. /tyche sounds copies them.");
        add(c, "Logs and debugging", "chestLog", "Log your reward chests", "To a file on your computer, never sent",
                "Each chest's loot, cost, score and boosts, in config/tyche-chests.csv. /tyche log opens it.");
        add(c, "Price sources", "bazaarUrl", "Bazaar address", "For Bazaar prices", "");
        add(c, "Price sources", "electionUrl", "Election address", "For the mayor's perks", "");
        add(c, "Price sources", "coflBaseUrl", "Coflnet address", "For auction prices", "");
        add(c, "Price sources", "priceCacheMinutes", "Refresh prices after", "", "How old a price gets before it is fetched again.");

        c = MenuCategory.LOOK;
        add(c, "Menu", "menuScale", "Menu size", "", "Its text and window, as far as your screen has room.");
        add(c, "Menu", "menuOpacity", "Menu opacity", "", "How much of the game shows through the window.");
        add(c, "Menu", "menuAccent", "Accent colour", "For switches, sliders and choices", "");
        add(c, "Menu", "menuMotion", "Animations", "", "",
                choice("FULL", "Full", "Everything slides and fades"), choice("REDUCED", "Reduced", "Only short fades"), choice("OFF", "Off", "Nothing moves"));
        add(c, "Marks on slots", "markOpen", "Open it", "Chests to open and unopened runs", "Also the RNG meter drop to select.");
        add(c, "Marks on slots", "markProfit", "Big profit", "Runs with a chest that makes a lot", "How much that is, you set at Croesus, under Colour the runs.");
        add(c, "Marks on slots", "markDone", "Done", "Runs with nothing left worth opening", "");
        add(c, "Marks on slots", "markKey", "Worth a key", "Runs and chests worth a Dungeon Chest Key", "");
    }

    /** The settings to list, in menu order. {@code fields} are the names /tyche set accepts. */
    public static List<SettingInfo> list(Collection<String> fields) {
        List<SettingInfo> out = new ArrayList<>();
        for (SettingInfo i : KNOWN.values()) if (fields.contains(i.field)) out.add(i);
        for (String f : fields) if (ExtraSetting.of(f) != null && !ExtraSetting.endsRange(ExtraSetting.of(f))) out.add(of(f));
        for (String f : fields) {
            if (of(f) == null && !HIDDEN.contains(f)) out.add(new SettingInfo(f, MenuCategory.ADVANCED, OTHER, words(f), "", "", List.of(), null));
        }
        return out;
    }

    /** What the menu says about a field, or null when it has no row of its own. */
    public static SettingInfo of(String field) {
        ExtraSetting extra = ExtraSetting.of(field);
        return extra != null ? extra.info : KNOWN.get(field);
    }

    /** Whether the menu leaves the field out on purpose. */
    public static boolean hidden(String field) {
        return HIDDEN.contains(field);
    }

    /** More words that the search finds it by. */
    public String words() {
        return section + " " + category.title + " " + (extra() != null ? extra().words : WORDS.getOrDefault(field, ""));
    }

    private ExtraSetting extra() {
        return ExtraSetting.of(field);
    }

    /** Whether it is a key or mouse button. */
    public boolean key() {
        return field.equals("dragButton") || extra() != null && extra().key;
    }

    /** Its slider, or null when it isn't one. */
    public Slider slider() {
        return extra() != null ? extra().slider : SLIDERS.get(field);
    }

    /** The field with the upper end when this is the start of a range, or null. */
    public String upTo() {
        return extra() == null || extra().upTo == null ? null : extra().upTo.info.field;
    }

    public boolean color() {
        return COLORS.contains(field);
    }

    /** Whether any number of its choices can be on at once. Its value has them with commas between. */
    public boolean many() {
        return field.equals("preferSlayerDyes");
    }

    /** Whether it is an amount of coins, which is shown and typed as "1.6m". */
    public boolean coins() {
        return COINS.contains(field);
    }

    /** Whether it says something about the player's profile, as opposed to how they like things. Resets and copies leave it alone. */
    public static boolean fact(String field) {
        return field.equals("kuudraMandible");
    }

    /** What stands behind its number. */
    public String unit() {
        return switch (field) {
            case "trackerBackground", "unclaimedBackground", "menuOpacity", "bzTaxPct", "ahTaxPct" -> "%";
            case "overlayScale", "trackerScale", "unclaimedScale", "menuScale" -> "x";
            case "priceCacheMinutes" -> " min";
            default -> extra() != null ? extra().unit : "";
        };
    }

    /** The choice that a saved value stands for, or null. */
    public Choice chosen(Object value) {
        String now = String.valueOf(value);
        for (Choice c : choices) if (c.value.equals(now)) return c;
        return null;
    }

    /** Why the setting does nothing with the others as they are, or null when it does something. */
    public Idle idle(Settings s) {
        return switch (field) {
            case "blockRerolls", "kismetCount", "panelDetails", "overlayPosition", "overlayScale", "croesusProfits", "croesusRuns", "croesusKeys" ->
                    s.enabled ? null : off("enabled");
            case "unclaimedInHub", "unclaimedInDungeons", "unclaimedInKuudra", "unclaimedElsewhere", "unclaimedScale", "unclaimedBackground" ->
                    s.unclaimedShown ? null : off("unclaimedShown");
            case "trackerOnlyAtChests", "trackerSlim", "trackerScale", "trackerBackground" -> s.tracksAny() ? null
                    : new Idle("trackerShown", "Turn on " + quoted("trackerShown") + " or " + quoted("kuudraTrackerShown"));
            case "kismetMode" -> s.kismetManualPrice == null ? null : new Idle("kismetManualPrice", "Not used with a fixed Kismet price");
            case "rngAlerts" -> s.rngMessages || s.rngDropAlert ? null : new Idle("rngMessages", "Turn on the reminders or the announcement");
            case "preferSlayerDyes", "preferBurger" -> s.slayerMeters ? null : off("slayerMeters");
            case "bigProfitMin", "markProfit", "markDone" -> !s.enabled ? off("enabled") : !s.croesusRuns ? off("croesusRuns")
                    : field.equals("markProfit") && s.bigProfitMin <= 0 ? new Idle("bigProfitMin", quoted("bigProfitMin") + " is at 0, which is off") : null;
            case "keyMinProfit", "markKey" -> !s.enabled ? off("enabled") : s.croesusKeys ? null : off("croesusKeys");
            case "markOpen" -> s.enabled ? null : off("enabled");
            default -> {
                String needed = extra() == null ? null : extra().needs.apply(s);
                yield needed == null ? null : off(needed);
            }
        };
    }

    private static Idle off(String by) {
        return new Idle(by, "Turn on " + quoted(by));
    }

    private static String quoted(String field) {
        return "\u201c" + KNOWN.get(field).label + "\u201d";
    }

    /** A value of a setting as the menu shows it. */
    public static String shown(String field, Object value) {
        SettingInfo i = KNOWN.get(field);
        Choice c = i == null ? null : i.chosen(value);
        return c != null ? c.label : String.valueOf(value);
    }

    /** "priceCacheMinutes" as "Price cache minutes", "SELL_OFFER" as "Sell offer". */
    public static String words(String name) {
        String s = name.equals(name.toUpperCase(Locale.ROOT)) ? name.toLowerCase(Locale.ROOT).replace('_', ' ')
                : name.replaceAll("([a-z])([A-Z])", "$1 $2").toLowerCase(Locale.ROOT);
        return s.isEmpty() ? s : Character.toUpperCase(s.charAt(0)) + s.substring(1);
    }

    /** A number as short text that reads back as exactly the same number: 150k, 1.71m, 1.25. */
    public static String number(double v) {
        double abs = Math.abs(v);
        if (abs >= 1e9) return scaled(v, 1e9, "b");
        if (abs >= 1e6) return scaled(v, 1e6, "m");
        if (abs >= 1e3) return scaled(v, 1e3, "k");
        return plain(v);
    }

    private static String scaled(double v, double unit, String suffix) {
        String s = plain(v / unit);
        return s.length() <= 7 && Double.parseDouble(s) * unit == v ? s + suffix : plain(v);
    }

    private static String plain(double v) {
        if (Double.isNaN(v) || Double.isInfinite(v)) return String.valueOf(v);
        return new BigDecimal(String.valueOf(v)).stripTrailingZeros().toPlainString();
    }
}
