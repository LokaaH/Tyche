package dev.lokaa.tyche.core;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/** Finds the drops named in a line of text, for the colour SkyBlock writes their names in. */
public final class DropNames {

    private DropNames() {}

    /** @param color the colour code of the drop's name, or 0 for the text between two drops */
    public record Part(String text, char color) {}

    /** Every name with its colour, once per name: a Spirit Pet drops in two rarities, and its name alone doesn't say which. */
    private static final Map<String, Character> COLORS = colors();
    /** The longest first, because "Auto Recombobulator 3000" has another drop's name in it. */
    private static final Pattern NAMES = Pattern.compile(COLORS.keySet().stream().sorted(Comparator.comparingInt(String::length).reversed())
            .map(Pattern::quote).collect(Collectors.joining("|", "(?<!\\w)(?:", ")(?!\\w)")));

    private static Map<String, Character> colors() {
        Map<String, Character> out = new HashMap<>();
        List<String> unclear = new ArrayList<>();
        for (LootData.Item item : LootData.BUNDLED.items()) {
            char color = color(item);
            if (color == 0) continue;
            for (String name : Stream.concat(Stream.of(item.name()), item.aliases().stream()).toList()) {
                Character other = out.put(name, color);
                if (other != null && other != color) unclear.add(name);
            }
        }
        unclear.forEach(out::remove);
        return Map.copyOf(out);
    }

    private static char color(LootData.Item item) {
        return item.id().startsWith("ENCHANTMENT_ULTIMATE_") ? 'd' : item.id().startsWith("ENCHANTMENT_") ? '9'
                : item.rarity() == null ? 0 : item.rarity().color;
    }

    /** The name of the item with this id, or the id itself for one that is no drop. */
    public static Part of(String id) {
        if (id.equals(RunChests.KEY)) return new Part("Dungeon Chest Key", (char) 0);
        return LootData.BUNDLED.items().stream().filter(i -> i.id().equals(id)).findFirst()
                .map(i -> new Part(i.name(), color(i))).orElse(new Part(id, (char) 0));
    }

    /** The whole text in order, cut before and after each drop's name. */
    public static List<Part> split(String text) {
        // Without loot data there are no names, and the mod still says in chat that it is off.
        if (COLORS.isEmpty()) return List.of(new Part(text, (char) 0));
        List<Part> out = new ArrayList<>();
        Matcher m = NAMES.matcher(text);
        int from = 0;
        while (m.find()) {
            if (m.start() > from) out.add(new Part(text.substring(from, m.start()), (char) 0));
            out.add(new Part(m.group(), COLORS.get(m.group())));
            from = m.end();
        }
        if (from < text.length()) out.add(new Part(text.substring(from), (char) 0));
        return out;
    }
}
