package dev.lokaa.tyche.core;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.util.Set;
import java.util.TreeSet;

import static org.junit.jupiter.api.Assertions.*;

class TextSizesTest {

    @Test
    void takesTheNearestHeight() {
        assertEquals(8, TextSizes.nearest(3));
        assertEquals(13, TextSizes.nearest(13.4f));
        assertEquals(26, TextSizes.nearest(25.5f), "the sidebar at GUI scale 3, which used to be stretched");
        assertEquals(32, TextSizes.nearest(32.4f));
        assertEquals(34, TextSizes.nearest(33.5f));
        assertEquals(64, TextSizes.nearest(200));
    }

    /** Only what is smaller or larger than every height is resized, and there without a jump. */
    @Test
    void stretchesNothingInBetween() {
        for (float pixels = 7.5f; pixels <= 65; pixels += 0.1f) {
            assertEquals(1, TextSizes.enlarged(pixels), "at " + pixels);
            assertTrue(Math.abs(TextSizes.nearest(pixels) - pixels) <= (pixels > 32 ? 1.01f : 0.51f), "at " + pixels);
        }
        assertEquals(0.5f, TextSizes.enlarged(4));
        assertEquals(2, TextSizes.enlarged(128));
    }

    /** Without its definition a text would show as boxes, and the game only says so in its log. */
    @Test
    void everyHeightHasItsDefinition() throws IOException {
        Set<Integer> heights = new TreeSet<>();
        for (float pixels = 1; pixels < 100; pixels += 0.25f) heights.add(TextSizes.nearest(pixels));
        for (int height : heights) {
            for (String weight : new String[]{"regular", "bold"}) {
                try (InputStream in = getClass().getResourceAsStream("/assets/tyche/font/text/" + weight + "_" + height + ".json")) {
                    assertNotNull(in, weight + " " + height);
                    String text = new String(in.readAllBytes());
                    assertTrue(text.contains("\"size\": " + height + ",") && text.contains("inter_" + weight + ".ttf"), text);
                }
            }
        }
    }

    /** A letter that is only said to be in the font would show as a box, and one that is but isn't said to be in the game's letters. */
    @Test
    void knowsWhichLettersTheFontHas() throws IOException {
        for (String weight : new String[]{"regular", "bold"}) {
            Set<Integer> inside = letters("/assets/tyche/font/inter_" + weight + ".ttf");
            for (int letter = 0; letter < 0x10000; letter++) assertEquals(inside.contains(letter), TextSizes.has(letter), weight + " U+" + Integer.toHexString(letter));
        }
    }

    /** Reads which letters a font file has, from the table that Windows uses. */
    private Set<Integer> letters(String file) throws IOException {
        ByteBuffer font;
        try (InputStream in = getClass().getResourceAsStream(file)) {
            assertNotNull(in, file);
            font = ByteBuffer.wrap(in.readAllBytes());
        }
        int map = 0;
        for (int i = 0; i < font.getShort(4); i++) if (font.getInt(12 + i * 16) == 0x636D6170) map = font.getInt(12 + i * 16 + 8);
        int table = map + font.getInt(map + 8), pieces = font.getShort(table + 6) / 2;
        assertEquals(4, font.getShort(table), "the kind of table");
        Set<Integer> found = new TreeSet<>();
        for (int i = 0; i < pieces; i++) {
            int end = font.getChar(table + 14 + i * 2), start = font.getChar(table + 16 + pieces * 2 + i * 2);
            for (int letter = start; letter <= end && letter < 0xFFFF; letter++) found.add(letter);
        }
        return found;
    }
}
