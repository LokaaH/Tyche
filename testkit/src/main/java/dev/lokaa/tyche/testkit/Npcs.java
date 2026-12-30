package dev.lokaa.tyche.testkit;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.decoration.Mannequin;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/** Elizabeth with her three lines of text, as on Hypixel. A click on her opens her menu. */
final class Npcs {

    private Npcs() {}

    private static final List<Entity> SPAWNED = new ArrayList<>();
    private static Consumer<ServerPlayer> shop = p -> {};

    static void elizabeth(ServerPlayer player) {
        spawn(player, "COMMUNITY SHOP", "Elizabeth", ChatFormatting.LIGHT_PURPLE, p -> Boosts.communityShop(p, false));
    }

    private static void spawn(ServerPlayer player, String title, String name, ChatFormatting color, Consumer<ServerPlayer> opens) {
        clear();
        // Those that were saved with the world while the player was in another dimension came back as others.
        player.level().getEntitiesOfClass(Entity.class, player.getBoundingBox().inflate(16), e -> e instanceof Mannequin || e instanceof ArmorStand).forEach(Entity::discard);
        shop = opens;
        Vec3 ahead = Vec3.directionFromRotation(0, player.getYRot());
        // Within reach of a click.
        Vec3 at = player.position().add(ahead.scale(2.5));
        character(player, at);
        line(player, at, 0.6, Component.literal(title).withStyle(ChatFormatting.GOLD, ChatFormatting.BOLD));
        line(player, at, 0.3, Component.literal(name).withStyle(color));
        line(player, at, 0, Component.literal("CLICK").withStyle(ChatFormatting.GOLD, ChatFormatting.BOLD));
        // Someone else close by, who must not be taken for them.
        Vec3 beside = at.add(new Vec3(-ahead.z, 0, ahead.x).scale(1.5));
        character(player, beside);
        line(player, beside, 0, Component.literal("Warp To Security Hall").withStyle(ChatFormatting.AQUA));
    }

    private static void character(ServerPlayer player, Vec3 at) {
        Mannequin m = new Mannequin(EntityTypes.MANNEQUIN, player.level());
        m.setYRot(player.getYRot() + 180);
        m.setYHeadRot(player.getYRot() + 180);
        add(player.level(), m, at);
    }

    private static void line(ServerPlayer player, Vec3 at, double up, Component text) {
        ArmorStand stand = new ArmorStand(EntityTypes.ARMOR_STAND, player.level());
        stand.setCustomName(text);
        stand.setCustomNameVisible(true);
        stand.setInvisible(true);
        add(player.level(), stand, at.add(0, up, 0));
    }

    private static void add(ServerLevel level, Entity e, Vec3 at) {
        e.setPos(at);
        e.setNoGravity(true);
        level.addFreshEntity(e);
        SPAWNED.add(e);
    }

    /** Returns true when it was one of them. */
    static boolean clicked(ServerPlayer player, Entity entity) {
        if (!SPAWNED.contains(entity)) return false;
        shop.accept(player);
        return true;
    }

    static void clear() {
        SPAWNED.forEach(Entity::discard);
        SPAWNED.clear();
    }
}
