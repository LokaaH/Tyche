package dev.lokaa.tyche.client;

/**
 * Counts the server's ticks by the ping that Hypixel sends at the end of each one. Packets are handled in the order they were sent, so
 * once a ping is, everything from before it is here too. A server that sends none leaves the count where it is.
 */
public final class ServerTicks {

    private ServerTicks() {}

    private static long count = 0;

    public static void ping() {
        count++;
    }

    static long count() {
        return count;
    }
}
