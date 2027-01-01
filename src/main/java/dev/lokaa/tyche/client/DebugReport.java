package dev.lokaa.tyche.client;

import dev.lokaa.tyche.core.ChestDetector;
import dev.lokaa.tyche.core.ChestEvaluator;
import dev.lokaa.tyche.core.ChestReading;
import dev.lokaa.tyche.core.FloorPicker;
import dev.lokaa.tyche.core.KuudraCalculator;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * What /tyche debug prints: how the mod saw the chest menu that was closed last. Typing a command closes the menu, so
 * the report is made at that moment. It is only kept in memory, and nothing is logged.
 */
final class DebugReport {

    private DebugReport() {}

    private static final int MAX_ITEMS = 20;
    private static List<String> last = List.of();

    static List<String> last() {
        return last;
    }

    /** @param shown whether the panel was on screen */
    static void capture(AbstractContainerScreen<?> screen, boolean shown) {
        ChestDetector.Result found = ChestScanner.detect(screen);
        List<String> out = new ArrayList<>();
        out.add("Title: \"" + visible(screen.getTitle().getString()) + "\"");
        out.add("Screen: " + screen.getClass().getName());
        out.add("Menu: " + screen.getMenu().getClass().getName() + ", " + screen.getMenu().slots.size() + " slots, "
                + ChestScanner.top(screen) + " of them the chest's");
        out.add("Detected: " + (found.chest() == null ? "no supported chest" : found.chest()) + " (" + found.state() + "), because " + found.why());
        out.add("Chest panel: " + (TycheClient.settings().enabled ? "on" : "off in the menu") + ", " + (shown ? "shown" : "not shown"));
        List<ChestReading.ChestItem> items;
        if (found.supported()) {
            ChestReading chest = ChestScanner.read(screen, found.chest());
            out.add(floor(chest));
            if (!chest.title().equals(ChestDetector.PAID)) addMisfits(out, chest);
            out.add("Buttons: open " + (chest.openLore().isEmpty() ? "not found" : "found") + ", cost "
                    + (chest.shownCost() == null ? "not read" : String.format(Locale.ROOT, "%,.0f", chest.shownCost()))
                    + ", reroll " + (!chest.rerollButton() ? "not found" : chest.alreadyRerolled() ? "used" : "found"));
            items = chest.items();
        } else {
            items = ChestScanner.namedItems(screen);
        }
        if (TycheClient.settings().vincent.outdated()) out.add("Vincent's dyes: can't be worked out any more, only read from /dyes");
        out.addAll(Overlay.numbers().stream().map(DebugReport::visible).toList());
        out.add("Items: " + items.size());
        for (ChestReading.ChestItem it : items.subList(0, Math.min(items.size(), MAX_ITEMS))) {
            out.add("- " + visible(ChestEvaluator.label(it)) + (it.count() > 1 ? " x" + it.count() : "") + " [" + (it.skyblockId() == null ? "no id" : it.skyblockId()) + "]");
        }
        if (items.size() > MAX_ITEMS) out.add("- and " + (items.size() - MAX_ITEMS) + " more");
        last = List.copyOf(out);
    }

    private static String floor(ChestReading chest) {
        if (chest.title().equals(ChestDetector.PAID)) {
            KuudraCalculator.TierPick pick = TycheClient.pickKuudraTier(chest);
            return "Kuudra tier: " + pick.tier().name() + ", " + pick(pick.forced(), pick.guessed(), pick.how());
        }
        FloorPicker.Pick pick = TycheClient.pickFloor(chest);
        String id = pick.floor() != null ? pick.floor().id() : TycheClient.floorOverride != null ? TycheClient.floorOverride : "unknown";
        return "Floor: " + id + ", " + pick(TycheClient.floorOverride != null, pick.guessed(), pick.how());
    }

    /** Loot the floor shouldn't have: the floor or the mod's loot data is wrong. */
    private static void addMisfits(List<String> out, ChestReading chest) {
        FloorPicker.Pick pick = TycheClient.pickFloor(chest);
        if (pick.floor() == null) return;
        for (String misfit : FloorPicker.misfits(pick.floor(), chest)) out.add("Doesn't fit " + pick.floor().id() + ": " + visible(misfit));
    }

    private static String pick(boolean manual, boolean guessed, String how) {
        return (manual ? "manual" : guessed ? "a guess" : "automatic") + " (" + how + ")";
    }

    /** Shows characters that can't be seen or typed as their codes, since those are what breaks matching. */
    private static String visible(String s) {
        StringBuilder out = new StringBuilder();
        s.codePoints().forEach(c -> {
            if (c >= ' ' && c <= '~') out.append((char) c);
            else out.append(String.format("\\u%04X", c));
        });
        return out.toString();
    }
}
