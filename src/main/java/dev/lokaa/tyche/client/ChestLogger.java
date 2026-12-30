package dev.lokaa.tyche.client;

import dev.lokaa.tyche.config.LineFile;
import dev.lokaa.tyche.core.ChestCosts;
import dev.lokaa.tyche.core.ChestLog;
import dev.lokaa.tyche.core.ChestReading;
import dev.lokaa.tyche.core.CroesusRuns;
import dev.lokaa.tyche.core.LootTables;

import java.nio.file.Path;
import java.time.ZoneId;

/** Shows the chests of the open menu to {@link ChestCosts}, and to the {@link ChestLog} while its setting is on. */
final class ChestLogger {

    private ChestLogger() {}

    private static LineFile file;
    private static ChestLog log;

    static void init(Path path) {
        file = new LineFile(path, ChestLog.HEADER);
        log = new ChestLog(() -> KismetClient.settings().chestLog, floor -> KismetClient.meter(floor).known(), file::add);
    }

    /** A dungeon run ended, before its score is added to the meter. */
    static void finished() {
        log.finished(CroesusWatcher.runs().open(), KismetClient.settings());
    }

    /** A chest that is open or listed in its run's menu. Called several times a second. */
    static void see(ChestReading chest) {
        CroesusRuns.Run run = CroesusWatcher.runs().open();
        if (run != null && run.floor != null && !chest.alreadyOpened()
                && KismetClient.settings().chestCosts.see(LootTables.chest(run.floor, chest.title().replaceFirst(" Chest$", "")), chest)) KismetClient.saveSettings();
        if (KismetClient.settings().chestLog) log.see(run, chest);
    }

    static void close() {
        // Which chests are written down is saved with their runs.
        if (log.close(KismetClient.settings(), KismetClient.book(), System.currentTimeMillis(), ZoneId.systemDefault())) CroesusWatcher.changed();
    }

    static Path path() {
        return file.path();
    }

    static String summary() {
        return ChestLog.summary(file.read());
    }
}
