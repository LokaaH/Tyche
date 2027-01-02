package dev.lokaa.tyche.testkit;

import dev.lokaa.tyche.core.LootItem;
import dev.lokaa.tyche.core.LootTables;
import dev.lokaa.tyche.core.RngMeterTable;
import net.minecraft.ChatFormatting;
import net.minecraft.network.protocol.game.ClientboundSoundPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.item.ItemStack;

import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/** The dungeon RNG meter: its menus, and the chat a finished run sends. Kept in memory until the game closes. */
final class Meters {

    private Meters() {}

    private static final int PER_PAGE = 28;

    private static final class Meter {
        double stored;
        String selected;
        /** The drop the last run paid out, or null. */
        LootItem dropped;
    }

    /** Whether the drop that the last run of this floor paid out is among these items. */
    static boolean paidOut(ServerPlayer player, LootTables.Floor floor, List<ItemStack> loot) {
        LootItem drop = meter(player, floor.id()).dropped;
        return drop != null && loot.stream().anyMatch(s -> ItemStack.matches(s, MockItem.loot(drop)));
    }

    private static final Map<UUID, Map<String, Meter>> METERS = new HashMap<>();

    private static Meter meter(ServerPlayer player, String floorId) {
        return METERS.computeIfAbsent(player.getUUID(), k -> new HashMap<>()).computeIfAbsent(floorId, k -> new Meter());
    }

    static void reset(ServerPlayer player) {
        METERS.remove(player.getUUID());
    }

    static void setStored(ServerPlayer player, String floorId, double stored) {
        meter(player, floorId).stored = stored;
    }

    private static double required(LootTables.Floor floor, LootItem it) {
        return RngMeterTable.floor(floor.id()).get(it.tag());
    }

    /** The ones to select, from the most common to the rarest. */
    private static List<LootItem> drops(LootTables.Floor floor) {
        return floor.items().stream().filter(it -> RngMeterTable.floor(floor.id()).containsKey(it.tag())).sorted(Comparator.comparingDouble(it -> required(floor, it))).toList();
    }

    private static String score(LootTables.Floor floor, double stored, LootItem it) {
        return String.format(Locale.ROOT, "Dungeon Score: %,.0f/%,.0f", stored, required(floor, it));
    }

    static void floorList(ServerPlayer player) {
        MockMenu menu = new MockMenu("Catacombs RNG Meter");
        menu.put(4, MockItem.of("item_frame", "RNG Meter", ChatFormatting.LIGHT_PURPLE));
        int i = 0;
        for (LootTables.Floor f : LootTables.all().values()) {
            Meter m = meter(player, f.id());
            LootItem it = m.selected == null ? null : f.item(m.selected);
            String[] lore = it == null
                    ? new String[]{"Catacombs (" + f.id() + ")", "", "You don't have an RNG drop", "selected!", "", "Click to view!"}
                    : new String[]{"Catacombs (" + f.id() + ")", "", "Selected Drop", it.name(), "", score(f, m.stored, it), "", "Click to view!"};
            menu.put((f.id().startsWith("M") ? 28 : 19) + i++ % 7,
                    MockItem.of("painting", "RNG Meter", ChatFormatting.LIGHT_PURPLE, lore), () -> floor(player, f, 0));
        }
        menu.put(49, MockItem.of("barrier", "Close", ChatFormatting.RED), player::closeContainer);
        menu.open(player);
    }

    static void floor(ServerPlayer player, LootTables.Floor floor, int page) {
        int pages = (drops(floor).size() + PER_PAGE - 1) / PER_PAGE;
        String title = "Catacombs (" + floor.id() + ") RNG Meter";
        MockMenu menu = new MockMenu(pages > 1 ? "(" + (page + 1) + "/" + pages + ") " + title : title);
        fill(player, menu, floor, page, pages);
        menu.open(player);
    }

    private static void fill(ServerPlayer player, MockMenu menu, LootTables.Floor floor, int page, int pages) {
        menu.clear();
        menu.hollow();
        Meter m = meter(player, floor.id());
        menu.put(4, MockItem.of("wither_skeleton_skull", "RNG Meter", ChatFormatting.LIGHT_PURPLE, "Catacombs (" + floor.id() + ")", "",
                String.format(Locale.ROOT, "Stored Dungeon Score: %,.0f", m.stored)));
        List<LootItem> drops = drops(floor);
        for (int i = 0; i < PER_PAGE && page * PER_PAGE + i < drops.size(); i++) {
            LootItem it = drops.get(page * PER_PAGE + i);
            boolean selected = it.key().equals(m.selected);
            menu.put(10 + i / 7 * 9 + i % 7,
                    MockItem.loot(it, "", score(floor, m.stored, it), "", selected ? "SELECTED" : "Click to select!"), () -> {
                        m.selected = selected ? null : it.key();
                        tellSelection(player, floor, selected ? null : it);
                        fill(player, menu, floor, page, pages); // Hypixel changes the open menu in place
                    });
        }
        if (page > 0) menu.put(45, MockItem.of("arrow", "Previous Page", ChatFormatting.GREEN), () -> floor(player, floor, page - 1));
        if (page < pages - 1) menu.put(53, MockItem.of("arrow", "Next Page", ChatFormatting.GREEN), () -> floor(player, floor, page + 1));
        menu.put(48, MockItem.of("arrow", "Go Back", ChatFormatting.GREEN), () -> floorList(player));
        buttons(player, menu, m.selected != null, () -> {
            m.selected = null;
            tellSelection(player, floor, null);
            fill(player, menu, floor, page, pages);
        });
    }

    /** The last row's buttons that every meter has, where the wiki shows them. The mod goes by their names alone. */
    static void buttons(ServerPlayer player, MockMenu menu, boolean selected, Runnable reset) {
        menu.put(49, MockItem.of("barrier", "Close", ChatFormatting.RED), player::closeContainer);
        menu.put(50, MockItem.of("oak_sign", "Search", ChatFormatting.GREEN, "Find items by name!", "", "Click to search!"));
        menu.put(51, MockItem.of("iron_block", "Reset RNG Drop", ChatFormatting.RED, "Resets the selected drop for this RNG", "Meter. You still earn progress without",
                "a drop selected.", "", selected ? "Click to reset!" : "You don't have a drop selected!"), reset);
    }

    private static void tellSelection(ServerPlayer player, LootTables.Floor floor, LootItem it) {
        String meter = "your Catacombs (" + floor.id() + ") RNG Meter";
        Text.plain(player, it == null ? "You reset your selected drop for " + meter + "!" : "You set " + meter + " to drop " + chatName(it) + "!", ChatFormatting.GREEN);
    }

    private static String chatName(LootItem it) {
        return it.tag().startsWith("ENCHANTMENT_") && !it.aliases().isEmpty() ? "Enchanted Book (" + it.aliases().get(0) + ")" : it.name();
    }

    /** The end of a run: the score goes on the meter, and a full meter or a lucky drop pays out the selected item. */
    static void finishRun(ServerPlayer player, LootTables.Floor floor, int score, boolean drop) {
        Chests.newRun(floor.id());
        String grade = score >= 300 ? "S+" : score >= 270 ? "S" : score >= 230 ? "A" : score >= 160 ? "B" : score >= 100 ? "C" : "D";
        Meter m = meter(player, floor.id());
        LootItem it = m.selected == null ? null : floor.item(m.selected);
        if (drop && it == null) {
            Text.kit(player, "Select a drop in /rng first, then try again.");
            return;
        }
        m.stored += Boosts.meterFill(player) * switch (grade) {
            case "S+" -> score;
            case "S" -> score * 0.7;
            default -> 0;
        };
        Text.plain(player, "[BOSS] The boss of " + floor.id() + ": This is impossible!", ChatFormatting.RED);
        boolean paid = it != null && (drop || m.stored >= required(floor, it));
        m.dropped = paid ? it : null;
        // Heard in a recording just before the score, only in the run with the drop.
        if (paid) {
            player.connection.send(new ClientboundSoundPacket(SoundEvents.NOTE_BLOCK_PLING, SoundSource.MASTER,
                    player.getX(), player.getY(), player.getZ(), 1, 1, 0));
        }
        String rule = "▬".repeat(50);
        Text.plain(player, rule, ChatFormatting.GREEN);
        Text.plain(player, "                  " + Text.runName(floor.id()), ChatFormatting.RED);
        Text.plain(player, "", ChatFormatting.WHITE);
        Text.plain(player, "                      Team Score: " + score + " (" + grade + ")", ChatFormatting.YELLOW);
        Text.plain(player, "                  > EXTRA STATS <", ChatFormatting.GOLD);
        Text.plain(player, rule, ChatFormatting.GREEN);
        if (paid) m.stored = m.stored >= required(floor, it) ? m.stored - required(floor, it) : 0;
    }

    /** The line that comes when the chest with the meter's drop is claimed. */
    static void claimed(ServerPlayer player, LootTables.Floor floor, List<ItemStack> loot) {
        if (paidOut(player, floor, loot)) {
            Meter m = meter(player, floor.id());
            LootItem it = m.dropped;
            m.dropped = null;
            Text.plain(player, "RNG METER! Reselected the " + chatName(it) + " for Catacombs - Floor " + floor.id().charAt(1)
                    + (floor.id().startsWith("M") ? " (Master Mode)" : "") + "! CLICK HERE to select a new drop!", ChatFormatting.LIGHT_PURPLE);
        }
    }
}
