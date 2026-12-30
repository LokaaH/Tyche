package dev.lokaa.tyche.client;

import dev.lokaa.tyche.core.BoostReader;
import dev.lokaa.tyche.core.Every;
import dev.lokaa.tyche.core.Settings;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

/**
 * Reads the player's Bazaar tax wherever the Bazaar shows an item: its "Sell Instantly" button names the current one. The upgrade in
 * the Community Shop only says it to who opens that, and in words that aren't known for the last level.
 */
final class BazaarTax {

    private BazaarTax() {}

    private static final long LOOK_EVERY_MS = 250;
    private static final String BUTTON = "Sell Instantly";

    private static long lookedAt = 0;
    /** Whether the open menu said it already. */
    private static boolean read = false;

    /** Hooks up a menu that was just opened. */
    static void opened(AbstractContainerScreen<?> screen) {
        read = false;
        lookedAt = 0;
        ScreenEvents.afterTick(screen).register(s -> {
            long now = System.currentTimeMillis();
            if (read || !Every.due(now, lookedAt, LOOK_EVERY_MS)) return;
            lookedAt = now;
            for (Slot slot : BoostGuide.menuSlots(screen)) {
                ItemStack stack = slot.getItem();
                if (BoostGuide.name(stack).equals(BUTTON)) level(BoostReader.flipperByTax(ChestScanner.lore(stack).stream().map(BoostReader::plain).toList()));
            }
        });
    }

    private static void level(Integer level) {
        if (level == null) return;
        read = true;
        Settings s = KismetClient.settings();
        if (level.equals(s.boosts.bazaarFlipper)) return;
        double before = s.boosts.bazaarTaxPct();
        s.boosts.bazaarFlipper = level;
        // A tax that was typed by hand stays.
        s.followBazaarFlipper(before, false);
        KismetClient.saveSettings();
    }
}
