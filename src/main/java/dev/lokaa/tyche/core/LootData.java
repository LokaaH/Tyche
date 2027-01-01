package dev.lokaa.tyche.core;

import com.google.gson.stream.JsonReader;
import com.google.gson.stream.JsonToken;
import dev.lokaa.tyche.core.LootItem.Market;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;

/**
 * The facts about every reward chest and slayer, one file each in {@code src/main/resources/tyche/loot}. docs/loot-data.md says what the
 * fields are. {@link LootTables}, {@link ChestRolls}, {@link ChestQuality}, {@link GuaranteedLoot}, {@link KuudraTables} and
 * {@link Slayers} each take their part from here.
 *
 * <p>Every field is checked while loading. A file that is missing or wrong is left out whole and named in {@link #problems},
 * so that no chest is ever valued with half a table. The unit tests allow no problem, and the client turns the mod off on one.
 */
public final class LootData {

    static final List<String> FLOORS = List.of("F1", "F2", "F3", "F4", "F5", "F6", "F7", "M1", "M2", "M3", "M4", "M5", "M6", "M7");
    static final List<String> TIERS = List.of("Basic", "Hot", "Burning", "Fiery", "Infernal");
    static final List<String> SLAYERS = List.of("Zombie", "Spider", "Wolf", "Enderman", "Vampire", "Blaze");
    private static final List<String> CHESTS = List.of("Wood", "Gold", "Diamond", "Emerald", "Obsidian", "Bedrock");
    /** The wiki rounds a Kuudra drop's chance to two decimals. */
    private static final double ROUNDING = 0.00501;

    /** A SkyBlock rarity, with the colour code of the names written in it. */
    enum Rarity {
        COMMON('f'), UNCOMMON('a'), RARE('9'), EPIC('5'), LEGENDARY('6'), MYTHIC('d'), SPECIAL('c');

        final char color;

        Rarity(char color) {
            this.color = color;
        }
    }

    /**
     * @param market  where it sells, or where what it crafts does
     * @param crafts  for an item that can't be sold, the one it crafts, which can. Else null
     * @param rarity  null for what isn't named in chat, and for enchanted books, which have colours of their own
     * @param aliases extra in-game names, see {@link LootItem}
     */
    record Item(String id, String name, Market market, Item crafts, Rarity rarity, List<String> aliases) {}

    /**
     * @param key       {@link LootItem#key}
     * @param cost      what the chest costs with this item in it
     * @param weight    0, like the quality, for a dye: those are rolled apart from the rest
     * @param chance    average chance in percent without bonuses
     * @param maxChance the same with an S+ and every bonus
     * @param usualPrice what the item usually goes for, 0 when the file doesn't say
     */
    record Drop(Item item, String key, double cost, int quality, int weight, double chance, double maxChance, double usualPrice) {
        boolean rolled() {
            return weight > 0;
        }
    }

    /**
     * @param top          the best chest of its floor
     * @param quality      base quality, before the score and boosts
     * @param plainQuality quality behind {@link Drop#chance}: the base one, or for some top chests that of an S+
     * @param meterDrop    RNG meter target to start with, null below the top chest
     */
    record Chest(String floor, String name, boolean top, int quality, int plainQuality, int essenceWeight, int undead, int wither,
                 List<String> shards, String meterDrop, List<Drop> drops) {
        /** The {@link LootTables.Floor#table} it has. */
        String table() {
            return top ? floor : floor + "_" + name.toUpperCase(Locale.ROOT);
        }
    }

    /** The data that comes with the mod. */
    static final LootData BUNDLED = load(path -> LootData.class.getResourceAsStream("/tyche/loot/" + path));

    private final List<Chest> chests = new ArrayList<>();
    private final List<KuudraTables.Tier> tiers = new ArrayList<>();
    private final List<Slayers.Slayer> slayers = new ArrayList<>();
    private final List<String> problems = new ArrayList<>();
    private final Map<String, Item> items = new HashMap<>();

    private LootData() {}

    Collection<Item> items() {
        return items.values();
    }

    /** In the order of the floors, and from Wood up within one. */
    List<Chest> chests() {
        return chests;
    }

    List<KuudraTables.Tier> tiers() {
        return tiers;
    }

    List<Slayers.Slayer> slayers() {
        return slayers;
    }

    /** What is wrong with the files that were left out, one line each. */
    public static List<String> problems() {
        return BUNDLED.problemList();
    }

    List<String> problemList() {
        return problems;
    }

    /** The names of a floor's chests, worst first. */
    static List<String> chestNames(String floor) {
        return CHESTS.subList(0, floor.charAt(1) >= '5' ? 6 : 5);
    }

    /** Every file there has to be. */
    static List<String> files() {
        List<String> out = new ArrayList<>(List.of("items.json"));
        for (String floor : FLOORS) for (String chest : chestNames(floor)) out.add(chestFile(floor, chest));
        for (String tier : TIERS) out.add(tierFile(tier));
        for (String slayer : SLAYERS) out.add(slayerFile(slayer));
        return out;
    }

    private static String chestFile(String floor, String chest) {
        return (floor + "/" + chest + ".json").toLowerCase(Locale.ROOT);
    }

    private static String tierFile(String tier) {
        return "kuudra/" + tier.toLowerCase(Locale.ROOT) + ".json";
    }

    private static String slayerFile(String slayer) {
        return "slayer/" + slayer.toLowerCase(Locale.ROOT) + ".json";
    }

    /** @param open gives the content of one of the {@link #files}, or null when there is no such file */
    static LootData load(Function<String, InputStream> open) {
        LootData data = new LootData();
        data.file(open, "items.json", data::readItems);
        for (String floor : FLOORS) {
            for (String chest : chestNames(floor)) data.file(open, chestFile(floor, chest), f -> data.chests.add(data.chest(floor, chest, f)));
        }
        for (String tier : TIERS) data.file(open, tierFile(tier), f -> data.tiers.add(data.tier(tier, f)));
        for (String slayer : SLAYERS) data.file(open, slayerFile(slayer), f -> data.slayers.add(data.slayer(slayer, f)));
        return data;
    }

    private interface Part {
        void read(Fields f);
    }

    private void file(Function<String, InputStream> open, String path, Part part) {
        try (InputStream in = open.apply(path)) {
            if (in == null) throw new IllegalArgumentException("the file is missing");
            JsonReader json = new JsonReader(new InputStreamReader(in, StandardCharsets.UTF_8));
            Object content = value(json);
            if (json.peek() != JsonToken.END_DOCUMENT) throw new IllegalArgumentException("there is something after the end");
            part.read(new Fields("", content));
        } catch (IOException | RuntimeException e) {
            problems.add(path + ": " + e.getMessage());
        }
    }

    private void readItems(Fields file) {
        Map<String, Item> read = new HashMap<>();
        Map<String, Fields> crafting = new LinkedHashMap<>();
        for (String id : file.names()) {
            Fields f = new Fields(id, file.take(id));
            if (f.has("crafts")) {
                crafting.put(id, f);
                continue;
            }
            read.put(id, new Item(id, f.text("name"), f.market("market"), null, f.rarity(), f.texts("aliases", false)));
            f.done();
        }
        Map<String, Item> parts = new HashMap<>();
        crafting.forEach((id, f) -> {
            String crafts = f.text("crafts");
            Item made = read.get(crafts);
            if (made == null) throw f.wrong("nothing that sells is called " + crafts);
            parts.put(id, new Item(id, f.text("name"), made.market(), made, f.rarity(), f.texts("aliases", false)));
            f.done();
        });
        items.putAll(read);
        items.putAll(parts);
    }

    /** An item of a chest. What a chest holds counts at its own price. */
    private Item item(Fields f) {
        Item item = anyItem(f);
        if (item.crafts() != null) throw f.wrong(item.id() + " can't be sold");
        return item;
    }

    private Item anyItem(Fields f) {
        String id = f.text("id");
        Item item = items.get(id);
        if (item == null) throw f.wrong("items.json has no " + id);
        return item;
    }

    private Chest chest(String floor, String name, Fields f) {
        boolean top = name.equals(chestNames(floor).getLast());
        f.source();
        int base = f.whole("baseCost", 0), quality = f.whole("quality", 1), plain = f.whole("plainQuality", 1);
        // The wiki's page has 5 too little for this chest: see "Seen in the game" in docs/loot-data.md.
        boolean seenOtherwise = floor.equals("M5") && name.equals("Wood") && quality == 140 && plain == 135;
        if (plain != quality && plain != quality * 105 / 100 && !seenOtherwise) throw f.wrong("plainQuality is neither the base quality nor that of an S+");
        int essence = f.whole("essenceWeight", 1), undead = f.whole("undeadEssence", 1), wither = f.whole("witherEssence", 1);
        List<String> shards = f.texts("shards", true);
        for (String shard : shards) if (!shard.startsWith("SHARD_")) throw f.wrong(shard + " is no shard");

        List<Drop> drops = new ArrayList<>();
        Set<String> keys = new HashSet<>(), ids = new HashSet<>();
        double cheapest = Double.MAX_VALUE;
        for (Fields d : f.rows("drops")) {
            Item item = item(d);
            String key = d.has("key") ? d.text("key") : item.id();
            int added = d.whole("addedCost", 0), q = d.whole("quality", 0), w = d.whole("weight", 0);
            if (q > 0 != w > 0) throw d.wrong("only one of quality and weight is 0");
            if (q > 0 && q <= ChestRolls.ESSENCE_QUALITY) throw d.wrong("quality is no more than that of essence");
            Drop drop = new Drop(item, key, (double) base + added, q, w, d.percent("chance"), d.percent("maxChance"), d.price("usualPrice"));
            d.done();
            if (!keys.add(key) || !ids.add(item.id())) throw d.wrong("the drop is there twice");
            cheapest = Math.min(cheapest, added);
            drops.add(drop);
        }
        // LootTables.Floor.cost takes the cheapest drop's cost for the base cost.
        if (cheapest != 0) throw f.wrong("every drop adds to the cost");
        if (drops.stream().filter(Drop::rolled).count() > Long.SIZE) throw f.wrong("ChestRolls can't take more than " + Long.SIZE + " drops");
        String meter = top ? f.text("meterDrop") : null;
        if (top && !keys.contains(meter)) throw f.wrong("meterDrop isn't among the drops");
        f.done();
        return new Chest(floor, name, top, quality, plain, essence, undead, wither, shards, meter, List.copyOf(drops));
    }

    private KuudraTables.Tier tier(String name, Fields f) {
        f.source();
        f.text("keySource");
        KuudraKey key = new KuudraKey(f.whole("keyCoins", 1), f.whole("keyDiscountPct", 0), f.whole("keyMaterial", 1));
        List<KuudraTables.SlotItem> slot1 = slot(f, "slot1"), slot2 = slot(f, "slot2");
        List<KuudraTables.SlotItem> dyes = new ArrayList<>();
        for (Fields d : f.rows("dyes")) {
            Item item = item(d);
            dyes.add(new KuudraTables.SlotItem(item.name(), item.id(), item.market(), 1.0 / d.whole("oneIn", 2), 1, d.price("usualPrice"), item.aliases()));
            d.done();
        }
        List<KuudraTables.Guaranteed> sure = new ArrayList<>();
        for (Fields g : f.rows("guaranteed")) {
            sure.add(new KuudraTables.Guaranteed(g.text("id"), g.positive("amount"), g.price("usualUnitPrice")));
            g.done();
        }
        double free = f.positive("freeEssence");
        f.done();
        return new KuudraTables.Tier(name.toUpperCase(Locale.ROOT), name, slot1, slot2, List.copyOf(dyes), List.copyOf(sure), key, free);
    }

    private Slayers.Slayer slayer(String type, Fields f) {
        f.source();
        String boss = f.text("boss");
        List<Integer> xp = f.numbers("xp", 0).stream().map(Double::intValue).toList();
        if (xp.isEmpty() || xp.getLast() == 0) throw f.wrong("the highest tier puts nothing in the meter");
        int perDrop = f.whole("xpPerDrop", 1);
        Map<String, Integer> unsold = new LinkedHashMap<>();
        if (f.has("unsold")) for (Fields d : f.rows("unsold")) {
            if (unsold.put(d.text("name"), needed(perDrop, d.percent("chance"))) != null) throw d.wrong("the drop is there twice");
            d.done();
        }
        List<Slayers.Drop> drops = new ArrayList<>();
        Set<String> ids = new HashSet<>();
        for (Fields d : f.rows("drops")) {
            Item item = anyItem(d), made = item.crafts();
            String key = d.has("key") ? d.text("key") : item.id();
            int level = d.whole("level", 0);
            List<Double> chances = d.numbers("chances", xp.size()), amounts = d.numbers("amounts", xp.size());
            double most = chances.stream().mapToDouble(c -> c).max().orElse(0);
            if (!(most > 0) || most > 100) throw d.wrong("chances have none above 0, or one above 100%");
            for (int i = 0; i < xp.size(); i++) if (chances.get(i) > 0 != amounts.get(i) > 0) throw d.wrong("only one of chance and amount is 0");
            int needed = d.has("needed") ? d.whole("needed", 1) : needed(perDrop, most);
            d.done();
            if (!ids.add(item.id())) throw d.wrong("the drop is there twice");
            LootItem drop = new LootItem(key, item.name(), item.id(), item.market(), 0, most, 1, 0, item.aliases());
            LootItem sold = made == null ? drop : new LootItem(made.id(), made.name(), made.id(), made.market(), 0, most, 1, 0, made.aliases());
            drops.add(new Slayers.Drop(drop, sold, level, chances, amounts, needed));
        }
        f.done();
        String id = type.toUpperCase(Locale.ROOT);
        LootTables.Floor meter = new LootTables.Floor(id, "SLAYER_" + id, type + " Slayer", boss, null, drops.stream().map(Slayers.Drop::item).toList());
        return new Slayers.Slayer(id, boss, xp, perDrop, List.copyOf(drops), Collections.unmodifiableMap(unsold), meter);
    }

    /** The Slayer XP that a drop with this chance in percent needs, by the wiki's formula. Hypixel cuts the decimals off. */
    private static int needed(int xpPerDrop, double chance) {
        return (int) (100 * xpPerDrop / chance + 1e-6);
    }

    private List<KuudraTables.SlotItem> slot(Fields f, String slot) {
        List<Fields> rows = f.rows(slot);
        double[] weights = rows.stream().mapToDouble(d -> d.positive("weight")).toArray();
        double total = Arrays.stream(weights).sum();
        List<KuudraTables.SlotItem> out = new ArrayList<>();
        Set<String> names = new HashSet<>();
        for (int i = 0; i < weights.length; i++) {
            Fields d = rows.get(i);
            Item item = item(d);
            int count = d.has("count") ? d.whole("count", 2) : 1;
            double chance = weights[i] / total;
            // The rounded chance only guards against a mistyped weight. It would be up to 7% off for the rarest drops.
            double shown = d.percent("chance");
            if (Math.abs(chance * 100 - shown) > ROUNDING) throw d.wrong("the weights of " + slot + " give " + chance * 100 + "%, not " + shown + "%");
            String name = count == 1 ? item.name() : count + "x " + item.name();
            out.add(new KuudraTables.SlotItem(name, item.id(), item.market(), chance, count, d.price("usualPrice"), item.aliases()));
            d.done();
            if (!names.add(name)) throw d.wrong("the drop is there twice");
        }
        return List.copyOf(out);
    }

    /** JSON as maps, lists, texts and numbers. Unlike Gson's own classes it doesn't let a second field of one name replace the first. */
    private static Object value(JsonReader in) throws IOException {
        switch (in.peek()) {
            case BEGIN_OBJECT -> {
                Map<String, Object> out = new LinkedHashMap<>();
                in.beginObject();
                while (in.hasNext()) {
                    String name = in.nextName();
                    if (out.containsKey(name)) throw new IllegalArgumentException(name + " is there twice");
                    out.put(name, value(in));
                }
                in.endObject();
                return out;
            }
            case BEGIN_ARRAY -> {
                List<Object> out = new ArrayList<>();
                in.beginArray();
                while (in.hasNext()) out.add(value(in));
                in.endArray();
                return out;
            }
            case STRING -> {
                return in.nextString();
            }
            case NUMBER -> {
                return new BigDecimal(in.nextString());
            }
            default -> throw new IllegalArgumentException("unexpected " + in.peek() + " at " + in.getPath());
        }
    }

    /** The fields of one JSON object. Each has to be taken, and {@link #done} complains about any that wasn't, such as a misspelt one. */
    private static final class Fields {
        private final String at;
        private final Map<String, Object> left = new LinkedHashMap<>();

        Fields(String at, Object object) {
            this.at = at;
            if (!(object instanceof Map<?, ?> map)) throw wrong("not an object");
            map.forEach((k, v) -> left.put((String) k, v));
        }

        IllegalArgumentException wrong(String what) {
            return new IllegalArgumentException(at.isEmpty() ? what : at + ": " + what);
        }

        List<String> names() {
            return List.copyOf(left.keySet());
        }

        boolean has(String name) {
            return left.containsKey(name);
        }

        Object take(String name) {
            Object value = left.remove(name);
            if (value == null) throw wrong(name + " is missing");
            return value;
        }

        String text(String name) {
            if (!(take(name) instanceof String s) || s.isBlank()) throw wrong(name + " is no text");
            return s;
        }

        List<String> texts(String name, boolean required) {
            if (!required && !has(name)) return List.of();
            if (!(take(name) instanceof List<?> list)) throw wrong(name + " is no list");
            List<String> out = new ArrayList<>();
            for (Object o : list) {
                if (!(o instanceof String s) || s.isBlank() || out.contains(s)) throw wrong(name + " has something other than different texts");
                out.add(s);
            }
            return List.copyOf(out);
        }

        Market market(String name) {
            return switch (text(name)) {
                case "BZ" -> Market.BZ;
                case "AH" -> Market.AH;
                default -> throw wrong(name + " is neither BZ nor AH");
            };
        }

        Rarity rarity() {
            if (!has("rarity")) return null;
            String rarity = text("rarity");
            for (Rarity r : Rarity.values()) if (r.name().equals(rarity)) return r;
            throw wrong(rarity + " is no rarity");
        }

        private BigDecimal number(String name) {
            if (!(take(name) instanceof BigDecimal n)) throw wrong(name + " is no number");
            return n;
        }

        int whole(String name, int least) {
            BigDecimal n = number(name);
            int value;
            try {
                value = n.intValueExact();
            } catch (ArithmeticException e) {
                throw wrong(name + " is no whole number, or too large");
            }
            if (value < least) throw wrong(name + " is below " + least);
            return value;
        }

        double positive(String name) {
            double value = number(name).doubleValue();
            if (!(value > 0)) throw wrong(name + " isn't above 0");
            return value;
        }

        double percent(String name) {
            double value = positive(name);
            if (value > 100) throw wrong(name + " is above 100%");
            return value;
        }

        /** Numbers from 0 up, this many of them, or any number for 0. */
        List<Double> numbers(String name, int count) {
            if (!(take(name) instanceof List<?> list) || count > 0 && list.size() != count) throw wrong(name + " is no list, or not one of " + count);
            List<Double> out = new ArrayList<>();
            for (Object o : list) {
                if (!(o instanceof BigDecimal n) || n.signum() < 0) throw wrong(name + " has something other than numbers from 0 up");
                out.add(n.doubleValue());
            }
            return List.copyOf(out);
        }

        /** 0 when there is none. */
        double price(String name) {
            return has(name) ? positive(name) : 0;
        }

        List<Fields> rows(String name) {
            if (!(take(name) instanceof List<?> list)) throw wrong(name + " is no list");
            List<Fields> out = new ArrayList<>();
            for (Object o : list) {
                String id = o instanceof Map<?, ?> m && m.get("id") instanceof String s ? s : "row " + (out.size() + 1);
                out.add(new Fields(name + ", " + id, o));
            }
            return out;
        }

        /** Where the facts come from and when they were last compared with it. */
        void source() {
            if (!text("source").startsWith("https://")) throw wrong("source is no address");
            if (!text("checked").matches("20\\d\\d-[01]\\d-[0-3]\\d")) throw wrong("checked is no date");
        }

        void done() {
            if (!left.isEmpty()) throw wrong("unknown field " + String.join(", ", left.keySet()));
        }
    }
}
