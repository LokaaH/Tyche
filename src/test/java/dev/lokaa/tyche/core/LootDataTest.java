package dev.lokaa.tyche.core;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LootDataTest {

    /** The mod's files, with some of them replaced. A null leaves one out. */
    private static LootData with(Map<String, String> changed) {
        return LootData.load(path -> {
            if (!changed.containsKey(path)) return open(path);
            String text = changed.get(path);
            return text == null ? null : new ByteArrayInputStream(text.getBytes(StandardCharsets.UTF_8));
        });
    }

    private static InputStream open(String path) {
        return LootData.class.getResourceAsStream("/tyche/loot/" + path);
    }

    private static String text(String path) throws IOException {
        try (InputStream in = open(path)) {
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    private static LootData without(String path) {
        Map<String, String> changed = new HashMap<>();
        changed.put(path, null);
        return with(changed);
    }

    @Test
    void everyFileIsThereAndRight() {
        assertEquals(List.of(), LootData.problems());
        assertEquals(14 * 5 + 6, LootData.BUNDLED.chests().size());
        assertEquals(5, LootData.BUNDLED.tiers().size());
        assertEquals(6, LootData.BUNDLED.slayers().size());
    }

    /** The wiki's "locked" and "unlocked" columns, on a few rows. */
    @Test
    void theSecondSlotRollsMoreOfTheRestWithoutTheMandible() {
        KuudraTables.Tier unlocked = KuudraTables.tier("INFERNAL"), locked = unlocked.withoutMandible();
        assertTrue(unlocked.hasMandible());
        assertEquals(unlocked.slot2().size() - 1, locked.slot2().size());
        assertEquals(1, locked.slot2().stream().mapToDouble(KuudraTables.SlotItem::chance).sum(), 1e-12);
        assertEquals(8.8, 100 * chance(unlocked, "ENCHANTMENT_STRONG_MANA_5"), 0.005);
        assertEquals(8.94, 100 * chance(locked, "ENCHANTMENT_STRONG_MANA_5"), 0.005);
        assertEquals(11.19, 1 / chance(locked, "ENCHANTMENT_STRONG_MANA_5"), 0.005);
        KuudraTables.Tier fiery = KuudraTables.tier("FIERY");
        assertEquals(fiery, fiery.withoutMandible());
    }

    private static double chance(KuudraTables.Tier tier, String tag) {
        return tier.slot2().stream().filter(it -> it.tag().equals(tag)).findFirst().orElseThrow().chance();
    }

    /** A file the mod doesn't load would look like a fact that counts. */
    @Test
    void noFileIsLeftOver() throws Exception {
        Path folder = Path.of(LootData.class.getResource("/tyche/loot/items.json").toURI()).getParent();
        Set<String> found = new HashSet<>();
        try (Stream<Path> files = Files.walk(folder)) {
            files.filter(Files::isRegularFile).forEach(f -> found.add(folder.relativize(f).toString().replace('\\', '/')));
        }
        assertEquals(new HashSet<>(LootData.files()), found);
    }

    @Test
    void aMissingFileLeavesOutOnlyThatChest() {
        for (String path : LootData.files()) {
            if (path.equals("items.json")) continue;
            LootData data = without(path);
            assertEquals(List.of(path + ": the file is missing"), data.problemList());
            boolean kuudra = path.startsWith("kuudra/"), slayer = path.startsWith("slayer/");
            assertEquals(kuudra || slayer ? 76 : 75, data.chests().size(), path);
            assertEquals(kuudra ? 4 : 5, data.tiers().size(), path);
            assertEquals(slayer ? 5 : 6, data.slayers().size(), path);
        }
        LootData nothing = LootData.load(path -> null);
        assertEquals(LootData.files().size(), nothing.problemList().size());
        assertEquals(0, nothing.chests().size() + nothing.tiers().size() + nothing.slayers().size());
        assertEquals(1 + 76 + 5 + 6, without("items.json").problemList().size(), "Nothing has a name or market without the item list");
    }

    /** The tables of what is left still load, because the game must start whatever is wrong with the files. */
    @Test
    void aFloorWithoutItsTopChestIsLeftOut() {
        Map<String, LootTables.Floor> top = new LinkedHashMap<>(), lower = new LinkedHashMap<>();
        LootTables.register(without("m7/bedrock.json"), top, lower);
        assertNull(top.get("M7"));
        assertEquals(13, top.size());
        assertTrue(lower.keySet().stream().noneMatch(table -> table.startsWith("M7")));
        assertEquals(LootTables.floor("F7"), top.get("F7"));
        assertEquals(LootTables.chest("F7", "Wood"), lower.get("F7_WOOD"));
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', quoteCharacter = '`', value = {
            "m7/bedrock.json | \"weight\": 18 | \"weight\": 0 | drops, NECRON_HANDLE: only one of quality and weight is 0",
            "m7/bedrock.json | \"weight\": 18 | \"weight\": -18 | drops, NECRON_HANDLE: weight is below 0",
            "m7/bedrock.json | \"weight\": 18 | \"weight\": 1.8 | drops, NECRON_HANDLE: weight is no whole number",
            "m7/bedrock.json | \"weight\": 18 | \"weight\": \"18\" | drops, NECRON_HANDLE: weight is no number",
            "m7/bedrock.json | \"weight\": 18 | \"wieght\": 18 | drops, NECRON_HANDLE: weight is missing",
            "m7/bedrock.json | \"weight\": 18 | \"weight\": 18, \"weight\": 19 | weight is there twice",
            "m7/bedrock.json | \"weight\": 18 | \"weight\": 18, \"wieght\": 19 | drops, NECRON_HANDLE: unknown field wieght",
            "m7/bedrock.json | \"weight\": 18 | \"weight\": null | unexpected NULL",
            "m7/bedrock.json | \"addedCost\": 98000000, | `` | drops, NECRON_HANDLE: addedCost is missing",
            "m7/bedrock.json | \"addedCost\": 98000000 | \"addedCost\": 98000000000 | drops, NECRON_HANDLE: addedCost is no whole number, or too large",
            "m7/bedrock.json | \"chance\": 0.1296 | \"chance\": 129.6 | drops, NECRON_HANDLE: chance is above 100%",
            "m7/bedrock.json | \"id\": \"NECRON_HANDLE\" | \"id\": \"NECRONS_HANDLE\" | drops, NECRONS_HANDLE: items.json has no NECRONS_HANDLE",
            "m7/bedrock.json | \"id\": \"DARK_CLAYMORE\" | \"id\": \"NECRON_HANDLE\" | drops, NECRON_HANDLE: the drop is there twice",
            "m7/bedrock.json | \"meterDrop\": \"NECRON_HANDLE\" | \"meterDrop\": \"SHADOW_FURY\" | meterDrop isn't among the drops",
            "m7/bedrock.json | \"plainQuality\": 420 | \"plainQuality\": 425 | plainQuality is neither the base quality nor that of an S+",
            "m7/bedrock.json | \"SHARD_POWER_DRAGON\" | \"POWER_DRAGON\" | POWER_DRAGON is no shard",
            "m7/bedrock.json | \"undeadEssence\": 125, | `` | undeadEssence is missing",
            "m7/bedrock.json | \"drops\": [ | \"drops\": [[], | drops, row 1: not an object",
            "f1/wood.json | \"addedCost\": 0 | \"addedCost\": 5 | every drop adds to the cost",
            "f1/wood.json | \"checked\": \"20 | \"checked\": \"sometime 20 | checked is no date",
            "kuudra/infernal.json | \"weight\": 16, | \"weight\": 19, | the weights of slot2 give",
            "kuudra/infernal.json | \"weight\": 16, \"chance\": 8.53 | \"chance\": 8.53 | slot2, KUUDRA_TENTACLE: weight is missing",
            "kuudra/infernal.json | \"keyMaterial\": 80, | `` | keyMaterial is missing",
            "kuudra/infernal.json | \"oneIn\": 10000 | \"oneIn\": 0.5 | dyes, TENTACLE_DYE: oneIn is no whole number",
            "kuudra/infernal.json | \"oneIn\": 10000 | \"oneIn\": 1 | dyes, TENTACLE_DYE: oneIn is below 2",
            "kuudra/infernal.json | \"oneIn\": 10000 | \"chance\": 0.01 | dyes, TENTACLE_DYE: oneIn is missing",
            "slayer/zombie.json | \"xp\": [0, 0, 100, 500, 1500] | \"xp\": [0, 0, 100, 500] | chances is no list, or not one of 4",
            "slayer/zombie.json | \"chances\": [0, 0, 0, 0, 0.02] | \"chances\": [0, 0, 0, 0, 0] | drops, WARDEN_HEART: chances have none above 0",
            "slayer/zombie.json | \"chances\": [0, 0, 0, 0, 0.02] | \"chances\": [0, 0, 0, 0.02, 0.02] | drops, WARDEN_HEART: only one of chance and amount is 0",
            "slayer/zombie.json | \"chances\": [0, 0, 0, 0, 0.02] | \"chances\": [0, 0, 0, 0, \"2\"] | drops, WARDEN_HEART: chances has something other than numbers",
            "slayer/vampire.json | \"chance\": 2.5 | \"chance\": 0 | unsold, row 1: chance isn't above 0",
            "slayer/vampire.json | \"chance\": 2.5} | \"chance\": 2.5}, {\"name\": \"McGrubber's Burger\", \"chance\": 1} | unsold, row 2: the drop is there twice",
            "f1/wood.json | \"id\": \"NECROMANCER_BROOCH\" | \"id\": \"UNFANGED_VAMPIRE_PART\" | drops, UNFANGED_VAMPIRE_PART: UNFANGED_VAMPIRE_PART can't be sold",
            "items.json | \"crafts\": \"VAMPIRE_DENTIST_RELIC\" | \"crafts\": \"DENTIST_RELIC\" | UNFANGED_VAMPIRE_PART: nothing that sells is called DENTIST_RELIC",
            "slayer/zombie.json | \"boss\": | \"bos\": | boss is missing",
            "items.json | \"market\": \"BZ\" | \"market\": \"NONE\" | market is neither BZ nor AH",
    })
    void aWrongFileIsNamed(String path, String from, String to, String problem) throws IOException {
        String before = text(path), after = before.replace(from, to);
        assertNotEquals(before, after);
        LootData data = with(Map.of(path, after));
        assertTrue(data.problemList().get(0).startsWith(path + ": ") && data.problemList().get(0).contains(problem), data.problemList().get(0));
        if (!path.equals("items.json")) {
            assertEquals(1, data.problemList().size());
            assertEquals(76 + 5 + 6 - 1, data.chests().size() + data.tiers().size() + data.slayers().size());
        }
    }

    /** Cut off anywhere, as by a broken download, a file is a problem and nothing worse. */
    @Test
    void aFileCutOffIsAProblem() throws IOException {
        for (String path : List.of("f1/wood.json", "kuudra/basic.json")) {
            String whole = text(path).stripTrailing();
            for (int length = 0; length < whole.length(); length++) {
                assertEquals(1, with(Map.of(path, whole.substring(0, length))).problemList().size(), path + " up to " + length);
            }
            assertEquals(1, with(Map.of(path, whole + "{")).problemList().size(), path);
        }
    }

    /** An item nobody drops is most likely one with a wrong id in a chest. */
    @Test
    void everyItemIsSomewhere() throws IOException {
        Set<String> used = new HashSet<>();
        for (LootData.Chest c : LootData.BUNDLED.chests()) for (LootData.Drop d : c.drops()) used.add(d.item().id());
        for (KuudraTables.Tier t : LootData.BUNDLED.tiers()) {
            Stream.of(t.slot1(), t.slot2(), t.dyes()).flatMap(List::stream).forEach(it -> used.add(it.tag()));
        }
        for (Slayers.Slayer s : LootData.BUNDLED.slayers()) s.drops().forEach(d -> {
            used.add(d.item().tag());
            used.add(d.sold().tag());
        });
        // One item a line, starting with its id.
        List<String> listed = text("items.json").lines().filter(l -> l.startsWith("  \"")).map(l -> l.split("\"")[1]).toList();
        assertEquals(listed.stream().sorted().toList(), listed);
        assertEquals(new HashSet<>(listed), used);
    }
}
