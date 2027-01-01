package dev.lokaa.tyche.client;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.DoubleArgumentType;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import dev.lokaa.tyche.client.menu.KismetMenu;
import dev.lokaa.tyche.config.ConfigIO;
import dev.lokaa.tyche.core.ChestDiscount;
import dev.lokaa.tyche.core.CommandInfo;
import dev.lokaa.tyche.core.DropBoosts;
import dev.lokaa.tyche.core.KuudraKey;
import dev.lokaa.tyche.core.KuudraTables;
import dev.lokaa.tyche.core.LootItem;
import dev.lokaa.tyche.core.LootTables;
import dev.lokaa.tyche.core.RngMeterTable;
import dev.lokaa.tyche.core.MayorTaxes;
import dev.lokaa.tyche.core.PriceBook;
import dev.lokaa.tyche.core.SettingInfo;
import dev.lokaa.tyche.core.Settings;
import dev.lokaa.tyche.core.Slayers;
import net.fabricmc.fabric.api.client.command.v2.ClientCommands;
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource;
import net.minecraft.client.Minecraft;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.network.chat.ClickEvent;

import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.stream.Collectors;

import static dev.lokaa.tyche.core.KismetCalculator.fmtCoins;

/** Client-side /tyche command for settings, also under the shorter name /ty. Runs locally, except that "rng open" sends Hypixel's /rng. */
final class KismetCommands {

    private KismetCommands() {}

    static void register(CommandDispatcher<FabricClientCommandSource> d) {
        d.register(command("tyche"));
        d.register(command("ty"));
    }

    private static LiteralArgumentBuilder<FabricClientCommandSource> command(String root) {
        return ClientCommands.literal(root)
                .executes(c -> {
                    // Next tick, because the chat screen closes itself after running the command.
                    Minecraft mc = c.getSource().getClient();
                    mc.schedule(() -> mc.gui.setScreen(new KismetMenu(null)));
                    return 1;
                })
                .then(ClientCommands.literal("status").executes(KismetCommands::summary))
                .then(ClientCommands.literal("debug").executes(KismetCommands::debug))
                .then(ClientCommands.literal("sounds").executes(KismetCommands::sounds))
                .then(ClientCommands.literal("log").executes(KismetCommands::log))
                .then(ClientCommands.literal("help").executes(KismetCommands::help))
                .then(ClientCommands.literal("commands").executes(c -> {
                    Minecraft mc = Minecraft.getInstance();
                    mc.schedule(() -> mc.gui.setScreen(KismetMenu.commands(null)));
                    return 1;
                }))
                .then(ClientCommands.literal("toggle").executes(KismetCommands::toggleTracker))
                .then(ClientCommands.literal("refresh").executes(c -> {
                    Settings st = KismetClient.settings();
                    String fid = KismetClient.floorOverride != null ? KismetClient.floorOverride : KismetClient.recentFloor();
                    KismetClient.prices().refreshIfStale(st, LootTables.floor(fid), null, true);
                    KismetClient.prices().refreshKuudra(st, KuudraTables.tier(
                            KismetClient.kuudraOverride != null ? KismetClient.kuudraOverride : st.kuudraTier), true);
                    return say(c, "Fetching Bazaar prices" + (fid != null ? " and " + fid + " AH prices" : "")
                            + " in the background. Other floors refresh when you open their chest.");
                }))
                .then(ClientCommands.literal("overlay")
                        .then(ClientCommands.literal("scale")
                                .then(ClientCommands.argument("size", DoubleArgumentType.doubleArg(0.5, 3.0))
                                        .executes(c -> {
                                            KismetClient.settings().overlayScale = DoubleArgumentType.getDouble(c, "size");
                                            KismetClient.saveSettings();
                                            return say(c, "Panel size " + KismetClient.settings().overlayScale + "x.");
                                        })))
                        .then(ClientCommands.literal("right").executes(c -> overlayAt(c, Settings.OverlayPosition.RIGHT)))
                        .then(ClientCommands.literal("left").executes(c -> overlayAt(c, Settings.OverlayPosition.LEFT)))
                        .then(ClientCommands.literal("at")
                                .then(ClientCommands.argument("x", IntegerArgumentType.integer(0))
                                        .then(ClientCommands.argument("y", IntegerArgumentType.integer(0))
                                                .executes(c -> {
                                                    Settings s = KismetClient.settings();
                                                    s.overlayX = IntegerArgumentType.getInteger(c, "x");
                                                    s.overlayY = IntegerArgumentType.getInteger(c, "y");
                                                    return overlayAt(c, Settings.OverlayPosition.CUSTOM);
                                                }))))
                        .then(ClientCommands.literal("reset").executes(c -> {
                            KismetClient.settings().overlayScale = 1.0;
                            return overlayAt(c, Settings.OverlayPosition.RIGHT);
                        })))
                .then(ClientCommands.literal("kuudra")
                        .then(ClientCommands.literal("tier")
                                .then(ClientCommands.argument("tier", StringArgumentType.word())
                                        .suggests((c, b) -> {
                                            List<String> ids = new ArrayList<>(KuudraTables.all().keySet());
                                            ids.add(0, "auto");
                                            return SharedSuggestionProvider.suggest(ids, b);
                                        })
                                        .executes(c -> {
                                            String t = StringArgumentType.getString(c, "tier").toUpperCase(Locale.ROOT);
                                            if (t.equals("AUTO")) {
                                                KismetClient.kuudraOverride = null;
                                                Overlay.invalidate();
                                                return say(c, "Kuudra tier: automatic (from the key or book, else " + KismetClient.settings().kuudraTier + ").");
                                            }
                                            if (KuudraTables.tier(t) == null) return err(c, "Use BASIC, HOT, BURNING, FIERY, INFERNAL or auto.");
                                            KismetClient.kuudraOverride = t;
                                            Overlay.invalidate();
                                            return say(c, "Kuudra tier set to " + t + " until you restart or use /tyche kuudra tier auto.");
                                        })))
                        .then(ClientCommands.literal("key")
                                .then(ClientCommands.argument("tier", StringArgumentType.word())
                                        .suggests((c, b) -> SharedSuggestionProvider.suggest(KuudraTables.all().keySet(), b))
                                        .then(ClientCommands.argument("coins", StringArgumentType.greedyString())
                                                .executes(KismetCommands::setKeyCost))))
                        .then(kuudraTracker())
                        .then(ClientCommands.literal("mandible")
                                .then(ClientCommands.literal("yes").executes(c -> mandible(c, true)))
                                .then(ClientCommands.literal("no").executes(c -> mandible(c, false)))))
                .then(ClientCommands.literal("setup")
                        .executes(c -> {
                            BoostGuide.start();
                            return 1;
                        })
                        .then(ClientCommands.literal("continue").executes(c -> {
                            BoostGuide.resume();
                            return 1;
                        }))
                        .then(ClientCommands.literal("status").executes(c -> {
                            BoostGuide.status(c.getSource()::sendFeedback);
                            return 1;
                        }))
                        .then(ClientCommands.literal("palette")
                                .then(ClientCommands.literal("yes").executes(c -> palette(c, true)))
                                .then(ClientCommands.literal("no").executes(c -> palette(c, false))))
                        // The [Warp again] button in chat.
                        .then(ClientCommands.literal("warp").executes(c -> {
                            BoostGuide.warpAgain();
                            return 1;
                        }))
                        .then(ClientCommands.literal("stop").executes(c -> {
                            BoostGuide.stop();
                            return say(c, "Boost check stopped. Menus you open are still read.");
                        })))
                .then(ClientCommands.literal("reload").executes(c -> {
                    KismetClient.reloadSettings();
                    return say(c, "Reloaded config/tyche.json.");
                }))
                .then(ClientCommands.literal("floor")
                        .then(ClientCommands.argument("floor", StringArgumentType.word())
                                .suggests((c, b) -> {
                                    List<String> ids = new ArrayList<>(LootTables.all().keySet());
                                    ids.add(0, "auto");
                                    return SharedSuggestionProvider.suggest(ids, b);
                                })
                                .executes(c -> {
                                    String f = StringArgumentType.getString(c, "floor").toUpperCase(Locale.ROOT);
                                    if (f.equals("AUTO")) {
                                        KismetClient.floorOverride = null;
                                        Overlay.invalidate();
                                        return say(c, "Floor: automatic.");
                                    }
                                    if (LootTables.floor(f) == null) return err(c, "Use F1-F7, M1-M7 or auto.");
                                    KismetClient.floorOverride = f;
                                    Overlay.invalidate();
                                    return say(c, "Floor set to " + f + " until you restart or use /tyche floor auto.");
                                })))
                .then(ClientCommands.literal("rng").executes(KismetCommands::rngStatus)
                        .then(ClientCommands.literal("open")
                                .then(ClientCommands.argument("floor", StringArgumentType.word())
                                        .suggests((c, b) -> SharedSuggestionProvider.suggest(RngMeterTable.meters().stream().map(f -> Slayers.of(f.id()) == null ? f.id() : f.id().toLowerCase(Locale.ROOT)), b))
                                        .executes(c -> {
                                            LootTables.Floor f = RngMeterTable.meter(StringArgumentType.getString(c, "floor"));
                                            if (f == null) return err(c, "Use F1-F7, M1-M7 or a slayer such as zombie.");
                                            RngMeterTracker.open(f);
                                            return 1;
                                        }))))
                .then(tracker())
                .then(ClientCommands.literal("price")
                        .then(ClientCommands.argument("itemId", StringArgumentType.word())
                                .then(ClientCommands.argument("coins", StringArgumentType.greedyString())
                                        .executes(KismetCommands::setPrice))))
                .then(ClientCommands.literal("set")
                        .then(ClientCommands.argument("setting", StringArgumentType.word())
                                .suggests((c, b) -> SharedSuggestionProvider.suggest(ConfigIO.settableFields(), b))
                                .then(ClientCommands.argument("value", StringArgumentType.greedyString())
                                        .executes(c -> {
                                            String name = StringArgumentType.getString(c, "setting");
                                            String error = ConfigIO.set(KismetClient.settings(), name,
                                                    StringArgumentType.getString(c, "value"));
                                            if (error != null) return err(c, error);
                                            KismetClient.saveSettings();
                                            return say(c, name + " = " + ConfigIO.get(KismetClient.settings(), name));
                                        }))));
    }

    /** The chest panel has no command of its own to turn it off: that is a setting in the menu. */
    private static int toggleTracker(CommandContext<FabricClientCommandSource> c) {
        Settings s = KismetClient.settings();
        s.trackerShown = !s.trackerShown;
        KismetClient.saveSettings();
        return reply(c, Chat.line("Dungeons in the profit tracker ").onOff(s.trackerShown)
                .text(!s.trackerShown ? ". They still count." : s.trackerOnlyAtChests ? ". They show at Croesus and in dungeon chests."
                        : ". They show after a run, in dungeon chests and in the Dungeon Hub."));
    }

    private static LiteralArgumentBuilder<FabricClientCommandSource> tracker() {
        LiteralArgumentBuilder<FabricClientCommandSource> out = ClientCommands.literal("tracker").executes(c -> {
            Minecraft mc = c.getSource().getClient();
            mc.schedule(() -> mc.gui.setScreen(KismetMenu.tracker(null, false)));
            return 1;
        });
        out.then(ClientCommands.literal("toggle").executes(KismetCommands::toggleTracker));
        for (Settings.TrackerPeriod p : Settings.TrackerPeriod.values()) {
            out.then(ClientCommands.literal(p.name().toLowerCase(Locale.ROOT)).executes(c -> {
                KismetClient.settings().trackerPeriod = p;
                KismetClient.saveSettings();
                return say(c, "Profit tracker: " + p.name().toLowerCase(Locale.ROOT) + ".");
            }));
        }
        out.then(ClientCommands.literal("floor").then(ClientCommands.argument("floor", StringArgumentType.greedyString())
                .suggests((c, b) -> {
                    List<String> ids = new ArrayList<>(LootTables.all().keySet());
                    ids.add(0, "all");
                    return SharedSuggestionProvider.suggest(ids, b);
                })
                .executes(c -> {
                    Settings s = KismetClient.settings();
                    if (!s.trackFloors(StringArgumentType.getString(c, "floor"))) {
                        return err(c, "Use all, one floor such as M7, or several of one mode such as M1/3/7.");
                    }
                    KismetClient.saveSettings();
                    return say(c, "Profit tracker: " + TrackerHud.floorName(s) + ".");
                })));
        out.then(ClientCommands.literal("reset")
                .then(ClientCommands.literal("session").executes(c -> {
                    TrackerWatcher.tracker().resetSession();
                    return say(c, "Session statistics reset. Lifetime is unchanged.");
                }))
                .then(ClientCommands.literal("lifetime")
                        .executes(c -> reply(c, Chat.line("Erase your lifetime statistics? ")
                                .button("Erase them", new ClickEvent.RunCommand("/tyche tracker reset lifetime confirm"),
                                        "Erase them, and keep the old ones in a file", Chat.BAD)))
                        .then(ClientCommands.literal("confirm").executes(c -> {
                            String kept = TrackerWatcher.resetLifetime();
                            return kept != null ? say(c, "Lifetime statistics reset. The old ones are in config/" + kept + ".")
                                    : err(c, "Couldn't keep a copy of the old statistics, so nothing was reset.");
                        }))));
        return out;
    }

    private static int toggleKuudra(CommandContext<FabricClientCommandSource> c) {
        Settings s = KismetClient.settings();
        s.kuudraTrackerShown = !s.kuudraTrackerShown;
        KismetClient.saveSettings();
        return reply(c, Chat.line("Kuudra in the profit tracker ").onOff(s.kuudraTrackerShown)
                .text(!s.kuudraTrackerShown ? ". It still counts." : s.trackerOnlyAtChests ? ". It shows at Vesuvius and in Kuudra's chests."
                        : ". It shows after a fight, in Kuudra's chests, in the Forgotten Skull, and in the Dungeon Hub if Kuudra came last."));
    }

    private static LiteralArgumentBuilder<FabricClientCommandSource> kuudraTracker() {
        LiteralArgumentBuilder<FabricClientCommandSource> out = ClientCommands.literal("tracker").executes(c -> {
            Minecraft mc = c.getSource().getClient();
            mc.schedule(() -> mc.gui.setScreen(KismetMenu.tracker(null, true)));
            return 1;
        });
        out.then(ClientCommands.literal("toggle").executes(KismetCommands::toggleKuudra));
        for (Settings.TrackerPeriod p : Settings.TrackerPeriod.values()) {
            out.then(ClientCommands.literal(p.name().toLowerCase(Locale.ROOT)).executes(c -> {
                KismetClient.settings().kuudraTrackerPeriod = p;
                KismetClient.saveSettings();
                return say(c, "Kuudra tracker: " + p.name().toLowerCase(Locale.ROOT) + ".");
            }));
        }
        out.then(ClientCommands.literal("tier").then(ClientCommands.argument("tier", StringArgumentType.greedyString())
                .suggests((c, b) -> SharedSuggestionProvider.suggest(List.of("all", "T1", "T2", "T3", "T4", "T5"), b))
                .executes(c -> {
                    Settings s = KismetClient.settings();
                    if (!s.trackTiers(StringArgumentType.getString(c, "tier"))) return err(c, "Use all, one tier such as T5 or Infernal, or several such as T4/5.");
                    KismetClient.saveSettings();
                    return say(c, "Kuudra tracker: " + TrackerHud.tierName(s) + ".");
                })));
        out.then(ClientCommands.literal("reset")
                .then(ClientCommands.literal("session").executes(c -> {
                    TrackerWatcher.kuudra().resetSession();
                    return say(c, "Kuudra's session statistics reset. Lifetime is unchanged.");
                }))
                .then(ClientCommands.literal("lifetime")
                        .executes(c -> reply(c, Chat.line("Erase this profile's lifetime statistics of Kuudra? ")
                                .button("Erase them", new ClickEvent.RunCommand("/tyche kuudra tracker reset lifetime confirm"),
                                        "Erase them, and keep the old ones in a file", Chat.BAD)))
                        .then(ClientCommands.literal("confirm").executes(c -> {
                            String kept = TrackerWatcher.resetKuudraLifetime();
                            return kept != null ? say(c, "Kuudra's lifetime statistics reset. The old ones are in config/" + kept + ".")
                                    : err(c, "Couldn't keep a copy of the old statistics, so nothing was reset.");
                        }))));
        return out;
    }

    private static int overlayAt(CommandContext<FabricClientCommandSource> c, Settings.OverlayPosition p) {
        KismetClient.settings().overlayPosition = p;
        KismetClient.saveSettings();
        return say(c, "Panel position: " + p.name().toLowerCase(Locale.ROOT)
                + (p == Settings.OverlayPosition.CUSTOM ? " (" + KismetClient.settings().overlayX + ", " + KismetClient.settings().overlayY + ")" : "") + ".");
    }

    private static int rngStatus(CommandContext<FabricClientCommandSource> c) {
        List<String> meters = RngMeterTable.meters().stream().filter(f -> KismetClient.settings().slayerMeters || Slayers.of(f.id()) == null)
                .map(RngMeterPanel::status).filter(Objects::nonNull).toList();
        if (meters.isEmpty()) return say(c, "No RNG meter read yet. Open it once with /rng.");
        say(c, "Your RNG meters:");
        for (String m : meters) row(c, m.substring(0, m.indexOf(' ')), m.substring(m.indexOf(' ')));
        return 1;
    }

    private static int mandible(CommandContext<FabricClientCommandSource> c, boolean unlocked) {
        KismetClient.settings().answerMandible(unlocked);
        KismetClient.saveSettings();
        return say(c, "Kuudra Mandible " + (unlocked ? "unlocked, counted in fresh Infernal chests." : "locked, not counted."));
    }

    private static int palette(CommandContext<FabricClientCommandSource> c, boolean used) {
        BoostGuide.palette(used);
        return say(c, "Refractive Paint Palette " + (used ? "used up, +1% dye odds." : "not used, not counted."));
    }

    private static int setKeyCost(CommandContext<FabricClientCommandSource> c) {
        String t = StringArgumentType.getString(c, "tier").toUpperCase(Locale.ROOT);
        KuudraTables.Tier tier = KuudraTables.tier(t);
        if (tier == null) return err(c, "Use BASIC, HOT, BURNING, FIERY or INFERNAL.");
        String v = StringArgumentType.getString(c, "coins").trim();
        Settings s = KismetClient.settings();
        if (v.equalsIgnoreCase("default") || v.equalsIgnoreCase("clear")) {
            s.kuudraKeyCost.remove(t);
            KismetClient.saveSettings();
            return say(c, tier.name() + " key cost is calculated again: " + fmtCoins(KuudraKey.cost(tier, s, KismetClient.book()), false) + " now.");
        }
        try {
            s.kuudraKeyCost.put(t, ConfigIO.parseCoins(v));
        } catch (IllegalArgumentException e) {
            return err(c, e.getMessage());
        }
        KismetClient.saveSettings();
        return say(c, tier.name() + " key costs " + fmtCoins(s.kuudraKeyCost.get(t), false) + ".");
    }

    private static int setPrice(CommandContext<FabricClientCommandSource> c) {
        String tag = StringArgumentType.getString(c, "itemId").toUpperCase(Locale.ROOT);
        String v = StringArgumentType.getString(c, "coins").trim();
        Settings s = KismetClient.settings();
        if (v.equalsIgnoreCase("clear")) {
            s.manualPrices.remove(tag);
            KismetClient.saveSettings();
            return reply(c, Chat.line().item(tag).text(" uses live prices again."));
        }
        try {
            s.manualPrices.put(tag, ConfigIO.parseCoins(v));
        } catch (IllegalArgumentException e) {
            return err(c, e.getMessage());
        }
        KismetClient.saveSettings();
        return reply(c, Chat.line().item(tag).text(" priced at " + fmtCoins(s.manualPrices.get(tag), false) + "."));
    }

    private static int summary(CommandContext<FabricClientCommandSource> c) {
        Settings s = KismetClient.settings();
        PriceBook.KismetPrice k = KismetClient.book().kismet();
        reply(c, Chat.line("Chest panel ").onOff(s.enabled).text(", dungeons in the tracker ").onOff(s.trackerShown).text(", Kuudra in it ").onOff(s.kuudraTrackerShown).text("."));
        String prices = KismetClient.prices().status();
        row(c, "Prices", prices.substring("Prices".length()));
        leavesOut(c, "Profit tracker", TrackerWatcher.tracker().view().missing);
        leavesOut(c, "Kuudra tracker", TrackerWatcher.kuudra().view().missing);
        row(c, "Kismet", ": " + (k == null ? "price loading" : fmtCoins(k.instaBuy(), false) + " at once, " + fmtCoins(k.buyOrder(), false)
                + " by order, " + PriceBook.age(k.at())));
        row(c, "Kismet counted", " at " + (s.kismetManualPrice != null ? fmtCoins(s.kismetManualPrice, false) + ", set by you" : SettingInfo.shown("kismetMode", s.kismetMode).toLowerCase(Locale.ROOT)));
        row(c, "Bazaar drops", " at " + SettingInfo.shown("sellMode", s.sellMode).toLowerCase(Locale.ROOT) + ", tax " + s.bzTaxPct + "%" + MayorTaxes.describe(KismetClient.book()));
        row(c, "Auction drops", " at " + (s.useAhSoldAverage ? "their average sale" : "their lowest listing") + ", tax " + s.ahTaxPct + "%" + (KismetClient.book().mayorTaxes() ? ", collecting x4 for Mayor Derpy" : ""));
        row(c, "Dungeon essence", s.countEssence ? " counted" : " not counted");
        row(c, "Paul's discount", " " + ChestDiscount.describe(s, KismetClient.book()));
        String dyes = s.vincent.describe(System.currentTimeMillis());
        row(c, "Vincent's dyes", dyes == null ? ": open /dyes to read" : ": " + dyes);
        int unread = s.boosts.missing().size(), all = DropBoosts.Source.values().length;
        row(c, "Loot boosts", unread == 0 ? " all read" : " " + (all - unread) + " of " + all + " read, the others count as none: /tyche setup");
        for (String id : LootTables.all().keySet()) {
            Settings.FloorSettings fs = s.floor(id);
            if (fs.rngPct == 0) continue;
            LootItem target = LootTables.floor(id).item(fs.rngTarget);
            row(c, id + " RNG meter", ": " + (target == null ? "nothing selected" : target.name() + " " + fs.rngPct + "%"));
        }
        String keys = KuudraTables.all().values().stream()
                .map(t -> t.name() + " " + fmtCoins(KuudraKey.cost(t, s, KismetClient.book()), false)).collect(Collectors.joining(", "));
        row(c, "Kuudra keys", ": " + keys);
        row(c, "Kuudra tier", ": " + (KismetClient.kuudraOverride == null ? "automatic" : KismetClient.kuudraOverride + ", set by you")
                + ". Unknown counts as " + s.kuudraTier);
        row(c, "Kuudra Mandible", s.kuudraMandible ? " unlocked" : s.mandibleUnknown() ? " locked, not asked yet" : " locked");
        row(c, "Kuudra armour", s.kuudraArmour == Settings.KuudraArmour.SELL ? " counted as sold"
                : " counted as salvaged, Cooled Forges " + (s.boosts.cooledForges == null ? "not read" : s.boosts.cooledForges));
        row(c, "Cost of a chest", ": " + s.chestCosts.describe());
        row(c, "Tentacle Dye", s.countTentacleDye ? " counted in fresh Kuudra chests" : " not counted in fresh Kuudra chests");
        row(c, "Floor", ": " + (KismetClient.floorOverride == null ? "automatic" : KismetClient.floorOverride));
        if (Overlay.lastChest() != null) row(c, "Last chest", ": " + Overlay.lastChest());
        return 1;
    }

    private static void leavesOut(CommandContext<FabricClientCommandSource> c, String tracker, int missing) {
        if (missing > 0) row(c, tracker, ": leaves out " + missing + (missing == 1 ? " thing" : " things") + " it couldn't price or read");
    }

    private static int debug(CommandContext<FabricClientCommandSource> c) {
        List<String> lines = DebugReport.last();
        if (lines.isEmpty()) return say(c, "Nothing to report yet. Open a chest, close it and run this again.");
        reply(c, Chat.line("The last chest menu you closed: ").copyButton(String.join("\n", lines)));
        for (String line : lines) reply(c, Chat.more().text(line));
        return 1;
    }

    private static int sounds(CommandContext<FabricClientCommandSource> c) {
        int runs = SoundWatcher.runs();
        String off = KismetClient.settings().recordRunSounds ? "" : " Recording is off in the menu, under Advanced.";
        if (runs == 0) return say(c, "No sounds noted yet. Finish a dungeon run first." + off);
        return reply(c, Chat.line("Sounds from your last " + (runs == 1 ? "run" : runs + " runs") + ": ").copyButton(SoundWatcher.text()).text(off));
    }

    private static int log(CommandContext<FabricClientCommandSource> c) {
        String off = KismetClient.settings().chestLog ? "" : " The log is off in the menu, under Advanced.";
        if (!Files.exists(ChestLogger.path())) return say(c, "No chests logged yet." + off);
        return reply(c, Chat.line(ChestLogger.summary() + " ").button("Open", new ClickEvent.OpenFile(ChestLogger.path()), "Open " + ChestLogger.path().getFileName(), Chat.GOOD).text(off));
    }

    private static int help(CommandContext<FabricClientCommandSource> c) {
        say(c, "Main commands:");
        for (CommandInfo i : CommandInfo.ALL) if (i.important()) row(c, i.usage(), "  " + i.what());
        return reply(c, Chat.more().button("All commands", "/tyche commands", "Open the list of them in the menu"));
    }

    private static int say(CommandContext<FabricClientCommandSource> c, String msg) {
        return reply(c, Chat.line(msg));
    }

    private static void row(CommandContext<FabricClientCommandSource> c, String about, String what) {
        reply(c, Chat.more().bright(about).text(what));
    }

    private static int reply(CommandContext<FabricClientCommandSource> c, Chat line) {
        line.to(c.getSource()::sendFeedback);
        return 1;
    }

    private static int err(CommandContext<FabricClientCommandSource> c, String msg) {
        Chat.line().add(msg, Chat.BAD).to(c.getSource()::sendError);
        return 0;
    }
}
