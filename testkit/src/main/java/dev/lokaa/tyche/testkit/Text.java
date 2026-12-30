package dev.lokaa.tyche.testkit;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;

/** Names and chat lines. */
final class Text {

    private Text() {}

    private static final String[] ROMAN = {"", "I", "II", "III", "IV", "V", "VI", "VII", "VIII", "IX", "X"};

    static String roman(int n) {
        return ROMAN[n];
    }

    /** "Master Mode The Catacombs - Floor VII" for M7. */
    static String runName(String floorId) {
        return (floorId.startsWith("M") ? "Master Mode " : "") + "The Catacombs - Floor " + roman(floorId.charAt(1) - '0');
    }

    /** A line that imitates Hypixel's. */
    static void plain(ServerPlayer player, String text, ChatFormatting color) {
        player.sendSystemMessage(Component.literal(text).withStyle(color));
    }

    /** A line from the test kit itself, marked so it can't be taken for Hypixel's or the mod's. */
    static void kit(ServerPlayer player, String text) {
        player.sendSystemMessage(Component.literal("[Test kit] ").withStyle(ChatFormatting.AQUA)
                .append(Component.literal(text).withStyle(ChatFormatting.WHITE)));
    }

    /** The title of a run's screen at Croesus, shorter than in chat. Skyblocker and Odin match it like this. */
    static String runTitle(String floorId) {
        return runName(floorId).replace("Master Mode The ", "Master ").replaceFirst("^The ", "");
    }
}
