package dev.lokaa.tyche.client;

import dev.lokaa.tyche.client.mixin.CustomDataAccessor;
import dev.lokaa.tyche.core.BoostReader;
import dev.lokaa.tyche.core.ChestDetector;
import dev.lokaa.tyche.core.ChestReading;
import dev.lokaa.tyche.core.DropBoosts;
import dev.lokaa.tyche.core.Every;
import dev.lokaa.tyche.core.KuudraKey;
import dev.lokaa.tyche.core.KuudraTables;
import dev.lokaa.tyche.core.OpenCost;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.component.ItemLore;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Reads the items of an open reward chest screen. It only looks at the items the server sent;
 * it never clicks a slot or sends anything to the server.
 */
public final class ChestScanner {

    private ChestScanner() {}

    /** Rows of the chest part of the screen, so the layout code knows its height. */
    public static int rows(AbstractContainerScreen<?> screen) {
        AbstractContainerMenu menu = screen.getMenu();
        if (menu instanceof ChestMenu cm) return cm.getRowCount();
        return Math.max(1, Math.min(6, (menu.slots.size() - 36) / 9));
    }

    /** How many slots, from the first, belong to the chest and not to the player. */
    static int top(AbstractContainerScreen<?> screen) {
        return Math.min(rows(screen) * 9, screen.getMenu().slots.size());
    }

    /** Those slots. */
    static List<Slot> slots(AbstractContainerScreen<?> screen) {
        return screen.getMenu().slots.subList(0, top(screen));
    }

    /** Where a chest's menu starts on the screen. */
    static int menuLeft(AbstractContainerScreen<?> screen) {
        return (screen.width - 176) / 2;
    }

    /** The same for its upper edge. */
    static int menuTop(AbstractContainerScreen<?> screen) {
        return (screen.height - (114 + rows(screen) * 18)) / 2;
    }

    private static String name(ItemStack stack) {
        return ChestDetector.plain(stack.getHoverName().getString());
    }

    /** What this menu is, going by its title and items at this moment. */
    static ChestDetector.Result detect(AbstractContainerScreen<?> screen) {
        Look look = look(screen);
        long now = System.currentTimeMillis();
        // Looked at again now and then even so, in case another mod changed an item in its place.
        if (look.found == null || Every.due(now, look.foundAt, RECHECK_MS)) {
            look.found = detectNow(screen);
            look.foundAt = now;
            look.chest = null; // so that its loot is read again too
        }
        return look.found;
    }

    private static ChestDetector.Result detectNow(AbstractContainerScreen<?> screen) {
        List<String> names = new ArrayList<>();
        ItemStack open = null;
        for (Slot slot : slots(screen)) {
            if (slot.getItem().isEmpty()) continue;
            String name = name(slot.getItem());
            names.add(name);
            if (ChestDetector.isOpenButton(name)) open = slot.getItem();
        }
        ItemStack button = open;
        return ChestDetector.detect(screen.getTitle().getString(), names, () -> button == null ? List.of() : lore(button));
    }

    /** Every item with a name in the chest part of the menu, for /tyche debug. */
    static List<ChestReading.ChestItem> namedItems(AbstractContainerScreen<?> screen) {
        List<ChestReading.ChestItem> out = new ArrayList<>();
        for (Slot slot : slots(screen)) {
            ItemStack stack = slot.getItem();
            String name = stack.isEmpty() ? "" : name(stack);
            if (!name.isEmpty()) out.add(new ChestReading.ChestItem(skyblockId(stack), name, List.of(), stack.getCount()));
        }
        return out;
    }

    /** What was made of a menu, and the title and items it had then. */
    private static final class Look {
        final String title;
        final ItemStack[] stacks;
        final int[] counts;
        ChestDetector.Result found = null;
        long foundAt = 0;
        String chest = null;
        ChestReading reading = null;
        /** Whether it is a Kuudra run's menu, or null until somebody asks. */
        Boolean kuudraRun = null;
        long askedAt = 0;

        Look(String title, List<Slot> slots) {
            this.title = title;
            stacks = new ItemStack[slots.size()];
            counts = new int[stacks.length];
            for (int i = 0; i < stacks.length; i++) {
                stacks[i] = slots.get(i).getItem();
                counts[i] = stacks[i].getCount();
            }
        }

        /** Whether these are the very same stacks, not only equal ones: a server that changes a slot puts another stack there. */
        boolean still(String title, List<Slot> slots) {
            if (!this.title.equals(title) || slots.size() != stacks.length) return false;
            for (int i = 0; i < stacks.length; i++) {
                ItemStack stack = slots.get(i).getItem();
                if (stack != stacks[i] || stack.getCount() != counts[i]) return false;
            }
            return true;
        }
    }

    private static final long RECHECK_MS = 1000;
    private static Look last = null;

    /**
     * The panel, the tracker and the Kismet count all look several times a second and share what was read, which lasts until the title or
     * anything in the chest changes.
     */
    private static Look look(AbstractContainerScreen<?> screen) {
        String title = screen.getTitle().getString();
        List<Slot> slots = slots(screen);
        if (last == null || !last.still(title, slots)) last = new Look(title, slots);
        return last;
    }

    /** Whether this is the menu of a Kuudra run. The panel and the tracker each ask that of every chest menu, a few times a second. */
    static boolean isKuudraRun(AbstractContainerScreen<?> screen) {
        Look look = look(screen);
        long now = System.currentTimeMillis();
        if (look.kuudraRun == null || Every.due(now, look.askedAt, RECHECK_MS)) {
            look.kuudraRun = CroesusScreen.looksLikeKuudraRun(screen);
            look.askedAt = now;
        }
        return look.kuudraRun;
    }

    /**
     * What the chest holds now.
     *
     * @param chest which chest {@link #detect} found this to be
     */
    public static ChestReading read(AbstractContainerScreen<?> screen, String chest) {
        Look look = look(screen);
        if (!chest.equals(look.chest)) {
            look.reading = readNow(screen, chest);
            look.chest = chest;
        }
        return look.reading;
    }

    private static ChestReading readNow(AbstractContainerScreen<?> screen, String chest) {
        String title = ChestDetector.plain(screen.getTitle().getString());
        AbstractContainerMenu menu = screen.getMenu();
        int top = top(screen);
        List<ChestReading.ChestItem> loot = new ArrayList<>();
        List<String> openLore = List.of();
        Double cost = null;
        boolean key = false, reroll = false, rerolled = false, locked = false, opened = false, tooLow = false;

        for (int i = 0; i < top; i++) {
            Slot slot = menu.slots.get(i);
            ItemStack stack = slot.getItem();
            if (stack == null || stack.isEmpty()) continue;
            String name = name(stack);
            if (name.isEmpty()) continue; // filler glass panes
            List<String> lore = lore(stack).stream().map(ChestDetector::plain).toList();
            String lower = name.toLowerCase(Locale.ROOT);

            if (ChestDetector.isOpenButton(name)) {
                openLore = lore;
                OpenCost says = OpenCost.read(lore);
                cost = says.coins();
                key = says.key();
                opened = says.opened();
                tooLow = says.tooLow();
                continue;
            }
            if (ChestDetector.isShardReroll(name)) continue;
            String id = skyblockId(stack);
            if (isReroll(lower, lore, id)) {
                reroll = true;
                for (String l : lore) {
                    String ll = l.toLowerCase(Locale.ROOT);
                    if (ll.contains("already rerolled") || ll.contains("already been rerolled")) rerolled = true;
                    if (ll.contains("rng meter locked")) locked = true;
                }
                continue;
            }
            if (lower.equals("go back") || lower.equals("close") || lower.equalsIgnoreCase(title)) continue;

            ChestReading.ChestItem item = new ChestReading.ChestItem(id, name, lore, stack.getCount());
            int stars = stars(stack);
            loot.add(stars > item.stars() ? new ChestReading.ChestItem(id, name, lore, stack.getCount(), stars) : item);
        }
        return new ChestReading(chest, loot, cost, key, reroll, rerolled, opened, openLore, locked, tooLow);
    }

    /** Loot has a SkyBlock id and is never the button, whatever its name or lore says. */
    private static boolean isReroll(String lowerName, List<String> lore, String id) {
        if (id != null && !id.equals("KISMET_FEATHER")) return false;
        return lowerName.contains("reroll") || lore.stream().anyMatch(l -> l.toLowerCase(Locale.ROOT).contains("kismet feather"));
    }

    /** Whether this slot of a chest screen holds the button that rerolls the chest. */
    static boolean isRerollSlot(AbstractContainerScreen<?> screen, int slot) {
        if (slot < 0 || slot >= top(screen)) return false;
        ItemStack stack = screen.getMenu().slots.get(slot).getItem();
        if (stack.isEmpty()) return false;
        String name = name(stack).toLowerCase(Locale.ROOT);
        return !ChestDetector.isOpenButton(name) && !ChestDetector.isShardReroll(name) && isReroll(name, lore(stack), skyblockId(stack));
    }

    /** Whether this slot of a chest screen holds the button that rerolls its Attribute Shard with a Wheel of Fate. */
    static boolean isShardRerollSlot(AbstractContainerScreen<?> screen, int slot) {
        return slot >= 0 && slot < top(screen) && ChestDetector.isShardReroll(name(screen.getMenu().slots.get(slot).getItem()));
    }

    /** @param mage whether the player is with the Mages, or null when that wasn't seen */
    static void setMage(Boolean mage) {
        DropBoosts boosts = TycheClient.settings().boosts;
        if (mage == null || mage.equals(boosts.mage)) return;
        boosts.mage = mage;
        TycheClient.saveSettings();
    }

    /** The slot of a chest screen with that button, or null. */
    static Slot rerollSlot(AbstractContainerScreen<?> screen) {
        for (int i = top(screen) - 1; i >= 0; i--) if (isRerollSlot(screen, i)) return screen.getMenu().slots.get(i);
        return null;
    }

    /** Remembers what the Emissary asks for Kuudra Keys, if this menu is that shop. */
    static void readKeyShop(AbstractContainerScreen<?> screen) {
        boolean changed = false;
        for (Slot slot : slots(screen)) {
            ItemStack stack = slot.getItem();
            if (stack.isEmpty() || stack.getCount() != 1) continue;
            KuudraTables.Tier tier = KuudraKey.tier(name(stack));
            if (tier == null) continue;
            List<String> lore = lore(stack).stream().map(ChestDetector::plain).toList();
            Double coins = tier.key().shopCoins(lore);
            if (coins != null) setMage(KuudraKey.mageShop(lore));
            if (coins != null && !coins.equals(TycheClient.settings().kuudraShopCoins.put(tier.id(), coins))) changed = true;
        }
        if (changed) TycheClient.saveSettings();
    }

    /** Remembers the player's level of Cooled Forges, if this menu is the Essence Shop that sells it. */
    static void readForges(AbstractContainerScreen<?> screen) {
        if (!BoostReader.sellsPerks(screen.getTitle().getString())) return;
        Integer level = BoostReader.forges(BoostGuide.items(screen));
        DropBoosts boosts = TycheClient.settings().boosts;
        if (level == null || level.equals(boosts.cooledForges)) return;
        boosts.cooledForges = level;
        TycheClient.saveSettings();
    }

    static List<String> lore(ItemStack stack) {
        List<String> out = new ArrayList<>();
        ItemLore lore = stack.get(DataComponents.LORE);
        if (lore == null) return out;
        for (Component c : lore.lines()) out.add(c.getString());
        return out;
    }

    /** How often the item was upgraded with essence, by its custom data, or 0. */
    private static int stars(ItemStack stack) {
        CompoundTag tag = data(stack);
        return tag == null ? 0 : tag.getIntOr("upgrade_level", 0);
    }

    /** The item's custom data to read from, or null. It is the item's own, because the copy that the game hands out has everything in it. */
    private static CompoundTag data(ItemStack stack) {
        CustomData data = stack.get(DataComponents.CUSTOM_DATA);
        return data == null ? null : ((CustomDataAccessor) (Object) data).tyche$tag();
    }

    /** SkyBlock id from the item's custom data; enchanted books become ENCHANTMENT_NAME_LEVEL. */
    static String skyblockId(ItemStack stack) {
        CompoundTag tag = data(stack);
        if (tag == null) return null;
        String id = tag.getStringOr("id", "");
        if (id.isEmpty()) return null;
        if (id.equals("ENCHANTED_BOOK")) {
            CompoundTag ench = tag.getCompoundOrEmpty("enchantments");
            if (ench.size() == 1) {
                String k = ench.keySet().iterator().next();
                return "ENCHANTMENT_" + k.toUpperCase(Locale.ROOT) + "_" + ench.getIntOr(k, 0);
            }
        }
        return id;
    }
}
