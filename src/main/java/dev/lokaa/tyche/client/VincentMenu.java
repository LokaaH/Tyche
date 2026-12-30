package dev.lokaa.tyche.client;

import dev.lokaa.tyche.core.Every;
import dev.lokaa.tyche.core.VincentDyes;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;

/** Reads this SkyBlock year's dyes whenever the player has Vincent's menu open. It says nothing and shows nothing there. */
final class VincentMenu {

    private static final long READ_EVERY_MS = 250;
    private static long lastRead = 0;

    private VincentMenu() {}

    /** Called on every frame, because the items come a moment after the menu and the player can turn its pages. */
    static void look(AbstractContainerScreen<?> screen) {
        long now = System.currentTimeMillis();
        if (!Every.due(now, lastRead, READ_EVERY_MS)) return;
        lastRead = now;
        VincentDyes seen = VincentDyes.read(BoostGuide.items(screen)), known = KismetClient.settings().vincent;
        if (seen == null) return;
        boolean worked = !known.outdated();
        if (!known.take(seen)) return;
        if (worked && known.outdated()) KismetClient.LOG.warn("Vincent's dyes can't be worked out any more, so they only count when /dyes shows them");
        KismetClient.saveSettings();
        Overlay.invalidate();
    }
}
