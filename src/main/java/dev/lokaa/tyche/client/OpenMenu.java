package dev.lokaa.tyche.client;

import dev.lokaa.tyche.core.CroesusEntry;
import dev.lokaa.tyche.core.Every;
import dev.lokaa.tyche.core.Settings;
import dev.lokaa.tyche.core.TrackerText;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.inventory.ChestMenu;

/** Which of Croesus's or Vesuvius's menus or of the reward chests is open, for what is drawn beside them. */
enum OpenMenu {
    /** Croesus's list of runs, which has Kuudra's too. */
    CROESUS,
    /** The chests of a dungeon run. */
    DUNGEON_LIST,
    /** Vesuvius's list, which has only Kuudra's runs, or the chests of such a run. */
    KUUDRA_LIST,
    DUNGEON_CHEST, KUUDRA_CHEST,
    /** Any other menu, or none. */
    OTHER;

    private static final long REFRESH_MS = 250;
    /** The title read last, and what that says, or {@link #OTHER}. The menu is asked for several times a frame. */
    private static Component title = null;
    private static OpenMenu named = OTHER;
    /** A menu whose items showed that it is a Kuudra run. */
    private static Screen kuudraRun = null;
    /** When an unknown menu's items were last asked whether it is a Kuudra run. */
    private static long askedAt = 0;

    /** A menu was opened, so what is known of the last one says nothing. */
    static void opened() {
        title = null;
        kuudraRun = null;
        askedAt = 0;
    }

    static OpenMenu of(Screen screen) {
        if (!(screen instanceof AbstractContainerScreen<?> menu) || !(menu.getMenu() instanceof ChestMenu)) return OTHER;
        if (screen.getTitle() != title) {
            title = screen.getTitle();
            named = byTitle(title.getString());
        }
        return switch (named) {
            // Anyone can name a chest "Paid", so its button has to be seen too.
            case DUNGEON_CHEST, KUUDRA_CHEST -> TrackerWatcher.isRewardChest(screen) ? named : OTHER;
            case CROESUS, DUNGEON_LIST, KUUDRA_LIST -> named;
            case OTHER -> screen == kuudraRun || isKuudraRun(menu) ? KUUDRA_LIST : OTHER;
        };
    }

    /** Whose chests it is about, or null where it is about both or neither. */
    Settings.TrackerGame game() {
        return switch (this) {
            case DUNGEON_LIST, DUNGEON_CHEST -> Settings.TrackerGame.DUNGEONS;
            case KUUDRA_LIST, KUUDRA_CHEST -> Settings.TrackerGame.KUUDRA;
            case CROESUS, OTHER -> null;
        };
    }

    private static OpenMenu byTitle(String title) {
        if (TrackerText.isKuudraChest(title)) return KUUDRA_CHEST;
        if (TrackerText.chest(title) != null) return DUNGEON_CHEST;
        if (TrackerText.isCroesus(title)) return CroesusEntry.isKuudraOnly(title) ? KUUDRA_LIST : CROESUS;
        if (TrackerText.isCroesusRun(title)) return DUNGEON_LIST;
        return TrackerText.kuudraRun(title) != null ? KUUDRA_LIST : OTHER;
    }

    /** Should its title be another, its items tell. They can arrive late, so they are looked at a few times a second. */
    private static boolean isKuudraRun(AbstractContainerScreen<?> menu) {
        long now = System.currentTimeMillis();
        if (!Every.due(now, askedAt, REFRESH_MS)) return false;
        askedAt = now;
        if (!CroesusScreen.isKuudraRun(menu)) return false;
        kuudraRun = menu;
        return true;
    }
}
