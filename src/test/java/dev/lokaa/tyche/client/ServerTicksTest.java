package dev.lokaa.tyche.client;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class ServerTicksTest {

    @Test
    void countsEachTickOnce() {
        long before = ServerTicks.count();
        for (int id : new int[]{-1, -2, -2, 0, -3, 0, -3, 5}) ServerTicks.ping(id);
        assertEquals(before + 4, ServerTicks.count());
    }
}
