package dev.lokaa.tyche.price;

/** Who waits for a lookup, the most urgent first. */
enum Need {
    /** The open chest holds the item, or a menu shows its price. */
    NOW,
    /** The open chest could have held it, so the verdict may hang on it. */
    SOON,
    /** Nobody yet: it is only looked up so that its price is there when a chest opens. */
    AHEAD
}
