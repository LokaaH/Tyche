package dev.lokaa.tyche.client;

import dev.lokaa.tyche.core.Every;
import dev.lokaa.tyche.core.NpcFinder;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Avatar;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.player.Player;

import java.util.ArrayList;
import java.util.List;

/** Outlines the NPC the boost check sends the player to, the way the Glowing effect does. Only this client sees it. */
public final class NpcHighlight {

    private NpcHighlight() {}

    /** The colour of the check's buttons. */
    static final int COLOR = 0xFF55FFFF;
    private static final long LOOK_EVERY_MS = 250;

    private static Entity npc = null;
    private static long lookedAt = 0;

    /** Called every tick with who to outline, or null for nobody. */
    static void look(String name) {
        Minecraft mc = Minecraft.getInstance();
        if (name == null || mc.level == null) {
            npc = null;
            lookedAt = 0;
            return;
        }
        long now = System.currentTimeMillis();
        if (!Every.due(now, lookedAt, LOOK_EVERY_MS)) return;
        lookedAt = now;
        List<NpcFinder.Tag> tags = new ArrayList<>();
        List<NpcFinder.Body> bodies = new ArrayList<>();
        for (Entity e : mc.level.entitiesForRendering()) {
            NpcFinder.Tag tag = tag(e);
            if (tag != null) tags.add(tag);
            // Accounts have random ids, which are version 4. Hypixel gives its NPCs others (SkyHanni tells them apart by this too).
            if (e instanceof Avatar) bodies.add(new NpcFinder.Body(e.getId(), e.getX(), e.getY(), e.getZ(), e instanceof Player && e.getUUID().version() == 4 || e == mc.player));
        }
        Integer id = NpcFinder.find(name, tags, bodies);
        npc = id == null ? null : mc.level.getEntity(id);
    }

    /** What this entity has written in the air and where, or null for one that has nothing. */
    static NpcFinder.Tag tag(Entity e) {
        Component text = e instanceof ArmorStand ? e.getCustomName() : e instanceof Display.TextDisplay d ? d.getText() : null;
        return text == null ? null : new NpcFinder.Tag(text.getString(), e.getX(), e.getY(), e.getZ());
    }

    /** The colour to outline this entity in, or 0 for none. */
    public static int outline(Entity entity) {
        return entity == npc ? COLOR : 0;
    }
}
