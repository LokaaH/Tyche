package dev.lokaa.tyche.core;

/**
 * Notices that the player changed servers: by the game's world, which is a new one on every server, or by the server's name on the
 * sidebar, in case the world ever stays the same. A sidebar without a name says nothing, because it is often empty for a moment.
 */
public final class ServerWatch {

    private Object world = null;
    private String server = null;

    /** Whether this isn't the world of the last call. */
    public boolean world(Object now) {
        if (now == world) return false;
        world = now;
        server = null;
        return true;
    }

    /** Whether the sidebar names another server than before in the same world. */
    public boolean sidebar(TrackerText.Area area) {
        if (area.server() == null) return false;
        boolean changed = server != null && !server.equals(area.server());
        server = area.server();
        return changed;
    }
}
