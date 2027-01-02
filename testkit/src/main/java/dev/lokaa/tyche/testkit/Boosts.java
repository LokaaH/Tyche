package dev.lokaa.tyche.testkit;

import net.minecraft.ChatFormatting;
import net.minecraft.network.protocol.common.ClientboundPingPacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;
import java.util.UUID;

/** The menus that show loot boosts: accessories, attributes, pets, the Community Shop, the Undead Essence Shop and Vincent's dyes. */
final class Boosts {

    private Boosts() {}

    enum Level { NONE, SOME, MAX }

    private static final class State {
        Level level = Level.SOME;
        boolean advancedMode = false;
    }

    private static final Map<UUID, State> STATES = new HashMap<>();
    private static final String[][] ATTRIBUTES = {
            {"Catacombs Box", "Echo of Boxes", "Echo of Echoes"},
            {"Essence of Crimson", "Echo of Essence", "Kuudra's Box", "Pity", "Miracle Chance"}};

    private static State state(ServerPlayer player) {
        return STATES.computeIfAbsent(player.getUUID(), k -> new State());
    }

    static void reset(ServerPlayer player) {
        STATES.remove(player.getUUID());
        arrival = Arrival.AT_ONCE;
        bossLuckHidden = false;
    }

    static void setLevel(ServerPlayer player, Level level) {
        state(player).level = level;
    }

    /** How much faster RNG meters fill with the Pity level that the Attribute Menu shows. */
    static double meterFill(ServerPlayer player) {
        return switch (state(player).level) {
            case NONE -> 1;
            case SOME -> 1.05;
            case MAX -> 1.1;
        };
    }

    static String describe(ServerPlayer player) {
        return state(player).level.name().toLowerCase(Locale.ROOT);
    }

    private interface PageMenu {
        void open(ServerPlayer player, int page);
    }

    /** Most of what is worth finding sits on page 2, so "Next Page" gets used. {@link #show} fills the page. */
    private static MockMenu paged(ServerPlayer player, String title, int page, PageMenu pages) {
        MockMenu menu = new MockMenu("(" + page + "/2) " + title);
        if (page == 1) menu.put(53, MockItem.of("arrow", "Next Page", ChatFormatting.GREEN), () -> pages.open(player, 2));
        else menu.put(45, MockItem.of("arrow", "Previous Page", ChatFormatting.GREEN), () -> pages.open(player, 1));
        menu.put(49, MockItem.of("barrier", "Close", ChatFormatting.RED), player::closeContainer);
        return menu;
    }

    /** The ways in which a page's items can reach the player. */
    enum Arrival {
        AT_ONCE,
        /** The last one comes a moment after the others. */
        LATE,
        /** Row by row, the first one last. */
        PIECES,
        /** The new page opens with the items of the one before it. */
        OLD,
        /** The page opens empty, and then the server isn't heard for a while. */
        LAG
    }

    private static final int LIST = 28;
    /** Late enough in the menu of /sblevels to look at the panel before it comes. */
    private static final int LATE_BUTTON_TICKS = 12;
    private static final int LATE_TICKS = 2, ROW_TICKS = 3, OLD_TICKS = 4, LAG_TICKS = 12;

    private static Arrival arrival = Arrival.AT_ONCE;
    /** What the last page showed in the end. */
    private static List<ItemStack> lastList = List.of();
    /** What still has to come, by the tick it comes in. */
    private static final Map<Integer, Runnable> COMING = new HashMap<>();
    private static int ticks = 0;

    /** Whether the menus call Boss Luck something else, as if Hypixel had changed its name. */
    private static boolean bossLuckHidden = false;

    static void hideBossLuck(boolean hidden) {
        bossLuckHidden = hidden;
    }

    private static String bossLuck() {
        return bossLuckHidden ? "Luck of Bosses" : "Boss Luck";
    }

    static void arrival(Arrival now) {
        arrival = now;
    }

    /**
     * Opens a page with these items in its list.
     *
     * @param more fills up a page that has another one after it, as on Hypixel. The last page has empty slots instead
     */
    private static void show(ServerPlayer player, MockMenu menu, int page, List<ItemStack> items, ItemStack more) {
        List<ItemStack> list = new ArrayList<>(items);
        while (list.size() < LIST) list.add(page == 1 ? more : ItemStack.EMPTY);
        // Only another page of an open menu can still show what was there before.
        List<ItemStack> old = player.containerMenu == player.inventoryMenu ? List.of() : lastList;
        lastList = list;
        COMING.clear();
        ticks = 0;
        put(menu, list, 0, LIST);
        switch (arrival) {
            case AT_ONCE -> { }
            case LATE -> {
                int last = items.size() - 1;
                put(menu, null, last, last + 1);
                COMING.put(LATE_TICKS, () -> put(menu, list, last, last + 1));
            }
            case PIECES -> {
                put(menu, null, 0, LIST);
                for (int i = 1; i <= 4; i++) {
                    int from = LIST - 7 * i;
                    COMING.put(ROW_TICKS * i, () -> put(menu, list, from, from + 7));
                }
            }
            case OLD -> {
                if (old.isEmpty()) break;
                put(menu, old, 0, LIST);
                COMING.put(OLD_TICKS, () -> put(menu, list, 0, LIST));
            }
            case LAG -> {
                put(menu, null, 0, LIST);
                COMING.put(LAG_TICKS, () -> put(menu, list, 0, LIST));
            }
        }
        menu.open(player);
    }

    /** Puts this part of the list into the menu, or empties it there. */
    private static void put(MockMenu menu, List<ItemStack> list, int from, int to) {
        for (int i = from; i < to; i++) menu.put(10 + i + i / 7 * 2, list == null ? ItemStack.EMPTY : list.get(i).copy());
    }

    static void accessories(ServerPlayer player, int page) {
        List<ItemStack> items = new ArrayList<>();
        Level level = state(player).level;
        if (page == 1) {
            items.add(accessory("SPEED_TALISMAN", "Speed Talisman"));
            items.add(accessory("ZOMBIE_RING", "Zombie Ring"));
            if (level != Level.NONE) items.add(accessory("FOUR_LEAF_CLOVER", "Four-leaf Clover"));
            if (level == Level.MAX) items.add(accessory("BUCKET_OF_DYE", "Bucket of Dye"));
        } else {
            items.add(accessory("WOLF_TALISMAN", "Wolf Talisman"));
            items.add(accessory("CANDY_RING", "Candy Ring"));
            if (level == Level.SOME) items.add(accessory("TREASURE_RING", "Treasure Ring"));
            if (level == Level.MAX) items.add(accessory("TREASURE_ARTIFACT", "Treasure Artifact"));
            if (level == Level.MAX) items.add(accessory("KUUDRA_FOLLOWER_RELIC", "Kuudra Follower Relic"));
        }
        show(player, paged(player, "Accessory Bag", page, Boosts::accessories), page, items, accessory("VACCINE_TALISMAN", "Vaccine Talisman"));
    }

    /** A Treasure Artifact in the inventory, where it works like one in the bag. */
    static void carry(ServerPlayer player) {
        player.getInventory().add(accessory("TREASURE_ARTIFACT", "Treasure Artifact"));
    }

    private static ItemStack accessory(String id, String name) {
        return MockItem.withId(MockItem.of("player_head", name, ChatFormatting.GREEN), id);
    }

    static void attributes(ServerPlayer player, int page) {
        MockMenu menu = paged(player, "Attribute Menu", page, Boosts::attributes);
        State st = state(player);
        List<ItemStack> items = new ArrayList<>();
        for (String name : ATTRIBUTES[page - 1]) {
            if (st.level == Level.NONE) {
                // Without Advanced Mode the menu leaves out what you haven't unlocked.
                if (st.advancedMode) items.add(MockItem.of("gray_dye", name, ChatFormatting.RED, "Syphon 1 shard to unlock!"));
            } else {
                items.add(MockItem.of("lime_dye", name + " " + (st.level == Level.MAX ? "X" : "V"), ChatFormatting.GREEN, "Enabled: Yes"));
            }
        }
        menu.put(50, MockItem.of("comparator", "Advanced Mode", ChatFormatting.GREEN, "Shows attributes you don't have.", "",
                "Toggled: " + (st.advancedMode ? "ON" : "OFF"), "", "Click to toggle!"), () -> {
            st.advancedMode = !st.advancedMode;
            attributes(player, page);
        });
        show(player, menu, page, items, MockItem.of("lime_dye", "Nature Elemental V", ChatFormatting.GREEN, "Enabled: Yes"));
    }

    private static final String[] DYES = ("Celeste,Periwinkle,Holly,Brick Red,Secret,Sangria,Celadon,Pearlescent,Midnight,Necron,Matcha,Archfiend,Bone,Pelt,Nadeshiko,"
            + "Frostbitten,Iceberg,Brass,Dark Purple,Treasure,Flame,Fossil,Nyanza,Wild Strawberry,Livid,Emerald,Mythological,Mocha,Byzantium,Jade,"
            + "Aquamarine,Tentacle,Cyclamen,Dung,Mango,Carmine").split(",");

    /**
     * Vincent's menu with this SkyBlock year's three dyes, as Hypixel picks them, and a few others.
     *
     * @param other shows Tentacle at 3x, and Livid and Necron at 2x, as if Hypixel had changed its dyes
     */
    static void dyes(ServerPlayer player, boolean other) {
        long years = (System.currentTimeMillis() - 1_560_275_700_000L) / 446_400_000L;
        List<String> pool = new ArrayList<>();
        for (int i = (int) (years % 2); i < DYES.length; i += 2) pool.add(DYES[i]);
        Collections.shuffle(pool, new Random(years));
        List<String> painted = other ? List.of("Livid", "Tentacle", "Necron") : pool.subList(0, 3);
        MockMenu menu = new MockMenu("Dyes");
        int slot = 10;
        for (String dye : painted) {
            menu.put(slot++, dye(dye, "", "This dye is " + (dye.equals(painted.get(1)) ? 3 : 2) + "x as common", "during SkyBlock Year " + (years + 1) + "!"));
        }
        for (String dye : List.of("Bone", "Livid", "Mango")) if (!painted.contains(dye)) menu.put(slot++, dye(dye));
        menu.put(49, MockItem.of("barrier", "Close", ChatFormatting.RED), player::closeContainer);
        menu.open(player);
    }

    private static ItemStack dye(String name, String... boost) {
        List<String> lore = new ArrayList<>(List.of("Changes the color of an armor", "piece!"));
        lore.addAll(List.of(boost));
        String id = name.equals("Tentacle") ? "TENTACLE_DYE" : "DYE_" + (name.equals("Brass") ? "COPPER" : name.toUpperCase(Locale.ROOT).replace(' ', '_'));
        return MockItem.withId(MockItem.of("orange_dye", name + " Dye", ChatFormatting.GOLD, lore.toArray(String[]::new)), id);
    }

    static void pets(ServerPlayer player, int page) {
        List<ItemStack> items = new ArrayList<>();
        items.add(MockItem.of("bone", page == 1 ? "[Lvl 100] Bee" : "[Lvl 100] Lion", ChatFormatting.GOLD, "Foraging Pet"));
        if (page == 2 && state(player).level != Level.NONE) {
            int level = state(player).level == Level.MAX ? 100 : 60;
            String star = level == 100 ? "\u2b50 " : ""; // a favourite's
            items.add(MockItem.of("magma_cream", star + "[Lvl " + level + "] Kuudra", ChatFormatting.GOLD, "Combat Pet", "", "Crimson",
                    "Grants " + level / 5 + "% extra Crimson", "Essence."));
        }
        show(player, paged(player, "Pets", page, Boosts::pets), page, items, MockItem.of("egg", "[Lvl 1] Chicken", ChatFormatting.WHITE, "Farming Pet"));
    }

    /** ON answers after three rings, BUSY never does, and OFF is a player without an Abiphone. */
    enum Abiphone { ON, BUSY, OFF }

    private static Abiphone abiphone = Abiphone.ON;
    /** Three seconds between rings, so three take longer than the mod waits in silence. Hypixel's own pace isn't known. */
    private static final int RING_TICKS = 60;
    private static ServerPlayer calling = null;
    private static int ringTicks = 0;

    /** Also ends a call that still rings. */
    static void abiphone(Abiphone now) {
        abiphone = now;
        calling = null;
    }

    static void call(ServerPlayer player, String contact) {
        if (abiphone == Abiphone.OFF || !contact.equals("elizabeth")) {
            Text.kit(player, "You can't call " + contact + ". Hypixel's own words for that aren't known.");
            return;
        }
        calling = player;
        ringTicks = 0;
    }

    /** Fills in what loads late, lets the phone ring and says that a tick is over. */
    static void tick(MinecraftServer server) {
        Runnable part = COMING.remove(++ticks);
        if (part != null) part.run();
        // Hypixel does this at the end of every tick.
        if (ticks % (20 / MockMenu.tps) == 0 && (arrival != Arrival.LAG || COMING.isEmpty())) server.getPlayerList().broadcastAll(new ClientboundPingPacket(ticks));
        if (calling == null || ringTicks++ % RING_TICKS != 0) return;
        int rings = ringTicks / RING_TICKS + 1;
        if (rings <= 3) {
            Text.plain(calling, "✆" + " Ring...".repeat(rings), ChatFormatting.YELLOW);
            return;
        }
        if (abiphone == Abiphone.ON) communityShop(calling, false);
        else Text.plain(calling, "✆ No answer.", ChatFormatting.RED);
        calling = null;
    }

    /** An item in the Bazaar. The line with the tax is Hypixel's own, from SkyHanni's tests. */
    static void bazaar(ServerPlayer player, String tax) {
        MockMenu menu = new MockMenu("Farming \u279c Wheat");
        menu.put(10, MockItem.of("golden_horse_armor", "Buy Instantly", ChatFormatting.GREEN, "Wheat", "", "Price per unit: 6.2 coins", "", "Click to pick amount!"));
        menu.put(11, MockItem.of("hopper", "Sell Instantly", ChatFormatting.GOLD, "Wheat", "", "Price per unit: 5.1 coins", "", "Current tax: " + tax + "%", "", "Click to sell inventory!"));
        menu.put(49, MockItem.of("barrier", "Close", ChatFormatting.RED), player::closeContainer);
        menu.open(player);
    }

    /** Elizabeth's shop. It opens on another tab than the one with the upgrades. */
    static void communityShop(ServerPlayer player, boolean upgrades) {
        MockMenu menu = new MockMenu("Community Shop");
        menu.put(1, MockItem.of("golden_horse_armor", "City Projects", ChatFormatting.GREEN, upgrades ? "Click to view!" : "Currently selected!"),
                () -> communityShop(player, false));
        menu.put(2, MockItem.of("hopper", "Account & Profile Upgrades", ChatFormatting.LIGHT_PURPLE, "Upgrade your current profile and",
                "your SkyBlock account with", "permanent upgrades.", "", upgrades ? "Currently selected!" : "Click to view!"),
                () -> communityShop(player, true));
        if (upgrades) {
            Level level = state(player).level;
            // Only the wording of a level that can be started is Hypixel's own, from the wiki.
            menu.put(41, level == Level.MAX
                    ? MockItem.of("book", "Bazaar Flipper II", ChatFormatting.LIGHT_PURPLE, "Account Upgrade", "", "MAXED OUT!")
                    : MockItem.of("book", "Bazaar Flipper " + (level == Level.SOME ? "II" : "I"), ChatFormatting.LIGHT_PURPLE, "Account Upgrade", "",
                    "Manage more orders at the same", "time and reduce the Bazaar tax.", "", "Default: 14 orders /", "Default: 1.25% tax", "",
                    "Each tier: +7 orders & -0.125% tax", "", "Cost: " + (level == Level.SOME ? "100 Gems" : "FREE!"), "Duration: 5d", "",
                    "Click to start upgrade!"));
        }
        menu.put(49, MockItem.of("barrier", "Close", ChatFormatting.RED), player::closeContainer);
        menu.open(player);
    }

    /** Frozen Alex's shop. Its title and the words of a perk are taken to be like those of the Undead one. */
    static void iceShop(ServerPlayer player, int forges) {
        MockMenu menu = new MockMenu("Ice Essence Shop");
        String[] levels = {"I", "II", "III", "IV", "V"};
        menu.put(20, forges == 5 ? MockItem.of("blast_furnace", "Cooled Forges V", ChatFormatting.GREEN, "UNLOCKED")
                : MockItem.of("blast_furnace", "Cooled Forges " + levels[forges], ChatFormatting.RED, "Cost", "Ice Essence x100", "", "Click to purchase!"));
        menu.put(49, MockItem.of("barrier", "Close", ChatFormatting.RED), player::closeContainer);
        menu.open(player);
    }

    /** /sblevels, whose second menu on shows the perks of every Essence Shop. Items and words are from Lokaa's screenshots and the wiki. */
    static void leveling(ServerPlayer player) {
        MockMenu menu = new MockMenu("SkyBlock Leveling");
        menu.put(4, MockItem.of("painting", "Your SkyBlock Level Ranking", ChatFormatting.GREEN));
        Runnable torch = () -> menu.put(16, MockItem.of("redstone_torch", "Ways to Level Up", ChatFormatting.GREEN, "Learn more about the different ways",
                "to earn SkyBlock XP.", "", "Click to view!"), () -> waysToLevelUp(player));
        COMING.clear();
        ticks = 0;
        if (arrival == Arrival.LATE) COMING.put(LATE_BUTTON_TICKS, torch);
        else torch.run();
        menu.put(49, MockItem.of("barrier", "Close", ChatFormatting.RED), player::closeContainer);
        menu.open(player);
    }

    private static void waysToLevelUp(ServerPlayer player) {
        MockMenu menu = new MockMenu("Ways to Level Up");
        menu.put(11, MockItem.of("nether_star", "Core Tasks", ChatFormatting.DARK_AQUA));
        menu.put(14, MockItem.of("coal_block", "Essence Shop Tasks", ChatFormatting.DARK_AQUA, "All XP Tasks that have to do", "with the various Essence Shops", "in SkyBlock!"),
                () -> essenceTasks(player));
        menu.put(48, MockItem.of("arrow", "Go Back", ChatFormatting.GREEN, "To SkyBlock Leveling"), () -> leveling(player));
        menu.put(49, MockItem.of("barrier", "Close", ChatFormatting.RED), player::closeContainer);
        menu.open(player);
    }

    private static void essenceTasks(ServerPlayer player) {
        int luck = switch (state(player).level) {
            case NONE -> 0;
            case SOME -> 2;
            case MAX -> 4;
        };
        int forges = switch (state(player).level) {
            case NONE -> 0;
            case SOME -> 3;
            case MAX -> 5;
        };
        MockMenu menu = new MockMenu("Tasks \u279c Essence Shop");
        menu.put(4, MockItem.of("coal_block", "Essence Shop Tasks", ChatFormatting.DARK_AQUA));
        menu.put(20, MockItem.of("ice", "Ice Essence Shop", ChatFormatting.GREEN, "5 Tasks", "", task("Cooled Forges", forges, 5), task("Season of Joy", 10, 10),
                task("Drake Piper", 0, 1), "", "Total Progress: 60%"));
        menu.put(23, MockItem.of("pink_terracotta", "Undead Essence Shop", ChatFormatting.GREEN, "8 Tasks", "", task(bossLuck(), luck, 4), task("Looting", 5, 5),
                task("Help of the Fairies", 1, 1), "", "Total Progress: 80%"));
        menu.put(48, MockItem.of("arrow", "Go Back", ChatFormatting.GREEN, "To Ways to Level Up"), () -> waysToLevelUp(player));
        menu.put(49, MockItem.of("barrier", "Close", ChatFormatting.RED), player::closeContainer);
        menu.open(player);
    }

    private static String task(String perk, int level, int max) {
        return "  " + (level == max ? "\u2714 " : "\u2716 ") + perk + " (" + level + "/" + max + ")";
    }

    static void essenceShop(ServerPlayer player) {
        MockMenu menu = new MockMenu("Undead Essence Shop");
        menu.put(20, switch (state(player).level) {
            case NONE -> MockItem.of("wither_skeleton_skull", bossLuck() + " I", ChatFormatting.RED, "Cost", "Undead Essence x100", "", "Click to purchase!");
            case SOME -> MockItem.of("wither_skeleton_skull", bossLuck() + " III", ChatFormatting.RED, "Cost", "Undead Essence x5,000", "", "Click to purchase!");
            case MAX -> MockItem.of("wither_skeleton_skull", bossLuck() + " IV", ChatFormatting.GREEN, "UNLOCKED");
        });
        menu.put(49, MockItem.of("barrier", "Close", ChatFormatting.RED), player::closeContainer);
        menu.open(player);
    }
}
