package dev.lokaa.tyche.core;

import org.junit.jupiter.api.Test;

import java.util.Locale;

import static org.junit.jupiter.api.Assertions.assertEquals;

class TrackerStatsTest {

    @Test
    void leftOutWritesNumbersTheSameInEveryLanguage() {
        Locale before = Locale.getDefault();
        try {
            Locale.setDefault(Locale.GERMANY);
            TrackerStats.Bucket b = new TrackerStats.Bucket();
            b.missing = 1234;
            assertEquals("* Leaves out 1,234 things", b.leftOut());
        } finally {
            Locale.setDefault(before);
        }
    }
}
