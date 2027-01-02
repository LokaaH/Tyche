package dev.lokaa.tyche.client;

import com.mojang.blaze3d.platform.InputConstants;
import dev.lokaa.tyche.client.draw.Canvas;
import dev.lokaa.tyche.core.AbiphoneCall;
import dev.lokaa.tyche.core.BoostReader;
import dev.lokaa.tyche.core.ChestQuality;
import dev.lokaa.tyche.core.DropBoosts;
import dev.lokaa.tyche.core.DropBoosts.Source;
import dev.lokaa.tyche.core.Every;
import dev.lokaa.tyche.core.Settings;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/**
 * The guided check for boosts that change chest loot, modelled on SkyblockOverhaul's Magic Find guide. The boost menus
 * are read whenever they are open. After /tyche setup the item to click next is outlined too, with a panel beside the menu
 * that lists the steps. The buttons in the panel open any step's menu with its command, without leaving the open one first.
 * It never clicks or runs a command itself. The menus on the way to a boost menu get the same outline and panel, but only
 * while the guide is at that step.
 *
 * <p>The guide ends when every menu was read or the player leaves it: by closing its menu, with Stop in the panel, by opening
 * another boost menu than the next one, or by not opening the next one in time. After that boost menus look and click as they
 * always do. /tyche setup continue goes on where it was left.
 */
final class BoostGuide {

    private BoostGuide() {}

    private static final int GREEN_FILL = Overlay.GREEN & 0xFFFFFF | 0x50000000;
    private static final long READ_EVERY_MS = 250;
    /** While a page isn't all there yet, because every moment of it is waited for. */
    private static final long LOADING_EVERY_MS = 50;
    /** Longer than this without a read means the player left the menus, so half-read pages are dropped. */
    private static final long LEFT_MENUS_MS = 15_000;

    /** Most pages are read faster than this, so the panel only says that it is reading one that takes longer. */
    private static final long SAY_READING_MS = 1000;

    /** The item that closes a menu on Hypixel. */
    private static final String CLOSE = "Close";

    private static final BoostReader READER = new BoostReader();
    private static boolean guiding = false;
    /** Menus read since the guide started. An earlier read can be out of date, so the guide visits all of them. */
    private static final List<Source> DONE = new ArrayList<>();

    private static Object lastScreen = null;
    /** The screen on which a menu was read to its end. */
    private static Object readOn = null;
    private static long lastRead = 0;
    private static BoostReader.Page page = null;
    /** Since when the open page hasn't been read, or lacks the item that leads on. */
    private static long unreadSince = 0;
    /** The open menu is one of /sblevels. */
    private static boolean inLevels = false;
    /** What the panel last said to do in the menu of {@link #toldFor}. It stays up while that menu's next page arrives. */
    private static String told = "";
    private static Source toldFor = null;
    /** What the last read found to draw, kept because working it out on every frame is wasteful. */
    private static Slot outlined = null;
    private static BoostPanel panel = null;
    /** The step to go on from. A button can jump ahead, and what was skipped then comes last. */
    private static Source current = Source.values()[0];

    /** For how long a click anywhere in the chat presses [Continue]. */
    private static final long CONTINUE_MS = 5_000;
    /**
     * That a click anywhere may press the next [Continue]. Only once until another menu is read, because stopping the check puts a new one in the
     * chat, and the next stray click there would open it once more.
     */
    private static boolean continueAnywhere = true;

    /** When the guide ends unless one of its screens is open by then. */
    private static long endsAt = 0;
    /** Bridges the moment between two menus. */
    private static final long BETWEEN_MENUS_MS = 1000;
    /** Time to get to the next menu once it was asked for, since a warp leaves the player to walk to an NPC. */
    private static final long GET_THERE_MS = 120_000;
    /** The next menu was asked for and hasn't opened yet. */
    private static boolean waiting = false;

    /** The step that the last warp was for, or null. */
    private static Source warped = null;

    /** Until when more clicks are ignored, because the next menu was just asked for. A click after that asks again. */
    private static long openingUntil = 0;
    private static final long OPENING_MS = 1000;
    /** Whose menu the last click tried to open with a call, and how that goes. When it isn't answered, the [Warp] button is suggested. */
    private static Source called = null;
    private static final AbiphoneCall CALL = new AbiphoneCall();
    /** The left button went down on a click the guide took, so its release belongs to the guide too. */
    private static boolean tookPress = false;

    static void register() {
        ClientTickEvents.END_CLIENT_TICK.register(BoostGuide::tick);
    }

    /** Ends the guide once the player has been away from its screens for too long, however they left. */
    private static void tick(Minecraft mc) {
        NpcHighlight.look(guiding && waiting ? current.npc : null);
        if (!guiding) return;
        long now = System.currentTimeMillis();
        if (mc.gui.screen() instanceof BoostStartScreen || mc.gui.screen() != null && mc.gui.screen() == lastScreen) {
            endsAt = Math.max(endsAt, now + BETWEEN_MENUS_MS);
        } else if (now > endsAt) {
            leave();
        }
    }

    /** Starts the guide from the beginning, on a screen with buttons to every menu. */
    static void start() {
        continueAnywhere = true;
        restart();
    }

    private static void restart() {
        DONE.clear();
        current = Source.values()[0];
        toldFor = null;
        begin();
    }

    /** Goes on with what is left of a check that ended early, or starts one when nothing is. */
    static void resume() {
        if (DONE.isEmpty() || next() == null) restart();
        else begin();
    }

    private static void begin() {
        take();
        // Next tick, because the chat screen closes itself after running the command.
        Minecraft mc = Minecraft.getInstance();
        mc.schedule(() -> mc.gui.setScreen(new BoostStartScreen()));
    }

    private static void take() {
        guiding = true;
        READER.restart();
        openingUntil = 0;
        called = null;
        // A boost menu that is still open until the first screen comes wasn't opened during the guide, so it doesn't end it.
        lastScreen = Minecraft.getInstance().gui.screen();
        readOn = null;
        panel = null;
        waiting = false;
        endsAt = System.currentTimeMillis() + BETWEEN_MENUS_MS;
    }

    /** The first menu from the current step on that wasn't read since the guide started, or null when all were. */
    private static Source next() {
        Source[] all = Source.values();
        for (int i = 0; i < all.length; i++) {
            Source s = all[(current.ordinal() + i) % all.length];
            if (!DONE.contains(s)) return s;
        }
        return null;
    }

    /** Goes to this step because the player clicked for it: with a call, or else with the command that opens the menu or warps. */
    private static void go(Source step, boolean call) {
        go(step, call, true);
    }

    /** [Warp again] in chat. It also goes on with a check that ended while the player was on the way. */
    static void warpAgain() {
        var player = Minecraft.getInstance().player;
        if (warped == null || player == null) return;
        if (DONE.contains(warped)) {
            player.connection.sendCommand(warped.command.substring(1));
            return;
        }
        if (!guiding) take();
        openingUntil = 0;
        go(warped, false, false);
    }

    private static void go(Source step, boolean call, boolean say) {
        var player = Minecraft.getInstance().player;
        long now = System.currentTimeMillis();
        if (!guiding || player == null || now < openingUntil) return;
        openingUntil = now + OPENING_MS;
        waiting = true;
        endsAt = now + GET_THERE_MS;
        current = step;
        if (call) {
            // This menu stays open, for the button that warps when nobody answers.
            called = step;
            CALL.start(now);
            player.connection.sendCommand(step.call.substring(1));
            return;
        }
        // Closed first, because a warp within the hub would leave this menu open.
        if (step.warpsTo != null) player.closeContainer();
        player.connection.sendCommand(step.command.substring(1));
        // No menu is open now, so chat says what to do and its button can be clicked.
        if (step.warpsTo == null) return;
        warped = step;
        if (say) {
            Chat.line("Talk to ").bright(step.npc).text(" for the " + step.menu + ". ").button("Warp again", "/tyche setup warp", "Warp to " + step.warpsTo).send();
        }
    }

    static void onChat(String line) {
        if (guiding && called != null) CALL.chat(line, System.currentTimeMillis());
        // Hypixel's words when a palette is used up.
        if (line.startsWith("You mix the 7 colors present on the palette")) palette(true);
    }

    /** Called for every press on a boost menu. Returns true when it goes to the guide and must not reach the menu. */
    static boolean onClick(AbstractContainerScreen<?> screen, MouseButtonEvent click) {
        tookPress = false;
        if (click.button() != InputConstants.MOUSE_BUTTON_LEFT || !guiding || screen != lastScreen) return false;
        // Beside its buttons the panel does nothing, but the menu would take it for a click outside.
        tookPress = pressPanel(click) || panel != null && panel.contains(click.x(), click.y());
        if (!tookPress && onClose(screen, click.x(), click.y())) leave();
        return tookPress;
    }

    /** A left click on the first screen. */
    static void onStartClick(MouseButtonEvent click) {
        if (guiding) pressPanel(click);
    }

    private static boolean pressPanel(MouseButtonEvent click) {
        BoostPanel.Button button = panel == null ? null : panel.at(click.x(), click.y());
        if (button == null) return false;
        button.click().run();
        return true;
    }

    static boolean onRelease(int button) {
        if (button != InputConstants.MOUSE_BUTTON_LEFT || !tookPress) return false;
        tookPress = false;
        return true;
    }

    /** Called after every key press on a boost menu. The key that closes the menu also ends the guide. */
    static void onKey(Object screen) {
        if (screen == lastScreen && Minecraft.getInstance().gui.screen() != screen) leave();
    }

    /** Ends the guide because the player left it, and says so once. */
    static void leave() {
        if (!guiding) return;
        stop();
        String at = DONE.isEmpty() ? ". " : " at " + DONE.size() + "/" + Source.values().length + ". ";
        Chat.line("Boost check stopped" + at).button("Continue", "/tyche setup continue", "Go on where you stopped", continueAnywhere ? CONTINUE_MS : 0).send();
        continueAnywhere = false;
    }

    /** Stop in the panel: the menu stays open and is the player's again. */
    private static void stopClicked() {
        if (Minecraft.getInstance().gui.screen() instanceof BoostStartScreen start) start.onClose();
        else leave();
    }

    static void stop() {
        guiding = false;
        NpcHighlight.look(null);
    }

    static void status(Consumer<Component> chat) {
        DropBoosts b = TycheClient.settings().boosts;
        Chat.line("What boosts your chest loot:").to(chat);
        for (Source s : Source.values()) result(Chat.more(), s, b.checked(s), b.describe(s)).to(chat);
        Settings now = TycheClient.settings();
        if (now.mandibleUnknown()) MandibleQuestion.buttons(Chat.more().muted("- ").bright("Kuudra Mandible ").text("unlocked? ")).to(chat);
        else Chat.more().good("\u2714 ").bright("Kuudra Mandible ").text(now.kuudraMandible ? "unlocked" : "locked").to(chat);
        boolean used = Boolean.TRUE.equals(b.paintPalette);
        if (b.paintPalette == null) paletteButtons(Chat.more().muted("- ").bright("Refractive Paint Palette ").text("used up? ")).to(chat);
        else Chat.more().good("\u2714 ").bright("Refractive Paint Palette ").text(used ? "used up, +1% dye odds" : "not used").to(chat);
        String dyes = now.vincent.describe(System.currentTimeMillis());
        (dyes == null ? Chat.more().muted("- ") : Chat.more().good("\u2714 ")).bright("Vincent's dyes ").text(dyes == null ? "open /dyes to read" : dyes).to(chat);
    }

    private static Chat result(Chat line, Source s, boolean read, String found) {
        return (read ? line.good("\u2714 ") : line.muted("- ")).bright(s.menu + " ").text(found);
    }

    /** Whether the guide has something to do in the menu with this title: read it, or lead on from it. */
    static boolean isBoostMenu(String title) {
        return BoostReader.sourceOf(title) != null || BoostReader.leadsTo(title) != null;
    }

    static void draw(AbstractContainerScreen<?> screen, GuiGraphicsExtractor g, int mouseX, int mouseY) {
        long now = System.currentTimeMillis();
        Source leadsTo = BoostReader.leadsTo(screen.getTitle().getString());
        boolean onTheWay = leadsTo != null && guiding && next() == leadsTo;
        // At any other step it is an ordinary menu. Only a button in its panel can go on to another step and leave it open.
        if (leadsTo != null && !onTheWay && (!guiding || screen != lastScreen)) return;
        if (screen != lastScreen || Every.due(now, lastRead, page == null ? LOADING_EVERY_MS : READ_EVERY_MS)) {
            if (now - lastRead > LEFT_MENUS_MS) {
                READER.restart();
                toldFor = null;
            }
            boolean another = screen != lastScreen;
            if (guiding && leadsTo == null && screen != lastScreen) opened(screen, now);
            lastScreen = screen;
            lastRead = now;
            if (leadsTo == null) read(screen);
            else if (onTheWay) lookForTheWay(screen, leadsTo, now);
            else page = null;
            if (another || page != null && (!onTheWay || page.clickNext() != null)) unreadSince = now;
            inLevels = BoostReader.inLevels(screen.getTitle().getString());
            outlined = page == null || page.clickNext() == null ? null : slotNamed(screen, page.clickNext());
            panel = guiding ? BoostPanel.fit(lines(onTheWay ? leadsTo : BoostReader.sourceOf(screen.getTitle().getString())),
                    PanelLayout.sideSpace(screen.width), screen.height) : null;
        }
        if (!guiding || panel == null) return;
        if (outlined != null) outline(screen, g, outlined);
        int y = Math.clamp(ChestScanner.menuTop(screen), 0, Math.max(0, screen.height - panel.height()));
        panel.draw(g, ChestScanner.menuLeft(screen) + 176 + PanelLayout.GAP, y, mouseX, mouseY);
    }

    /** The same panel in the middle of the first screen. */
    static void drawStart(BoostStartScreen screen, GuiGraphicsExtractor g, int mouseX, int mouseY) {
        long now = System.currentTimeMillis();
        if (panel == null || Every.due(now, lastRead, READ_EVERY_MS)) {
            lastRead = now;
            panel = BoostPanel.fit(lines(null), screen.width, screen.height);
        }
        panel.draw(g, (screen.width - panel.width()) / 2, (screen.height - panel.height()) / 2, mouseX, mouseY);
    }

    /** Another boost menu than the guide's next one means that the player has moved on. */
    private static void opened(AbstractContainerScreen<?> screen, long now) {
        Source source = BoostReader.sourceOf(screen.getTitle().getString());
        if (source == next() || source == called && !DONE.contains(source)) {
            // Who was called can also answer after the player went on to another step.
            current = source;
            waiting = false;
            endsAt = now + BETWEEN_MENUS_MS;
        } else if (!waiting && !DONE.isEmpty() && source == DONE.getLast()) {
            // One more page of the menu that was just read, from a click made before it was done.
            readOn = screen;
        } else {
            leave();
        }
    }

    /** The next step's menu is behind this one. A wrong turn from here doesn't end the guide: there is time to come back. */
    private static void lookForTheWay(AbstractContainerScreen<?> screen, Source step, long now) {
        page = BoostReader.onTheWay(screen.getTitle().getString(), menuSlots(screen).stream().map(slot -> name(slot.getItem())).toList());
        current = step;
        waiting = true;
        endsAt = now + GET_THERE_MS;
    }

    private static void read(AbstractContainerScreen<?> screen) {
        DropBoosts boosts = TycheClient.settings().boosts;
        String title = screen.getTitle().getString();
        Source source = BoostReader.sourceOf(title);
        String before = boosts.describe(source);
        boolean wasRead = guiding && DONE.contains(source) && screen == readOn;
        double taxBefore = boosts.bazaarTaxPct();
        page = READER.read(new BoostReader.Menu(screen.getMenu().containerId, title, ChestScanner.top(screen), items(screen)),
                source == Source.ACCESSORIES ? carried() : List.of(), boosts,
                ServerTicks.count(), System.currentTimeMillis());
        Settings s = TycheClient.settings();
        double oldTax = s.bzTaxPct;
        // Before anything is saved, because the setting would take the answer back.
        if (Boolean.TRUE.equals(boosts.mandible) && !s.kuudraMandible) {
            s.answerMandible(true);
            TycheClient.saveSettings();
        }
        if (source == Source.BAZAAR_FLIPPER && page != null && page.clickNext() == null) {
            Double typed = s.followBazaarFlipper(taxBefore, guiding);
            if (typed != null) Chat.line("Bazaar tax set to ").bright(s.bzTaxPct + "%").text(". You had typed " + typed + "%.").send();
        }
        if (s.bzTaxPct != oldTax || !boosts.describe(source).equals(before)) {
            TycheClient.saveSettings();
            ChestQuality.warmUp(TycheClient.settings());
            // An item that came after all, or an upgrade bought just now: chat shouldn't keep the old result.
            if (wasRead) sayResult(source);
        }
        if (guiding && page != null && page.clickNext() == null && !DONE.contains(source)) finished(source);
    }

    /** What is in the chest part of the screen, without colour codes. */
    static List<BoostReader.MenuItem> items(AbstractContainerScreen<?> screen) {
        List<BoostReader.MenuItem> items = new ArrayList<>();
        for (Slot slot : menuSlots(screen)) {
            ItemStack stack = slot.getItem();
            items.add(new BoostReader.MenuItem(slot.index, ChestScanner.skyblockId(stack), name(stack),
                    ChestScanner.lore(stack).stream().map(BoostReader::plain).toList()));
        }
        return items;
    }

    /** SkyBlock ids of what the player has in the inventory and on the cursor. */
    private static List<String> carried() {
        LocalPlayer player = Minecraft.getInstance().player;
        List<String> ids = new ArrayList<>();
        if (player == null) return ids;
        for (int i = 0; i < player.getInventory().getContainerSize(); i++) addId(ids, player.getInventory().getItem(i));
        addId(ids, player.containerMenu.getCarried());
        return ids;
    }

    private static void addId(List<String> ids, ItemStack stack) {
        String id = stack.isEmpty() ? null : ChestScanner.skyblockId(stack);
        if (id != null) ids.add(id);
    }

    private static void finished(Source source) {
        DONE.add(source);
        continueAnywhere = true;
        readOn = lastScreen;
        sayResult(source);
        if (next() != null) return;
        Chat.line().good("Boost check done").text(" and saved for this profile.").send();
        stop();
        // An older [Continue] or [Warp again] has nothing left to do, so a click beside it would only start the check over or warp for nothing.
        ClickAnywhere.LAST.clear();
        askPalette();
    }

    /** No menu is known to say whether a Refractive Paint Palette was used up, so this asks once on each profile. No answer means no. */
    private static void askPalette() {
        DropBoosts boosts = TycheClient.settings().boosts;
        if (boosts.paintPalette != null) return;
        boosts.paintPalette = false;
        TycheClient.saveSettings();
        paletteButtons(Chat.line("Refractive Paint Palette used up? ")).send();
    }

    private static Chat paletteButtons(Chat question) {
        return question.button("Yes", "/tyche setup palette yes", "You mixed 7 different dyes on it, which gives +1% dye odds for good").text(" ")
                .button("No", "/tyche setup palette no", "The same as no answer");
    }

    static void palette(boolean used) {
        TycheClient.settings().boosts.paintPalette = used;
        TycheClient.saveSettings();
        Overlay.invalidate();
    }

    private static void sayResult(Source source) {
        DropBoosts boosts = TycheClient.settings().boosts;
        String all = boosts.describe(source);
        result(Chat.line(), source, true, boosts.summary(source)).hover(all).send();
    }

    /** Filled slots of the chest part of the screen. */
    static List<Slot> menuSlots(AbstractContainerScreen<?> screen) {
        List<Slot> out = new ArrayList<>();
        for (Slot slot : ChestScanner.slots(screen)) if (!slot.getItem().isEmpty()) out.add(slot);
        return out;
    }

    static String name(ItemStack stack) {
        return BoostReader.plain(stack.getHoverName().getString());
    }

    private static Slot slotNamed(AbstractContainerScreen<?> screen, String item) {
        Slot like = null;
        for (Slot slot : menuSlots(screen)) {
            String name = name(slot.getItem());
            if (name.equals(item)) return slot;
            if (like == null && name.contains(item)) like = slot;
        }
        return like;
    }

    private static boolean onClose(AbstractContainerScreen<?> screen, double mouseX, double mouseY) {
        for (Slot slot : menuSlots(screen)) {
            double x = mouseX - ChestScanner.menuLeft(screen) - slot.x, y = mouseY - ChestScanner.menuTop(screen) - slot.y;
            // A slot takes clicks one pixel around its item too.
            if (x >= -1 && x < 17 && y >= -1 && y < 17) return name(slot.getItem()).equals(CLOSE);
        }
        return false;
    }

    /** Marks the slot to click next, in green. Also for the reroll button of a chest that is worth a Kismet. */
    static void outline(AbstractContainerScreen<?> screen, GuiGraphicsExtractor g, Slot slot) {
        int x = ChestScanner.menuLeft(screen) + slot.x, y = ChestScanner.menuTop(screen) + slot.y;
        g.fill(x, y, x + 16, y + 16, GREEN_FILL);
        Hud.slot(new Canvas(g), x, y, 1, Overlay.GREEN);
    }

    /** @param open the boost menu on screen or behind the one on screen, or null on the first screen */
    private static List<BoostPanel.Line> lines(Source open) {
        List<BoostPanel.Line> out = new ArrayList<>();
        out.add(new BoostPanel.Line("Boost check " + DONE.size() + "/" + Source.values().length, Overlay.INDIGO));
        if (open == null) out.add(new BoostPanel.Line("Reads these menus, so odds and prices match your boosts:", Overlay.WHITE));
        Source now = open == null || DONE.contains(open) ? next() : open;
        for (Source s : Source.values()) {
            boolean done = DONE.contains(s);
            BoostPanel.Mark mark = done ? BoostPanel.Mark.DONE : s == now ? BoostPanel.Mark.NOW : BoostPanel.Mark.LATER;
            int color = done ? Overlay.GREEN : s == now ? Overlay.WHITE : Overlay.GREY;
            out.add(BoostPanel.Line.step(mark, s.menu, color, done || s == open ? new BoostPanel.Button[0] : buttons(s)));
        }
        out.add(new BoostPanel.Line(instruction(open), Overlay.WHITE));
        out.add(new BoostPanel.Line("Esc stops too", Overlay.GREY, new BoostPanel.Button("[Stop]", BoostGuide::stopClicked)));
        return out;
    }

    private static BoostPanel.Button[] buttons(Source s) {
        BoostPanel.Button open = new BoostPanel.Button(s.warpsTo == null ? "[Open]" : "[Warp]", () -> go(s, false));
        if (s.call == null) return new BoostPanel.Button[] {open};
        return new BoostPanel.Button[] {new BoostPanel.Button("[Call]", () -> go(s, true)), open};
    }

    /** Whether a menu of /sblevels still doesn't have the perk, or the item that leads there. */
    private static boolean stuck() {
        return inLevels && notFound() && System.currentTimeMillis() - unreadSince >= SAY_READING_MS;
    }

    /** Whether the open menu, which isn't done, has nothing to go on with yet. */
    private static boolean notFound() {
        return page == null || page.clickNext() == null;
    }

    private static String instruction(Source open) {
        if (open != null && !DONE.contains(open)) {
            if (stuck()) return "Nothing to read here. Malik's Undead Essence Shop says it too";
            if (page == null) {
                if (System.currentTimeMillis() - unreadSince >= SAY_READING_MS) return "Reading this menu...";
                // Empty on a menu's first page, which keeps the line's place.
                return open == toldFor ? told : "";
            }
            if (inLevels && notFound()) return "";
            toldFor = open;
            told = "Click the green \"" + page.clickNext() + "\"";
            return told;
        }
        Source next = next();
        if (next == called && CALL.ringing(System.currentTimeMillis())) return "Calling " + next.warpsTo + "...";
        if (next == called) return "No answer? Click Warp to go to " + next.warpsTo;
        if (next.call != null) return "Next: click Call to call " + next.warpsTo + " on your Abiphone, or Warp to go there";
        if (next.warpsTo != null) return "Next: click Warp to go to " + next.warpsTo + ", then " + next.then;
        return "Next: click Open beside " + next.menu;
    }
}
