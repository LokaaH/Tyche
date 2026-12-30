package dev.lokaa.tyche.client;

import dev.lokaa.tyche.client.mixin.ContainerScreenAccessor;
import dev.lokaa.tyche.core.TrackerSpot;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.event.Event;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.recipebook.RecipeBookComponent;
import net.minecraft.resources.Identifier;

/**
 * Draws the tracker and the unclaimed chests between the darkened world and the open menu, so that the menu and whatever other
 * mods add to it, such as a search field, lie on top of them. Only what is being dragged is on top of everything.
 */
public final class BehindMenu {

    private BehindMenu() {}

    /** Whether they were drawn since the last frame. */
    private static boolean drawn = false;

    static void init() {
        Identifier last = Identifier.fromNamespaceAndPath(KismetClient.MOD_ID, "dragged");
        ScreenEvents.AFTER_INIT.register((client, screen, width, height) -> {
            if (!(screen instanceof AbstractContainerScreen<?> menu)) return;
            ScreenEvents.afterBackground(screen).register((s, g, mouseX, mouseY, delta) -> {
                // Another mod can leave out the darkened world. Then this is the first chance, behind the items and buttons.
                if (!drawn) draw(menu, g, mouseX, mouseY);
                drawn = false;
            });
            ScreenEvents.afterForeground(screen).addPhaseOrdering(Event.DEFAULT_PHASE, last);
            ScreenEvents.afterForeground(screen).register(last, (s, g, mouseX, mouseY, delta) -> {
                TrackerHud.drawWith(menu, g, mouseX, mouseY, true);
                UnclaimedWidget.drawWith(menu, g, mouseX, mouseY, true);
            });
        });
    }

    public static void draw(AbstractContainerScreen<?> screen, GuiGraphicsExtractor g, int mouseX, int mouseY) {
        drawn = true;
        TrackerHud.drawWith(screen, g, mouseX, mouseY, false);
        UnclaimedWidget.drawWith(screen, g, mouseX, mouseY, false);
    }

    /** Where the menu is, with the recipe book if that is open. */
    static TrackerSpot.Area menu(AbstractContainerScreen<?> screen) {
        ContainerScreenAccessor at = (ContainerScreenAccessor) screen;
        int left = at.tyche$left(), right = left + at.tyche$width();
        boolean book = false;
        for (GuiEventListener c : screen.children()) book |= c instanceof RecipeBookComponent<?> b && b.isVisible();
        // The book is 147 wide and 86 left of the middle, and its tabs stick out by 30.
        if (book) left = Math.min(left, (screen.width - 147) / 2 - 86 - 30);
        return new TrackerSpot.Area(left, at.tyche$top(), right - left, at.tyche$height());
    }

    /** Whether the menu, or a field or button on the screen, lies there and so gets the mouse. */
    static boolean covered(AbstractContainerScreen<?> screen, double x, double y) {
        TrackerSpot.Area menu = menu(screen);
        if (x >= menu.x() && x < menu.x() + menu.w() && y >= menu.y() && y < menu.y() + menu.h()) return true;
        for (GuiEventListener c : screen.children()) if (c instanceof AbstractWidget && c.isMouseOver(x, y)) return true;
        return false;
    }
}
