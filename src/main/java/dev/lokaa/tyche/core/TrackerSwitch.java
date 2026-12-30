package dev.lokaa.tyche.core;

import dev.lokaa.tyche.core.Settings.TrackerGame;

/**
 * Decides when the profit tracker goes from the dungeons to Kuudra or back: to the chest the player opens, or else to what they start to
 * play. Between those it stays, so it shows what they did last, or what they picked with its buttons.
 */
public final class TrackerSwitch {

    /** A dungeon run, a fight with Kuudra, or the Forgotten Skull, where those begin. */
    public enum Playing {
        RUN(TrackerGame.DUNGEONS), FIGHT(TrackerGame.KUUDRA), SKULL(TrackerGame.KUUDRA);

        final TrackerGame game;

        Playing(TrackerGame game) {
            this.game = game;
        }
    }

    private TrackerGame looked = null;
    private Playing played = null;

    /** Another server, so the same again is a new run or fight. */
    public void worldChanged() {
        played = null;
    }

    /**
     * Call it with how things are now, as often as you like.
     *
     * @param looking whose chests the open menu is about, or null
     * @param playing what the player is in, or null
     * @return what to switch to, or null to leave it as it is, also as the player picked it
     */
    public TrackerGame follow(TrackerGame looking, Playing playing) {
        boolean opened = looking != looked, started = playing != played;
        looked = looking;
        played = playing;
        if (looking != null) return opened ? looking : null;
        return started && playing != null ? playing.game : null;
    }
}
