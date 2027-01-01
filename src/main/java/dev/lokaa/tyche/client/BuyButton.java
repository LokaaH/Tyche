package dev.lokaa.tyche.client;

import dev.lokaa.tyche.core.MissingItem;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents;
import net.fabricmc.fabric.api.event.Event;
import net.minecraft.resources.Identifier;

/**
 * Under Hypixel's line that you lack the Dungeon Chest Key or the Kismet Feather for a chest, a button that opens the Bazaar for one. It comes once
 * for each time Hypixel says so, and buying is left to the player.
 */
final class BuyButton {

    /** What Hypixel just said is missing, until the button is in the chat, or null. */
    private static MissingItem missing = null;

    private BuyButton() {}

    static void init() {
        // Before other mods' listeners, some of which hide these lines.
        Identifier early = Identifier.fromNamespaceAndPath(TycheClient.MOD_ID, "missing");
        ClientReceiveMessageEvents.ALLOW_GAME.addPhaseOrdering(early, Event.DEFAULT_PHASE);
        ClientReceiveMessageEvents.ALLOW_GAME.register(early, (message, overlay) -> {
            MissingItem item = overlay ? null : MissingItem.in(message.getString());
            if (item != null) missing = item;
            return true;
        });
        // Hypixel's line isn't in the chat yet when the listener hears it, and the button belongs below it.
        ClientTickEvents.END_CLIENT_TICK.register(mc -> {
            if (missing == null) return;
            MissingItem item = missing;
            missing = null;
            Chat.line("Need a ").bright(item.itemName).text("? ").button("Buy one at the Bazaar", item.bazaar(), "Open the Bazaar for a " + item.itemName + ". You buy it there yourself.").send();
        });
    }
}
