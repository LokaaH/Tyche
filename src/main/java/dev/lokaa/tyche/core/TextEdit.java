package dev.lokaa.tyche.core;

/** What is typed in a text box: the text, the cursor and what is selected. The menu draws it and passes the keys on. */
public final class TextEdit {

    private static final int LONGEST = 256;

    private String text;
    /** Where the cursor is, and where the selection that ends there began. */
    private int cursor, anchor;

    /** Starts with everything selected, so that typing replaces it. */
    public TextEdit(String text) {
        this.text = text;
        selectAll();
    }

    public String text() {
        return text;
    }

    public int cursor() {
        return cursor;
    }

    public int from() {
        return Math.min(cursor, anchor);
    }

    public int to() {
        return Math.max(cursor, anchor);
    }

    public String selected() {
        return text.substring(from(), to());
    }

    public void selectAll() {
        anchor = 0;
        cursor = text.length();
    }

    /** Puts the text in place of what is selected. */
    public void insert(String typed) {
        String clean = typed.replaceAll("\\p{Cntrl}", "");
        int room = LONGEST - (text.length() - (to() - from()));
        if (clean.length() > room) clean = clean.substring(0, Math.max(0, room));
        replace(from(), to(), clean);
    }

    private void replace(int from, int to, String by) {
        text = text.substring(0, from) + by + text.substring(to);
        cursor = anchor = from + by.length();
    }

    /** Backspace: removes what is selected, else the character or, with {@code word}, the word before the cursor. */
    public void backspace(boolean word) {
        if (from() != to()) replace(from(), to(), "");
        else if (cursor > 0) replace(step(-1, word), cursor, "");
    }

    /** The same for the Delete key and what is after the cursor. */
    public void delete(boolean word) {
        if (from() != to()) replace(from(), to(), "");
        else if (cursor < text.length()) replace(cursor, step(1, word), "");
    }

    /**
     * Moves the cursor one character or word.
     *
     * @param by     -1 to the left, 1 to the right
     * @param select keeps selecting from where the selection began
     */
    public void move(int by, boolean word, boolean select) {
        if (!select && from() != to()) to(by < 0 ? from() : to(), false);
        else to(step(by, word), select);
    }

    /** Moves the cursor to this place in the text. */
    public void to(int at, boolean select) {
        cursor = Math.clamp(at, 0, text.length());
        if (!select) anchor = cursor;
    }

    private int step(int by, boolean word) {
        int at = cursor;
        if (by < 0 && at == 0 || by > 0 && at == text.length()) return at;
        if (!word) return text.offsetByCodePoints(at, by);
        if (by < 0) {
            while (at > 0 && text.charAt(at - 1) == ' ') at--;
            while (at > 0 && text.charAt(at - 1) != ' ') at--;
        } else {
            while (at < text.length() && text.charAt(at) != ' ') at++;
            while (at < text.length() && text.charAt(at) == ' ') at++;
        }
        return at;
    }
}
