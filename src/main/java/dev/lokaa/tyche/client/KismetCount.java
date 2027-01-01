package dev.lokaa.tyche.client;

import dev.lokaa.tyche.core.ChestDetector;
import dev.lokaa.tyche.core.ChestReading;
import dev.lokaa.tyche.core.Every;
import dev.lokaa.tyche.core.KismetStock;
import dev.lokaa.tyche.core.Settings;
import dev.lokaa.tyche.core.TrackerText;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.event.Event;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.Style;
import net.minecraft.resources.Identifier;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;

import java.util.LinkedHashSet;
import java.util.Optional;
import java.util.Set;

/** Writes how many Kismets you have on a reward chest's reroll feather, like the size of a stack. */
final class KismetCount {

    private KismetCount() {}

    private static final long REFRESH_MS = 250;
    /** Brighter than the panel's colours, to stand out on the white feather. */
    private static final int SOME = 0xFF55FF55, NONE = 0xFFFF5555;

    private static final CompoundTag KISMET = new CompoundTag();
    static {
        KISMET.putString("id", KismetStock.ID);
    }

    private static KismetStock stock;
    /** The feather of the open chest and what goes on it, or null for nothing. */
    private static Slot feather = null;
    /** What the chest held when its feather was last looked for, and where that was. */
    private static ChestReading read = null;
    private static Slot reroll = null;
    private static String text = "";
    private static int color = SOME;
    private static long lookedAt = 0;
    /** The world of the last tick. */
    private static Object level = null;

    static void init() {
        stock = new KismetStock(TycheClient::settings, RngMeterTracker::profileKey, TycheClient::saveSettings, System::currentTimeMillis);
        // Before other mods' listeners, some of which hide these lines.
        Identifier early = Identifier.fromNamespaceAndPath(TycheClient.MOD_ID, "sacks");
        ClientReceiveMessageEvents.ALLOW_GAME.addPhaseOrdering(early, Event.DEFAULT_PHASE);
        ClientReceiveMessageEvents.ALLOW_GAME.register(early, (message, overlay) -> {
            if (overlay) return true;
            String line = message.getString();
            if (line.contains("[Sacks]")) stock.chat(line, hovers(message), inInventory());
            else if (TrackerText.usedKismet(line)) stock.used(line, inInventory());
            return true;
        });
        ClientTickEvents.END_CLIENT_TICK.register(mc -> {
            if (mc.level != level) {
                level = mc.level;
                stock.worldChanged();
            }
            if (stock.unsure()) stock.inventory(inInventory());
        });
    }

    /** The player clicked a reroll that nothing held back. */
    static void rerollClicked() {
        stock.clicked(inInventory());
    }

    /** Moves what was counted before Hypixel named the profile. */
    static void named(String unnamed, String profile) {
        stock.named(unnamed, profile);
    }

    /** Hooks up a menu that was just opened. */
    static void opened(AbstractContainerScreen<?> screen) {
        feather = null;
        read = null;
        lookedAt = 0;
        if (KismetStock.isSack(screen.getTitle().getString())) {
            // When it closes, because its contents arrive late and change as you take things out.
            ScreenEvents.remove(screen).register(s -> readSack(screen));
            return;
        }
        ScreenEvents.afterForeground(screen).register((s, g, mouseX, mouseY, delta) -> {
            long now = System.currentTimeMillis();
            if (Every.due(now, lookedAt, REFRESH_MS)) {
                lookedAt = now;
                look(screen);
            }
            if (feather != null) draw(screen, g);
        });
        ScreenEvents.remove(screen).register(s -> {
            feather = reroll = null;
            read = null;
        });
    }

    /** How many you have, for the menu. */
    static KismetStock.Count count() {
        return stock.count(inInventory());
    }

    static KismetStock stock() {
        return stock;
    }

    /** Kismets in the player's own inventory. */
    private static int inInventory() {
        return inInventory(KISMET);
    }

    /** How many items with this SkyBlock id are in the player's own inventory. */
    static int inInventory(CompoundTag id) {
        LocalPlayer player = Minecraft.getInstance().player;
        if (player == null) return 0;
        int found = 0;
        for (int i = 0; i < player.getInventory().getContainerSize(); i++) {
            ItemStack stack = player.getInventory().getItem(i);
            CustomData data = stack.get(DataComponents.CUSTOM_DATA);
            // Asked every tick for a while after a reroll, and the id alone needs no copy of the item's data.
            if (data != null && data.matchedBy(id)) found += stack.getCount();
        }
        return found;
    }

    private static void readSack(AbstractContainerScreen<?> screen) {
        for (Slot slot : screen.getMenu().slots.subList(0, ChestScanner.top(screen))) {
            ItemStack stack = slot.getItem();
            if (stack.isEmpty()) continue;
            stock.sackItem(ChestDetector.plain(stack.getHoverName().getString()), ChestScanner.lore(stack).stream().map(ChestDetector::plain).toList(), inInventory());
        }
    }

    private static void look(AbstractContainerScreen<?> screen) {
        feather = null;
        Settings s = TycheClient.settings();
        if (!s.enabled || !s.kismetCount) return;
        ChestDetector.Result found = ChestScanner.detect(screen);
        if (!found.supported()) return;
        ChestReading chest = ChestScanner.read(screen, found.chest());
        boolean paid = chest.title().equals(ChestDetector.PAID);
        // Once the reroll is used the number is of no use here.
        if (chest.noRerollReason() != null || (paid ? TycheClient.runReroll().usedHere() : TycheClient.runReroll().used())) return;
        if (chest != read) {
            // The same reading comes back until something in the chest changes.
            read = chest;
            reroll = null;
            for (int i = 0; i < ChestScanner.top(screen); i++) if (ChestScanner.isRerollSlot(screen, i)) reroll = screen.getMenu().slots.get(i);
        }
        int inInventory = inInventory();
        text = stock.text(inInventory);
        color = stock.none(inInventory) ? NONE : SOME;
        feather = reroll;
    }

    private static void draw(AbstractContainerScreen<?> screen, GuiGraphicsExtractor g) {
        Font font = Minecraft.getInstance().font;
        g.text(font, text, CroesusScreen.left(screen) + feather.x + 17 - font.width(text), CroesusScreen.top(screen) + feather.y + 9, color, true);
    }

    /** What the parts of a message show when hovered. Several parts can share one, which counts once. */
    static Set<String> hovers(Component message) {
        Set<String> out = new LinkedHashSet<>();
        message.visit((style, part) -> {
            if (style.getHoverEvent() instanceof HoverEvent.ShowText shown) out.add(shown.value().getString());
            return Optional.empty();
        }, Style.EMPTY);
        return out;
    }
}
