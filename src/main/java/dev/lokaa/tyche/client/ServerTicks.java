package dev.lokaa.tyche.client;

/**
 * Counts the server's ticks by the ping that Hypixel sends at the end of each one. Packets are handled in the order they were sent, so
 * once a ping is, everything from before it is here too. A server that sends none leaves the count where it is.
 */
public final class ServerTicks {

    private ServerTicks() {}

    private static long count = 0;
    private static int last = 0;

    /** @param id the ping's own number. Other mods found that 0, or the same one twice in a row, isn't the ping of a tick. */
    public static void ping(int id) {
        if (id == 0 || id == last) return;
        last = id;
        count++;
    }

    static long count() {
        return count;
    }
}
