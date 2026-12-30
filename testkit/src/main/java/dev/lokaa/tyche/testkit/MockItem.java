package dev.lokaa.tyche.testkit;

import dev.lokaa.tyche.core.LootItem;
import net.minecraft.ChatFormatting;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.component.ItemLore;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Builds items the way Hypixel sends them: a name, lore lines, and the SkyBlock id in the custom data. */
final class MockItem {

    private static final Pattern ENCHANTMENT = Pattern.compile("^ENCHANTMENT_(.+)_(\\d+)$");

    private MockItem() {}

    static ItemStack filler() {
        return of("black_stained_glass_pane", " ", ChatFormatting.GRAY);
    }

    static ItemStack of(String icon, String name, ChatFormatting color, String... lore) {
        ItemStack stack = new ItemStack(BuiltInRegistries.ITEM.getValue(Identifier.withDefaultNamespace(icon)));
        stack.set(DataComponents.CUSTOM_NAME, Component.literal(name).withStyle(s -> s.withItalic(false).withColor(color)));
        List<Component> lines = new ArrayList<>();
        for (String l : lore) lines.add(Component.literal(l).withStyle(s -> s.withItalic(false).withColor(color(l))));
        stack.set(DataComponents.LORE, new ItemLore(lines));
        return stack;
    }

    /** Adds a line of lore, crossed out or not. */
    static void addLine(ItemStack stack, String line, boolean crossedOut) {
        List<Component> lines = new ArrayList<>(stack.get(DataComponents.LORE).lines());
        lines.add(Component.literal(line).withStyle(s -> s.withItalic(false).withColor(color(line)).withStrikethrough(crossedOut)));
        stack.set(DataComponents.LORE, new ItemLore(lines));
    }

    /** An item in the lore of a chest at Croesus: "Enchanted Book (Swarm I)", "Wither Essence x40", "Thorn Shard x1", "Kuudra Teeth x3". */
    static String loreName(ItemStack stack) {
        String name = stack.getHoverName().getString();
        if (name.equals("Enchanted Book")) return name + " (" + stack.get(DataComponents.LORE).lines().get(0).getString() + ")";
        return name.endsWith(" Shard") || stack.getCount() > 1 ? name + " x" + stack.getCount() : name;
    }

    private static ChatFormatting color(String line) {
        if (line.equals("SELECTED") || line.equals("UNLOCKED")) return ChatFormatting.GREEN;
        if (line.startsWith("Click")) return ChatFormatting.YELLOW;
        if (line.endsWith("Coins")) return ChatFormatting.GOLD;
        return ChatFormatting.GRAY;
    }

    static ItemStack withId(ItemStack stack, String skyblockId) {
        CompoundTag tag = new CompoundTag();
        Matcher m = ENCHANTMENT.matcher(skyblockId);
        if (m.matches()) {
            tag.putString("id", "ENCHANTED_BOOK");
            CompoundTag enchantments = new CompoundTag();
            enchantments.putInt(m.group(1).toLowerCase(Locale.ROOT), Integer.parseInt(m.group(2)));
            tag.put("enchantments", enchantments);
        } else if (skyblockId.startsWith("PET_")) {
            tag.putString("id", "PET");
        } else if (skyblockId.startsWith("SHARD_")) {
            tag.putString("id", "ATTRIBUTE_SHARD");
        } else {
            tag.putString("id", skyblockId);
        }
        stack.set(DataComponents.CUSTOM_DATA, CustomData.of(tag));
        return stack;
    }

    /** Any SkyBlock item. An enchanted book is named "Enchanted Book" with the enchantment as its first lore line. */
    static ItemStack loot(String tag, String name, List<String> aliases, int count, String... lore) {
        boolean book = tag.startsWith("ENCHANTMENT_");
        String shown = aliases.isEmpty() ? name : aliases.get(0);
        List<String> lines = new ArrayList<>(Arrays.asList(lore));
        if (book) lines.add(0, shown);
        // The game cuts a stack off at 64, so 100 Kuudra Teeth have their number in the name.
        boolean named = count > 64;
        ItemStack stack = of(icon(tag), book ? "Enchanted Book" : named ? shown + " x" + count : shown, book ? ChatFormatting.BLUE : ChatFormatting.GOLD,
                lines.toArray(String[]::new));
        stack.setCount(named ? 1 : count);
        return withId(stack, tag);
    }

    /** Upgraded with essence. From the sixth star on Hypixel gives the first ones another colour, so a name never shows more than five. */
    static ItemStack starred(ItemStack stack, int stars) {
        int recoloured = Math.max(0, stars - 5);
        stack.set(DataComponents.CUSTOM_NAME, stack.getHoverName().copy().append(" ")
                .append(Component.literal("\u272a".repeat(recoloured)).withStyle(ChatFormatting.LIGHT_PURPLE))
                .append(Component.literal("\u272a".repeat(Math.min(5, stars) - recoloured)).withStyle(ChatFormatting.GOLD)));
        CompoundTag tag = stack.get(DataComponents.CUSTOM_DATA).copyTag();
        tag.putInt("upgrade_level", stars);
        stack.set(DataComponents.CUSTOM_DATA, CustomData.of(tag));
        return stack;
    }

    static ItemStack loot(LootItem item, String... lore) {
        return loot(item.tag(), item.name(), item.aliases(), 1, lore);
    }

    /** Essence has no SkyBlock id in a chest, only its name. */
    static ItemStack essence(String type, int amount) {
        return of("amethyst_shard", type + " Essence x" + amount, ChatFormatting.LIGHT_PURPLE);
    }

    /** "SHARD_APEX_DRAGON" as "Apex Dragon Shard". */
    static ItemStack shard(String tag, int count) {
        StringBuilder name = new StringBuilder();
        for (String word : tag.substring("SHARD_".length()).split("_")) {
            name.append(word.charAt(0)).append(word.substring(1).toLowerCase(Locale.ROOT)).append(' ');
        }
        return loot(tag, name + "Shard", List.of(), count);
    }

    private static String icon(String tag) {
        if (tag.startsWith("ENCHANTMENT_") || tag.endsWith("_BOOK")) return "enchanted_book";
        if (tag.startsWith("DYE_")) return "red_dye";
        if (tag.startsWith("SHARD_")) return "prismarine_shard";
        if (tag.endsWith("_CHESTPLATE")) return "leather_chestplate";
        if (tag.endsWith("_LEGGINGS")) return "leather_leggings";
        if (tag.endsWith("_BOOTS")) return "leather_boots";
        if (tag.endsWith("_HELMET")) return "leather_helmet";
        if (tag.endsWith("_SCROLL")) return "writable_book";
        if (tag.endsWith("_SWORD") || tag.endsWith("CLAYMORE") || tag.endsWith("_BLADE")) return "iron_sword";
        if (tag.endsWith("_STAR")) return "nether_star";
        if (tag.endsWith("_HANDLE")) return "stick";
        return "player_head";
    }
}
