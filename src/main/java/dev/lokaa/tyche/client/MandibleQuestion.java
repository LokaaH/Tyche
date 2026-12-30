package dev.lokaa.tyche.client;

import dev.lokaa.tyche.core.KuudraTables;
import dev.lokaa.tyche.core.Settings;
import net.minecraft.client.Minecraft;

/**
 * Asks in the chat whether the player unlocked the Kuudra Mandible, because only the Follower Relic in the Accessory Bag says so by itself, and it changes more Infernal
 * verdicts than anything else. Once after the first such chest of a game, until it is answered on this profile.
 */
final class MandibleQuestion {

    /** An Infernal chest was open, so the question makes sense once it is closed: a chat line behind a menu can't be clicked. */
    private static boolean due = false;
    private static boolean asked = false;

    private MandibleQuestion() {}

    /** The panel judged a chest of this tier. {@code odds} is the tier as it counted. */
    static void chest(KuudraTables.Tier tier, KuudraTables.Tier odds) {
        Settings s = KismetClient.settings();
        if (!tier.hasMandible()) return;
        if (odds.hasMandible() && !s.kuudraMandible) {
            // The chest holds one, which is proof.
            s.answerMandible(true);
            KismetClient.saveSettings();
        }
        due = !asked && s.mandibleUnknown();
    }

    static void closed() {
        if (!due || Minecraft.getInstance().player == null) return;
        due = false;
        asked = true;
        buttons(Chat.line("Kuudra Mandible unlocked? ")).send();
    }

    static Chat buttons(Chat question) {
        return question.button("Yes", "/tyche kuudra mandible yes", "You have the Kuudra Follower Relic and a maxed Kuudra Teeth Plaque").text(" ")
                .button("No", "/tyche kuudra mandible no", "A fresh Infernal chest then counts without it");
    }
}
