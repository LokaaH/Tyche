package dev.lokaa.tyche.core;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class ChatButtonTest {

    private final ChatButton button = new ChatButton();

    @Test
    void pressesTheNewestOnce() {
        assertNull(button.press(0), "nothing was shown");
        button.shown(1, "/tyche rng open M5", ChatButton.LASTS, 0);
        button.shown(1, "/tyche rng open M7", ChatButton.LASTS, 10);
        button.shown(0, null, ChatButton.LASTS, 20); // a line without buttons
        assertEquals("/tyche rng open M7", button.press(30));
        assertNull(button.press(31));
    }

    @Test
    void onlyForAMinute() {
        button.shown(1, "/tyche rng open M7", ChatButton.LASTS, 1_000);
        assertNull(button.press(1_000 + ChatButton.LASTS));
        button.shown(1, "/tyche rng open M7", ChatButton.LASTS, 1_000);
        assertEquals("/tyche rng open M7", button.press(999 + ChatButton.LASTS));
    }

    /** A line can give its button less time, or none at all. Even then no older button is pressed in its place. */
    @Test
    void someLastShorter() {
        button.shown(1, "/tyche setup continue", 5_000, 1_000);
        assertEquals("/tyche setup continue", button.press(5_999));
        button.shown(1, "/tyche rng open M7", ChatButton.LASTS, 0);
        button.shown(1, "/tyche setup continue", 5_000, 1_000);
        assertNull(button.press(6_000));
        button.shown(1, "/tyche rng open M7", ChatButton.LASTS, 0);
        button.shown(1, "/tyche setup continue", 0, 1_000);
        assertNull(button.press(1_000));
        assertNull(button.press(1_001));
    }

    /** Yes and No, or a button that erases something. The older button doesn't come back for it. */
    @Test
    void neverGuessesOrErases() {
        button.shown(1, "/tyche rng open M7", ChatButton.LASTS, 0);
        button.shown(2, "/tyche kuudra mandible no", ChatButton.LASTS, 1);
        assertNull(button.press(2));
        button.shown(1, "/tyche rng open M7", ChatButton.LASTS, 3);
        button.shown(1, null, ChatButton.LASTS, 4);
        assertNull(button.press(5));
    }

    @Test
    void goneOnceSomethingWasClicked() {
        button.shown(1, "/tyche rng open M7", ChatButton.LASTS, 0);
        button.clear();
        assertNull(button.press(1));
    }
}
