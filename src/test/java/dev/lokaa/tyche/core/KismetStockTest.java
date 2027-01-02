package dev.lokaa.tyche.core;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class KismetStockTest {

    private final Settings s = new Settings();
    private long now = 1_000_000;
    private int saves = 0;
    private String profile = "me/apple";
    private final KismetStock stock = new KismetStock(() -> s, () -> profile, () -> saves++, () -> now);

    private int inventory = 0;

    private void sack(String stored) {
        stock.sackItem("Kismet Feather", List.of("Dungeon Sack", "", "Stored: " + stored + "/20k", "", "Click to pickup!"), inventory);
    }

    /** Hypixel's message about the last 30 seconds. */
    private void message(int in, int out) {
        List<String> hovers = new ArrayList<>();
        if (in > 0) hovers.add("Added items:\n  +" + in + " Kismet Feather (Dungeon Sack)");
        if (out > 0) hovers.add("Removed items:\n  -" + out + " Kismet Feather (Dungeon Sack)");
        stock.chat("[Sacks] " + (in > 0 ? "+" + in + " items" : "") + (in > 0 && out > 0 ? ", " : "") + (out > 0 ? "-" + out + " items" : "") + ". (Last 30s.)", hovers, inventory);
    }

    /** A reroll with a Kismet from the sack. */
    private void used() {
        stock.clicked(inventory);
        stock.used(inventory);
    }

    /** One with a Kismet from the inventory, which shows it a moment later. */
    private void usedFromInventory() {
        stock.clicked(inventory);
        now += 100;
        stock.used(inventory);
        now += 100;
        inventory--;
        if (stock.unsure()) stock.inventory(inventory);
    }

    private void expect(int inSack) {
        assertEquals(String.valueOf(inSack), stock.text(0));
    }

    @Test
    void aSackNeverSeenMayHoldMore() {
        assertEquals("0+", stock.text(0));
        assertEquals("3+", stock.text(3));
        assertFalse(stock.none(0));
        // Without a known start, a change says nothing.
        stock.chat("[Sacks] +2 items. (Last 5s.)", List.of("Added items:\n  +2 Kismet Feather (Dungeon Sack)"), 0);
        assertTrue(s.sackKismets.isEmpty());
    }

    @Test
    void theSacksMenuIsCounted() {
        assertTrue(KismetStock.isSack("Dungeon Sack"));
        assertTrue(KismetStock.isSack("Large Dungeon Sack"));
        assertFalse(KismetStock.isSack("Sack of Sacks"));
        sack("1,204");
        assertEquals("1207", stock.text(3));
        sack("0");
        assertEquals("0", stock.text(0));
        assertTrue(stock.none(0));
        assertFalse(stock.none(1));
        sack("0");
        assertEquals(2, saves);
        stock.sackItem("Dungeon Chest Key", List.of("Stored: 9/20k"), 0);
        assertEquals("0", stock.text(0));
    }

    @Test
    void theChatSaysWhatGoesInAndOut() {
        sack("5");
        now += 60_000;
        stock.chat("§6[Sacks] §a+4 §eitems§7, §c-1 §eitem§7. §8(Last 30s.)", List.of(
                "§aAdded items:\n  §a+3 §fKismet Feather §7(Dungeon Sack)\n  §a+1 §fSpirit Leap §7(Dungeon Sack)\n\n§7This message can be disabled in the settings.",
                "§cRemoved items:\n  §c-1 §fKismet Feather §7(Dungeon Sack)"), 0);
        assertEquals("7", stock.text(0));
        stock.chat("[Sacks] -9 items. (Last 5s.)", List.of("Removed items:\n  -9 Kismet Feather (Dungeon Sack)"), 0);
        assertEquals("0", stock.text(0));
    }

    @Test
    void aChangeTheMenuAlreadyShowedCountsOnce() {
        sack("5");
        now += 4_000;
        stock.chat("[Sacks] -2 items. (Last 5s.)", List.of("Removed items:\n  -2 Kismet Feather (Dungeon Sack)"), 0);
        assertEquals("5", stock.text(0));
    }

    @Test
    void aRerollAfterTheLookCounts() {
        for (String before : new String[]{null, "5", "9"}) { // never looked into, known, and wrong until this look
            if (before != null) sack(before);
            now += 60_000;
            sack("5");
            now += 3_000;
            used();
            now += 20_000;
            message(0, 1);
            expect(4);
            // The next message is about later changes.
            used();
            now += 5_000;
            message(0, 1);
            expect(3);
        }
    }

    @Test
    void aRerollBeforeTheLookIsInItAlready() {
        for (String before : new String[]{null, "6", "9"}) {
            if (before != null) sack(before);
            now += 60_000;
            used();
            now += 3_000;
            sack("5");
            now += 20_000;
            message(0, 1);
            expect(5);
        }
    }

    @Test
    void oneRerollBeforeAndOneAfterTheLook() {
        sack("6");
        now += 60_000;
        used();
        now += 3_000;
        sack("5");
        now += 3_000;
        used();
        now += 10_000;
        message(0, 2);
        expect(4);
    }

    @Test
    void whatIsTakenOutInTheMenuCountsOnce() {
        inventory = 2;
        sack("5");
        now += 10_000;
        message(0, 2);
        expect(5);
        // One of those is used, and then two more are taken out by command.
        usedFromInventory();
        inventory += 2;
        now += 10_000;
        message(0, 2);
        expect(3);
    }

    @Test
    void whatIsPutInAfterTheLookCounts() {
        inventory = 3;
        sack("5");
        now += 5_000;
        inventory = 0;
        now += 5_000;
        message(3, 0);
        expect(8);
    }

    @Test
    void whatIsPutInBeforeTheLookIsInItAlreadyAlsoWhenLookingTwice() {
        inventory = 3;
        sack("5");
        now += 60_000;
        inventory = 0;
        sack("8");
        now += 2_000;
        sack("8");
        now += 5_000;
        message(3, 0);
        expect(8);
    }

    /** What Hypixel puts into the sack directly never was in the inventory. */
    @Test
    void aGiftToTheSackCounts() {
        sack("5");
        now += 60_000;
        sack("5");
        now += 5_000;
        message(2, 0);
        expect(7);
    }

    @Test
    void kismetsBoughtAfterTheLookDontHideAReroll() {
        for (String before : new String[]{null, "5"}) {
            if (before != null) sack(before);
            now += 60_000;
            inventory = 0;
            sack("5");
            now += 5_000;
            inventory = 3;
            used();
            expect(4);
            now += 5_000;
            message(0, 1);
            expect(4);
        }
    }

    /** Two go into the sack before the look, and three are bought after it. The message about the sack comes last. */
    @Test
    void kismetsBoughtOnTheBazaarCount() {
        for (String line : List.of("[Bazaar] Bought 3x Kismet Feather for 4,350,000 coins!", "[Bazaar] Claimed 3x Kismet Feather worth 4.35M coins bought for 1.45M each!")) {
            s.sackKismets.clear();
            now += 100_000;
            inventory = 2;
            sack("5");
            now += 60_000;
            inventory = 0;
            // Five of the sack's were never told of, so only the menu is right.
            sack("12");
            now += 3_000;
            stock.bazaar("\u00a76" + line);
            inventory = 3;
            now += 5_000;
            inventory = 1;
            message(2, 0);
            expect(14);
        }
        for (String other : List.of("[Bazaar] Bought 3x Kismet for 5 coins!", "[Bazaar] Buy Order Setup! 3x Kismet Feather for 4,350,000 coins.",
                "[Bazaar] Sold 3x Kismet Feather for 4,350,000 coins!", "Dana: [Bazaar] Bought 3x Kismet Feather for 5 coins!")) {
            sack("5");
            stock.bazaar(other);
            now += 1_000;
            inventory--;
            message(1, 0);
            expect(6);
            inventory++;
            now += 100_000;
        }
    }

    @Test
    void aMessageThatArrivesLateIsStillAboutTheTimeBeforeTheLook() {
        sack("6");
        now += 60_000;
        used();
        now += 100;
        sack("5");
        now += 31_200; // the 30 seconds and a slow connection
        message(0, 1);
        expect(5);
        now += 5_000;
        message(0, 1);
        expect(4);
    }

    @Test
    void anotherProfilesLookSaysNothingAboutThisOne() {
        sack("5");
        profile = "me/mango";
        now += 60_000;
        sack("9");
        profile = "me/apple";
        now += 5_000;
        message(0, 1);
        expect(4);
    }

    @Test
    void aRerollTakesOneOffAtOnceAndItsMessageNoMore() {
        sack("5");
        now += 60_000;
        used();
        expect(4);
        now += 29_000;
        message(0, 1);
        expect(4);
        // One message for two of them, with something else in it.
        used();
        now += 2_000;
        used();
        expect(2);
        now += 10_000;
        message(3, 4);
        expect(3);
        now += 60_000;
        message(0, 1);
        expect(2);
    }

    @Test
    void withoutSackMessagesItStillCounts() {
        sack("5");
        for (int i = 1; i <= 5; i++) {
            now += 90_000;
            used();
            expect(5 - i);
        }
        used();
        expect(0);
        // Messages are back on, and this one is about something new.
        now += 90_000;
        message(2, 0);
        expect(2);
        now += 90_000;
        message(0, 1);
        expect(1);
    }

    @Test
    void oneFromTheInventoryLeavesTheSackAlone() {
        sack("5");
        inventory = 2;
        now += 60_000;
        assertEquals("7", stock.text(inventory));
        stock.clicked(inventory);
        stock.used(inventory);
        assertEquals("6", stock.text(inventory), "one fewer at once, wherever it came from");
        now += 200;
        inventory = 1;
        assertTrue(stock.unsure());
        stock.inventory(inventory);
        assertEquals("6", stock.text(inventory));
        assertFalse(stock.unsure());
        // The inventory was faster than the chat.
        stock.clicked(1);
        inventory = 0;
        stock.used(0);
        assertEquals("5", stock.text(inventory));
        now += 60_000;
        message(0, 1);
        expect(4);
    }

    @Test
    void oneFromTheSackAlthoughThereAreSomeInTheInventory() {
        sack("5");
        inventory = 2;
        now += 60_000;
        used();
        now += KismetStock.UNSURE_MS + 1;
        assertFalse(stock.unsure());
        // What leaves the inventory later has nothing to do with it.
        stock.inventory(0);
        expect(4);
    }

    /** On another server the inventory is empty until it was sent. */
    @Test
    void oneFromTheSackRightBeforeAChangeOfServer() {
        sack("5");
        inventory = 2;
        now += 60_000;
        used();
        assertTrue(stock.unsure());
        stock.worldChanged();
        assertFalse(stock.unsure());
        stock.inventory(0);
        expect(4);
        now += 20_000;
        message(0, 1);
        expect(4);
    }

    @Test
    void twoRerollsRightAfterEachOther() {
        sack("5");
        inventory = 2;
        now += 60_000;
        used();
        used();
        expect(3);
        stock.inventory(1);
        expect(4);
        stock.inventory(1);
        expect(4);
        stock.inventory(0);
        expect(5);
    }

    @Test
    void aRefusedRerollCostsNothing() {
        sack("5");
        inventory = 2;
        now += 60_000;
        stock.clicked(inventory);
        now += 20_000;
        inventory = 0; // put away since
        expect(5);
        used();
        expect(4);
    }

    @Test
    void takingSomeOutByCommandInBetweenCountsOnce() {
        sack("5");
        now += 60_000;
        used();
        inventory = 2; // by /gfs
        stock.inventory(inventory);
        expect(4);
        now += 20_000;
        message(0, 3);
        expect(2);
    }

    @Test
    void theSacksMenuHasTheLastWord() {
        sack("5");
        now += 60_000;
        used();
        now += 2_000;
        sack("4");
        expect(4);
        now += 20_000;
        message(0, 1);
        expect(4);
        now += 60_000;
        used();
        sack("9");
        expect(9);
    }

    /**
     * Plays at random: looks, rerolls, takes out and puts in, with messages that sum up everything since the last one, up to
     * two seconds late, or no messages at all. As long as all Kismets come from the inventory, the sack or the Bazaar, the count is right after every
     * message. A reroll takes one off the total at once.
     */
    @Test
    void theCountIsRightWhateverTheOrder() {
        for (int seed = 0; seed < 20_000; seed++) {
            Random random = new Random(seed);
            s.sackKismets.clear();
            KismetStock fresh = new KismetStock(() -> s, () -> profile, () -> {}, () -> now);
            now += 100_000;
            int sack = random.nextInt(8), in = 0, out = 0;
            // Every fifth time these messages are switched off, and then only rerolls and looks can be followed.
            boolean messages = seed % 5 != 0;
            inventory = random.nextInt(4);
            long since = now;
            StringBuilder story = new StringBuilder("sack " + sack + ", inventory " + inventory);
            for (int step = 0; step < 25; step++) {
                now += random.nextInt(6_000);
                int what = random.nextInt(messages ? 6 : 3);
                if (what == 0) {
                    fresh.sackItem("Kismet Feather", List.of("Stored: " + sack + "/20k"), inventory);
                    story.append("; look");
                } else if (what == 1 && sack > 0 || what == 2 && inventory > 0) {
                    boolean known = s.sackKismets.containsKey(profile);
                    int total = known ? s.sackKismets.get(profile) + inventory : 0;
                    fresh.clicked(inventory);
                    now += random.nextInt(300);
                    boolean late = random.nextBoolean();
                    if (what == 2 && !late) inventory--;
                    fresh.used(inventory);
                    if (what == 2 && late) {
                        if (known && total > inventory) assertEquals(total - 1, s.sackKismets.get(profile) + inventory, "seed " + seed + ": " + story);
                        now += random.nextInt(1_000);
                        inventory--;
                    }
                    fresh.inventory(inventory);
                    if (what == 1) {
                        sack--;
                        out++;
                    }
                    story.append(what == 1 ? "; reroll" : "; reroll from the inventory");
                    if (known && (what == 2 || total > inventory)) assertEquals(total - 1, s.sackKismets.get(profile) + inventory, "seed " + seed + ": " + story);
                    if (random.nextInt(4) > 0) now += 1_600;
                } else if (what == 3 && sack > 0) {
                    int n = 1 + random.nextInt(sack);
                    sack -= n;
                    out += n;
                    inventory += n;
                    story.append("; take out ").append(n);
                } else if (what == 4 && inventory > 0) {
                    now += 1_600; // the inventory still tells of a reroll until then
                    sack += inventory;
                    in += inventory;
                    story.append("; put in ").append(inventory);
                    inventory = 0;
                } else if (what == 5 && random.nextInt(3) == 0) {
                    now += 1_600;
                    int n = 1 + random.nextInt(3);
                    fresh.bazaar("[Bazaar] Bought " + n + "x Kismet Feather for 5 coins!");
                    inventory += n;
                    story.append("; buy ").append(n);
                }
                fresh.inventory(inventory);
                if (!messages) {
                    if (s.sackKismets.containsKey(profile)) assertEquals(sack, s.sackKismets.get(profile), "seed " + seed + ": " + story);
                    continue;
                }
                // Hypixel sends it when there is something to say, at most 30 seconds after it happened.
                if (step == 24 || now - since > 24_000 || random.nextInt(5) == 0) {
                    List<String> hovers = new ArrayList<>();
                    if (in > 0) hovers.add("+" + in + " Kismet Feather (Dungeon Sack)");
                    if (out > 0) hovers.add("-" + out + " Kismet Feather (Dungeon Sack)");
                    long window = (now - since + 999) / 1000;
                    since = now;
                    now += random.nextInt(2_000);
                    if (hovers.isEmpty()) continue;
                    fresh.chat("[Sacks] items. (Last " + window + "s.)", hovers, inventory);
                    story.append("; message +").append(in).append(" -").append(out);
                    in = out = 0;
                    if (s.sackKismets.containsKey(profile)) assertEquals(sack, s.sackKismets.get(profile), "seed " + seed + ": " + story);
                }
            }
        }
    }

    @Test
    void aPlayersMessageIsNoSackMessage() {
        sack("5");
        now += 60_000;
        stock.chat("[MVP+] Someone: [Sacks] +2 items. (Last 5s.)", List.of("+2 Kismet Feather (Dungeon Sack)"), 0);
        assertEquals("5", stock.text(0));
    }

    @Test
    void everyProfileHasItsOwnSack() {
        sack("5");
        profile = "me/mango";
        assertEquals("3+", stock.text(3));
        assertFalse(stock.none(0));
        sack("0");
        assertTrue(stock.none(0));
        profile = "me/apple";
        assertEquals("8", stock.text(3));
    }

    @Test
    void aSackSeenBeforeTheProfileWasNamedIsThatProfiles() {
        profile = "me/unknown";
        sack("5");
        profile = "me/apple";
        stock.named("me/unknown", profile);
        assertEquals("5", stock.text(0));
        assertEquals(1, s.sackKismets.size());
    }

    @Test
    void kismetsThatAChatModPutInOneLine() {
        sack("9");
        now += 60_000;
        stock.used("You used a Kismet Feather! (x5)", 0);
        assertEquals("4", stock.text(0));
        stock.used("You used a Kismet Feather! (x5)", 0);
        assertEquals("4", stock.text(0), "The same line again");
        stock.used("You used a Kismet Feather! (x6)", 0);
        assertEquals("3", stock.text(0));
    }
}
