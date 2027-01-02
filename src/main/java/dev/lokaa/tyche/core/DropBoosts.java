package dev.lokaa.tyche.core;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/**
 * The player's boosts that change reward chest loot, what it sells for or how fast RNG meters fill. Read from Hypixel's
 * menus by {@link BoostReader} and saved in the settings file for each profile. A null field was never read and counts as
 * absent.
 * Magic Find is not here because reward chests ignore it, their dyes included.
 */
public class DropBoosts {

    /** The menus that show the boosts, in the order the guide visits them. */
    public enum Source {
        ACCESSORIES("Accessory Bag", "/accessories", "Treasure accessory, Four-leaf Clover and Bucket of Dye"),
        ATTRIBUTES("Attribute Menu", "/attributemenu", "Box, Essence, Pity and Miracle Chance attributes"),
        PETS("Pets", "/pets", "Kuudra pet"),
        BAZAAR_FLIPPER("Community Shop", "/warp elizabeth", "Bazaar Flipper level, for the Bazaar tax",
                "Elizabeth", "Elizabeth", "click her to open the Community Shop", "/call elizabeth"),
        BOSS_LUCK(BoostReader.TASKS_ITEM, "/sblevels", "Boss Luck and Cooled Forges perks");

        public final String menu;
        /** Chat command that opens the menu or the first one on the way to it, or warps to the NPC that does. */
        public final String command;
        public final String looksFor;
        /** Where the command warps to, or null when it opens the menu itself. */
        public final String warpsTo;
        /** Who opens the menu after the warp. */
        public final String npc;
        /** What is left to do after the warp. */
        public final String then;
        /** Opens the menu from anywhere, for players with an Abiphone and this contact. Tried before the warp. Null for none. */
        public final String call;

        Source(String menu, String command, String looksFor) {
            this(menu, command, looksFor, null, null, null, null);
        }

        Source(String menu, String command, String looksFor, String warpsTo, String npc, String then, String call) {
            this.menu = menu;
            this.command = command;
            this.looksFor = looksFor;
            this.warpsTo = warpsTo;
            this.npc = npc;
            this.then = then;
            this.call = call;
        }
    }

    /** Boss Luck's quality bonus per tier, tier 0 first. */
    private static final int[] BOSS_LUCK = {0, 1, 3, 5, 10};

    /** Chest quality from the best Treasure accessory, in percent: 0 to 3. */
    public Integer treasurePct;
    /** Boss Luck tier, 0 to 4. */
    public Integer bossLuckTier;
    /** Attribute levels, 0 to 10. */
    public Integer catacombsBox;
    public Integer echoOfBoxes;
    public Integer echoOfEchoes;
    public Integer essenceOfCrimson;
    public Integer echoOfEssence;
    public Integer kuudrasBox;
    public Integer pity;
    /** Level of Miracle Chance, 0 to 10: +0.1% dye odds each. */
    public Integer miracleChance;
    /** Whether these dye accessories are in the bag: +4% and +1% dye odds. */
    public Boolean fourLeafClover;
    public Boolean bucketOfDye;
    /**
     * Whether the player used up a Refractive Paint Palette, for +1% dye odds. No menu is known to say it, so the boost check asks once.
     * Null means not asked yet.
     */
    public Boolean paintPalette;
    /** Extra Crimson Essence from the best Kuudra pet, in percent: 0 to 20. */
    public Double kuudraPetPct;
    /** Level of the Bazaar Flipper account upgrade, 0 to 2. */
    public Integer bazaarFlipper;
    /**
     * Level of the Cooled Forges perk, 0 to 5: more essence from salvaging, see {@link KuudraSalvage}. It changes no chest, only
     * what armor counts at for a player who salvages it, so the boost check is done without it. It is read beside Boss Luck in the tasks for
     * SkyBlock levels, or in its own shop, or set in the menu.
     */
    public Integer cooledForges;

    /**
     * What the player said about the Kuudra Mandible: whether it can drop on this profile. The Kuudra Follower Relic in the Accessory Bag proves it. Null means not known yet.
     * {@link Settings#kuudraMandible} is the one that counts, for the profile being played.
     */
    public Boolean mandible;

    /**
     * Whether the player is with the Mages on the Crimson Isle, and not with the Barbarians. It only says what a Kuudra Key takes, see
     * {@link KuudraKey}. Null while that wasn't seen.
     */
    public Boolean mage;

    /** When something that changes dungeon chest quality last turned out to be another than what was saved, in milliseconds. 0 when that was never noticed. */
    public long qualitySince;
    /** Whether the player was told that it doesn't fit the chests, see {@link BoostDoubt}. Once is enough until it is read as something else. */
    public boolean qualityDoubted;

    public boolean checked(Source s) {
        return switch (s) {
            case ACCESSORIES -> treasurePct != null;
            case ATTRIBUTES -> catacombsBox != null && echoOfBoxes != null && echoOfEchoes != null
                    && essenceOfCrimson != null && echoOfEssence != null && kuudrasBox != null && pity != null;
            case PETS -> kuudraPetPct != null;
            case BAZAAR_FLIPPER -> bazaarFlipper != null;
            case BOSS_LUCK -> bossLuckTier != null;
        };
    }

    public List<Source> missing() {
        List<Source> out = new ArrayList<>();
        for (Source s : Source.values()) if (!checked(s)) out.add(s);
        return out;
    }

    /** True once everything that changes dungeon chest quality was read. */
    public boolean qualityKnown() {
        return checked(Source.ACCESSORIES) && checked(Source.BOSS_LUCK)
                && catacombsBox != null && echoOfBoxes != null && echoOfEchoes != null;
    }

    /** Everything that changes dungeon chest quality, to tell whether it is still the same. */
    List<Integer> qualityParts() {
        return Arrays.asList(treasurePct, bossLuckTier, catacombsBox, echoOfBoxes, echoOfEchoes);
    }

    /** True once everything that changes Crimson Essence was read. */
    public boolean essenceKnown() {
        return kuudraPetPct != null && essenceOfCrimson != null && echoOfEssence != null && echoOfEchoes != null;
    }

    /**
     * True once everything that changes a dye's odds was read. Boosts read before the mod looked for these lack them, which doesn't undo the rest.
     * The palette is left out: without an answer it counts as unused.
     */
    public boolean dyesKnown() {
        return fourLeafClover != null && bucketOfDye != null && miracleChance != null;
    }

    /** How many times as often dyes drop with the player's own boosts, 1 to 1.07. They add up (wiki, Dyes). */
    public double dyeOdds() {
        return 1 + (dyeAccessories() + 0.1 * or0(miracleChance) + (Boolean.TRUE.equals(paintPalette) ? 1 : 0)) / 100;
    }

    private int dyeAccessories() {
        return (Boolean.TRUE.equals(fourLeafClover) ? 4 : 0) + (Boolean.TRUE.equals(bucketOfDye) ? 1 : 0);
    }

    /** The Bazaar's tax in percent at this Bazaar Flipper level: 1.25, and 0.125 less per level (wiki, Bazaar). */
    public double bazaarTaxPct() {
        return 1.25 - 0.125 * or0(bazaarFlipper);
    }

    /** How much faster RNG meters fill with Pity: +1% per level (wiki, RNG Meters). */
    public double meterFill() {
        return 1 + or0(pity) / 100.0;
    }

    /** Level of Cooled Forges, 0 while it isn't known. */
    public int forges() {
        return or0(cooledForges);
    }

    private static int or0(Integer value) {
        return value != null ? value : 0;
    }

    /** Every boost that changes chest loot at its maximum. */
    static DropBoosts maxed() {
        return new DropBoosts().unreadMaxed();
    }

    /** These, with every one that changes chest loot and wasn't read at its maximum. */
    DropBoosts unreadMaxed() {
        DropBoosts b = new DropBoosts();
        b.treasurePct = or(treasurePct, 3);
        b.bossLuckTier = or(bossLuckTier, 4);
        b.catacombsBox = or(catacombsBox, 10);
        b.echoOfBoxes = or(echoOfBoxes, 10);
        b.echoOfEchoes = or(echoOfEchoes, 10);
        b.essenceOfCrimson = or(essenceOfCrimson, 10);
        b.echoOfEssence = or(echoOfEssence, 10);
        b.kuudrasBox = or(kuudrasBox, 10);
        b.kuudraPetPct = kuudraPetPct != null ? kuudraPetPct : 20;
        b.pity = pity;
        b.miracleChance = or(miracleChance, 10);
        b.fourLeafClover = fourLeafClover == null || fourLeafClover;
        b.bucketOfDye = bucketOfDye == null || bucketOfDye;
        b.paintPalette = paintPalette;
        b.mandible = mandible;
        b.mage = mage;
        b.bazaarFlipper = bazaarFlipper;
        b.cooledForges = or(cooledForges, KuudraSalvage.MAX_FORGES);
        return b;
    }

    private static int or(Integer read, int most) {
        return read != null ? read : most;
    }

    /** Treasure multiplier, 1.00 to 1.03. */
    double treasure() {
        return 1 + or0(treasurePct) / 100.0;
    }

    double bossLuck() {
        return BOSS_LUCK[or0(bossLuckTier)];
    }

    /** Echo of Echoes: +5% per level to every "Echo" attribute. */
    private double echoes() {
        return 1 + 0.05 * or0(echoOfEchoes);
    }

    /** Echo of Boxes: +2% per level to every "Box" attribute. */
    private double boxes() {
        return 1 + 0.02 * or0(echoOfBoxes) * echoes();
    }

    /** Catacombs Box quality with its echoes: up to 13. */
    double catacombsBoxQuality() {
        return or0(catacombsBox) * boxes();
    }

    /** Crimson Essence multiplier from the Kuudra pet and Essence of Crimson. Unread boosts count as absent. */
    public double crimsonEssence() {
        double pet = kuudraPetPct == null ? 0 : kuudraPetPct;
        double attribute = or0(essenceOfCrimson) * (1 + 0.02 * or0(echoOfEssence) * echoes());
        return 1 + (pet + attribute) / 100;
    }

    /** Average extra Kuudra Teeth per paid chest from Kuudra's Box. */
    public double extraTeeth() {
        return Math.min(1, 0.05 * or0(kuudrasBox) * boxes());
    }

    /** What was found in one menu, short enough for one line of chat. */
    public String summary(Source s) {
        if (s == Source.ATTRIBUTES && checked(s)) return "levels read";
        if (s == Source.BOSS_LUCK && checked(s) && cooledForges != null) return "Boss Luck " + bossLuckTier + ", Cooled Forges " + cooledForges;
        return describe(s);
    }

    /** Everything that was found in one menu. */
    public String describe(Source s) {
        if (!checked(s)) return "not checked";
        return switch (s) {
            case ACCESSORIES -> treasurePct == 0 && Boolean.FALSE.equals(fourLeafClover) && Boolean.FALSE.equals(bucketOfDye) ? "no Treasure or dye accessory" : (treasurePct == 0 ? "no Treasure accessory" : "+" + treasurePct + "% chest quality")
                    + (fourLeafClover == null || bucketOfDye == null ? ", dye boosts not read" : dyeAccessories() == 0 ? ", no dye accessory" : ", +" + dyeAccessories() + "% dye odds");
            case ATTRIBUTES -> "Catacombs Box " + catacombsBox + ", Echo of Boxes " + echoOfBoxes
                    + ", Echo of Echoes " + echoOfEchoes + ", Essence of Crimson " + essenceOfCrimson
                    + ", Echo of Essence " + echoOfEssence + ", Kuudra's Box " + kuudrasBox + ", Pity " + pity
                    + ", Miracle Chance " + (miracleChance == null ? "not read" : miracleChance);
            case PETS -> kuudraPetPct == 0 ? "no Crimson Essence bonus"
                    : "+" + String.format(Locale.ROOT, "%.1f", kuudraPetPct) + "% Crimson Essence";
            case BAZAAR_FLIPPER -> "level " + bazaarFlipper + " (" + bazaarTaxPct() + "% Bazaar tax)";
            case BOSS_LUCK -> "Boss Luck " + bossLuckTier + " (+" + (int) bossLuck() + " chest quality)" + ", Cooled Forges " + (cooledForges == null ? "not read" : cooledForges);
        };
    }
}
