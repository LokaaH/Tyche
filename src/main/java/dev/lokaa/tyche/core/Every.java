package dev.lokaa.tyche.core;

/** For what is looked at again a few times a second. */
public final class Every {

    private Every() {}

    /**
     * Whether it is time again. The computer's clock can be set back, by itself too when it corrects its time, and what was looked at
     * later than now would then stand still until it is as late again.
     *
     * @param last when it was last looked at
     */
    public static boolean due(long now, long last, long ms) {
        return now < last || now - last >= ms;
    }
}
