package dev.lokaa.tyche.core;

import dev.lokaa.tyche.core.DropBoosts.Source;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Reads {@link DropBoosts} from Hypixel's menus. The approach follows SkyblockOverhaul's Diana guide (StatsMenuReader,
 * AttributeMenuReader): recognise the menu by its title, then parse names and lore. Nothing here touches Minecraft.
 *
 * <p>A menu with several pages only counts as read once the item was found or every page was seen, so a missing item
 * is never mistaken for one on a page that wasn't opened. A page in turn only counts as seen once all of it has arrived,
 * because its items can come in several goes.
 */
public final class BoostReader {

    /** An item of the open menu and its slot, without colour codes. */
    public record MenuItem(int slot, String id, String name, List<String> lore) {

        /** What tells it from another one. Lore can count down, so only Advanced Mode's switch counts from it. */
        private String look() {
            return id + " " + name + (name.contains(ADVANCED_MODE) ? has(this, "Toggled: ON") : "");
        }
    }

    /**
     * The open menu.
     *
     * @param id    the server's number for it. The next page is another menu
     * @param slots how many slots it has, without the player's own
     * @param items what is in them, filler included
     */
    public record Menu(int id, String title, int slots, List<MenuItem> items) {}

    /** What the open page means: which boost menu it is, and the item to click next (null when there is nothing). */
    public record Page(Source source, String clickNext) {}

    private static final Pattern PAGE = Pattern.compile("\\((\\d+)/(\\d+)\\)");
    private static final Pattern TIERED = Pattern.compile("^(.+?)(?: ([IVX]+|\\d+))?$");
    /** A favourite has a star before its name, and a pet with a skin one after it. */
    private static final Pattern PET = Pattern.compile("^(?:[^\\p{L}\\d\\[]+ )?\\[Lvl (\\d+)] Kuudra(?: ✦)?$");
    private static final Pattern PET_ESSENCE = Pattern.compile("Grants ([\\d.]+)% extra Crimson Essence");
    private static final Pattern OWNED = Pattern.compile("^unlocked|\\bmax(?:ed|imum)?\\b", Pattern.CASE_INSENSITIVE);
    private static final Pattern TAX = Pattern.compile("Current tax: (\\d{1,2}(?:\\.\\d{1,4})?)%");
    /** A perk among the tasks, after a tick or a cross. */
    private static final Pattern TASK = Pattern.compile("^(?:[^\\p{L}]+ )?(\\p{L}.*) \\((\\d{1,2})/\\d{1,2}\\)$");
    private static final String UPGRADES_TAB = "Account & Profile Upgrades";
    private static final String NEXT_PAGE = "Next Page";
    private static final String PREVIOUS_PAGE = "Previous Page";
    private static final String ADVANCED_MODE = "Advanced Mode";
    /** The item that leads to {@link #TASKS}. */
    static final String TASKS_ITEM = "Essence Shop Tasks";
    /** The menus of /sblevels before {@link #TASKS}, and the item in each that leads on to it. */
    private static final Map<String, String> TO_BOSS_LUCK = Map.of("SkyBlock Leveling", "Ways to Level Up", "Ways to Level Up", TASKS_ITEM);
    /** The menu in which /sblevels lists the perks of every Essence Shop with the player's level, such as "Boss Luck (4/4)". */
    static final String TASKS = "Tasks \u279c Essence Shop";
    private static final List<String> ATTRIBUTES = List.of("Catacombs Box", "Echo of Boxes", "Echo of Echoes",
            "Essence of Crimson", "Echo of Essence", "Kuudra's Box", "Pity", "Miracle Chance");

    /**
     * How long a page has to stay the same before what isn't on it counts as missing, when nothing else says that all of it is there.
     */
    static final long LOADED_MS = 750;
    /**
     * The same for a server that says when each of its ticks ends. What it sent before that is here by then, however slow the
     * connection, so this only has to cover items that the server itself adds a few ticks later.
     */
    static final int SETTLE_TICKS = 5;
    static final long SETTLE_MS = 250;

    /** What each slot of the open menu shows, and since when that is the same. */
    private Map<Integer, String> shown = Map.of();
    private long shownSince, shownTicks;
    private int menu = -1;
    /** Whether a slot of this menu that had something in it changed. */
    private boolean replaced;
    /** What the menu before this one showed last. */
    private Map<Integer, String> before = Map.of();

    /** Pages seen so far of the menu in {@link #reading}, and what they held. */
    private Source reading;
    private int pageCount;
    private final Set<Integer> pagesSeen = new HashSet<>();
    private final Map<String, Integer> levels = new HashMap<>();
    private int treasure;
    private boolean clover, bucket;
    private double petPct;

    /** Text without colour codes and surrounding spaces. */
    public static String plain(String text) {
        return ChestDetector.withoutCodes(text).trim();
    }

    /** The boost menu with this title, or null. A searched Pets menu is ignored because it hides pets. */
    public static Source sourceOf(String title) {
        String t = PAGE.matcher(plain(title)).replaceAll("").trim();
        // The shop itself, which Malik has in the Dungeon Hub, says it too.
        if (t.equals(TASKS) || t.equals("Undead Essence Shop")) return Source.BOSS_LUCK;
        for (Source s : Source.values()) if (t.equals(s.menu)) return s;
        return null;
    }

    /** The boost menu that this menu leads to, or null. Nothing is read from it. */
    public static Source leadsTo(String title) {
        return TO_BOSS_LUCK.containsKey(plain(title)) ? Source.BOSS_LUCK : null;
    }

    /** Whether this is one of the menus of /sblevels that show the perks or lead to them. */
    public static boolean inLevels(String title) {
        return leadsTo(title) != null || plain(title).equals(TASKS);
    }

    /**
     * What to click in a menu that leads to a boost menu. Without that item there is nothing to click.
     *
     * @param names the names of the menu's items, without colour codes
     * @return null when it isn't such a menu or has no items yet
     */
    public static Page onTheWay(String title, List<String> names) {
        String item = TO_BOSS_LUCK.get(plain(title));
        if (item == null || names.isEmpty()) return null;
        return new Page(leadsTo(title), names.contains(item) ? item : null);
    }

    /**
     * Reads one page into {@code boosts}. Call it again and again while the page is open: items arrive a moment after the
     * menu opens, so what it looks for counts as soon as it is there, but as missing only once the whole page is.
     *
     * @param ticks how many ticks the server has said it finished. It may never say so
     * @param now   the time in milliseconds
     * @return what the page means for the guide, or null when it isn't a boost menu or may still be loading
     */
    public Page read(Menu open, DropBoosts boosts, long ticks, long now) {
        return read(open, List.of(), boosts, ticks, now);
    }

    /**
     * The same with what the player carries, because an accessory works in the inventory too.
     *
     * @param carried ids of the items in the inventory and on the cursor
     */
    public Page read(Menu open, List<String> carried, DropBoosts boosts, long ticks, long now) {
        List<Integer> quality = boosts.qualityParts();
        Page page = readPage(open, carried, boosts, ticks, now);
        if (!boosts.qualityParts().equals(quality)) {
            boosts.qualitySince = now;
            boosts.qualityDoubted = false;
        }
        return page;
    }

    private Page readPage(Menu open, List<String> carried, DropBoosts boosts, long ticks, long now) {
        List<MenuItem> items = open.items();
        Source source = sourceOf(open.title());
        if (source == null || items.isEmpty()) return null;
        Matcher m = PAGE.matcher(open.title());
        int page = 1, pages = 1;
        if (m.find()) {
            page = Integer.parseInt(m.group(1));
            pages = Integer.parseInt(m.group(2));
        }
        if (source != reading || pages != pageCount) {
            forget();
            reading = source;
            pageCount = pages;
        }
        boolean loaded = loaded(open, page, ticks, now);
        return switch (source) {
            case ACCESSORIES -> readAccessories(items, carried, page, loaded, boosts);
            case ATTRIBUTES -> readAttributes(items, page, loaded, boosts);
            case PETS -> readPets(items, page, loaded, boosts);
            case BAZAAR_FLIPPER -> readBazaarFlipper(items, boosts);
            case BOSS_LUCK -> plain(open.title()).equals(TASKS) ? readTasks(items, loaded, boosts) : readBossLuck(items, boosts);
        };
    }

    /** Forgets half-read menus. Call when the player leaves the menus. */
    public void restart() {
        forget();
        menu = -1;
        shown = Map.of();
    }

    private void forget() {
        reading = null;
        pageCount = 0;
        pagesSeen.clear();
        levels.clear();
        treasure = 0;
        clover = bucket = false;
        petPct = 0;
    }

    /** Whether all of this page has arrived. */
    private boolean loaded(Menu open, int page, long ticks, long now) {
        Map<Integer, String> look = new HashMap<>();
        for (MenuItem it : open.items()) look.put(it.slot(), it.look());
        if (open.id() != menu) {
            menu = open.id();
            before = shown;
            shown = Map.of();
            replaced = false;
        }
        if (!look.equals(shown)) {
            replaced |= shown.entrySet().stream().anyMatch(e -> !e.getValue().equals(look.get(e.getKey())));
            shown = look;
            shownSince = now;
            shownTicks = ticks;
        }
        long same = now - shownSince;
        if (same >= LOADED_MS) return true;
        if (showsPageBefore(open) || !listComplete(open, page)) return false;
        // A full page with another one after it can't get any more.
        if (page < pageCount && !replaced && open.items().size() == open.slots() && open.items().stream().anyMatch(it -> it.name().equals(NEXT_PAGE))) return true;
        return same >= SETTLE_MS && ticks - shownTicks >= SETTLE_TICKS;
    }

    /** Whether something in the list is still where the menu before this one had it. That is nearly always a leftover. */
    private boolean showsPageBefore(Menu open) {
        return open.items().stream().anyMatch(it -> listed(it, open.slots()) && it.look().equals(before.get(it.slot())));
    }

    /** Whether the list may be all there: it starts at the top, has no gap, and is full when another page follows. */
    private boolean listComplete(Menu open, int page) {
        List<Integer> list = open.items().stream().filter(it -> listed(it, open.slots())).map(MenuItem::slot).sorted().toList();
        if (list.isEmpty() || page < pageCount && list.size() < 7 * (open.slots() / 9 - 2)) return false;
        for (int i = 0; i < list.size(); i++) if (list.get(i) != 10 + i + i / 7 * 2) return false;
        return true;
    }

    /** An item inside the menu's border. Filler has no name. */
    private static boolean listed(MenuItem it, int slots) {
        int column = it.slot() % 9;
        return it.slot() >= 9 && it.slot() < slots - 9 && column > 0 && column < 8 && !it.name().isBlank();
    }

    private boolean allPagesSeen() {
        return pagesSeen.size() >= pageCount;
    }

    /** The way to a page that wasn't seen: back when the player left an earlier one before it had loaded. */
    private String toUnseenPage(int page) {
        for (int p = page + 1; p <= pageCount; p++) if (!pagesSeen.contains(p)) return NEXT_PAGE;
        return PREVIOUS_PAGE;
    }

    private Page readAccessories(List<MenuItem> items, List<String> carried, int page, boolean loaded, DropBoosts boosts) {
        if (loaded) pagesSeen.add(page);
        for (MenuItem it : items) readAccessory(it.id(), boosts);
        for (String id : carried) readAccessory(id, boosts);
        boolean done = treasure == 3 && clover && bucket || allPagesSeen();
        // What was found counts at once, in case the player doesn't go through every page. That something is missing takes all of them.
        if (done || treasure == 3) boosts.treasurePct = treasure;
        if (done || clover) boosts.fourLeafClover = clover;
        if (done || bucket) boosts.bucketOfDye = bucket;
        if (done) return new Page(Source.ACCESSORIES, null);
        if (!loaded) return null;
        return new Page(Source.ACCESSORIES, toUnseenPage(page));
    }

    private void readAccessory(String id, DropBoosts boosts) {
        treasure = Math.max(treasure, treasurePct(id));
        clover |= "FOUR_LEAF_CLOVER".equals(id);
        bucket |= "BUCKET_OF_DYE".equals(id);
        // You get it for the same step that unlocks the Mandible (wiki, Kuudra Teeth Plaque), and can't trade it. It may also lie elsewhere, so
        // a bag without it says nothing.
        if ("KUUDRA_FOLLOWER_RELIC".equals(id)) boosts.mandible = true;
    }

    static int treasurePct(String id) {
        if (id == null) return 0;
        return switch (id) {
            case "TREASURE_TALISMAN" -> 1;
            case "TREASURE_RING" -> 2;
            case "TREASURE_ARTIFACT" -> 3;
            default -> 0;
        };
    }

    /** The best Treasure accessory with this percentage, or null for none. */
    public static String treasureName(int percent) {
        return switch (percent) {
            case 1 -> "Treasure Talisman";
            case 2 -> "Treasure Ring";
            case 3 -> "Treasure Artifact";
            default -> null;
        };
    }

    /** Advanced Mode lists every attribute, so an attribute missing from all pages only counts as level 0 with it on. */
    private Page readAttributes(List<MenuItem> items, int page, boolean loaded, DropBoosts boosts) {
        boolean advancedOff = false;
        for (MenuItem it : items) {
            if (it.name().contains(ADVANCED_MODE)) {
                advancedOff = !has(it, "Toggled: ON") && !has(it, "unlocked at");
                continue;
            }
            Matcher m = TIERED.matcher(it.name());
            if (!m.matches() || !ATTRIBUTES.contains(m.group(1))) continue;
            boolean off = has(it, "to unlock!") || has(it, "Enabled: No");
            levels.put(m.group(1), off || m.group(2) == null ? 0 : Math.min(10, number(m.group(2))));
        }
        if (loaded && !advancedOff) pagesSeen.add(page);
        boolean all = levels.keySet().containsAll(ATTRIBUTES);
        if (!all && !allPagesSeen()) {
            return loaded ? new Page(Source.ATTRIBUTES, advancedOff ? ADVANCED_MODE : toUnseenPage(page)) : null;
        }
        boosts.catacombsBox = levels.getOrDefault("Catacombs Box", 0);
        boosts.echoOfBoxes = levels.getOrDefault("Echo of Boxes", 0);
        boosts.echoOfEchoes = levels.getOrDefault("Echo of Echoes", 0);
        boosts.essenceOfCrimson = levels.getOrDefault("Essence of Crimson", 0);
        boosts.echoOfEssence = levels.getOrDefault("Echo of Essence", 0);
        boosts.kuudrasBox = levels.getOrDefault("Kuudra's Box", 0);
        boosts.pity = levels.getOrDefault("Pity", 0);
        boosts.miracleChance = levels.getOrDefault("Miracle Chance", 0);
        return new Page(Source.ATTRIBUTES, null);
    }

    /** The Kuudra pet works without being summoned, so any one in the menu counts. Its lore states the bonus. */
    private Page readPets(List<MenuItem> items, int page, boolean loaded, DropBoosts boosts) {
        if (loaded) pagesSeen.add(page);
        boolean found = false;
        for (MenuItem it : items) {
            if (!PET.matcher(it.name()).matches()) continue;
            found = true;
            Matcher m = PET_ESSENCE.matcher(String.join(" ", it.lore()));
            if (m.find()) petPct = Math.max(petPct, Double.parseDouble(m.group(1)));
        }
        boolean done = found || allPagesSeen();
        if (done) boosts.kuudraPetPct = petPct;
        else if (!loaded) return null;
        return new Page(Source.PETS, done ? null : toUnseenPage(page));
    }

    private Page readBossLuck(List<MenuItem> items, DropBoosts boosts) {
        Integer owned = perk("Boss Luck", 4, items);
        if (owned == null) return null;
        boosts.bossLuckTier = owned;
        return new Page(Source.BOSS_LUCK, null);
    }

    /** Both perks are here, each in the lore of its shop. Cooled Forges changes no chest, so the page counts as read without it once all of it is there. */
    private static Page readTasks(List<MenuItem> items, boolean loaded, DropBoosts boosts) {
        Integer forges = task("Cooled Forges", KuudraSalvage.MAX_FORGES, items), luck = task("Boss Luck", 4, items);
        if (forges != null) boosts.cooledForges = forges;
        if (luck != null) boosts.bossLuckTier = luck;
        return luck != null && (forges != null || loaded) ? new Page(Source.BOSS_LUCK, null) : null;
    }

    /** The level of a perk by its line in the tasks, "\u2716 Boss Luck (3/4)", or null when no item has it. */
    private static Integer task(String name, int max, List<MenuItem> items) {
        for (MenuItem it : items) {
            for (String line : it.lore()) {
                Matcher m = TASK.matcher(line.trim());
                if (m.matches() && m.group(1).equals(name)) return Math.min(max, Integer.parseInt(m.group(2)));
            }
        }
        return null;
    }

    /** Whether this is the title of an Essence Shop, such as "Ice Essence Shop". */
    public static boolean sellsPerks(String title) {
        return plain(title).endsWith(" Essence Shop");
    }

    /** The player's level of Cooled Forges, which Frozen Alex sells for Ice Essence, or null when these items don't say it. */
    public static Integer forges(List<MenuItem> items) {
        return perk("Cooled Forges", KuudraSalvage.MAX_FORGES, items);
    }

    /** Essence shops show the next tier to buy, and the last tier with "UNLOCKED" once it is bought. Returns the owned one, or null when it isn't there. */
    private static Integer perk(String name, int max, List<MenuItem> items) {
        for (MenuItem it : items) {
            Matcher m = TIERED.matcher(it.name());
            if (!m.matches() || !m.group(1).equals(name) || m.group(2) == null) continue;
            int shown = number(m.group(2));
            return Math.clamp(has(it, "UNLOCKED") ? shown : shown - 1, 0, max);
        }
        return null;
    }

    /**
     * The upgrades are on one tab of the Community Shop. Like a shop it shows the next level to get, with its cost, and the
     * last one once there is none left. While a level is being upgraded to, it isn't owned yet. Only the wording of an upgrade
     * that can be started is known, so a level only counts as owned when it has no cost and says unlocked or max.
     */
    private Page readBazaarFlipper(List<MenuItem> items, DropBoosts boosts) {
        boolean tab = false;
        for (MenuItem it : items) {
            tab |= it.name().equals(UPGRADES_TAB);
            Matcher m = TIERED.matcher(it.name());
            if (!m.matches() || !m.group(1).equals("Bazaar Flipper") || m.group(2) == null) continue;
            int shown = number(m.group(2));
            boolean owned = !has(it, "Cost: ") && it.lore().stream().anyMatch(l -> OWNED.matcher(l).find());
            // Without a cost and without a word that is known, it may be the last level. What the Bazaar itself said counts then.
            boolean unsure = !owned && !has(it, "Cost: ") && boosts.bazaarFlipper != null && boosts.bazaarFlipper == shown;
            boosts.bazaarFlipper = Math.max(0, Math.min(2, owned || unsure ? shown : shown - 1));
            return new Page(Source.BAZAAR_FLIPPER, null);
        }
        return tab ? new Page(Source.BAZAAR_FLIPPER, UPGRADES_TAB) : null;
    }

    /**
     * The Bazaar Flipper level by the tax that the Bazaar names on "Sell Instantly" ("Current tax: 1.125%"), or null when the lore names none
     * that a level has. While Mayor Derpy is in office the tax is four times that.
     */
    public static Integer flipperByTax(List<String> lore) {
        for (String line : lore) {
            Matcher m = TAX.matcher(line.trim());
            if (!m.matches()) continue;
            double tax = Double.parseDouble(m.group(1));
            for (double times : new double[]{1, MayorTaxes.TIMES}) {
                // It may be rounded to two digits.
                for (int level = 0; level <= 2; level++) if (Math.abs(tax / times - (1.25 - 0.125 * level)) < 0.03) return level;
            }
        }
        return null;
    }

    private static boolean has(MenuItem it, String text) {
        for (String line : it.lore()) if (line.contains(text)) return true;
        return false;
    }

    static int number(String text) {
        if (Character.isDigit(text.charAt(0))) return Integer.parseInt(text);
        int total = 0, last = 0;
        for (char c : new StringBuilder(text.toUpperCase(Locale.ROOT)).reverse().toString().toCharArray()) {
            int v = c == 'X' ? 10 : c == 'V' ? 5 : 1;
            total += v < last ? -v : v;
            last = Math.max(last, v);
        }
        return total;
    }
}
