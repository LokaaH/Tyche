package dev.lokaa.tyche.core;

import java.util.List;

/**
 * Finds the character that belongs to a name tag. On Hypixel an NPC's name stands on its own line above it, between its shop's
 * name and "CLICK". Each line is an entity of its own, so the name says where the character is but not which one it is.
 */
public final class NpcFinder {

    private NpcFinder() {}

    /** Text that floats in the world, and where the entity that carries it is. */
    public record Tag(String text, double x, double y, double z) {}

    /** A character with a player's body. {@code player} is true for a real one, who may be standing in the NPC. */
    public record Body(int id, double x, double y, double z, boolean player) {}

    /** A character stands right below its tag, so another one a block away isn't it. */
    private static final double ASIDE = 0.75;
    /** The entity of a tag can be well below the text it shows, so it can be on either side of the feet. */
    private static final double ABOVE_OR_BELOW = 4;

    /** The id of the character under a tag with a line that is exactly this name, or null. */
    public static Integer find(String name, List<Tag> tags, List<Body> bodies) {
        Integer best = null;
        double bestAside = ASIDE;
        for (Tag tag : tags) {
            if (BoostReader.plain(tag.text()).lines().noneMatch(l -> l.trim().equals(name))) continue;
            for (Body b : bodies) {
                double aside = Math.hypot(b.x() - tag.x(), b.z() - tag.z());
                if (b.player() || aside > bestAside || Math.abs(b.y() - tag.y()) > ABOVE_OR_BELOW) continue;
                best = b.id();
                bestAside = aside;
            }
        }
        return best;
    }
}
