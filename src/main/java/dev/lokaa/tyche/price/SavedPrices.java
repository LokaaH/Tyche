package dev.lokaa.tyche.price;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import dev.lokaa.tyche.config.JsonFile;
import dev.lokaa.tyche.core.PriceBook;

import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Keeps the prices that take a request each on the disk, and that of a Kismet Feather, with their age. The first chest after starting
 * the game then only waits for the listings of now, and not for the week's sales as well. It also keeps the {@link LastFloors}.
 */
final class SavedPrices {

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

    /** The file's contents. */
    private static final class Saved {
        Map<String, PriceBook.Kept> prices = new LinkedHashMap<>();
        /** When a chest of each floor or Kuudra tier was last opened. Null in files of older versions. */
        Map<String, Long> floors;
        /** The one Bazaar price kept, to show until the Bazaar answers. Null in files of older versions. */
        PriceBook.KismetPrice kismet;
    }

    private final PriceBook book;
    private final LastFloors floors;
    private final Path file;
    private final long afterMs;
    private final AtomicBoolean due = new AtomicBoolean();

    /** @param afterMs how long a change waits for others, so that a table's prices are written once */
    SavedPrices(PriceBook book, LastFloors floors, Path file, long afterMs) {
        this.book = book;
        this.floors = floors;
        this.file = file;
        this.afterMs = afterMs;
        Saved saved = JsonFile.read(file, GSON, Saved.class, s -> {
            if (s.prices == null) throw new IllegalStateException("no prices");
            return s;
        });
        if (saved == null) return;
        book.restore(saved.prices, System.currentTimeMillis());
        book.restoreKismet(saved.kismet, System.currentTimeMillis());
        if (saved.floors != null) floors.restore(saved.floors, System.currentTimeMillis());
    }

    /** Has the prices written soon. */
    void changed() {
        if (due.compareAndSet(false, true)) CompletableFuture.delayedExecutor(afterMs, TimeUnit.MILLISECONDS).execute(this::saveNow);
    }

    /** One at a time, or an older save could be the last one written. */
    synchronized void saveNow() {
        if (!due.compareAndSet(true, false)) return;
        Saved now = new Saved();
        now.prices = book.keep();
        now.floors = floors.keep();
        now.kismet = book.kismet();
        JsonFile.write(file, GSON, now);
    }
}
