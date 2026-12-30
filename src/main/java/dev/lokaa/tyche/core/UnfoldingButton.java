package dev.lokaa.tyche.core;

/**
 * A small icon that unfolds into a button with words, over the controls beside it. It stays open while the mouse is anywhere on the two,
 * so that the words can be clicked as well as the icon. It opens only once the mouse has rested on the icon, so that passing over it on
 * the way to those controls doesn't put a reset in their place. A click leaves it open, so that a second one can't land on what is below.
 */
public final class UnfoldingButton {

    static final long REST_MS = 200;

    private boolean open = false;
    /** When the mouse came to the icon, or -1 while it isn't there. */
    private long restingSince = -1;

    /**
     * For every frame. Returns whether it is open.
     *
     * @param onIcon whether the mouse is on the icon
     * @param onAll  whether it is on the icon, the words or what is between them
     */
    public boolean update(boolean onIcon, boolean onAll, long now) {
        // The computer's clock can be put back.
        if (!onIcon) restingSince = -1;
        else if (restingSince < 0 || now < restingSince) restingSince = now;
        open = onAll && open || onIcon && now - restingSince >= REST_MS;
        return open;
    }

    /** It is out of sight. */
    public void close() {
        open = false;
        restingSince = -1;
    }
}
