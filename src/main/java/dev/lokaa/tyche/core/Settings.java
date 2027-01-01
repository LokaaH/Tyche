package dev.lokaa.tyche.core;

import com.google.gson.JsonElement;

import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.TreeSet;

/**
 * User settings, saved as config/tyche.json, and what the mod read in the game, which ConfigIO keeps in a file of its own. Field names are what the /tyche set command takes.
 * Defaults match the calculator page.
 */
public class Settings implements Cloneable {

    public enum KismetMode { INSTA_BUY, BUY_ORDER }
    public enum SellMode { SELL_OFFER, INSTA_SELL }

    /** Show the overlay at all. */
    public boolean enabled = true;
    /** How you buy Kismet Feathers: Bazaar insta-buy or a buy order. */
    public KismetMode kismetMode = KismetMode.INSTA_BUY;
    /** A fixed Kismet price in coins; overrides the Bazaar price when set (null = use the Bazaar). */
    public Double kismetManualPrice = null;
    /** Which Bazaar price your loot counts at: insta-buy, what a sell offer gets you (SELL_OFFER), or insta-sell (INSTA_SELL). */
    public SellMode sellMode = SellMode.SELL_OFFER;
    /** Price AH items at the Coflnet sold-price median instead of the lowest BIN. */
    public boolean useAhSoldAverage = false;
    /** Bazaar tax in percent. Also set by {@link DropBoosts#bazaarTaxPct} when the boost check reads the Bazaar Flipper level. */
    public double bzTaxPct = 1.25;
    /** Auction House tax plus listing fee in percent, for items from 1M to 10M. Cheaper ones pay less and dearer ones more: see KismetCalculator.afterTax. */
    public double ahTaxPct = 2.0;
    public enum PaulDiscount { AUTO, ON, OFF }

    /**
     * Mayor Paul's 20% off opening chests, for the costs of a fresh chest. AUTO reads it, see {@link ChestDiscount}.
     * Replaces the switch paulActive, whose saved value is dropped because it stayed on after Paul left.
     */
    public PaulDiscount paulDiscount = PaulDiscount.AUTO;
    /** Also list in the panel what the verdict is made of: floor, each drop with its price source, costs and the average fresh chest. */
    public boolean panelDetails = false;
    /** Hold back clicks on the reroll button while the verdict is DON'T KISMET or OPEN, unless the Reroll Anyway key is held. */
    public boolean blockRerolls = true;
    /** Floor to assume for a Bedrock Chest when the mod could not tell M6 from M7. */
    public String bedrockDefaultFloor = "M7";
    /** Count essence in dungeon chests: in this one and in the average fresh one. Kuudra always counts it, see {@link KuudraCalculator}. */
    public boolean countEssence = true;
    /** Minutes before prices are fetched again. */
    public int priceCacheMinutes = 5;
    /** A day. Older prices say little. */
    public static final int MAX_CACHE_MINUTES = 1440;
    /** Price sources (public, no API key). */
    public String bazaarUrl = "https://api.hypixel.net/v2/skyblock/bazaar";
    public String coflBaseUrl = "https://sky.coflnet.com/api";
    /** Hypixel's election data, for the perks that are active now. */
    public String electionUrl = "https://api.hypixel.net/v2/resources/skyblock/election";
    public enum OverlayPosition { RIGHT, LEFT, CUSTOM }

    /** Where the panel sits: right or left of the chest, or at overlayX/overlayY (set by dragging it). */
    public OverlayPosition overlayPosition = OverlayPosition.RIGHT;
    /** Panel position in GUI pixels from the screen's top-left corner, used when overlayPosition is CUSTOM. */
    public int overlayX = 0;
    public int overlayY = 0;

    /** The key or mouse button that drags everything the mod draws on screen, by Minecraft's name for it, such as "key.mouse.left". */
    public String dragButton = "key.mouse.left";

    /** Panel size: 1.0 is normal text size; 0.5 to 3.0. */
    public double overlayScale = 1.0;
    /** Old setting kept so earlier config files still load; true means LEFT. */
    public Boolean overlayOnLeft = null;

    /** Show how many Kismets you have on the reroll feather. */
    public boolean kismetCount = true;
    /** Kismets in the Dungeon Sack as last seen, by account and SkyBlock profile. See {@link KismetStock}. */
    public Map<String, Integer> sackKismets = new LinkedHashMap<>();
    /** In a run's menu at Croesus, list every chest's profit and mark the one to open. */
    public boolean croesusProfits = true;
    /** In Croesus's list of runs, colour each run by what is left to open and mark the ones with a used reroll. */
    public boolean croesusRuns = true;
    /** A run with a chest that makes more than this many coins stands out there. 0 for none. */
    public double bigProfitMin = BIG_PROFIT_MIN;
    private static final double BIG_PROFIT_MIN = 10_000_000;
    /** Warn beside Croesus's list and in chat before he throws out a run whose chests are unclaimed. */
    public boolean croesusCounter = true;
    /** Show the unclaimed runs on screen, out of the 60 that Croesus keeps, in the places below. */
    public boolean unclaimedShown = true;
    public boolean unclaimedInHub = true;
    /** During a dungeon run, and until you leave it. */
    public boolean unclaimedInDungeons = true;
    public boolean unclaimedInKuudra = true;
    /** Anywhere else on SkyBlock. */
    public boolean unclaimedElsewhere = true;
    /** Where that is, in GUI pixels from the top-left corner, and its size, 0.5 to 3. */
    public int unclaimedX = 4;
    public int unclaimedY = 20;
    public double unclaimedScale = 1.0;
    /** How much its background hides what is behind it, in percent, as {@link #trackerBackground}. */
    public int unclaimedBackground = 70;
    /** In Croesus's list of runs, mark the claimed ones where a second chest is worth a Dungeon Chest Key. */
    public boolean croesusKeys = true;
    /** What a second chest has to make on top of the price of its key to be worth one, in coins. */
    public double keyMinProfit = 0;

    /** Go for the dye in M5's and in M7's RNG meter, whatever the other drops earn. */
    public boolean preferLividDye = false;
    public boolean preferNecronDye = false;
    /** Give the advice on the slayers' RNG meters too: the panel and outlines in their menus, the chat reminders and the rows in the mod's menu. */
    public boolean slayerMeters = true;
    /** The slayers in whose meter to go for the dye, such as "ZOMBIE,BLAZE". */
    public String preferSlayerDyes = "";
    /** Go for McGrubber's Burger in the Vampire's meter, whatever the other drops earn. It comes before the Vampire's dye. */
    public boolean preferBurger = false;
    /** Never say to deselect a dye while its meter fills. That brings more dyes in the long run, but no sooner the first one. */
    public boolean keepDyeSelected = false;
    /** Say in chat when an RNG meter should be turned off, claimed or selected again. */
    public boolean rngMessages = true;
    /** Play a ding and show a title with the messages that need you to change the meter. */
    public boolean rngAlerts = true;
    /** Say when the sound at the end of a run means that the selected drop fell. See {@link DropSound}. */
    public boolean rngDropAlert = true;
    /** Note the sounds at the end of dungeon runs in {@link SoundLog}, to correct {@link DropSound} with. */
    public boolean recordRunSounds = false;

    /** Write every reward chest you see to a file on this computer, see {@link ChestLog}. Off, nothing is noted and there is no file. */
    public boolean chestLog = false;

    /** With the chat open, a click on nothing presses the last button that the mod put there. */
    public boolean clickAnywhere = true;
    /** Have the short chat commands such as /dh, /m5 and /t2. See {@link Shortcuts}. */
    public boolean shortcuts = true;

    public enum TrackerPeriod { SESSION, LIFETIME }

    /** Whose statistics the one tracker on screen shows. {@link TrackerSwitch} changes it as the player goes from one to the other. */
    public enum TrackerGame { DUNGEONS, KUUDRA }

    public TrackerGame trackerGame = TrackerGame.DUNGEONS;
    /** Show the dungeons' statistics in the tracker on screen. While it would show some that are off it is gone. They count either way. */
    public boolean trackerShown = true;
    /** Only in Croesus's and Vesuvius's menus and in reward chests, not on the rest of the screen. */
    public boolean trackerOnlyAtChests = false;
    /** One thin line of it until a menu is open. */
    public boolean trackerSlim = false;
    /** Which of the dungeons' statistics it shows: since Minecraft started, or all of them. */
    public TrackerPeriod trackerPeriod = TrackerPeriod.SESSION;
    /** The floors the profit tracker shows: ALL, or some of 1 to 7 in the mode below, as "1/3/7". */
    public String trackerFloor = ALL_FLOORS;
    /** Whether those floors are Master Mode ones. */
    public boolean trackerMaster = false;
    public static final String ALL_FLOORS = "ALL";
    private static final String WHOLE_MODE = "1/2/3/4/5/6/7";
    /** Where the profit tracker is, in GUI pixels from the top-left corner, and its size, 0.5 to 3. */
    public int trackerX = 4;
    public int trackerY = 40;
    public double trackerScale = 1.0;
    /** How much the profit tracker's background hides what is behind it, in percent. 0 leaves only the text. */
    public int trackerBackground = 70;

    /** Show Kuudra's statistics in it, like {@link #trackerShown}. */
    public boolean kuudraTrackerShown = true;
    /** The same as above for those, see {@link KuudraTracker}. */
    public TrackerPeriod kuudraTrackerPeriod = TrackerPeriod.SESSION;
    /** The tiers it shows: ALL, or some of 1 (Basic) to 5 (Infernal), as "4/5". */
    public String kuudraTrackerTier = ALL_FLOORS;

    public enum KuudraArmour { SELL, SALVAGE }

    /** What the Kuudra tracker counts a piece of armor at: what it sells for, or the Crimson Essence it salvages into. Only there: verdicts and the panel always sell it. */
    public KuudraArmour kuudraArmour = KuudraArmour.SELL;

    public enum MenuMotion { FULL, REDUCED, OFF }

    /** Size of the menu, 0.8 to 1.6, and how solid its window is, in percent from 50. */
    public double menuScale = 1.0;
    public int menuOpacity = 96;
    /** Colour of the menu's switches and choices, as "#RRGGBB" like the ones below. */
    public String menuAccent = MENU_ACCENT;
    /** How much of the menu is animated. */
    public MenuMotion menuMotion = MenuMotion.FULL;
    /** The marks on slots at Croesus and in RNG meter menus: what to open or select, runs with a big profit, finished ones and those worth a key. */
    public String markOpen = MARK_OPEN;
    public String markProfit = MARK_PROFIT;
    public String markDone = MARK_DONE;
    public String markKey = MARK_KEY;
    /** The purple between the background and the feather of the mod's icon. It was an indigo before. */
    public static final String MENU_ACCENT = "#8E5CF2", OLD_MENU_ACCENT = "#7C83F7";
    private static final String MARK_OPEN = "#22C55E", MARK_PROFIT = "#FFAA00", MARK_DONE = "#DC2626", MARK_KEY = "#38BDF8";

    /** Whether the tracker may show the statistics of the dungeons or of Kuudra. */
    public boolean tracks(TrackerGame game) {
        return game == TrackerGame.KUUDRA ? kuudraTrackerShown : trackerShown;
    }

    /** Whether it may show any, and whether both, so that the player can switch between them. */
    public boolean tracksAny() {
        return trackerShown || kuudraTrackerShown;
    }

    public boolean tracksBoth() {
        return trackerShown && kuudraTrackerShown;
    }

    /** The floors the profit tracker is limited to, as "M7", "M1/3/7" or "M1-7", or null for all floors. */
    public String trackedFloor() {
        if (ALL_FLOORS.equals(trackerFloor)) return null;
        return (trackerMaster ? "M" : "F") + (trackerFloor.equals(WHOLE_MODE) ? "1-7" : trackerFloor);
    }

    /** Whether a text is a list of numbers from 1 to {@code highest}, such as "7" or "1/3/7". */
    public static boolean numbers(String text, int highest) {
        return text != null && text.matches("[1-" + highest + "](?:[/, ]+[1-" + highest + "])*");
    }

    /** The ids of those floors, or null for all floors. */
    public Set<String> trackedFloors() {
        if (ALL_FLOORS.equals(trackerFloor)) return null;
        Set<String> ids = new TreeSet<>();
        for (String n : trackerFloor.split("/")) ids.add((trackerMaster ? "M" : "F") + n);
        return ids;
    }

    /** Whether floor {@code n}, from 1 to 7, is one the profit tracker was limited to. */
    public boolean tracksFloor(int n) {
        return !ALL_FLOORS.equals(trackerFloor) && trackerFloor.contains(String.valueOf(n));
    }

    /**
     * Adds floor {@code n} to the ones the profit tracker shows, or takes it away. Without any left it shows all. While it shows
     * a whole mode, it goes on with only that floor.
     */
    public void toggleTrackedFloor(int n) {
        String now = ALL_FLOORS.equals(trackerFloor) || trackerFloor.equals(WHOLE_MODE) ? "" : trackerFloor;
        if (now.isEmpty()) {
            trackerFloor = String.valueOf(n);
            return;
        }
        trackerFloor = floorNumbers(tracksFloor(n) ? now.replace(String.valueOf(n), "") : now + n);
    }

    /** Shows all floors of one mode, or keeps the ones chosen and switches them to that mode. */
    public void trackMode(boolean master) {
        trackerMaster = master;
        if (ALL_FLOORS.equals(trackerFloor)) trackerFloor = WHOLE_MODE;
    }

    /** The tiers the Kuudra tracker is limited to, as "Infernal" or "T4/5", or null for all of them. */
    public String trackedTier() {
        if (ALL_FLOORS.equals(kuudraTrackerTier)) return null;
        return kuudraTrackerTier.length() == 1 ? tier(Integer.parseInt(kuudraTrackerTier)).name() : "T" + kuudraTrackerTier;
    }

    /** The ids of those tiers, or null for all of them. */
    public Set<String> trackedTiers() {
        if (ALL_FLOORS.equals(kuudraTrackerTier)) return null;
        Set<String> ids = new TreeSet<>();
        for (String n : kuudraTrackerTier.split("/")) ids.add(tier(Integer.parseInt(n)).id());
        return ids;
    }

    /** Whether tier {@code n}, from 1 to 5, is one the Kuudra tracker was limited to. */
    public boolean tracksTier(int n) {
        return !ALL_FLOORS.equals(kuudraTrackerTier) && kuudraTrackerTier.contains(String.valueOf(n));
    }

    /** Adds tier {@code n} to the ones the Kuudra tracker shows, or takes it away. Without any left, or with all five, it shows all. */
    public void toggleTrackedTier(int n) {
        String now = ALL_FLOORS.equals(kuudraTrackerTier) ? "" : kuudraTrackerTier;
        kuudraTrackerTier = tierNumbers(tracksTier(n) ? now.replace(String.valueOf(n), "") : now + n);
    }

    private static String tierNumbers(String text) {
        String numbers = floorNumbers(text.replaceAll("[67]", ""));
        return numbers.equals("1/2/3/4/5") ? ALL_FLOORS : numbers;
    }

    private static KuudraTables.Tier tier(int n) {
        return List.copyOf(KuudraTables.all().values()).get(n - 1);
    }

    /** Limits the Kuudra tracker to the tiers a player typed: "all", or some such as "T5", "t4/5" or "Infernal". Returns false, and changes nothing, when it is something else. */
    public boolean trackTiers(String text) {
        String t = text.trim().toUpperCase(Locale.ROOT);
        int i = 1;
        for (KuudraTables.Tier tier : KuudraTables.all().values()) t = t.replace(tier.id(), "T" + i++);
        if (t.equals(ALL_FLOORS)) {
            kuudraTrackerTier = ALL_FLOORS;
            return true;
        }
        if (!t.matches("T[1-5](?:[/, ]+T?[1-5])*")) return false;
        kuudraTrackerTier = tierNumbers(t);
        return true;
    }

    /** The numbers from 1 to 7 in a text, in order, as "1/3/7", or ALL without any. */
    private static String floorNumbers(String text) {
        Set<String> numbers = new TreeSet<>();
        for (char ch : text.toCharArray()) if (ch >= '1' && ch <= '7') numbers.add(String.valueOf(ch));
        return numbers.isEmpty() ? ALL_FLOORS : String.join("/", numbers);
    }

    /**
     * Limits the profit tracker to the floors a player typed: "all", or floors of one mode such as "M7", "m1/3/7" or
     * "F1 F2". Returns false, and changes nothing, when it is something else.
     */
    public boolean trackFloors(String text) {
        String t = text.trim().toUpperCase(Locale.ROOT);
        if (t.equals(ALL_FLOORS)) {
            trackerFloor = ALL_FLOORS;
            return true;
        }
        if (!t.matches("F[1-7](?:[/, ]+F?[1-7])*|M[1-7](?:[/, ]+M?[1-7])*")) return false;
        trackerMaster = t.startsWith("M");
        trackerFloor = floorNumbers(t);
        return true;
    }

    /** The RNG meter of each floor, keyed by floor id. */
    public Map<String, FloorSettings> floors = new LinkedHashMap<>();
    /** Manual prices in coins, keyed by SkyBlock item id; these override live prices. */
    public Map<String, Double> manualPrices = new HashMap<>();

    /** Kuudra tier whose key and drops price a Paid Chest that doesn't show its own (BASIC, HOT, BURNING, FIERY or INFERNAL). */
    public String kuudraTier = "INFERNAL";
    /** Whether the player unlocked the Kuudra Mandible as a drop. Off, a fresh chest can't hold one, which can only make a reroll look too bad. Kept for each profile, in {@link DropBoosts#mandible}. */
    public boolean kuudraMandible = false;
    /** Whether a fresh Kuudra chest counts the Tentacle Dye. Off by default: it raises the average by a drop that most players never see. */
    public boolean countTentacleDye = false;
    /** What a key costs you per Kuudra tier, in coins. A tier left out is calculated, see {@link KuudraKey}. */
    public Map<String, Double> kuudraKeyCost = new LinkedHashMap<>();
    /** The coins the Emissary last asked you for a key, per Kuudra tier. Read when you open the shop, for the profile being played: reputation makes them cheaper. */
    public Map<String, Double> kuudraShopCoins = new LinkedHashMap<>();

    /** The dyes that drop more often for everyone, and what Vincent's menu last showed of them. */
    public VincentDyes vincent = new VincentDyes();

    /** Boosts that change chest loot, read from Hypixel's menus (see /tyche setup), of the profile being played. */
    public DropBoosts boosts = new DropBoosts();
    /** What your chests say about how their cost adds up. */
    public ChestCosts chestCosts = new ChestCosts();
    /** Which profile that is, as "account/profile", or null in a file from before they were kept apart. */
    private String boostsProfile = null;
    /** The boosts of the other profiles. */
    private Map<String, DropBoosts> otherProfiles = new LinkedHashMap<>();
    /** What the Emissary asked there, as in {@link #kuudraShopCoins}. */
    private Map<String, Map<String, Double>> otherShops = new LinkedHashMap<>();
    /** Counts the unread boosts at their most, only ever in the copy that {@link #otherBoosts} makes. */
    transient boolean unreadMaxed = false;
    /** Counts chests without the bonus of an S+ run, only ever in the copy that {@link #forGrade} makes. */
    transient boolean belowSPlus = false;

    /** The boosts to count with: the ones that were read, and the unread ones as absent. That can only make a reroll look too bad, and then the panel says so. */
    public DropBoosts lootBoosts() {
        return unreadMaxed ? boosts.unreadMaxed() : boosts;
    }

    /**
     * These settings with every unread loot boost at its most, to see whether that changes a verdict. Null when they were all read, or
     * already count like that.
     */
    public Settings otherBoosts() {
        if (unreadMaxed || boostsRead() && !forgesUnread()) return null;
        Settings s = copy();
        s.unreadMaxed = true;
        return s;
    }

    /** Whether every loot boost that the boost check reads was read. */
    public boolean boostsRead() {
        return boosts.qualityKnown() && boosts.essenceKnown() && boosts.kuudrasBox != null && boosts.dyesKnown();
    }

    /** Whether the player salvages armor and the mod doesn't know the level of the perk for it. */
    public boolean forgesUnread() {
        return kuudraArmour == KuudraArmour.SALVAGE && boosts.cooledForges == null;
    }

    /**
     * These settings for the chests of one dungeon run.
     *
     * @param sPlus whether its grade was S+, which makes its chests 5% better
     */
    Settings forGrade(boolean sPlus) {
        if (belowSPlus != sPlus) return this;
        Settings s = copy();
        s.belowSPlus = !sPlus;
        return s;
    }

    /** Whether the RNG meter advice goes for this drop whatever the others earn. */
    boolean prefers(String tag) {
        return preferLividDye && tag.equals("DYE_LIVID") || preferNecronDye && tag.equals("DYE_NECRON");
    }

    /** The same for a slayer's drop. */
    boolean prefers(Slayers.Slayer slayer, String tag) {
        if (goesForBurger(slayer)) return tag.equals(Slayers.BURGER);
        return tag.startsWith("DYE_") && List.of(preferSlayerDyes.split(",")).contains(slayer.id());
    }

    boolean goesForBurger(Slayers.Slayer slayer) {
        return preferBurger && slayer.unsold().containsKey(Slayers.BURGER);
    }

    /** Whether the RNG meter advice leaves this drop selected all along the meter. */
    public boolean keeps(String tag) {
        return keepDyeSelected && tag.startsWith("DYE_");
    }

    /** Slayers as {@link #preferSlayerDyes} has them, each once and in the order of their meters, or null when one doesn't exist. */
    public static String slayers(String text) {
        Set<String> ids = new HashSet<>();
        for (String name : text.split("[,/ ]+")) {
            if (name.isEmpty()) continue;
            Slayers.Slayer s = Slayers.of(name);
            if (s == null) return null;
            ids.add(s.id());
        }
        return Slayers.all().stream().map(Slayers.Slayer::id).filter(ids::contains).collect(Collectors.joining(","));
    }

    /** These settings for what is counted over many runs, such as an RNG meter: without Vincent's dyes, who paints others after five days. */
    Settings overManyRuns() {
        Settings s = copy();
        s.vincent = VincentDyes.none();
        return s;
    }

    /** These settings as they would be if the player sold loot this way. */
    public Settings selling(SellMode mode) {
        if (sellMode == mode) return this;
        Settings s = copy();
        s.sellMode = mode;
        return s;
    }

    private Settings copy() {
        try {
            return (Settings) clone();
        } catch (CloneNotSupportedException e) {
            throw new AssertionError(e);
        }
    }

    /**
     * Switches to the boosts and key prices of a SkyBlock profile. The ones from a file that didn't say whose they are go to the first profile that is
     * played. Bazaar Flipper is bought for the whole account, so its level goes along to the account's other profiles.
     *
     * @param id "account/profile", or the account with {@code unnamed} until Hypixel names the profile
     * @return whether anything changed
     */
    public boolean useProfile(String id, String unnamed) {
        if (id.equals(boostsProfile)) return false;
        keepMandible();
        String before = boostsProfile;
        boostsProfile = id;
        if (before == null) return true;
        DropBoosts old = boosts, saved = otherProfiles.remove(id);
        Map<String, Double> shop = otherShops.remove(id);
        if (shop == null) shop = new LinkedHashMap<>();
        // Asked before Hypixel named the profile, so it is what this one pays now.
        if (before.equals(unnamed)) shop.putAll(kuudraShopCoins);
        else if (!kuudraShopCoins.isEmpty()) otherShops.put(before, kuudraShopCoins);
        kuudraShopCoins = shop;
        String account = id.substring(0, id.indexOf('/') + 1);
        // What was read before Hypixel named the profile is this one's, unless it was read more fully before.
        if (before.equals(unnamed) && saved == null) return true;
        if (!before.equals(unnamed)) otherProfiles.put(before, old);
        boosts = saved != null ? saved : new DropBoosts();
        if (before.equals(unnamed) && boosts.mandible == null) boosts.mandible = old.mandible;
        kuudraMandible = Boolean.TRUE.equals(boosts.mandible);
        if (before.startsWith(account) && old.bazaarFlipper != null) boosts.bazaarFlipper = old.bazaarFlipper;
        followBazaarFlipper(old.bazaarTaxPct(), false);
        return true;
    }

    /** Switching {@link #kuudraMandible} in the menu or by command is an answer too. */
    public void keepMandible() {
        if (kuudraMandible != Boolean.TRUE.equals(boosts.mandible)) boosts.mandible = kuudraMandible;
    }

    public void answerMandible(boolean unlocked) {
        kuudraMandible = boosts.mandible = unlocked;
    }

    /** Whether the player never said if the Mandible is unlocked on this profile. */
    public boolean mandibleUnknown() {
        return !kuudraMandible && boosts.mandible == null;
    }

    public static class FloorSettings {
        /** Calculator key of the item your RNG meter targets, or NONE. Filled in from the meter menu. */
        public String rngTarget = "NONE";
        /** RNG meter progress, 0-100. Filled in from the meter menu and finished runs. */
        public int rngPct = 0;
        /** Score the target needs, 0 when unknown, and what a run adds before the Pity attribute. Filled in with the progress. */
        public transient double rngRequired = 0, rngRunScore = RngMeterState.DEFAULT_RUN_SCORE;
    }

    public FloorSettings floor(String id) {
        FloorSettings fs = floors.get(id);
        if (fs == null) {
            fs = new FloorSettings();
            LootTables.Floor f = LootTables.floor(id);
            if (f != null) fs.rngTarget = f.defaultRngTarget();
            floors.put(id, fs);
        }
        return fs;
    }

    private static double scale(double v) {
        return v >= 0.5 ? Math.min(3.0, v) : v > 0 ? 0.5 : 1.0;
    }

    private static String color(String value, String start) {
        Integer c = Argb.parse(value);
        return c == null ? start : Argb.hex(c);
    }

    /** Whether this can be an amount of coins. A file edited by hand can hold 1e999, which counts as endless and can't be saved again. */
    private static boolean coins(double v) {
        return v >= 0 && Double.isFinite(v);
    }

    private static double percent(double v) {
        return v >= 0 ? Math.min(100, v) : 0;
    }

    /**
     * The boost menus were read, so the Bazaar tax follows the Bazaar Flipper level. A tax typed by hand only makes way when
     * the player asked for the check.
     *
     * @param before the tax the mod knew before this read, by {@link DropBoosts#bazaarTaxPct}
     * @return the hand-typed tax that was replaced, to say so, or null
     */
    public Double followBazaarFlipper(double before, boolean asked) {
        double now = boosts.bazaarTaxPct(), old = bzTaxPct;
        boolean typed = old != before && old != now;
        if (typed && !asked) return null;
        bzTaxPct = now;
        return typed ? old : null;
    }

    /** Whether this looks like Minecraft's name for a key or mouse button. */
    public static boolean isBind(String name) {
        return name.matches("key\\.(mouse|keyboard)\\.[a-z0-9._]+|scancode\\.\\d+");
    }

    /** Whether the count of unclaimed chests shows here. While the place isn't known yet it only does when it shows everywhere. */
    public boolean showsUnclaimed(Place place) {
        if (!unclaimedShown) return false;
        return switch (place) {
            case null -> unclaimedInHub && unclaimedInDungeons && unclaimedInKuudra && unclaimedElsewhere;
            case DUNGEON_HUB -> unclaimedInHub;
            case DUNGEONS -> unclaimedInDungeons;
            case KUUDRA -> unclaimedInKuudra;
            case ELSEWHERE -> unclaimedElsewhere;
        };
    }

    /** The value of each {@link ExtraSetting} that was set. One that isn't there right now stays in the file for when it is. */
    public Map<String, JsonElement> others = new LinkedHashMap<>();

    /** Fills in anything missing or impossible after loading an older or hand-edited file. */
    public Settings normalise() {
        if (kismetMode == null) kismetMode = KismetMode.INSTA_BUY;
        if (sellMode == null) sellMode = SellMode.SELL_OFFER;
        if (others == null) others = new LinkedHashMap<>();
        if (floors == null) floors = new LinkedHashMap<>();
        if (manualPrices == null) manualPrices = new HashMap<>();
        if (boosts == null) boosts = new DropBoosts();
        if (chestCosts == null) chestCosts = new ChestCosts();
        chestCosts.normalise();
        vincent = vincent == null ? new VincentDyes() : vincent.normalise();
        keepMandible();
        if (otherProfiles == null) otherProfiles = new LinkedHashMap<>();
        otherProfiles.values().removeIf(Objects::isNull);
        if (otherShops == null) otherShops = new LinkedHashMap<>();
        otherShops.values().removeIf(Objects::isNull);
        for (Map<String, Double> shop : otherShops.values()) shop.values().removeIf(p -> p == null || !coins(p));
        if (kuudraKeyCost == null) kuudraKeyCost = new LinkedHashMap<>();
        if (kuudraShopCoins == null) kuudraShopCoins = new LinkedHashMap<>();
        if (sackKismets == null) sackKismets = new LinkedHashMap<>();
        sackKismets.values().removeIf(n -> n == null || n < 0);
        if (kuudraTier == null || KuudraTables.tier(kuudraTier) == null) kuudraTier = "INFERNAL";
        kuudraTier = kuudraTier.toUpperCase(Locale.ROOT);
        preferSlayerDyes = preferSlayerDyes == null || slayers(preferSlayerDyes) == null ? "" : slayers(preferSlayerDyes);
        if (bedrockDefaultFloor == null || LootTables.floor(bedrockDefaultFloor) == null) bedrockDefaultFloor = "M7";
        if (bazaarUrl == null || bazaarUrl.isBlank()) bazaarUrl = "https://api.hypixel.net/v2/skyblock/bazaar";
        if (coflBaseUrl == null || coflBaseUrl.isBlank()) coflBaseUrl = "https://sky.coflnet.com/api";
        if (electionUrl == null || electionUrl.isBlank()) electionUrl = "https://api.hypixel.net/v2/resources/skyblock/election";
        if (paulDiscount == null) paulDiscount = PaulDiscount.AUTO;
        // Typed as "10m", ten minutes used to be saved as ten million.
        if (priceCacheMinutes > MAX_CACHE_MINUTES) {
            int meant = priceCacheMinutes % 1_000_000 == 0 ? priceCacheMinutes / 1_000_000 : 0;
            priceCacheMinutes = meant >= 1 && meant <= MAX_CACHE_MINUTES ? meant : new Settings().priceCacheMinutes;
        }
        priceCacheMinutes = Math.max(1, priceCacheMinutes);
        // It used to be a choice of two buttons.
        if ("MIDDLE_CLICK".equals(dragButton)) dragButton = "key.mouse.middle";
        if (dragButton == null || !isBind(dragButton)) dragButton = "key.mouse.left";
        if (overlayPosition == null) overlayPosition = OverlayPosition.RIGHT;
        if (overlayOnLeft != null) {
            if (overlayOnLeft) overlayPosition = OverlayPosition.LEFT;
            overlayOnLeft = null;
        }
        overlayScale = scale(overlayScale);
        trackerScale = scale(trackerScale);
        unclaimedScale = scale(unclaimedScale);
        trackerBackground = Math.clamp(trackerBackground, 0, 100);
        unclaimedBackground = Math.clamp(unclaimedBackground, 0, 100);
        menuScale = menuScale > 0 ? Math.clamp(menuScale, 0.8, 1.6) : 1.0;
        menuOpacity = Math.clamp(menuOpacity, 50, 100);
        if (menuMotion == null) menuMotion = MenuMotion.FULL;
        menuAccent = color(menuAccent, MENU_ACCENT);
        markOpen = color(markOpen, MARK_OPEN);
        markProfit = color(markProfit, MARK_PROFIT);
        markDone = color(markDone, MARK_DONE);
        markKey = color(markKey, MARK_KEY);
        if (trackerGame == null) trackerGame = TrackerGame.DUNGEONS;
        if (trackerPeriod == null) trackerPeriod = TrackerPeriod.SESSION;
        trackerFloor = !numbers(trackerFloor, 7) ? ALL_FLOORS : floorNumbers(trackerFloor);
        if (kuudraTrackerPeriod == null) kuudraTrackerPeriod = TrackerPeriod.SESSION;
        if (kuudraArmour == null) kuudraArmour = KuudraArmour.SELL;
        kuudraTrackerTier = !numbers(kuudraTrackerTier, 5) ? ALL_FLOORS : tierNumbers(kuudraTrackerTier);
        if (!coins(keyMinProfit)) keyMinProfit = 0;
        if (!coins(bigProfitMin)) bigProfitMin = BIG_PROFIT_MIN;
        bzTaxPct = percent(bzTaxPct);
        ahTaxPct = percent(ahTaxPct);
        if (kismetManualPrice != null && !coins(kismetManualPrice)) kismetManualPrice = null;
        manualPrices.values().removeIf(p -> p == null || !coins(p));
        kuudraKeyCost.values().removeIf(p -> p == null || !coins(p));
        kuudraShopCoins.values().removeIf(p -> p == null || !coins(p));
        for (String id : LootTables.all().keySet()) {
            FloorSettings fs = floor(id);
            fs.rngPct = Math.max(0, Math.min(100, fs.rngPct));
            LootTables.Floor f = LootTables.floor(id);
            if (fs.rngTarget == null) fs.rngTarget = "NONE";
            if (!"NONE".equals(fs.rngTarget)) {
                LootItem it = f.item(fs.rngTarget);
                if (it == null || !it.rngEligible()) fs.rngTarget = "NONE";
            }
        }
        return this;
    }
}
