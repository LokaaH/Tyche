package dev.lokaa.tyche.client;

import dev.lokaa.tyche.client.menu.Theme;
import dev.lokaa.tyche.core.ChatButton;
import dev.lokaa.tyche.core.DropNames;
import net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents;
import net.fabricmc.fabric.api.event.Event;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;
import net.minecraft.resources.Identifier;

import java.util.function.Consumer;

/**
 * One line that the mod puts in the chat. They all look alike: [TY] in the menu's colour, then soft grey text, with drops in the
 * colour of their rarity and good or bad news coloured on the words that carry it. What can be clicked has the menu's colour too.
 */
final class Chat {

    private static final int SOFT = 0xCBD5E1, MUTED = 0x94A3B8, BRIGHT = 0xF1F5F9;
    static final int GOOD = 0x4ADE80, WARN = 0xFBBF24, BAD = 0xFB7185;

    private final MutableComponent line = Component.empty();

    /** The line's buttons, and what the last one runs if a click beside it may press it too: see {@link ClickAnywhere}. */
    private int buttons = 0;
    private String command = null;
    private long lasts = ChatButton.LASTS;

    private Chat() {}

    /**
     * Hears every line of the chat before other mods' listeners, some of which hide the ones that the mod reads.
     *
     * @param phase a name for the listener's place among the others
     */
    static void hear(String phase, Consumer<Component> listener) {
        Identifier early = Identifier.fromNamespaceAndPath(TycheClient.MOD_ID, phase);
        ClientReceiveMessageEvents.ALLOW_GAME.addPhaseOrdering(early, Event.DEFAULT_PHASE);
        ClientReceiveMessageEvents.ALLOW_GAME.register(early, (message, overlay) -> {
            if (!overlay) listener.accept(message);
            return true;
        });
    }

    /** The colour that the player picked for the menu. */
    private static int accent() {
        return Theme.accentText() & 0xFFFFFF;
    }

    static Chat line() {
        return new Chat().add("[TY] ", accent());
    }

    static Chat line(String text) {
        return line().text(text);
    }

    /** A further line of what the last {@link #line} started: indented, without the prefix. */
    static Chat more() {
        return new Chat().add("  ", SOFT);
    }

    Chat text(String text) {
        for (DropNames.Part part : DropNames.split(text)) add(part, SOFT);
        return this;
    }

    /** An item by its id: the name, where the mod knows it. */
    Chat item(String id) {
        return add(DropNames.of(id), BRIGHT);
    }

    private Chat add(DropNames.Part part, int plain) {
        if (part.color() == 0) return add(part.text(), plain);
        line.append(Component.literal(part.text()).withStyle(ChatFormatting.getByCode(part.color())));
        return this;
    }

    /** Text with one part of it, where that is in it, in a colour of its own. */
    Chat text(String text, String part, int color) {
        int at = part == null ? -1 : text.indexOf(part);
        if (at < 0) return text(text);
        return text(text.substring(0, at)).add(part, color).text(text.substring(at + part.length()));
    }

    /** What a line is about: a name, a number, a setting's value. */
    Chat bright(String text) {
        return add(text, BRIGHT);
    }

    Chat muted(String text) {
        return add(text, MUTED);
    }

    Chat good(String text) {
        return add(text, GOOD);
    }

    Chat onOff(boolean on) {
        return on ? add("on", GOOD) : add("off", MUTED);
    }

    Chat add(String text, int color) {
        line.append(Component.literal(text).withStyle(st -> st.withColor(color)));
        return this;
    }

    /** @param does what a click does, shown under the mouse */
    Chat button(String label, String command, String does) {
        return button(label, command, does, ChatButton.LASTS);
    }

    /** @param lasts for how many milliseconds a click beside it presses it too, or 0 for never */
    Chat button(String label, String command, String does, long lasts) {
        button(label, new ClickEvent.RunCommand(command), does, accent());
        this.command = command;
        this.lasts = lasts;
        return this;
    }

    Chat copyButton(String text) {
        return button("Copy", new ClickEvent.CopyToClipboard(text), "Copy all of it", accent());
    }

    /** A button that only a click on it presses. */
    Chat button(String label, ClickEvent click, String does, int color) {
        buttons++;
        command = null;
        Style style = Style.EMPTY.withColor(color).withClickEvent(click).withHoverEvent(new HoverEvent.ShowText(Component.literal(does)));
        line.append(Component.empty().withStyle(style).append("[").append(Component.literal(label).withStyle(ChatFormatting.UNDERLINE)).append("]"));
        return this;
    }

    /** Text for when the mouse is over any part of the line so far that has none. */
    Chat hover(String text) {
        line.withStyle(st -> st.withHoverEvent(new HoverEvent.ShowText(Component.literal(text))));
        return this;
    }

    void send() {
        to(text -> {
            if (Minecraft.getInstance().player != null) Minecraft.getInstance().player.sendSystemMessage(text);
        });
    }

    void to(Consumer<Component> chat) {
        chat.accept(line);
        ClickAnywhere.LAST.shown(buttons, command, lasts, System.currentTimeMillis());
    }
}
