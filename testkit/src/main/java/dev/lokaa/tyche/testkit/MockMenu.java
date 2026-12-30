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

import java.util.HashMap;
import java.util.Map;

/** A chest menu of buttons, six rows unless it says otherwise, the way Hypixel builds its menus. Nothing can be taken out of it. */
final class MockMenu {

    private final String title;
    private final int rows;
    private final SimpleContainer items;
    private final Map<Integer, Runnable> clicks = new HashMap<>();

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
            if (action != null) action.run();
            // The client has already moved the item on its side, so put everything back.
            sendAllDataToRemote();
        }

        @Override
        public ItemStack quickMoveStack(Player player, int slot) {
            return ItemStack.EMPTY;
        }
    }
}
