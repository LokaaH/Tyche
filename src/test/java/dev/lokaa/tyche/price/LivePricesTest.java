package dev.lokaa.tyche.price;

import dev.lokaa.tyche.core.PriceBook;
import dev.lokaa.tyche.core.Settings;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.io.Reader;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Asks the real price sites, a handful of requests in all. Not part of the build: ./gradlew :checkLivePrices */
@Tag("live")
class LivePricesTest {

    /** The ways the mod asks Coflnet: with and without a rarity or a rune's level, for sales, for a dye's month and for the Bazaar's week. */
    @Test
    void understandsCoflnet() throws Exception {
        Settings s = new Settings();
        PriceBook book = new PriceBook();
        List<String> problems = new CopyOnWriteArrayList<>();
        Coflnet coflnet = new Coflnet(new Site());
        AuctionPrices listings = new AuctionPrices(book, coflnet, (settings, tag) -> {}, problems::add);
        AveragePrices averages = new AveragePrices(book, coflnet, listings.queue, () -> 60_000, (settings, tag) -> {}, problems::add);
        List<String> listed = List.of("NECRON_HANDLE", "PET_SPIRIT", "RUNE_BITE"), sold = List.of("NECRON_HANDLE", "DYE_NECRON", "RUNE_ZOMBIE_SLAYER", "RUNE_SOULTWIST", "RECOMBOBULATOR_3000");
        for (String tag : listed) listings.queue.add(s, tag);
        for (String tag : sold) averages.refresh(s, tag, tag.equals("RECOMBOBULATOR_3000"), 0);

        long end = System.currentTimeMillis() + 60_000;
        while (listed.stream().anyMatch(listings.queue::queued) || sold.stream().anyMatch(averages.queue::queued)) {
            assertTrue(System.currentTimeMillis() < end, "No answers in a minute");
            Thread.sleep(50);
        }
        assertTrue(problems.stream().noneMatch(p -> p.contains("HTTP 403")), "Coflnet refuses this address, which says nothing about the mod. Try from another one.");
        assertEquals(List.of(), problems);
        for (String tag : listed) {
            System.out.printf("%s lowest BIN %,.0f%n", tag, book.listing(tag));
            assertTrue(book.listing(tag) > 0, tag);
        }
        for (String tag : sold) {
            assertTrue(book.average(tag) != null && book.average(tag).sellOffer() > 0, tag);
            System.out.printf("%s median %,.0f (%s)%n", tag, book.average(tag).sellOffer(), book.average(tag).source());
        }
    }

    @Test
    void understandsTheBazaar() throws Exception {
        try (Reader answer = new Site().get(new Settings().bazaarUrl)) {
            Map<String, BazaarPrices.Quote> all = BazaarPrices.readBazaar(answer);
            assertTrue(all.get("KISMET_FEATHER").buy() > 0);
            System.out.printf("%d Bazaar items, a Kismet Feather costs %,.0f%n", all.size(), all.get("KISMET_FEATHER").buy());
        }
    }
}
