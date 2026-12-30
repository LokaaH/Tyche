package dev.lokaa.tyche.core;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class ChatButtonTest {

    private final ChatButton button = new ChatButton();

    @Test
    void pressesTheNewestOnce() {
        assertNull(button.press(0), "nothing was shown");
        button.shown(1, "/tyche rng open M5", 0);
        button.shown(1, "/tyche rng open M7", 10);
        button.shown(0, null, 20); // a line without buttons
        assertEquals("/tyche rng open M7", button.press(30));
        assertNull(button.press(31));
    }

    @Test
    void onlyForAMinute() {
        button.shown(1, "/tyche rng open M7", 1_000);
        assertNull(button.press(1_000 + ChatButton.LASTS));
        button.shown(1, "/tyche rng open M7", 1_000);
        assertEquals("/tyche rng open M7", button.press(999 + ChatButton.LASTS));
    }

    /** Yes and No, or a button that erases something. The older button doesn't come back for it. */
    @Test
    void neverGuessesOrErases() {
        button.shown(1, "/tyche rng open M7", 0);
        button.shown(2, "/tyche kuudra mandible no", 1);
        assertNull(button.press(2));
        button.shown(1, "/tyche rng open M7", 3);
        button.shown(1, null, 4);
        assertNull(button.press(5));
    }

    @Test
    void goneOnceSomethingWasClicked() {
        button.shown(1, "/tyche rng open M7", 0);
        button.clear();
        assertNull(button.press(1));
    }
}
