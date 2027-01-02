package dev.lokaa.tyche.testkit;

import dev.lokaa.tyche.core.LootItem;
import dev.lokaa.tyche.core.Slayers;
import net.minecraft.ChatFormatting;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/** The slayers' RNG meters: their menus as Lokaa's screenshot of the list and the wiki show them, and the chat of a finished quest. Kept in memory until the game closes. */
final class SlayerMeters {

    private SlayerMeters() {}

    private static final class Meter {
        double stored;
        LootItem selected;
    }

    private static final Map<UUID, Map<String, Meter>> METERS = new HashMap<>();

    private static Meter meter(ServerPlayer player, Slayers.Slayer slayer) {
        return METERS.computeIfAbsent(player.getUUID(), k -> new HashMap<>()).computeIfAbsent(slayer.id(), k -> new Meter());
    }

    static void reset(ServerPlayer player) {
        METERS.remove(player.getUUID());
    }

    static void setStored(ServerPlayer player, Slayers.Slayer slayer, double stored) {
        meter(player, slayer).stored = stored;
    }

    /** A drop that came with an update, so that the mod doesn't know it. The list of slayers doesn't say what it needs, to see what the mod makes of that. */
    private static final LootItem NEW = unsold("Brand New Drop");

    private static LootItem unsold(String name) {
        String id = name.toUpperCase(Locale.ROOT).replaceAll("[^A-Z]+", "_");
        return new LootItem(id, name, id, LootItem.Market.NONE, 0, 1, 1, 0, List.of());
    }

    /** Selects that drop and opens the list. */
    static void selectNew(ServerPlayer player, Slayers.Slayer slayer) {
        meter(player, slayer).selected = NEW;
        list(player);
    }

    private static double needed(Slayers.Slayer slayer, LootItem it) {
        Slayers.Drop drop = slayer.drop(it.key());
        return drop != null ? drop.needed() : slayer.unsold().getOrDefault(it.name(), 50_000);
    }

    private static String xp(Slayers.Slayer slayer, double stored, LootItem it) {
        return String.format(Locale.ROOT, "Slayer XP: %,.0f/%,.0f", stored, needed(slayer, it));
    }

    /** "25M", "2.5M", "666.6k". */
    private static String shortened(double n) {
        double unit = n >= 1e6 ? 1e6 : 1e3, cut = Math.floor(n / unit * 10) / 10;
        return (cut == Math.floor(cut) ? String.valueOf((long) cut) : String.valueOf(cut)) + (unit == 1e6 ? "M" : "k");
    }

    /** Where the list has the slayers, in the order of {@link Slayers#all}, and what they look like. */
    private static final int[] SLOTS = {19, 20, 21, 23, 24, 25};
    private static final List<String> ICONS = List.of("rotten_flesh", "cobweb", "mutton", "ender_pearl", "redstone", "blaze_powder");

    /** Five rows with the slayers in two groups of three, as in Lokaa's screenshot. */
    static void list(ServerPlayer player) {
        MockMenu menu = new MockMenu("Slayer RNG Meters", 5);
        menu.put(4, MockItem.of("player_head", "RNG Meter", ChatFormatting.LIGHT_PURPLE));
        int i = 0;
        for (Slayers.Slayer s : Slayers.all()) {
            Meter m = meter(player, s);
            String[] lore = m.selected == null
                    ? new String[]{s.boss(), "", "You don't have an RNG drop", "selected. Choose one to start", "progressing towards it!", "", String.format(Locale.ROOT, "Stored Slayer XP: %,.0f", m.stored), "", "Click to view!"}
                    : new String[]{s.boss(), "", "Selected Drop", m.selected.name(), "", m.selected == NEW ? String.format(Locale.ROOT, "Stored Slayer XP: %,.0f", m.stored) : xp(s, m.stored, m.selected), "", "Click to view!"};
            menu.put(SLOTS[i], MockItem.of(ICONS.get(i), "RNG Meter", ChatFormatting.LIGHT_PURPLE, lore), () -> open(player, s));
            i++;
        }
        menu.put(39, MockItem.of("arrow", "Go Back", ChatFormatting.GREEN)); // to Maddox, whom the kit doesn't have
        menu.put(40, MockItem.of("barrier", "Close", ChatFormatting.RED), player::closeContainer);
        menu.open(player);
    }

    static void open(ServerPlayer player, Slayers.Slayer slayer) {
        MockMenu menu = new MockMenu(slayer.boss() + " RNG Meter");
        fill(player, menu, slayer);
        menu.open(player);
    }

    private static void fill(ServerPlayer player, MockMenu menu, Slayers.Slayer slayer) {
        menu.clear();
        menu.hollow();
        Meter m = meter(player, slayer);
        menu.put(4, MockItem.of("painting", "RNG Meter", ChatFormatting.LIGHT_PURPLE, slayer.boss(), "", String.format(Locale.ROOT, "Stored Slayer XP: %,.0f", m.stored)), () -> {});
        int i = 0;
        List<LootItem> drops = new ArrayList<>(slayer.meter().items());
        slayer.unsold().keySet().forEach(name -> drops.add(unsold(name)));
        for (LootItem it : drops) {
            boolean selected = it.equals(m.selected);
            // A selected drop has a bar in place of the line with the XP.
            ItemStack shown = selected ? item(it, "", String.format(Locale.ROOT, "Progress: %.1f%%", Math.min(100, 100 * m.stored / needed(slayer, it))),
                    String.format(Locale.ROOT, "                     %,.0f/%s", m.stored, shortened(needed(slayer, it))), "", "SELECTED")
                    : item(it, "", xp(slayer, m.stored, it), "", "Click to select!");
            menu.put(10 + i / 7 * 9 + i % 7, shown, () -> {
                m.selected = selected ? null : it;
                tellSelection(player, slayer, m.selected);
                fill(player, menu, slayer);
            });
            i++;
        }
        menu.put(48, MockItem.of("arrow", "Go Back", ChatFormatting.GREEN), () -> list(player));
        Meters.buttons(player, menu, m.selected != null, () -> {
            m.selected = null;
            tellSelection(player, slayer, null);
            fill(player, menu, slayer);
        });
    }

    /** Runes all have one id on Hypixel, and a bundle has its own instead of its book's. */
    private static ItemStack item(LootItem it, String... lore) {
        if (it.tag().startsWith("RUNE_")) return MockItem.withId(MockItem.of("player_head", "\u25c6 " + it.name(), ChatFormatting.GREEN, lore), "RUNE");
        if (!it.key().equals(it.tag())) return MockItem.withId(MockItem.of("enchanted_book", "Enchanted Book Bundle", ChatFormatting.RED, lore), it.key());
        return MockItem.loot(it, lore);
    }

    private static void tellSelection(ServerPlayer player, Slayers.Slayer slayer, LootItem it) {
        String meter = "your " + slayer.meter().name() + " RNG Meter";
        Text.plain(player, it == null ? "You reset your selected drop for " + meter + "!" : "You set " + meter + " to drop " + chatName(it) + "!", ChatFormatting.GREEN);
    }

    private static String chatName(LootItem it) {
        if (!it.key().equals(it.tag())) return "Enchanted Book Bundle";
        return it.tag().startsWith("ENCHANTMENT_") ? "Enchanted Book (" + it.aliases().get(0) + ")" : it.name();
    }

    /** A boss is slain: a full meter or a lucky drop pays out the selected item, and the chat says what is stored then. */
    static void quest(ServerPlayer player, Slayers.Slayer slayer, int tier, boolean drop) {
        if (tier > slayer.topTier()) {
            Text.kit(player, slayer.boss() + " has only " + slayer.topTier() + " tiers.");
            return;
        }
        Meter m = meter(player, slayer);
        if (drop && m.selected == null) {
            Text.kit(player, "Select a drop in /rng slayer " + slayer.id().toLowerCase(Locale.ROOT) + " first, then try again.");
            return;
        }
        // The quest is in the sidebar long before the boss is dead.
        Sidebar.slayer(player, slayer.boss(), tier);
        MockMenu.after(40, () -> finish(player, slayer, tier, drop));
    }

    private static void finish(ServerPlayer player, Slayers.Slayer slayer, int tier, boolean drop) {
        Meter m = meter(player, slayer);
        m.stored += slayer.xp(tier) * Boosts.meterFill(player);
        LootItem it = m.selected;
        if (it != null && (drop || m.stored >= needed(slayer, it))) {
            m.stored = m.stored >= needed(slayer, it) ? m.stored - needed(slayer, it) : 0;
            Text.plain(player, "CRAZY RARE DROP! (" + chatName(it) + ") (+240\u272f Magic Find)", ChatFormatting.LIGHT_PURPLE);
            Text.plain(player, "RNG METER! Reselected the " + chatName(it) + " for " + slayer.meter().name() + "! CLICK HERE to select a new drop!", ChatFormatting.LIGHT_PURPLE);
        }
        Text.plain(player, "  SLAYER QUEST COMPLETE!", ChatFormatting.GREEN);
        Text.plain(player, "   " + slayer.meter().name() + " LVL " + (slayer.id().equals("VAMPIRE") ? 5 : 9) + " - LVL MAXED OUT!", ChatFormatting.YELLOW);
        if (slayer.xp(tier) > 0) Text.plain(player, String.format(Locale.ROOT, "   RNG Meter - %,.0f Stored XP", m.stored), ChatFormatting.LIGHT_PURPLE);
        // Maddox starts the next one by himself.
        Text.plain(player, "  SLAYER QUEST STARTED!", ChatFormatting.DARK_PURPLE);
    }
}
