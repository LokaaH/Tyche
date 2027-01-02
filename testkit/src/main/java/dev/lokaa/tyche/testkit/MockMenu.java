package dev.lokaa.tyche.testkit;

import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** A chest menu of buttons, six rows unless it says otherwise, the way Hypixel builds its menus. Nothing can be taken out of it. */
final class MockMenu {

    private final String title;
    private final int rows;
    private final SimpleContainer items;
    private final Map<Integer, Runnable> clicks = new HashMap<>();

    /** Ticks until a click does something, as over a slow connection, and the clicks that still wait. */
    static int lag = 0;
    private record Late(int[] ticks, Runnable action) {}
    private static final List<Late> LATE = new ArrayList<>();
    /** Every click that arrived, for the tests: the menu's title and the item. */
    static final List<String> CLICKED = Collections.synchronizedList(new ArrayList<>());
    /** The server's tick at which each of them did. */
    static final List<Integer> CLICKED_AT = Collections.synchronizedList(new ArrayList<>());
    private static int ticks = 0;
    /** Ticks between two items of Croesus's or Vesuvius's list when it opens, which then come one by one. 0 when it has them all at once. */
    static int gap = 0;
    /** How many ticks a second the server seems to have, by the pings that {@link Boosts} sends at the end of each. */
    static int tps = 20;

    /** Runs what is due. A menu that the player has closed since still answers, as a server would. */
    static void tick() {
        ticks++;
        for (Late l : List.copyOf(LATE)) {
            if (--l.ticks()[0] > 0) continue;
            LATE.remove(l);
            l.action().run();
        }
    }

    /** Right now, or a lag after what the server says now, such as in the chat. */
    static void later(Runnable action) {
        if (lag > 0) LATE.add(new Late(new int[]{lag}, action));
        else action.run();
    }

    /** Something the player has to wait for whatever the lag is, such as a boss that dies. */
    static void after(int ticks, Runnable action) {
        LATE.add(new Late(new int[]{ticks}, action));
    }

    MockMenu(String title) {
        this(title, 6);
    }

    /** @param rows 4 to 6 */
    MockMenu(String title, int rows) {
        this.title = title;
        this.rows = rows;
        items = new SimpleContainer(rows * 9);
        clear();
    }

    /** Back to an empty menu, to fill an open one again in place. */
    void clear() {
        clicks.clear();
        for (int i = 0; i < rows * 9; i++) items.setItem(i, MockItem.filler());
    }

    /** Takes the filler out of the seven slots in the middle of every row but the first and the last. Hypixel has lists in there, and nothing after their end. */
    MockMenu hollow() {
        for (int i = 9; i < (rows - 1) * 9; i++) if (inside(i)) items.setItem(i, ItemStack.EMPTY);
        return this;
    }

    private static boolean inside(int slot) {
        return slot % 9 > 0 && slot % 9 < 8;
    }

    /** Nothing at all in it, not even filler. */
    void empty() {
        clicks.clear();
        items.clearContent();
    }

    MockMenu put(int slot, ItemStack stack) {
        return put(slot, stack, null);
    }

    MockMenu put(int slot, ItemStack stack, Runnable onClick) {
        items.setItem(slot, stack);
        if (onClick == null) clicks.remove(slot);
        else clicks.put(slot, onClick);
        return this;
    }

    /** Opens it as {@link #gap} says. The last row with its buttons comes first, so that a page has them before all of its runs are there. */
    void arrive(ServerPlayer player) {
        int last = (rows - 1) * 9;
        List<Integer> order = new ArrayList<>();
        boolean hollow = false;
        for (int i = 0; gap > 0 && i < rows * 9; i++) {
            if (items.getItem(i).isEmpty()) hollow = true;
            else if (!items.getItem(i).getHoverName().getString().isBlank()) order.add(i);
        }
        order.sort(Comparator.comparing(slot -> slot < last));
        int wait = 0;
        for (int slot : order) {
            ItemStack stack = items.getItem(slot);
            items.setItem(slot, hollow && slot >= 9 && slot < last && inside(slot) ? ItemStack.EMPTY : MockItem.filler());
            after(wait += gap, () -> items.setItem(slot, stack));
        }
        open(player);
    }

    void open(ServerPlayer player) {
        player.openMenu(new SimpleMenuProvider((id, inventory, p) -> new Buttons(id, inventory), Component.literal(title)));
    }

    private final class Buttons extends ChestMenu {

        Buttons(int id, Inventory inventory) {
            // The client lays out its slots by this. With the wrong size it puts the inventory's items into the wrong slots.
            super(rows == 4 ? MenuType.GENERIC_9x4 : rows == 5 ? MenuType.GENERIC_9x5 : MenuType.GENERIC_9x6, id, inventory, items, rows);
        }

        @Override
        public void clicked(int slot, int button, ContainerInput input, Player player) {
            Runnable action = clicks.get(slot);
            if (slot >= 0 && slot < rows * 9) {
                CLICKED.add(title + ": " + items.getItem(slot).getHoverName().getString());
                CLICKED_AT.add(ticks);
            }
            if (action != null) later(action);
            // The client has already moved the item on its side, so put everything back.
            sendAllDataToRemote();
        }

        @Override
        public ItemStack quickMoveStack(Player player, int slot) {
            return ItemStack.EMPTY;
        }
    }
}
