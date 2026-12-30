package dev.lokaa.tyche.config;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Carries over what the mod saved before it was renamed: kismetcalc.json, kismetcalc-tracker.json and all the others become tyche.json,
 * tyche-tracker.json and so on.
 */
public final class OldFiles {

    private static final Logger LOG = LoggerFactory.getLogger("tyche");
    private static final String OLD = "kismetcalc", NEW = "tyche";

    private OldFiles() {}

    /**
     * Renames the old files in the config folder. Has to run before anything of the mod is read or saved. A file that already exists
     * under its new name is never replaced, and its old one then stays as it is.
     */
    public static void rename(Path config) {
        if (!Files.isDirectory(config)) return;
        try (DirectoryStream<Path> files = Files.newDirectoryStream(config, OLD + "[.-]*")) {
            for (Path old : files) {
                Path now = config.resolve(NEW + old.getFileName().toString().substring(OLD.length()));
                if (!Files.isRegularFile(old) || Files.exists(now)) continue;
                rename(old, now);
            }
        } catch (IOException | RuntimeException e) {
            LOG.warn("Couldn't look for the mod's old files in {}: {}", config, e.toString());
        }
    }

    private static void rename(Path old, Path now) {
        try {
            Files.move(old, now);
        } catch (IOException e) {
            // On Windows a file that another program has open can often still be copied.
            try {
                Files.copy(old, now);
            } catch (IOException copy) {
                LOG.warn("Couldn't rename {} to {} ({}) or copy it: {}", old, now.getFileName(), e, copy.toString());
            }
        }
    }
}
