package dev.lokaa.tyche.core;

import com.google.gson.Gson;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Which dyes drop more often this SkyBlock year: worked out, and corrected by Vincent's menu. */
class VincentDyesTest {

    /** The wiki's list on 28 December 2026, year and then the dye that drops three times as often before the two others. */
    private static final String WIKI = """
            488 Dung, Treasure, Periwinkle
            489 Flame, Matcha, Celadon
            490 Brick Red, Mocha, Pelt
            491 Celadon, Cyclamen, Holly
            492 Carmine, Dung, Jade
            493 Dark Purple, Matcha, Nyanza
            494 Necron, Pelt, Tentacle
            495 Midnight, Celeste, Cyclamen
            496 Sangria, Jade, Carmine
            497 Livid, Nadeshiko, Matcha
            498 Dung, Necron, Wild Strawberry
            499 Bone, Holly, Byzantium
            500 Fossil, Pearlescent, Wild Strawberry
            501 Byzantium, Matcha, Iceberg
            502 Fossil, Tentacle, Carmine
            503 Celadon, Nadeshiko, Livid
            504 Jade, Archfiend, Tentacle
            505 Mythological, Nyanza, Livid
            506 Wild Strawberry, Emerald, Sangria
            507 Celadon, Byzantium, Aquamarine
            508 Emerald, Pelt, Sangria
            509 Iceberg, Midnight, Dark Purple
            510 Emerald, Copper, Tentacle
            511 Mythological, Celadon, Livid
            512 Copper, Pelt, Mocha
            513 Byzantium, Nyanza, Nadeshiko
            514 Brick Red, Carmine, Frostbitten
            515 Secret, Aquamarine, Matcha
            516 Treasure, Carmine, Sangria
            517 Bone, Byzantium, Flame
            518 Pearlescent, Treasure, Periwinkle
            519 Nyanza, Dark Purple, Flame
            520 Brick Red, Sangria, Necron
            521 Livid, Nyanza, Mango
            522 Pearlescent, Necron, Tentacle
            523 Celeste, Cyclamen, Bone
            524 Mocha, Wild Strawberry, Archfiend
            525 Livid, Mythological, Matcha
            526 Pearlescent, Emerald, Pelt
            527 Bone, Livid, Iceberg
            528 Fossil, Pearlescent, Necron
            529 Flame, Bone, Midnight
            530 Pearlescent, Necron, Treasure
            531 Cyclamen, Mango, Mythological
            532 Frostbitten, Treasure, Fossil
            533 Celadon, Midnight, Cyclamen
            534 Frostbitten, Brass, Emerald
            """;

    /** Three in the afternoon on 28 December 2026, when Lokaa looked at /dyes in year 534. */
    private static final long YEAR_534 = at("2026-12-28T10:00:00Z"), YEAR_550 = at("2027-03-20T00:00:00Z");

    private static long at(String time) {
        return Instant.parse(time).toEpochMilli();
    }

    private static BoostReader.MenuItem painted(String id, String name, int times, int year) {
        return new BoostReader.MenuItem(0, id, name, List.of("Changes the color of an armor", "piece!", "", "This dye is " + times + "x as common",
                "during SkyBlock Year " + year + "!", "", "COMBINABLE IN ANVIL"));
    }

    private static List<BoostReader.MenuItem> menu(int year, BoostReader.MenuItem... painted) {
        List<BoostReader.MenuItem> out = new ArrayList<>(List.of(painted));
        out.add(new BoostReader.MenuItem(0, "DYE_LIVID", "Livid Dye", List.of("Changes the color of an armor", "piece!")));
        out.add(new BoostReader.MenuItem(0, null, "Vincent", List.of("Dyes for SkyBlock Year " + year + "!")));
        return out;
    }

    private static VincentDyes seen(int year, String three, String two, String other) {
        return VincentDyes.read(menu(year, painted(null, three + " Dye", 3, year), painted(null, two + " Dye", 2, year), painted(null, other + " Dye", 2, year)));
    }

    @Test
    void whatIsWorkedOutMatchesTheWikisList() {
        List<String> years = WIKI.lines().toList();
        assertEquals(47, years.size());
        for (String line : years) {
            String[] dyes = line.replace("Copper", "Brass").substring(4).split(", ");
            assertEquals(Map.of(dyes[0], 3, dyes[1], 2, dyes[2], 2), VincentDyes.predict(Integer.parseInt(line.substring(0, 3))), line);
        }
        // The dyes were others before Hypixel's update in year 488.
        assertNotEquals(Map.of("Pelt", 3, "Nyanza", 2, "Archfiend", 2), VincentDyes.predict(487));
    }

    @Test
    void aYearLastsFiveDaysAndFourHours() {
        assertEquals(1, VincentDyes.yearAt(at("2019-06-11T17:55:00Z")));
        assertEquals(1, VincentDyes.yearAt(at("2019-06-16T21:54:59.999Z")));
        assertEquals(2, VincentDyes.yearAt(at("2019-06-16T21:55:00Z")));
        assertEquals(533, VincentDyes.yearAt(at("2026-12-25T13:54:59.999Z")));
        assertEquals(534, VincentDyes.yearAt(at("2026-12-25T13:55:00Z")));
        assertEquals(534, VincentDyes.yearAt(at("2026-12-30T17:54:59.999Z")));
        assertEquals(535, VincentDyes.yearAt(at("2026-12-30T17:55:00Z")));
        VincentDyes dyes = new VincentDyes();
        assertEquals("Frostbitten 3x, Brass 2x, Emerald 2x", dyes.describe(YEAR_534));
        assertEquals("Matcha 3x, Aquamarine 2x, Celeste 2x", dyes.describe(at("2026-12-30T17:55:00Z")));
        assertEquals(1, dyes.times("Tentacle Dye", YEAR_534));
        assertEquals(3, dyes.times("Tentacle Dye", YEAR_550));
        assertEquals(1, dyes.times("Tentacle Dye", at("2027-03-23T09:55:00Z")));
        assertEquals(1, dyes.times("Tentacle Dye", 0), "a computer whose clock is wrong");
    }

    @Test
    void readsHisMenu() {
        assertTrue(VincentDyes.isMenu("(1/3) Dyes"));
        assertFalse(VincentDyes.isMenu("Paid Chest"));
        VincentDyes dyes = new VincentDyes();
        assertFalse(dyes.take(seen(533, "Celadon", "Midnight", "Cyclamen")) && dyes.outdated());
        assertTrue(dyes.take(seen(534, "Frostbitten", "Brass", "Emerald")));
        assertFalse(dyes.take(seen(534, "Frostbitten", "Brass", "Emerald")), "nothing new");
        assertFalse(dyes.outdated());
        // Still loading, or pages of two years.
        assertNull(VincentDyes.read(List.of()));
        assertNull(VincentDyes.read(menu(534, painted(null, "Brass Dye", 2, 534), painted(null, "Emerald Dye", 2, 534))));
        assertNull(VincentDyes.read(menu(534, painted(null, "Frostbitten Dye", 3, 533), painted(null, "Brass Dye", 2, 534), painted(null, "Emerald Dye", 2, 534))));
        // His own item for making them says it too.
        assertNull(VincentDyes.read(menu(534, painted("BUCKET_OF_DYE", "Bucket of Dye", 3, 534), painted(null, "Brass Dye", 2, 534), painted(null, "Emerald Dye", 2, 534))));
    }

    /** Hypixel changed the picks within a year twice, when an update brought new dyes. */
    @Test
    void hisMenuWinsAndEndsTheGuessing() {
        VincentDyes dyes = new VincentDyes();
        assertTrue(dyes.take(seen(534, "Tentacle", "Brass", "Livid")));
        assertTrue(dyes.outdated());
        assertEquals("Tentacle 3x, Brass 2x, Livid 2x", dyes.describe(YEAR_534));
        assertEquals(3, dyes.times("Tentacle Dye", YEAR_534));
        assertEquals(2, dyes.times("Livid Dye", YEAR_534));
        assertEquals(1, dyes.times("Frostbitten Dye", YEAR_534));
        assertNull(dyes.describe(YEAR_550), "normal odds once that year is over");
        assertEquals(1, dyes.times("Tentacle Dye", YEAR_550));
        // Also after a restart.
        Gson gson = new Gson();
        dyes = gson.fromJson(gson.toJson(dyes), VincentDyes.class).normalise();
        assertTrue(dyes.outdated());
        assertEquals(3, dyes.times("Tentacle Dye", YEAR_534));
        // Three that fit are no accident, so it was the reading before that was wrong. With an unknown one among them they say nothing.
        dyes.take(seen(550, "Kraken Arm", "Sangria", "Frostbitten"));
        assertTrue(dyes.outdated());
        assertTrue(dyes.take(seen(550, "Tentacle", "Sangria", "Frostbitten")));
        assertEquals(3, dyes.times("Tentacle Dye", YEAR_550));
        assertFalse(dyes.outdated());
        // The same dyes, but another one of them has the 3x.
        dyes = new VincentDyes();
        dyes.take(seen(534, "Emerald", "Frostbitten", "Brass"));
        assertTrue(dyes.outdated());
    }

    @Test
    void aNewNameIsNoNewDye() {
        VincentDyes dyes = new VincentDyes();
        assertTrue(dyes.take(seen(534, "Frostbitten", "Copper", "Emerald")));
        assertEquals("Frostbitten 3x, Brass 2x, Emerald 2x", dyes.describe(YEAR_534));
        // One that the mod doesn't know yet, with an id that it does and without.
        dyes = new VincentDyes();
        dyes.take(VincentDyes.read(menu(534, painted("DYE_FROSTBITTEN", "Icicle Dye", 3, 534), painted("DYE_COPPER", "Bronze Dye", 2, 534), painted("DYE_EMERALD", "Emerald Dye", 2, 534))));
        assertFalse(dyes.outdated());
        assertEquals("Frostbitten 3x, Brass 2x, Emerald 2x", dyes.describe(YEAR_534));
        dyes = new VincentDyes();
        dyes.take(seen(550, "Kraken Arm", "Sangria", "Frostbitten"));
        assertFalse(dyes.outdated());
        assertEquals(3, dyes.times("Kraken Arm Dye", YEAR_550));
        assertEquals("Matcha 3x, Aquamarine 2x, Celeste 2x", dyes.describe(at("2026-12-31T00:00:00Z")), "and other years are still worked out");
        dyes = new VincentDyes();
        dyes.take(VincentDyes.read(menu(550, painted("TENTACLE_DYE", "Kraken Arm Dye", 3, 550), painted("DYE_SANGRIA", "Sangria Dye", 2, 550), painted("DYE_FROSTBITTEN", "Frostbitten Dye", 2, 550))));
        assertEquals(3, dyes.times("Tentacle Dye", YEAR_550));
        // A dye it knows in the wrong place counts against it, whatever the others are called.
        dyes = new VincentDyes();
        dyes.take(seen(550, "Kraken Arm", "Sangria", "Livid"));
        assertTrue(dyes.outdated());
    }

    @Test
    void aDamagedFileStartsAfresh() {
        Gson gson = new Gson();
        for (String json : List.of("{}", "{\"year\": 534, \"times\": null}", "{\"year\": 534, \"times\": {\"Tentacle\": 99}}", "{\"year\": 534, \"times\": {\"Tentacle\": null}}")) {
            assertEquals("Frostbitten 3x, Brass 2x, Emerald 2x", gson.fromJson(json, VincentDyes.class).normalise().describe(YEAR_534), json);
        }
    }

    /** The wiki's own sum: 0.02% x 3 x 1.06 = 0.0636%. */
    @Test
    void yourBoostsAddUpAndHisMultiply() {
        Settings s = new Settings().normalise();
        int year = VincentDyes.yearAt(System.currentTimeMillis());
        s.vincent = new VincentDyes(year, Map.of("Livid", 3, "Necron", 2, "Bone", 2));
        assertEquals(3, DyeOdds.times("Livid Dye", s), 1e-12);
        assertEquals(1, DyeOdds.times("Tentacle Dye", s), 1e-12);
        assertEquals("3x from Vincent", DyeOdds.describe("Livid Dye", s));
        assertNull(DyeOdds.describe("Tentacle Dye", s));
        s.boosts.fourLeafClover = true;
        s.boosts.bucketOfDye = true;
        s.boosts.miracleChance = 10;
        assertEquals(3.18, DyeOdds.times("Livid Dye", s), 1e-12);
        s.boosts.paintPalette = true;
        s.boosts.miracleChance = 5;
        assertEquals(1.065, DyeOdds.times("Tentacle Dye", s), 1e-12);
        assertEquals("3x from Vincent, +6.5% from your boosts", DyeOdds.describe("Livid Dye", s));
        assertEquals("+6.5% from your boosts", DyeOdds.describe("Tentacle Dye", s));

        // In a chest: only the dye moves, by its own odds.
        PriceBook prices = new PriceBook();
        for (String floor : List.of("M5", "M7")) {
            LootTables.Floor f = LootTables.floor(floor);
            LootItem dye = f.items().stream().filter(i -> i.name().endsWith(" Dye")).findFirst().orElseThrow();
            s.manualPrices.put(dye.tag(), 5e7);
            Settings none = new Settings().normalise();
            none.manualPrices = s.manualPrices;
            none.vincent = new VincentDyes(year, Map.of("Bone", 3, "Pelt", 2, "Dung", 2));
            KismetCalculator.Metrics with = KismetCalculator.compute(f, s, prices), without = KismetCalculator.compute(f, none, prices);
            for (int i = 0; i < with.rows().size(); i++) {
                KismetCalculator.Row a = with.rows().get(i), b = without.rows().get(i);
                assertEquals(a.item() == dye ? DyeOdds.times(dye.name(), s) : 1, a.adjProb() / b.adjProb(), 1e-9, a.item().name());
            }
            assertTrue(with.evFresh() > without.evFresh());
        }
    }
}
