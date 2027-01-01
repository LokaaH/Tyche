package dev.lokaa.tyche.core;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.function.LongSupplier;
import java.util.function.Supplier;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * How many Kismet Feathers you have. Those in the inventory are counted by whoever asks. Hypixel tells the client about the
 * Dungeon Sack only in its menu, and in the chat when something goes in or out.
 *
 * <p>The chat comes up to half a minute late and sums up the seconds before it. When the menu was read within those, only a
 * part of the message may be new. See {@link #afterLook}.
 *
 * <p>A Kismet from the sack is taken off as soon as a reroll uses it, and the message that tells of it later is told apart by
 * {@link #early}.
 */
public final class KismetStock {

    private static final String NAME = "Kismet Feather";
    public static final String ID = "KISMET_FEATHER";

    private static final Pattern SACK = Pattern.compile("(?:.* )?Dungeon Sack");
    private static final Pattern STORED = Pattern.compile("Stored: ([\\d,]{1,10}) ?/.*");
    /** "[Sacks] +3 items, -1 item. (Last 30s.)" */
    private static final Pattern CHAT = Pattern.compile("\\[Sacks] .*?(?:\\(Last (\\d{1,4})s\\.?\\).*)?");
    /** "+3 Kismet Feather (Dungeon Sack)", a line of what that message shows when hovered. */
    private static final Pattern CHANGE = Pattern.compile("([+-])([\\d,]{1,10}) " + NAME + "(?: \\(.*\\))?");
    private static final int DEFAULT_WINDOW_S = 30;
    /** A message's seconds are rounded, and it takes a moment to arrive. */
    private static final int SLACK_S = 2;

    private final Supplier<Settings> settings;
    private final Supplier<String> profile;
    private final Runnable save;
    private final LongSupplier clock;
    /** When the sack's menu was last read, or null. */
    private Look look = null;
    private final StackedLines lines = new StackedLines();

    /** Kismets used from the sack that are taken off already, but that no message told of yet. Oldest first. */
    private final List<Early> early = new ArrayList<>();
    /** How long a message may still tell of one. After that it never will, as when these messages are switched off. */
    private static final int LATEST_S = 40;
    /** How long the inventory may take to show that the Kismet came from there. */
    static final long UNSURE_MS = 1500;
    /** Kismets in the inventory at the last click on a reroll, and when that was. */
    private int clickedWith = 0;
    private long clickedAt = Long.MIN_VALUE / 2;
    private static final long CLICK_MS = 5000;

    private static final class Early {
        long at;
        String profile;
        /** Whether it may still turn out to be one of the {@code inventory} Kismets that were in the inventory. */
        boolean unsure;
        int inventory;
    }

    /** What is needed to tell which of the messages' changes came after the menu was read. */
    private static final class Look {
        long at;
        String profile;
        /** What the menu said, and how many were in the inventory then. */
        int stored, inventory;
        /** What the sack holds by the messages alone, without what the menu said. Null when it was never looked into before. */
        Integer byMessages;
        /** Kismets used since. */
        int used = 0;
    }

    /** @param profile names the account and SkyBlock profile being played. Each has its own sack. */
    public KismetStock(Supplier<Settings> settings, Supplier<String> profile, Runnable save, LongSupplier clock) {
        this.settings = settings;
        this.profile = profile;
        this.save = save;
        this.clock = clock;
    }

    public static boolean isSack(String title) {
        return SACK.matcher(ChestDetector.plain(title)).matches();
    }

    /**
     * An item of the sack's menu: its plain name and lore. Anything but the feather is ignored.
     *
     * @param inInventory Kismets in the inventory at that moment
     */
    public void sackItem(String name, List<String> lore, int inInventory) {
        if (!name.equals(NAME)) return;
        for (String line : lore) {
            Matcher m = STORED.matcher(line);
            if (!m.matches()) continue;
            Look now = new Look();
            now.at = clock.getAsLong();
            now.profile = profile.get();
            now.stored = number(m.group(1));
            now.inventory = inInventory;
            // After a look just before this one, a message can still bring what that one saw.
            now.byMessages = recent(DEFAULT_WINDOW_S) ? look.byMessages : withEarly();
            look = now;
            // The menu shows them taken out.
            early.removeIf(e -> e.profile.equals(now.profile));
            set(now.stored);
            return;
        }
    }

    /**
     * A chat line.
     *
     * @param hovers      what its parts show when hovered, each only once
     * @param inInventory Kismets in the inventory now
     */
    public void chat(String line, Collection<String> hovers, int inInventory) {
        Matcher m = CHAT.matcher(ChestDetector.plain(line));
        Integer before = withEarly();
        if (!m.matches() || before == null) return;
        int in = 0, out = 0;
        for (String hover : hovers) {
            for (String l : hover.split("\n")) {
                Matcher c = CHANGE.matcher(ChestDetector.plain(l));
                if (!c.matches()) continue;
                if (c.group(1).equals("-")) out += number(c.group(2));
                else in += number(c.group(2));
            }
        }
        if (in == 0 && out == 0) return;
        boolean agreed = look != null && look.byMessages != null && look.byMessages.equals(before);
        if (look != null && look.byMessages != null && look.profile.equals(profile.get())) look.byMessages = Math.max(0, look.byMessages + in - out);
        int now = recent(m.group(1) == null ? DEFAULT_WINDOW_S : Integer.parseInt(m.group(1))) ? afterLook(before, in, out, inInventory, agreed) : Math.max(0, before + in - out);
        // It tells of the oldest ones first. Any others are still to come.
        List<Early> mine = mine();
        early.removeAll(mine.subList(0, Math.min(out, mine.size())));
        set(Math.max(0, now - Math.max(0, mine.size() - out)));
    }

    /** What the messages so far leave in the sack: without the Kismets taken off before their message. Null while it was never looked into. */
    private Integer withEarly() {
        Integer sack = sack();
        return sack == null ? null : sack + mine().size();
    }

    /** The ones of this profile that a message can still tell of. */
    private List<Early> mine() {
        early.removeIf(e -> clock.getAsLong() - e.at > LATEST_S * 1000L);
        return early.stream().filter(e -> e.profile.equals(profile.get())).toList();
    }

    /** Whether the menu was read within this many seconds, so that a message about them may tell of changes it had in it. */
    private boolean recent(long seconds) {
        return look != null && look.profile.equals(profile.get()) && clock.getAsLong() - look.at <= (seconds + SLACK_S) * 1000;
    }

    /**
     * What the sack holds after a message that covers the moment the menu was read. Two things tell, each without the other:
     * what the messages add up to from before the look, and what the menu said less what was used or went into the inventory
     * since. The first is wrong when a change was once missed, the second when you got a Kismet some other way meanwhile, and
     * then it is too low.
     *
     * @param agreed whether the messages before this one added up to what the count was
     */
    private int afterLook(int before, int in, int out, int inInventory, boolean agreed) {
        Integer messages = look.byMessages;
        int menu = look.stored + look.inventory - inInventory - look.used;
        // The message can't have changed the count by more than this.
        int least = Math.max(0, before - out), most = before + in;
        boolean messagesFit = messages != null && messages >= least && messages <= most;
        if (messagesFit && agreed && messages > menu) return messages;
        if (menu >= least && menu <= most) return menu;
        if (messagesFit) return messages;
        return Math.max(0, before - Math.min(out, look.used));
    }

    /** The player clicked on a reroll. Hypixel may still refuse it. */
    public void clicked(int inInventory) {
        clickedWith = inInventory;
        clickedAt = clock.getAsLong();
    }

    /**
     * Hypixel said that a Kismet was used. It doesn't say whether it came from the sack or the inventory, but only the inventory can be
     * watched. So one is taken off the sack at once, and put back if it goes missing in the inventory: see {@link #inventory}.
     *
     * @param inInventory Kismets in the inventory now, with or without the one used
     */
    void used(int inInventory) {
        if (look != null) look.used++;
        long now = clock.getAsLong();
        int had = now - clickedAt <= CLICK_MS ? clickedWith : inInventory;
        clickedAt = Long.MIN_VALUE / 2;
        Integer sack = sack();
        if (sack == null) return;
        if (inInventory < had || sack == 0) {
            // It is one from the inventory, so that one going missing says nothing about the rerolls before it.
            for (Early e : early) e.inventory--;
            return;
        }
        Early e = new Early();
        e.at = now;
        e.profile = profile.get();
        e.unsure = had > 0;
        e.inventory = had;
        early.add(e);
        set(sack - 1);
    }

    /** The same for the chat line that says so, which a chat mod may have made out of several. */
    public void used(String line, int inInventory) {
        for (int i = lines.news(line); i > 0; i--) used(inInventory);
    }

    /** Whether the inventory can still tell where a Kismet came from, so whether {@link #inventory} is worth calling. */
    public boolean unsure() {
        boolean unsure = false;
        for (Early e : early) {
            if (e.unsure && clock.getAsLong() - e.at > UNSURE_MS) e.unsure = false;
            unsure |= e.unsure;
        }
        return unsure;
    }

    /** What the inventory holds now. One fewer than at the click means that the Kismet came from there. */
    public void inventory(int inInventory) {
        if (!unsure()) return;
        for (Early e : List.copyOf(early)) {
            if (!e.unsure || !e.profile.equals(profile.get()) || inInventory >= e.inventory) continue;
            early.remove(e);
            // The next one has to go missing on top of that.
            for (Early other : early) other.inventory--;
            Integer sack = sack();
            if (sack != null) set(sack + 1);
        }
    }

    /** You changed servers. The inventory is empty until the new one fills it, which doesn't mean that a Kismet came from there. */
    public void worldChanged() {
        for (Early e : early) e.unsure = false;
    }

    /** Hypixel just named the profile, so what was counted before that belongs to it. */
    public void named(String unnamed, String profile) {
        if (look != null && look.profile.equals(unnamed)) look.profile = profile;
        for (Early e : early) if (e.profile.equals(unnamed)) e.profile = profile;
        Integer early = settings.get().sackKismets.remove(unnamed);
        if (early == null) return;
        settings.get().sackKismets.putIfAbsent(profile, early);
        save.run();
    }

    /** Kismets in this profile's sack, or null while it was never looked into. */
    private Integer sack() {
        return settings.get().sackKismets.get(profile.get());
    }

    private void set(int stored) {
        Integer before = sack();
        if (before != null && before == stored) return;
        settings.get().sackKismets.put(profile.get(), stored);
        save.run();
    }

    private static int number(String digits) {
        String plain = digits.replace(",", "");
        return plain.isEmpty() ? 0 : (int) Math.min(1_000_000, Long.parseLong(plain));
    }

    /** @param sack what this profile's Dungeon Sack holds, or null while it was never looked into */
    public record Count(int inventory, Integer sack) {}

    public Count count(int inInventory) {
        return new Count(inInventory, sack());
    }

    /** What the feather shows: "7", or "2+" while the sack was never looked into and may hold more. */
    public String text(int inInventory) {
        Integer sack = sack();
        return sack == null ? inInventory + "+" : String.valueOf(inInventory + sack);
    }

    /** Whether you certainly have none. */
    public boolean none(int inInventory) {
        Integer sack = sack();
        return sack != null && sack + inInventory == 0;
    }
}
