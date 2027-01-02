package dev.lokaa.tyche.client;

import dev.lokaa.tyche.core.BoostDoubt;
import dev.lokaa.tyche.core.BoostReader;
import dev.lokaa.tyche.core.CroesusProfits;
import dev.lokaa.tyche.core.CroesusRuns;
import dev.lokaa.tyche.core.DropBoosts;

import java.util.List;

/**
 * Says in chat when the chests of a run don't fit the saved loot boosts, by {@link BoostDoubt}. Once for each wrong reading. It looks at a run only as
 * its menu opens at Croesus, and never changes a boost itself.
 */
final class BoostWarning {

    private BoostWarning() {}

    /** The run looked at last, and with how many chests. Its menu can open before all of them are there. */
    private static CroesusRuns.Run last = null;
    private static int chests = 0;

    /** What the menu of a run lists. Called several times a second while it is open. */
    static void look(CroesusRuns.Run run, String floor, List<CroesusProfits.Seen> listed) {
        if (run == null || run == last && listed.size() <= chests) return;
        last = run;
        chests = listed.size();
        DropBoosts boosts = TycheClient.settings().boosts;
        if (boosts.qualityDoubted) return;
        BoostDoubt.Finding found = BoostDoubt.find(run, floor, listed.stream().map(CroesusProfits.Seen::reading).toList(), boosts);
        if (found == null) return;
        boosts.qualityDoubted = true;
        TycheClient.saveSettings();
        // Only a click on the button itself presses it, because the menus would come as a surprise after a click anywhere in the chat.
        switch (found) {
            case BoostDoubt.Treasure t -> {
                String fits = BoostReader.treasureName(t.percent()), saved = BoostReader.treasureName(boosts.treasurePct);
                Chat.line().text("Boost read wrong: ", "Boost read wrong", Chat.WARN).text("this run's chests fit ").bright(fits == null ? "no Treasure accessory" : "a " + fits)
                        .text(", but I have ").bright(saved == null ? "none" : "a " + saved).text(" saved. Open every page of your Accessory Bag. ")
                        .button("Open it", DropBoosts.Source.ACCESSORIES.command, "Open your Accessory Bag", 0).send();
            }
            case BoostDoubt.TooHigh h -> Chat.line().text("Boost read wrong: ", "Boost read wrong", Chat.WARN)
                    .text("this run's chests hold less than your saved boosts give. Run the boost check again. ")
                    .button("Start", "/tyche setup", "Start the boost check", 0).send();
        }
    }
}
