package dev.lokaa.tyche.core;

import java.util.regex.Pattern;

/**
 * Follows an Abiphone call the player made, to know when to offer another way. The wording is the wiki's, for other contacts
 * than Elizabeth. What a player without an Abiphone or without the contact is told isn't documented, so silence counts too.
 */
public final class AbiphoneCall {

    /** How long nothing may happen before the call counts as unanswered. */
    static final long QUIET_MS = 5000;
    /** An incoming call's lines end in [PICK UP], so they don't match. */
    private static final Pattern RING = Pattern.compile("✆ ring\\.\\.\\.(?: ring\\.\\.\\.)*", Pattern.CASE_INSENSITIVE);
    private static final Pattern NO_ANSWER = Pattern.compile("✆ no answer\\.?", Pattern.CASE_INSENSITIVE);

    private long until = 0;

    public void start(long now) {
        until = now + QUIET_MS;
    }

    /** A chat line while the call is on. */
    public void chat(String line, long now) {
        String text = BoostReader.plain(line);
        if (RING.matcher(text).matches()) until = now + QUIET_MS;
        else if (NO_ANSWER.matcher(text).matches()) until = 0;
    }

    /** Whether it may still be answered. */
    public boolean ringing(long now) {
        return now < until;
    }
}
