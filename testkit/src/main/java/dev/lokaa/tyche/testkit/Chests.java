package dev.lokaa.tyche.testkit;

import dev.lokaa.tyche.core.ChestQuality;
import dev.lokaa.tyche.core.DropBoosts;
import dev.lokaa.tyche.core.GuaranteedLoot;
import dev.lokaa.tyche.core.KuudraTables;
import dev.lokaa.tyche.core.LootItem;
import dev.lokaa.tyche.core.LootTables;
import net.minecraft.ChatFormatting;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;
import java.util.Set;

/** Croesus, the run screens behind it, and the reward chests, for every dungeon floor and Kuudra tier. */
final class Chests {

    private Chests() {}

    private static final Random RANDOM = new Random();
    private static final int OPEN = 31, BACK = 49, REROLL = 50, WHEEL = 51;
    /** Guaranteed Crimson Essence. Basic's 100, Hot's 250 and Infernal's 2,000 are real numbers, the others are stand-ins. */
    private static final Map<String, Integer> ESSENCE =
            Map.of("BASIC", 100, "HOT", 250, "BURNING", 800, "FIERY", 1200, "INFERNAL", 2000);

    // ---- Croesus ----

    /** What a dungeon chest holds and costs. */
    private record Loot(List<ItemStack> shown, double cost) {}

    /** A run as Croesus knows it. There is one per floor, which stays until the floor is finished again. */
    private static final class Run {
        final Map<String, Loot> chests = new HashMap<>();
        final List<String> opened = new ArrayList<>();
        boolean rerolled = false;
        /** Whether the player's class milestone was too low for its chests, and whether their items in the run's menu say so. */
        boolean tooLow = false, says = false;
        final long finished;

        Run(long finished) {
            this.finished = finished;
        }
    }

    private static final Map<String, Run> RUNS = new HashMap<>();
    /** Kuudra tiers whose chest was opened. */
    private static final Set<String> KUUDRA_DONE = new HashSet<>();
    /** Those of them where it was the Free Chest. The other chest still looks as it did, but can't be opened. */
    private static final Set<String> KUUDRA_FREE = new HashSet<>();
    /** What the Paid Chest of each tier's run holds. */
    private static final Map<String, List<ItemStack>> KUUDRA_LOOT = new HashMap<>();

    private static Run croesusRun(LootTables.Floor floor) {
        return RUNS.computeIfAbsent(floor.id(), id -> new Run(System.currentTimeMillis()
                - (1 + List.copyOf(LootTables.all().keySet()).indexOf(id)) * HOUR));
    }

    /** Croesus has a new run of this floor, or of every floor for null. */
    static void newRun(String floorId) {
        if (floorId == null) {
            RUNS.clear();
            KUUDRA_DONE.clear();
            KUUDRA_FREE.clear();
            older = 0;
            olderOpened = false;
            KUUDRA_LOOT.clear();
            stars = 0;
        } else {
            RUNS.put(floorId, new Run(System.currentTimeMillis()));
        }
        claimed = 0;
        tooLow = false;
    }

    /**
     * A new S+ run whose chests hold exactly what their quality buys, all of it essence, and as Hypixel's do 4 more Undead Essence from a Gobbler.
     * The player has every boost but for the Treasure accessory.
     *
     * @param treasure what that gives, in percent
     */
    static void exact(ServerPlayer player, LootTables.Floor floor, int treasure) {
        Meters.finishRun(player, floor, 305, false);
        DropBoosts boosts = new DropBoosts();
        boosts.treasurePct = treasure;
        boosts.bossLuckTier = 4;
        boosts.catacombsBox = boosts.echoOfBoxes = boosts.echoOfEchoes = 10;
        for (String name : CHESTS) {
            LootTables.Floor table = LootTables.chest(floor.id(), name);
            if (table == null) continue;
            GuaranteedLoot.Entry sure = GuaranteedLoot.floor(table.table());
            int quality = ChestQuality.quality(table.table(), boosts);
            List<ItemStack> shown = new ArrayList<>(List.of(MockItem.essence("Undead", sure.undead() + quality % 10 + 4), MockItem.essence("Wither", sure.wither() + quality / 10)));
            if (!sure.shards().isEmpty()) shown.add(MockItem.shard(sure.shards().get(0), 1));
            croesusRun(floor).chests.put(name, new Loot(shown, table.items().stream().mapToDouble(LootItem::chestCost).min().orElse(0)));
        }
    }

    /** Whether the class milestone was too low for the run in hand, whose chests stand at its end. */
    private static boolean tooLow = false;

    /**
     * Nothing of a run can be opened, because the class milestone was too low.
     *
     * @param floor which of Croesus's runs, or null for the one in hand
     * @param says  whether its menu says so, as on Hypixel. Without it only the chat does, once a chest is clicked
     */
    static void tooLow(LootTables.Floor floor, boolean says) {
        if (floor == null) tooLow = true;
        else {
            croesusRun(floor).tooLow = true;
            croesusRun(floor).says = says;
        }
    }

    private static final String[] CHESTS = {"Wood", "Gold", "Diamond", "Emerald", "Obsidian", "Bedrock"};
    private static final long HOUR = 3_600_000;
    private static final int PAGE = 28;

    /** Unopened F7 runs older than the others, to fill the list with. */
    private static int older = 0;
    /** Or with a chest opened in each. */
    private static boolean olderOpened = false;

    static void fill(int runs, boolean opened) {
        older = runs;
        olderOpened = opened;
    }

    /** What the run's item says: party, times, which chests were opened, and what is used up is crossed out. */
    private static ItemStack runItem(LootTables.Floor f, Run run) {
        List<String> lore = new ArrayList<>(List.of("Floor " + Text.roman(f.id().charAt(1) - '0'), "", "Players:", " Tester: Mage (50)", " Helper: Tank (47)", ""));
        long age = System.currentTimeMillis() - run.finished, left = 72 * HOUR - age;
        lore.add(age < HOUR ? "Completed: " + Math.max(1, age / 60_000) + " minutes ago" : "Completed: " + age / HOUR + " hours ago");
        lore.add("");
        if (run.opened.isEmpty()) lore.add("No chests opened yet!");
        else if (run.opened.size() == 1) lore.add("Opened Chest: " + run.opened.get(0));
        else lore.add("No more chests to open!");
        lore.add("Chests expire in " + left / HOUR / 24 + "d " + left / HOUR % 24 + "h!");
        lore.add("");
        lore.add("Available Modifiers:");
        ItemStack item = MockItem.of("wither_skeleton_skull", Text.runName(f.id()), ChatFormatting.RED, lore.toArray(String[]::new));
        MockItem.addLine(item, " Kismet Feather", run.rerolled);
        MockItem.addLine(item, " Dungeon Chest Key", run.opened.size() > 1);
        MockItem.addLine(item, "", false);
        MockItem.addLine(item, "Click to view chests!", false);
        return item;
    }

    private record Listed(long finished, ItemStack item, Runnable click) {}

    static void croesus(ServerPlayer player) {
        croesus(player, 0);
    }

    private static List<Listed> kuudraRuns(ServerPlayer player) {
        List<Listed> runs = new ArrayList<>();
        int hours = 20;
        for (KuudraTables.Tier t : KuudraTables.all().values()) {
            runs.add(new Listed(System.currentTimeMillis() - hours++ * HOUR, MockItem.of("magma_block", "Kuudra's Hollow", ChatFormatting.GOLD,
                            t.name() + " Tier", "", KUUDRA_DONE.contains(t.id()) ? "No more chests to open!" : "Chests expire in 2d", "", "Click to view chests!"),
                    () -> kuudraRun(player, t)));
        }
        return runs;
    }

    /** Whose list was open last, to go back to it. */
    private static boolean atVesuvius = false;

    /** The list in the Forgotten Skull, which has only Kuudra's runs. */
    static void vesuvius(ServerPlayer player) {
        atVesuvius = true;
        MockMenu menu = new MockMenu("Vesuvius").hollow();
        menu.put(4, MockItem.of("player_head", "Vesuvius", ChatFormatting.GREEN));
        int slot = 10;
        for (Listed run : kuudraRuns(player)) menu.put(slot++, run.item(), run.click());
        menu.put(49, MockItem.of("barrier", "Close", ChatFormatting.RED), player::closeContainer);
        menu.put(51, filter("Opened", "Unopened"));
        menu.arrive(player);
    }

    private static ItemStack filter(String... others) {
        List<String> lore = new ArrayList<>(List.of("▶ All"));
        for (String other : others) lore.add("  " + other);
        return MockItem.of("ender_eye", "Filter", ChatFormatting.GREEN, lore.toArray(String[]::new));
    }

    /** The list, newest run first, on pages of 28, whose slots are empty where there is no run. */
    private static void croesus(ServerPlayer player, int page) {
        atVesuvius = false;
        List<Listed> runs = new ArrayList<>();
        for (LootTables.Floor f : LootTables.all().values()) {
            Run run = croesusRun(f);
            runs.add(new Listed(run.finished, runItem(f, run), () -> run(player, f)));
        }
        long now = System.currentTimeMillis();
        runs.addAll(kuudraRuns(player));
        LootTables.Floor f7 = LootTables.floor("F7");
        for (int i = 0; i < older; i++) {
            Run run = new Run(now - 30 * HOUR - i * HOUR / 2);
            if (olderOpened) run.opened.add("Wood");
            runs.add(new Listed(run.finished, runItem(f7, run), () -> run(player, f7)));
        }
        runs.sort(Comparator.comparingLong(Listed::finished).reversed());

        int pages = (runs.size() + PAGE - 1) / PAGE;
        MockMenu menu = new MockMenu(pages > 1 ? "(" + (page + 1) + "/" + pages + ") Croesus" : "Croesus").hollow();
        menu.put(4, MockItem.of("player_head", "Croesus", ChatFormatting.GREEN));
        for (int i = page * PAGE; i < Math.min(runs.size(), (page + 1) * PAGE); i++) {
            int at = i - page * PAGE;
            menu.put(10 + at / 7 * 9 + at % 7, runs.get(i).item(), runs.get(i).click());
        }
        if (page > 0) menu.put(45, MockItem.of("arrow", "Previous Page", ChatFormatting.GREEN), () -> croesus(player, page - 1));
        menu.put(49, MockItem.of("barrier", "Close", ChatFormatting.RED), player::closeContainer);
        menu.put(50, filter("The Catacombs", "Kuudra"));
        menu.put(51, filter("Opened", "Unopened"));
        if (page + 1 < pages) menu.put(53, MockItem.of("arrow", "Next Page", ChatFormatting.GREEN), () -> croesus(player, page + 1));
        menu.arrive(player);
    }

    /** A run's menu: four rows with the chests in the second, as on Hypixel. */
    static void run(ServerPlayer player, LootTables.Floor floor) {
        MockMenu menu = new MockMenu(Text.runTitle(floor.id()), 4);
        String[] names = CHESTS;
        String[] icons = {"oak_planks", "gold_block", "diamond_block", "emerald_block", "obsidian", "bedrock"};
        for (int i = 0; i < names.length; i++) {
            if (names[i].equals("Bedrock") && !floor.chestName().equals("Bedrock")) continue;
            LootTables.Floor table = LootTables.chest(floor.id(), names[i]);
            Loot loot = croesusRun(floor).chests.computeIfAbsent(names[i], n -> loot(table, roll(table)));
            // The lore lists what is in the chest, as the chest itself shows it.
            List<String> lore = new ArrayList<>();
            if (croesusRun(floor).opened.contains(names[i])) {
                lore.add("Already opened!");
            } else {
                lore.add("Contents");
                for (ItemStack s : loot.shown()) lore.add(MockItem.loreName(s));
                lore.add("");
                lore.addAll(cost(loot, croesusRun(floor).opened.size(), croesusRun(floor).says));
            }
            menu.put(i < 3 ? 10 + i : 11 + i, MockItem.of(icons[i], names[i], ChatFormatting.GOLD, lore.toArray(String[]::new)), () -> open(player, table, loot, true));
        }
        menu.put(30, MockItem.of("arrow", "Go Back", ChatFormatting.GREEN, "To Croesus"), () -> croesus(player));
        menu.put(31, MockItem.of("barrier", "Close", ChatFormatting.RED), player::closeContainer);
        menu.put(32, MockItem.of("redstone_torch", " ", ChatFormatting.GRAY)); // in Lokaa's screenshot, which doesn't show its name
        menu.open(player);
    }

    static void kuudraRun(ServerPlayer player, KuudraTables.Tier tier) {
        MockMenu menu = new MockMenu("Kuudra - " + tier.name());
        String essence = "Crimson Essence x" + Math.round(tier.freeEssence());
        menu.put(12, KUUDRA_FREE.contains(tier.id()) ? MockItem.of("chest", "Free Chest", ChatFormatting.WHITE, "Contents", essence, "", "You have already opened a chest!")
                : MockItem.of("chest", "Free Chest", ChatFormatting.WHITE, "Contents", essence, "", "Cost", "FREE", "", "Click to open!"), () -> freeChest(player, tier));
        List<ItemStack> shown = KUUDRA_LOOT.computeIfAbsent(tier.id(), id -> kuudraLoot(tier, List.of(pick(tier.slot1()), pick(tier.slot2()))));
        List<String> lore = new ArrayList<>();
        if (KUUDRA_DONE.contains(tier.id()) && !KUUDRA_FREE.contains(tier.id())) {
            lore.add("Already opened!");
        } else {
            lore.add("Contents");
            for (ItemStack s : shown) lore.add(MockItem.loreName(s));
            lore.addAll(List.of("", "Cost", keyName(tier), "", "Click to open!"));
        }
        menu.put(14, MockItem.of("ender_chest", "Paid Chest", ChatFormatting.GOLD, lore.toArray(String[]::new)), () -> {
            MockMenu chest = new MockMenu("Paid Chest");
            fillKuudra(player, chest, tier, shown, false);
            chest.open(player);
        });
        menu.put(49, MockItem.of("arrow", "Go Back", ChatFormatting.GREEN, "To " + (atVesuvius ? "Vesuvius" : "Croesus")), () -> {
            if (atVesuvius) vesuvius(player);
            else croesus(player);
        });
        menu.open(player);
    }

    /** The other chest of a Kuudra run. Only one of the two can be claimed. */
    static void freeChest(ServerPlayer player, KuudraTables.Tier tier) {
        MockMenu menu = new MockMenu("Free Chest");
        List<ItemStack> shown = List.of(MockItem.essence("Crimson", (int) Math.round(tier.freeEssence())));
        place(menu, shown);
        if (KUUDRA_DONE.contains(tier.id())) {
            menu.put(OPEN, MockItem.of("chest", "Open Reward Chest", ChatFormatting.GREEN, "You have already opened a chest!"));
        } else {
            menu.put(OPEN, MockItem.of("chest", "Open Reward Chest", ChatFormatting.GREEN, "Purchase this chest to receive the", "rewards above.", "", "Cost", "FREE", "", "Click to open!"), () -> {
                KUUDRA_DONE.add(tier.id());
                KUUDRA_FREE.add(tier.id());
                claim(player, "Free Chest", shown);
            });
        }
        menu.put(BACK, MockItem.of("arrow", "Go Back", ChatFormatting.GREEN), () -> kuudraRun(player, tier));
        menu.open(player);
    }

    // ---- dungeon chest ----

    /** Chests claimed at the end of the run in hand. From the first on, the others ask for a key. */
    private static int claimed = 0;

    /**
     * @param wanted  loot to put in the chest, or nothing to roll it from its table
     * @param croesus opened from a Croesus run screen, which it can go back to, instead of at the end of a run
     */
    static void chest(ServerPlayer player, LootTables.Floor floor, List<LootItem> wanted, boolean croesus) {
        open(player, floor, loot(floor, wanted.isEmpty() ? roll(floor) : wanted), croesus);
    }

    private static void open(ServerPlayer player, LootTables.Floor floor, Loot loot, boolean croesus) {
        MockMenu menu = new MockMenu(floor.chestName());
        fill(player, menu, floor, loot, croesus, false);
        menu.open(player);
    }

    /** What opening it takes. Any but the run's first chest needs a key too, and a free one then asks for just that. */
    private static List<String> cost(Loot loot, int claimed, boolean tooLow) {
        List<String> out = new ArrayList<>(List.of("Cost"));
        if (loot.cost() > 0) out.add(String.format(Locale.ROOT, "%,.0f Coins", loot.cost()));
        else if (claimed == 0) out.add("FREE");
        if (claimed > 0) out.add("Dungeon Chest Key");
        out.addAll(tooLow ? List.of("", "NOTE: Coins are withdrawn from your", "bank if you don't have enough in", "your purse.", "", "Class milestone too low!") : List.of("", "Click to open!"));
        return out;
    }

    private static Loot loot(LootTables.Floor floor, List<LootItem> loot) {
        return loot(floor, loot, true);
    }

    private static Loot loot(LootTables.Floor floor, List<LootItem> loot, boolean essence) {
        List<ItemStack> shown = new ArrayList<>();
        double base = floor.items().stream().mapToDouble(LootItem::chestCost).min().orElse(0), cost = base;
        for (LootItem it : loot) {
            shown.add(MockItem.loot(it));
            cost += it.chestCost() - base;
        }
        // The guaranteed amounts, with a few single essences on top. All 9 Undead ones, so that no run gives F6 what F5 could too.
        GuaranteedLoot.Entry sure = GuaranteedLoot.floor(floor.table());
        if (essence) {
            shown.add(MockItem.essence("Undead", sure.undead() + 9));
            shown.add(MockItem.essence("Wither", sure.wither() + RANDOM.nextInt(5)));
        }
        if (!sure.shards().isEmpty()) shown.add(MockItem.shard(sure.shards().get(RANDOM.nextInt(sure.shards().size())), 1));
        return new Loot(shown, cost);
    }

    private static void fill(ServerPlayer player, MockMenu menu, LootTables.Floor floor, Loot loot, boolean croesus, boolean rerolled) {
        menu.clear();
        if (croesus) croesusRun(floor).chests.put(floor.chestName(), loot);
        place(menu, loot.shown());
        List<String> button = new ArrayList<>(List.of("Purchase this chest to receive the", "rewards above.", ""));
        // Nobody has seen whether the button says that the milestone is too low, so here it doesn't.
        button.addAll(cost(loot, croesus ? croesusRun(floor).opened.size() : claimed, false));
        menu.put(OPEN, MockItem.of("chest", "Open Reward Chest", ChatFormatting.GREEN, button.toArray(String[]::new)), () -> {
            if (croesus ? croesusRun(floor).tooLow : tooLow) {
                Text.plain(player, "The class milestone you reached in the dungeon is too low to be qualified for rewards!", ChatFormatting.RED);
                return;
            }
            if (croesus && noKey && !croesusRun(floor).opened.isEmpty()) {
                player.closeContainer();
                Text.plain(player, "You need a Dungeon Chest Key to open another chest!", ChatFormatting.RED);
                return;
            }
            if (!croesus) claimed++;
            else if (!croesusRun(floor).opened.contains(floor.chestName())) croesusRun(floor).opened.add(floor.chestName());
            claim(player, floor.chestName(), loot.shown());
            if (!croesus) Meters.claimed(player, floor, loot.shown());
        });
        // Hypixel doesn't let you reroll the drop from your meter.
        if (!croesus && !rerolled && Meters.paidOut(player, floor, loot.shown())) {
            menu.put(REROLL, MockItem.of("feather", "Reroll Chest", ChatFormatting.GREEN, "Reroll this chest's rewards.", "",
                    "Cost", "Kismet Feather", "", "RNG Meter locked!"));
        } else reroll(player, menu, rerolled, () -> {
            if (croesus) croesusRun(floor).rerolled = true;
            fill(player, menu, floor, loot(floor, roll(floor)), croesus, true);
            if (croesus && goBack) MockMenu.later(() -> run(player, LootTables.floor(floor.id())));
        });
        if (croesus) menu.put(BACK, MockItem.of("arrow", "Go Back", ChatFormatting.GREEN), () -> run(player, LootTables.floor(floor.id())));
        else menu.put(BACK, MockItem.of("barrier", "Close", ChatFormatting.RED), player::closeContainer);
    }

    /** Each drop at its table chance, at most four. Often nothing: that is the chest you'd reroll. */
    private static List<LootItem> roll(LootTables.Floor floor) {
        List<LootItem> out = new ArrayList<>();
        for (LootItem it : floor.items()) {
            if (it.rngEligible() && out.size() < 4 && RANDOM.nextDouble() * 100 < it.baseWeight() * it.maxMult()) out.add(it);
        }
        return out;
    }

    // ---- Kuudra chest ----

    /** How many stars the next pieces of Kuudra's armor have. */
    static int stars = 0;

    static void kuudraChest(ServerPlayer player, KuudraTables.Tier tier, List<KuudraTables.SlotItem> wanted) {
        MockMenu menu = new MockMenu("Paid Chest");
        KUUDRA_DONE.remove(tier.id());
        KUUDRA_FREE.remove(tier.id());
        fillKuudra(player, menu, tier, kuudraLoot(tier, wanted.isEmpty() ? List.of(pick(tier.slot1()), pick(tier.slot2())) : wanted), false);
        menu.open(player);
    }

    /** A Paid Chest right after the fight whose Free Chest was claimed. Nothing in it says so. */
    static void paidAfterFree(ServerPlayer player) {
        KuudraTables.Tier tier = KuudraTables.tier("FIERY");
        MockMenu menu = new MockMenu("Paid Chest");
        KUUDRA_DONE.add(tier.id());
        KUUDRA_FREE.add(tier.id());
        fillKuudra(player, menu, tier, kuudraLoot(tier, List.of(pick(tier.slot1()), pick(tier.slot2()))), false);
        menu.open(player);
    }

    /** A Bedrock chest opened without a run screen first, with loot several floors have, so the floor can only be guessed. */
    static void unknownFloor(ServerPlayer player) {
        // Without the essence, whose amount would name the floor.
        LootTables.Floor floor = LootTables.floor("F7");
        MockMenu menu = new MockMenu(floor.chestName());
        fill(player, menu, floor, loot(floor, List.of(floor.item("RECOMBOBULATOR_3000")), false), false, false);
        menu.open(player);
    }

    /** A chest with loot in it under any title. */
    static void titled(ServerPlayer player, String title) {
        MockMenu menu = new MockMenu(title);
        LootTables.Floor floor = LootTables.floor("F6");
        fill(player, menu, floor, loot(floor, List.of(floor.item("RECOMBOBULATOR_3000"))), false, false);
        menu.open(player);
    }

    /** Fills the chest {@link #late} opened. */
    private static Runnable arrive = null;

    /** A Bedrock chest that opens empty. Called again, its contents arrive. */
    static void late(ServerPlayer player) {
        if (arrive != null) {
            arrive.run();
            arrive = null;
            return;
        }
        LootTables.Floor floor = LootTables.floor("F6");
        MockMenu menu = new MockMenu(floor.chestName());
        menu.empty();
        menu.open(player);
        arrive = () -> fill(player, menu, floor, loot(floor, List.of(floor.item("RECOMBOBULATOR_3000"))), false, false);
    }

    /** A player's own chest that happens to be called Obsidian, with SkyBlock items in it. */
    static void storage(ServerPlayer player) {
        MockMenu menu = new MockMenu("Obsidian");
        menu.empty();
        int slot = 0;
        for (LootItem it : LootTables.floor("F6").items()) menu.put(slot++, MockItem.loot(it));
        menu.open(player);
    }

    /** A Paid Chest that doesn't name its key and holds nothing of a certain tier. */
    static void unknownTier(ServerPlayer player) {
        MockMenu menu = new MockMenu("Paid Chest");
        fillKuudra(player, menu, KuudraTables.tier("BASIC"), kuudraLoot(KuudraTables.tier("BASIC"), List.of()), false);
        menu.put(OPEN, MockItem.of("chest", "Open Reward Chest", ChatFormatting.GREEN, "Click to open!"));
        menu.open(player);
    }

    static String keyName(KuudraTables.Tier tier) {
        return tier.id().equals("BASIC") ? "Kuudra Key" : tier.name() + " Kuudra Key";
    }

    /** The rolled drops and what every Paid Chest has. */
    private static List<ItemStack> kuudraLoot(KuudraTables.Tier tier, List<KuudraTables.SlotItem> loot) {
        List<ItemStack> shown = new ArrayList<>();
        for (KuudraTables.SlotItem it : loot) {
            if (it.tag().equals("ESSENCE_CRIMSON")) shown.add(MockItem.essence("Crimson", it.count()));
            else if (!it.tag().isEmpty()) {
                ItemStack item = MockItem.loot(it.tag(), it.name().replaceFirst("^\\d+x ", ""), it.aliases(), it.count());
                shown.add(stars > 0 && it.tag().matches("(AURORA|CRIMSON|FERVOR|HOLLOW|TERROR)_(HELMET|CHESTPLATE|LEGGINGS|BOOTS)") ? MockItem.starred(item, stars) : item);
            }
        }
        shown.add(MockItem.essence("Crimson", ESSENCE.get(tier.id())));
        shown.add(MockItem.loot("KUUDRA_TEETH", "Kuudra Teeth", List.of(), 3));
        if (tier.id().equals("INFERNAL")) shown.add(MockItem.shard("SHARD_KRAKEN", 1 + RANDOM.nextInt(2)));
        return shown;
    }

    private static void fillKuudra(ServerPlayer player, MockMenu menu, KuudraTables.Tier tier, List<ItemStack> shown, boolean rerolled) {
        menu.clear();
        KUUDRA_LOOT.put(tier.id(), shown);
        place(menu, shown);
        menu.put(OPEN, MockItem.of("chest", "Open Reward Chest", ChatFormatting.GREEN, "Purchase this chest to receive the", "rewards above.",
                "", "Cost", keyName(tier), "", "Click to open!"), () -> {
            if (KUUDRA_FREE.contains(tier.id())) {
                Text.plain(player, "You've already opened another chest for this run!", ChatFormatting.RED);
                return;
            }
            if (!Kismets.takeKuudraKey(player, tier) && kuudraKeys) {
                Text.plain(player, "You need a " + keyName(tier) + " to open this chest!", ChatFormatting.RED);
                return;
            }
            KUUDRA_DONE.add(tier.id());
            claim(player, "Paid Chest", shown);
        });
        reroll(player, menu, rerolled, () -> {
            fillKuudra(player, menu, tier, kuudraLoot(tier, List.of(pick(tier.slot1()), pick(tier.slot2()))), true);
            if (goBack) MockMenu.later(() -> kuudraRun(player, tier));
        });
        // As in Lokaa's screenshot, where it stands beside the feather without a wheel in the inventory too. That it has a wheel's id is from SkyHanni.
        List<String> lore = new ArrayList<>(List.of("Consume a Wheel of Fate to reroll", "the Shards in this chest to a higher", "rarity one, if possible.", "",
                "You may only use a wheel once per", "Kuudra chest.", ""));
        lore.add(noWheel ? "No Wheel of Fate in inventory." : "Click to reroll!");
        menu.put(WHEEL, MockItem.withId(MockItem.of("player_head", "Reroll Shard", ChatFormatting.GREEN, lore.toArray(String[]::new)), "WHEEL_OF_FATE"), () -> {
            if (noWheel) {
                Text.plain(player, "You don't have any Wheel of Fate in your inventory!", ChatFormatting.RED);
                return;
            }
            List<ItemStack> better = new ArrayList<>(shown);
            better.replaceAll(s -> s.getHoverName().getString().equals("Kraken Shard") ? MockItem.shard("SHARD_TAURUS", 1) : s);
            fillKuudra(player, menu, tier, better, rerolled);
        });
        menu.put(BACK, MockItem.of("arrow", "Go Back", ChatFormatting.GREEN), () -> kuudraRun(player, tier));
    }

    /** The Barbarian Emissary's keys, at the prices of a player with 12,000 reputation and a Seal of the Family. */
    static void emissary(ServerPlayer player) {
        MockMenu menu = new MockMenu("Barbarian Emissary");
        int slot = 11;
        for (KuudraTables.Tier t : KuudraTables.all().values()) {
            menu.put(slot++, MockItem.of("tripwire_hook", (t.id().equals("BASIC") ? "" : t.name() + " ") + "Kuudra Key", ChatFormatting.GOLD,
                    "Used to unlock the reward chest in", "the " + t.name() + " Tier of the Kuudra fight.", "", "Cost",
                    String.format(Locale.ROOT, "%,.0f Coins", t.key().coins() * 0.8 * 0.97),
                    "Enchanted Red Sand x" + t.key().material(), "Nether Star x2", "", "Click to trade!"));
        }
        menu.open(player);
    }

    private static KuudraTables.SlotItem pick(List<KuudraTables.SlotItem> slot) {
        double total = slot.stream().mapToDouble(KuudraTables.SlotItem::chance).sum();
        double at = RANDOM.nextDouble() * total;
        for (KuudraTables.SlotItem it : slot) {
            at -= it.chance();
            if (at < 0) return it;
        }
        return slot.get(slot.size() - 1);
    }

    // ---- shared ----

    /** Centred in the second row, with a gap in the middle for an even number, as Hypixel does. */
    private static void place(MockMenu menu, List<ItemStack> shown) {
        int n = Math.min(shown.size(), 7), half = n / 2;
        for (int i = 0; i < n; i++) menu.put(13 - half + i + (n % 2 == 0 && i >= half ? 1 : 0), shown.get(i));
    }

    /** A reroll at Croesus goes back to the run's menu, as on Hypixel, instead of showing the new loot in the open chest. */
    static boolean goBack = false;
    /** The player has no Dungeon Chest Key. */
    static boolean noKey = false;
    /** A Paid Chest is only opened with its Kuudra Key in the inventory. It takes one that is there either way. */
    static boolean kuudraKeys = false;

    /** The player has no Kismet Feather, so a click on a reroll is refused. */
    static boolean noKismet = false;
    /** Whether the player has no Wheel of Fate. */
    static boolean noWheel = false;

    /** The button of a rerolled chest doesn't say so, in case Hypixel words it in a way the mod can't read. */
    static boolean quiet = false;

    private static void reroll(ServerPlayer player, MockMenu menu, boolean rerolled, Runnable action) {
        if (rerolled && !quiet) {
            menu.put(REROLL, MockItem.of("feather", "Reroll Chest", ChatFormatting.RED, "You already rerolled a chest!"));
            return;
        }
        menu.put(REROLL, MockItem.of("feather", "Reroll Chest", ChatFormatting.GREEN, "Reroll this chest's rewards.", "",
                "Cost", "Kismet Feather", "", "Click to reroll!"), () -> {
            if (noKismet) {
                Text.plain(player, "You need a Kismet Feather to reroll this chest.", ChatFormatting.RED);
                return;
            }
            action.run();
            Text.plain(player, "You used a Kismet Feather!", ChatFormatting.GREEN);
            Text.kit(player, "Rerolled. No Kismet Feather needed here.");
        });
    }

    /** Opens the chest {@link #claim} emptied last. */
    private static Runnable again = null;

    /** The chest bought last, as it looks when you open it again. */
    static void reopen(ServerPlayer player) {
        if (again == null) Text.kit(player, "Open a chest's rewards first.");
        else again.run();
    }

    /** What a High Class Archfiend Helmet says of each item of a chest you buy, or null without one. */
    static String helmet = null;

    private static void claim(ServerPlayer player, String title, List<ItemStack> shown) {
        player.closeContainer();
        again = () -> {
            MockMenu menu = new MockMenu(title);
            place(menu, shown);
            menu.put(OPEN, MockItem.of("chest", "Open Reward Chest", ChatFormatting.GREEN, "Already opened!"));
            menu.put(BACK, MockItem.of("barrier", "Close", ChatFormatting.RED), player::closeContainer);
            menu.open(player);
        };
        // The line the profit tracker counts a chest by: "  BEDROCK CHEST REWARDS".
        String name = title.toUpperCase(Locale.ROOT).replace(" CHEST", "");
        Text.plain(player, "  " + name + " CHEST REWARDS", ChatFormatting.GOLD);
        for (ItemStack s : shown) {
            Text.plain(player, "    " + s.getHoverName().getString() + (s.getCount() > 1 ? " x" + s.getCount() : ""), ChatFormatting.GRAY);
        }
        // Essence isn't among what it doubles, and a shard's line has no amount.
        if (helmet != null) for (ItemStack s : shown) {
            String item = MockItem.loreName(s).replaceAll(" x\\d+$", "");
            if (!item.endsWith(" Essence")) Text.plain(player, helmet + " a " + item + "!", ChatFormatting.YELLOW);
        }
    }
}
