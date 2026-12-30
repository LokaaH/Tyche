package dev.lokaa.tyche.testkit;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;

import java.util.Locale;

/** Kismet Feathers in the inventory, in the Dungeon Sack's menu, and in the chat line about sacks. */
final class Kismets {

    private Kismets() {}

    /** Empties the whole inventory and puts this many in it. */
    static void inventory(ServerPlayer player, int amount) {
        player.getInventory().clearContent();
        for (int left = amount; left > 0; left -= 64) {
            ItemStack stack = MockItem.withId(MockItem.of("feather", "Kismet Feather", ChatFormatting.BLUE), "KISMET_FEATHER");
            stack.setCount(Math.min(64, left));
            player.getInventory().add(stack);
        }
        player.inventoryMenu.broadcastChanges();
    }

    /** The sack's menu as the wiki shows it. */
    static void sack(ServerPlayer player, int stored) {
        MockMenu menu = new MockMenu("Dungeon Sack", 5);
        menu.put(15, MockItem.of("feather", "Dungeon Chest Key", ChatFormatting.GREEN, "Dungeon Sack", "", "Stored: 9/20k", "", "Click to pickup!"));
        menu.put(22, MockItem.of("feather", "Kismet Feather", ChatFormatting.GREEN, "Dungeon Sack", "", String.format(Locale.ROOT, "Stored: %,d/20k", stored),
                "", stored == 0 ? "Empty sack!" : "Click to pickup!"));
        menu.put(40, MockItem.of("barrier", "Close", ChatFormatting.RED), player::closeContainer);
        menu.open(player);
    }

    /** "[Sacks] +2 items. (Last 30s.)", whose parts all show the items when hovered. */
    static void chat(ServerPlayer player, int change) {
        String amount = (change < 0 ? "" : "+") + change;
        Component items = Component.literal((change < 0 ? "Removed" : "Added") + " items:\n  " + amount + " Kismet Feather (Dungeon Sack)\n\nThis message can be disabled in the settings.");
        player.sendSystemMessage(Component.literal("[Sacks] ").withStyle(ChatFormatting.GOLD)
                .append(Component.literal(amount).withStyle(s -> s.withColor(change < 0 ? ChatFormatting.RED : ChatFormatting.GREEN).withHoverEvent(new HoverEvent.ShowText(items))))
                .append(Component.literal(" items").withStyle(s -> s.withColor(ChatFormatting.YELLOW).withHoverEvent(new HoverEvent.ShowText(items))))
                .append(Component.literal(". (Last 30s.)").withStyle(ChatFormatting.DARK_GRAY)));
    }
}
